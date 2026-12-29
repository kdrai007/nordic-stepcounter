package com.nordic.stepcounter.service

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.os.PowerManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.spyk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class BatteryOptimizationHelperTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun isIgnoringBatteryOptimizations_reflectsPowerManagerState() {
        val powerManager = context.getSystemService(PowerManager::class.java)
        val shadowPower = shadowOf(powerManager)

        shadowPower.setIgnoringBatteryOptimizations(context.packageName, false)
        assertFalse(BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context))

        shadowPower.setIgnoringBatteryOptimizations(context.packageName, true)
        assertTrue(BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context))
    }

    @Test
    fun buildBatteryOptimizationIntent_prefersSystemSettingsWhenResolvable() {
        val resolveInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = "com.android.settings"
                name = "BatterySettingsActivity"
            }
        }
        shadowOf(context.packageManager).addResolveInfoForIntent(
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            resolveInfo
        )

        val intent = BatteryOptimizationHelper.buildBatteryOptimizationIntent(context)
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, intent.action)
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
    }

    @Test
    fun buildBatteryOptimizationIntent_fallsBackToAppDetailsWhenUnresolvable() {
        val intent = BatteryOptimizationHelper.buildBatteryOptimizationIntent(context)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.action)
        assertEquals("package:${context.packageName}", intent.dataString)
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
    }

    @Test
    fun buildAppDetailsIntent_omitsNewTaskFlagForActivityContext() {
        val activity = Robolectric.buildActivity(Activity::class.java).get()
        val intent = BatteryOptimizationHelper.buildAppDetailsIntent(activity)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.action)
        assertEquals("package:${activity.packageName}", intent.dataString)
        assertEquals(0, intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test
    fun openBatteryOptimizationSettings_fallsBackWhenPrimaryLaunchFails() {
        val resolveInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = "com.android.settings"
                name = "BatterySettingsActivity"
            }
        }
        shadowOf(context.packageManager).addResolveInfoForIntent(
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            resolveInfo
        )

        val spyContext = spyk(context)
        every {
            spyContext.startActivity(match { it.action == Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS })
        } throws ActivityNotFoundException("Not available")
        every {
            spyContext.startActivity(match { it.action == Settings.ACTION_APPLICATION_DETAILS_SETTINGS })
        } returns Unit

        assertTrue(BatteryOptimizationHelper.openBatteryOptimizationSettings(spyContext))
        verify {
            spyContext.startActivity(match { it.action == Settings.ACTION_APPLICATION_DETAILS_SETTINGS })
        }
    }
}
