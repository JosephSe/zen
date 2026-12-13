package dev.zen.core.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Snapshot of the active playback output route (plan 0004 §3.6, U2.3, [S12]).
 *
 * Used to bind a Floor Finder calibration to the specific acoustic path (phone speaker vs.
 * headphones/Bluetooth/USB) and invalidate matches whenever routes are attached or removed.
 */
data class AudioRouteInfo(
    val routeId: String,
    val label: String,
    val isExternal: Boolean,
) {
    companion object {
        val PHONE_SPEAKER = AudioRouteInfo(routeId = "speaker", label = "Phone speaker", isExternal = false)
    }
}

interface AudioRouteMonitor {
    fun currentRoute(): AudioRouteInfo

    fun observeRoute(): Flow<AudioRouteInfo>
}

@Singleton
class AndroidAudioRouteMonitor
@Inject
constructor(
    @ApplicationContext context: Context,
) : AudioRouteMonitor {
    private val audioManager: AudioManager = context.getSystemService(AudioManager::class.java)

    override fun currentRoute(): AudioRouteInfo = resolveRoute(audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS))

    override fun observeRoute(): Flow<AudioRouteInfo> = callbackFlow {
        val emitCurrent = { trySend(currentRoute()) }
        emitCurrent()
        val callback =
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                    emitCurrent()
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                    emitCurrent()
                }
            }
        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        awaitClose { audioManager.unregisterAudioDeviceCallback(callback) }
    }.distinctUntilChanged()

    internal companion object {
        fun resolveRoute(devices: Array<out AudioDeviceInfo>): AudioRouteInfo {
            val wired =
                devices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
                }
            if (wired != null) {
                return AudioRouteInfo(routeId = "wired", label = "Wired headphones", isExternal = true)
            }

            val usb =
                devices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_USB_DEVICE
                }
            if (usb != null) {
                return AudioRouteInfo(routeId = "usb", label = "USB audio", isExternal = true)
            }

            val bluetooth =
                devices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                        it.type == AudioDeviceInfo.TYPE_HEARING_AID
                }
            if (bluetooth != null) {
                val product = bluetooth.productName?.toString()?.trim().orEmpty()
                val label = if (product.isNotBlank()) "Bluetooth ($product)" else "Bluetooth audio"
                val key = if (product.isNotBlank()) "bt:${product.lowercase()}" else "bt"
                return AudioRouteInfo(routeId = key, label = label, isExternal = true)
            }

            return AudioRouteInfo.PHONE_SPEAKER
        }
    }
}
