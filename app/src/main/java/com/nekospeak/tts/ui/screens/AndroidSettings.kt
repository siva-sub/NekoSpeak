package com.nekospeak.tts.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings

internal fun openTtsSettings(context: Context): Boolean =
    openSettings(context, "com.android.settings.TTS_SETTINGS")

internal fun openBatterySettings(context: Context): Boolean =
    openSettings(
        context,
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        android.net.Uri.fromParts("package", context.packageName, null),
    ) || openSettings(context, Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

private fun openSettings(context: Context, action: String, data: android.net.Uri? = null): Boolean =
    try {
        context.startActivity(Intent(action, data).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
