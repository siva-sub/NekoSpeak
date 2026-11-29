package com.nekospeak.tts.support

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager

/**
 * Collects a snapshot of the current Android audio output state for diagnostics.
 *
 * NekoSpeak returns PCM-16 via the standard [android.speech.tts.SynthesisCallback]
 * path; the actual audio stream/route is chosen by the Android TTS framework (and the
 * calling app's AudioAttributes), NOT by NekoSpeak itself. When playback routing goes
 * wrong (e.g. audio routed to the earpiece / call stream), users have no way to tell
 * why from the outside. This helper captures the framework-side audio state at
 * synthesis time so it lands in the support report.
 *
 * Addresses the diagnostics request in:
 * https://github.com/siva-sub/NekoSpeak/issues/19
 */
object AudioDiagnostics {
    /**
     * Build a compact, single-line snapshot of the current audio output route.
     */
    fun snapshot(context: Context): String {
        val am =
            context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return "AudioManager unavailable"

        val mode = audioModeName(am.mode)
        val activeDevice = describeActiveOutputDevice(am)
        val btConnected = isBluetoothScoOnSafe(am)
        val speakerOn =
            try {
                am.isSpeakerphoneOn
            } catch (_: Throwable) {
                false
            }

        return buildString {
            append("audioMode=").append(mode)
            append(" activeOutput=").append(activeDevice)
            append(" btSco=").append(btConnected)
            append(" speakerOn=").append(speakerOn)
        }
    }

    private fun audioModeName(mode: Int): String =
        when (mode) {
            AudioManager.MODE_NORMAL -> "NORMAL"
            AudioManager.MODE_IN_CALL -> "IN_CALL"
            AudioManager.MODE_IN_COMMUNICATION -> "IN_COMMUNICATION"
            AudioManager.MODE_RINGTONE -> "RINGTONE"
            else -> mode.toString()
        }

    private fun describeActiveOutputDevice(am: AudioManager): String =
        try {
            val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            if (devices.isEmpty()) {
                "none"
            } else {
                devices.joinToString(",") { deviceTypeName(it.type) }
            }
        } catch (_: Throwable) {
            "unknown"
        }

    private fun deviceTypeName(type: Int): String =
        when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "speaker"
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "earpiece"
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "bt_sco"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "bt_a2dp"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "wired_headset"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "wired_headphones"
            AudioDeviceInfo.TYPE_USB_HEADSET -> "usb_headset"
            AudioDeviceInfo.TYPE_DOCK -> "dock"
            AudioDeviceInfo.TYPE_HDMI -> "hdmi"
            else -> "type_$type"
        }

    private fun isBluetoothScoOnSafe(am: AudioManager): Boolean =
        try {
            am.isBluetoothScoOn
        } catch (_: Throwable) {
            false
        }

    /**
     * True if a Bluetooth audio output device is currently available. Useful to detect
     * cases where TTS audio unexpectedly routes to a Bluetooth device.
     */
    @Suppress("unused")
    fun isBluetoothAudioRouteActive(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return try {
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
            }
        } catch (_: Throwable) {
            false
        }
    }
}
