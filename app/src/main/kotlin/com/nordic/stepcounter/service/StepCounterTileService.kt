package com.nordic.stepcounter.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import com.nordic.stepcounter.R
import com.nordic.stepcounter.data.repository.StepRepository
import com.nordic.stepcounter.widget.StepCounterWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.util.Locale

class StepCounterTileService : TileService() {

    internal var serviceScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        refreshTileAsync()
    }

    override fun onClick() {
        super.onClick()
        serviceScope.launch {
            withTimeoutOrNull(TILE_TIMEOUT_MS) {
                val repository = StepRepository.getInstance(applicationContext)
                val previousPaused = repository.isPausedFlow.first()

                val toggledViaService = try {
                    val intent = Intent(this@StepCounterTileService, StepCounterService::class.java).apply {
                        action = StepCounterService.ACTION_TOGGLE_PAUSE
                    }
                    ContextCompat.startForegroundService(this@StepCounterTileService, intent)
                    true
                } catch (_: IllegalStateException) {
                    false
                } catch (_: SecurityException) {
                    false
                }

                if (toggledViaService) {
                    // Wait for StepCounterService to flush and flip isPaused before reading snapshot.
                    withTimeoutOrNull(TOGGLE_CONFIRM_TIMEOUT_MS) {
                        repository.isPausedFlow.first { it != previousPaused }
                    }
                } else {
                    repository.setPaused(isPaused = !previousPaused)
                    StepCounterWidgetProvider.requestUpdate(applicationContext)
                }

                val snapshot = loadTileSnapshot(repository)
                withContext(Dispatchers.Main.immediate) {
                    applyTileState(snapshot)
                }
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun refreshTileAsync() {
        serviceScope.launch {
            withTimeoutOrNull(TILE_TIMEOUT_MS) {
                val repository = StepRepository.getInstance(applicationContext)
                val snapshot = loadTileSnapshot(repository)
                withContext(Dispatchers.Main.immediate) {
                    applyTileState(snapshot)
                }
            }
        }
    }

    private suspend fun loadTileSnapshot(repository: StepRepository): TileSnapshot {
        val today = LocalDate.now().toString()
        val steps = repository.getDailyRecordDirect(today)?.steps ?: 0
        val isPaused = repository.isPausedFlow.first()
        return TileSnapshot(steps = steps, isPaused = isPaused)
    }

    internal fun applyTileState(snapshot: TileSnapshot) {
        val tile = qsTile ?: return
        val formattedSteps = String.format(Locale.getDefault(), "%,d", snapshot.steps.coerceAtLeast(0))

        tile.state = if (snapshot.isPaused) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tab_today)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.label = getString(R.string.tile_label)
            tile.subtitle = if (snapshot.isPaused) {
                getString(R.string.tile_subtitle_paused, formattedSteps)
            } else {
                getString(R.string.tile_subtitle_active, formattedSteps)
            }
        } else {
            tile.label = if (snapshot.isPaused) {
                getString(R.string.tile_label_paused_legacy, formattedSteps)
            } else {
                getString(R.string.tile_label_active_legacy, formattedSteps)
            }
        }

        tile.contentDescription = if (snapshot.isPaused) {
            getString(R.string.tile_cd_paused, formattedSteps)
        } else {
            getString(R.string.tile_cd_active, formattedSteps)
        }
        tile.updateTile()
    }

    internal data class TileSnapshot(
        val steps: Int,
        val isPaused: Boolean
    )

    companion object {
        private const val TILE_TIMEOUT_MS = 5_000L
        private const val TOGGLE_CONFIRM_TIMEOUT_MS = 2_000L

        /**
         * Asks the system to invoke [onStartListening] so the Quick Settings tile reflects
         * updated step counts or pause state.
         */
        fun requestListeningState(context: Context) {
            runCatching {
                TileService.requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, StepCounterTileService::class.java)
                )
            }
        }
    }
}
