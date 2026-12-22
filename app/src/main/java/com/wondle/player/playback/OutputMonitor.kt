package com.wondle.player.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where the sound goes. The key identifies the output when its EQ is saved. */
data class AudioOutput(val key: String, val label: String)

val SPEAKER = AudioOutput("speaker", "Phone speaker")

/**
 * Bluetooth and USB devices are told apart by name, which needs no extra permission. Two devices
 * with exactly the same name therefore share their settings.
 */
fun audioOutputOf(type: Int, name: String): AudioOutput = when (type) {
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_SPEAKER,
    AudioDeviceInfo.TYPE_BLE_BROADCAST,
    AudioDeviceInfo.TYPE_HEARING_AID,
    -> AudioOutput("bluetooth:$name", name.ifBlank { "Bluetooth" })

    AudioDeviceInfo.TYPE_USB_HEADSET,
    AudioDeviceInfo.TYPE_USB_DEVICE,
    AudioDeviceInfo.TYPE_USB_ACCESSORY,
    -> AudioOutput("usb:$name", name.ifBlank { "USB audio" })

    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    AudioDeviceInfo.TYPE_WIRED_HEADSET,
    AudioDeviceInfo.TYPE_LINE_ANALOG,
    -> AudioOutput("wired", "Wired headphones")

    AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC ->
        AudioOutput("hdmi", "HDMI")

    else -> SPEAKER
}

class OutputMonitor(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val music = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val _current = MutableStateFlow(find())
    val current: StateFlow<AudioOutput> = _current.asStateFlow()

    init {
        audio.registerAudioDeviceCallback(
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = refreshSoon()
                override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = refreshSoon()
            },
            handler,
        )
    }

    // Android can take a moment to reroute the sound after a device appears.
    private fun refreshSoon() {
        refresh()
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed(::refresh, 700)
    }

    fun refresh() {
        _current.value = find()
    }

    private fun find(): AudioOutput {
        val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            audio.getAudioDevicesForAttributes(music).firstOrNull()
        } else {
            // Older versions can't tell us, so follow Android's usual order of preference.
            audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .map { it to PREFERENCE.indexOf(audioOutputOf(it.type, "").key.substringBefore(':')) }
                .filter { it.second >= 0 }
                .minByOrNull { it.second }?.first
        }
        return device?.let { audioOutputOf(it.type, it.productName?.toString().orEmpty()) } ?: SPEAKER
    }

    private companion object {
        val handler = Handler(Looper.getMainLooper())
        val PREFERENCE = listOf("bluetooth", "usb", "wired", "hdmi")
    }
}
