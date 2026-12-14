package com.kiaplay.bridge

import android.os.Handler
import android.os.Looper

interface KiaPlayUiCallbacks {
    fun onConnectionChanged(connected: Boolean, deviceName: String)
    fun onAudioStateChanged(playing: Boolean, detail: String)
    fun onRemoteCommand(type: String, params: Map<String, Any?>)
}

class KiaPlayAirPlayBridge(
    private val uiCallbacks: KiaPlayUiCallbacks,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeDeviceName: String = "iPhone"

    fun notifyDeviceName(name: String) {
        if (name.isNotBlank()) {
            activeDeviceName = name
        }
    }

    fun notifySessionActive() {
        postToUi {
            uiCallbacks.onConnectionChanged(connected = true, deviceName = activeDeviceName)
        }
    }

    fun notifySessionEnded() {
        postToUi {
            uiCallbacks.onAudioStateChanged(playing = false, detail = "Desconectado")
            uiCallbacks.onConnectionChanged(connected = false, deviceName = activeDeviceName)
        }
    }

    fun notifyCommand(type: String, params: Map<String, Any?> = emptyMap()) {
        postToUi {
            uiCallbacks.onRemoteCommand(type = type, params = params)
        }
    }

    fun notifyAudioStarted(audioType: String = "AirPlay", sampleRate: Int = 44100) {
        postToUi {
            uiCallbacks.onConnectionChanged(connected = true, deviceName = activeDeviceName)
            uiCallbacks.onAudioStateChanged(
                playing = true,
                detail = "$audioType ($sampleRate Hz)"
            )
        }
    }

    fun notifyAudioStopped() {
        postToUi {
            uiCallbacks.onAudioStateChanged(playing = false, detail = "Pausado / Detenido")
        }
    }

    private fun postToUi(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            mainHandler.post(action)
        }
    }
}
