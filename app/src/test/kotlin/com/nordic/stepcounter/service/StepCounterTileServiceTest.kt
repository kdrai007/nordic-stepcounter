package com.nordic.stepcounter.service

import android.service.quicksettings.Tile
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class StepCounterTileServiceTest {

    @Test
    @Config(sdk = [34])
    fun applyTileState_activeSetsActiveStateAndSubtitleOnApi29Plus() {
        val service = spyk(Robolectric.buildService(StepCounterTileService::class.java).get())
        val tile = mockk<Tile>(relaxed = true)
        var capturedState = -1
        var capturedSubtitle: CharSequence? = null
        var capturedContentDesc: CharSequence? = null

        every { service.qsTile } returns tile
        every { tile.state = any() } answers { capturedState = firstArg() }
        every { tile.subtitle = any() } answers { capturedSubtitle = firstArg() }
        every { tile.contentDescription = any() } answers { capturedContentDesc = firstArg() }

        service.applyTileState(StepCounterTileService.TileSnapshot(steps = 3_450, isPaused = false))

        assertEquals(Tile.STATE_ACTIVE, capturedState)
        assertEquals("3,450 steps", capturedSubtitle?.toString())
        assertTrue(capturedContentDesc.toString().contains("active"))
        verify { tile.updateTile() }
    }

    @Test
    @Config(sdk = [34])
    fun applyTileState_pausedSetsInactiveState() {
        val service = spyk(Robolectric.buildService(StepCounterTileService::class.java).get())
        val tile = mockk<Tile>(relaxed = true)
        var capturedState = -1
        var capturedSubtitle: CharSequence? = null

        every { service.qsTile } returns tile
        every { tile.state = any() } answers { capturedState = firstArg() }
        every { tile.subtitle = any() } answers { capturedSubtitle = firstArg() }

        service.applyTileState(StepCounterTileService.TileSnapshot(steps = 1_200, isPaused = true))

        assertEquals(Tile.STATE_INACTIVE, capturedState)
        assertTrue(capturedSubtitle.toString().contains("Paused"))
        verify { tile.updateTile() }
    }

    @Test
    @Config(sdk = [28])
    fun applyTileState_api28UsesLabelForStepCount() {
        val service = spyk(Robolectric.buildService(StepCounterTileService::class.java).get())
        val tile = mockk<Tile>(relaxed = true)
        var capturedLabel: CharSequence? = null

        every { service.qsTile } returns tile
        every { tile.label = any() } answers { capturedLabel = firstArg() }

        service.applyTileState(StepCounterTileService.TileSnapshot(steps = 5_000, isPaused = false))

        assertEquals("5,000 steps", capturedLabel?.toString())
        verify { tile.updateTile() }
    }
}
