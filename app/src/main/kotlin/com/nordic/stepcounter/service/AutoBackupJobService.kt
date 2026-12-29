package com.nordic.stepcounter.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.core.net.toUri
import com.nordic.stepcounter.data.backup.SafTreeBackupIO
import com.nordic.stepcounter.data.repository.StepRepository
import com.nordic.stepcounter.domain.backup.BackupCrypto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Periodic offline JobService that snapshots step history and writes an unencrypted JSON backup
 * to the user's persisted SAF folder (no network required).
 */
class AutoBackupJobService : JobService() {

    internal var serviceScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    internal var backupIoFactory: (Context) -> SafTreeBackupIO = { SafTreeBackupIO(it) }
    internal var activeJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        activeJob?.cancel()
        activeJob = serviceScope.launch {
            val needsReschedule = try {
                val repository = StepRepository.getInstance(applicationContext)
                val treeUri = resolveBackupTreeUri(applicationContext, repository)
                if (treeUri == null) {
                    false
                } else {
                    performBackup(
                        context = applicationContext,
                        treeUri = treeUri,
                        backupIO = backupIoFactory(applicationContext),
                        repository = repository
                    ).isFailure
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                true
            }
            jobFinished(params, needsReschedule)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        activeJob?.cancel()
        activeJob = null
        return true
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val JOB_ID = 4201
        const val DEFAULT_INTERVAL_MS = 24L * 60L * 60L * 1000L
        const val PREFS_NAME = "nordic_auto_backup_prefs"
        const val KEY_TREE_URI = "auto_backup_tree_uri"
        const val KEY_ENABLED = "auto_backup_enabled"
        private const val FALLBACK_VERSION_NAME = "1.0.0"

        fun getPersistedTreeUri(context: Context): Uri? {
            val raw = prefs(context).getString(KEY_TREE_URI, null)?.trim()
            if (raw.isNullOrEmpty()) return null
            return runCatching { raw.toUri() }.getOrNull()
        }

        fun isEnabled(context: Context): Boolean {
            return prefs(context).getBoolean(KEY_ENABLED, false)
        }

        /**
         * Persists [treeUri] and schedules periodic offline auto-backup execution.
         */
        fun schedule(
            context: Context,
            treeUri: Uri,
            intervalMs: Long = DEFAULT_INTERVAL_MS
        ): Boolean {
            val appContext = context.applicationContext
            prefs(appContext).edit {
                putString(KEY_TREE_URI, treeUri.toString())
                putBoolean(KEY_ENABLED, true)
            }

            val jobScheduler = appContext.getSystemService(JobScheduler::class.java) ?: return false
            val periodMs = intervalMs.coerceAtLeast(JobInfo.getMinPeriodMillis())
            val jobInfo = JobInfo.Builder(
                JOB_ID,
                ComponentName(appContext, AutoBackupJobService::class.java)
            )
                .setPeriodic(periodMs)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_NONE)
                .setPersisted(true)
                .build()

            return jobScheduler.schedule(jobInfo) == JobScheduler.RESULT_SUCCESS
        }

        /**
         * Disables scheduled auto-backups and clears the persisted folder URI.
         */
        fun cancel(context: Context) {
            val appContext = context.applicationContext
            prefs(appContext).edit {
                putBoolean(KEY_ENABLED, false)
                remove(KEY_TREE_URI)
            }

            appContext.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
        }

        internal suspend fun resolveBackupTreeUri(
            context: Context,
            repository: StepRepository = StepRepository.getInstance(context)
        ): Uri? {
            val profile = repository.userProfileFlow.first()
            if (!profile.autoBackupEnabled) {
                return null
            }
            val profileUri = profile.autoBackupTreeUri
                .trim()
                .takeIf { it.isNotEmpty() }
                ?.let { runCatching { it.toUri() }.getOrNull() }
            return profileUri ?: getPersistedTreeUri(context)
        }

        internal suspend fun performBackup(
            context: Context,
            treeUri: Uri,
            backupIO: SafTreeBackupIO = SafTreeBackupIO(context),
            repository: StepRepository = StepRepository.getInstance(context)
        ): Result<Unit> {
            if (!backupIO.hasPersistedWritePermission(treeUri)) {
                return Result.success(Unit)
            }
            val versionName = readVersionName(context)
            val snapshot = repository.captureBackupSnapshot(versionName)
            val bytes = BackupCrypto.seal(snapshot, passphrase = null)
            return backupIO.writeAutoBackup(treeUri, bytes).map {
                repository.markManualBackupCompleted()
            }
        }

        private fun readVersionName(context: Context): String {
            return runCatching {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: FALLBACK_VERSION_NAME
        }

        private fun prefs(context: Context) =
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
}
