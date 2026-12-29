package com.nordic.stepcounter.service

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * Policy-safe helper for checking battery optimization status and navigating users
 * to system settings without requesting REQUEST_IGNORE_BATTERY_OPTIMIZATIONS.
 */
object BatteryOptimizationHelper {

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val powerManager = context.getSystemService(PowerManager::class.java) ?: return false
        return runCatching {
            powerManager.isIgnoringBatteryOptimizations(context.packageName)
        }.getOrDefault(false)
    }

    fun buildBatteryOptimizationIntent(context: Context): Intent {
        val settingsIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return if (settingsIntent.resolveActivity(context.packageManager) != null) {
            settingsIntent
        } else {
            buildAppDetailsIntent(context)
        }
    }

    fun buildAppDetailsIntent(context: Context): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun openBatteryOptimizationSettings(context: Context): Boolean {
        val primary = buildBatteryOptimizationIntent(context)
        return try {
            context.startActivity(primary)
            true
        } catch (_: ActivityNotFoundException) {
            tryStartAppDetails(context)
        } catch (_: SecurityException) {
            tryStartAppDetails(context)
        }
    }

    private fun tryStartAppDetails(context: Context): Boolean {
        return try {
            context.startActivity(buildAppDetailsIntent(context))
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
