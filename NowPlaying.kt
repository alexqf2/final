package com.kiaplay

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.RemoteControlClient
import android.media.RemoteController
import android.view.KeyEvent

/**
 * Lee "qué está sonando" de cualquier app que publique su música a Android 4.4+
 * (DiPlay en segundo plano, Spotify, etc.) y permite mandarle play/pausa/siguiente/anterior.
 *
 * Usa RemoteController (Android 4.4 / API 19). Requiere que el usuario active KiaPlay en
 * Ajustes > Seguridad > Acceso a notificaciones (el servicio MediaListener).
 */
@Suppress("DEPRECATION")
class NowPlayingSource(
    private val ctx: Context,
    private val onChange: (title: String?, artist: String?, art: Bitmap?, playing: Boolean) -> Unit
) : RemoteController.OnClientUpdateListener {

    private val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var controller: RemoteController? = null

    private var title: String? = null
    private var artist: String? = null
    private var art: Bitmap? = null
    private var playing = false

    val activo: Boolean get() = controller != null

    fun start(): Boolean {
        if (controller != null) return true
        return try {
            val rc = RemoteController(ctx, this)
            rc.setArtworkConfiguration(true, 320, 320)
            if (audio.registerRemoteController(rc)) {
                controller = rc
                true
            } else {
                false
            }
        } catch (e: Exception) {
            false
        }
    }

    fun stop() {
        controller?.let {
            try { audio.unregisterRemoteController(it) } catch (_: Exception) {}
        }
        controller = null
    }

    /** Manda una tecla multimedia a la app que esté sonando. Devuelve true si se envió. */
    fun send(keyCode: Int): Boolean {
        val rc = controller ?: return false
        return try {
            val down = rc.sendMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            val up = rc.sendMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            down && up
        } catch (e: Exception) {
            false
        }
    }

    private fun publish() = onChange(title, artist, art, playing)

    // ---- RemoteController.OnClientUpdateListener ----

    override fun onClientChange(clearing: Boolean) {
        if (clearing) {
            title = null; artist = null; art = null; playing = false
            publish()
        }
    }

    override fun onClientPlaybackStateUpdate(state: Int) {
        playing = state == RemoteControlClient.PLAYSTATE_PLAYING
        publish()
    }

    override fun onClientPlaybackStateUpdate(
        state: Int, stateChangeTimeMs: Long, currentPosMs: Long, speed: Float
    ) {
        playing = state == RemoteControlClient.PLAYSTATE_PLAYING
        publish()
    }

    override fun onClientTransportControlUpdate(transportControlFlags: Int) {}

    override fun onClientMetadataUpdate(metadataEditor: RemoteController.MetadataEditor) {
        title = metadataEditor.getString(MediaMetadataRetriever.METADATA_KEY_TITLE, null)
        artist = metadataEditor.getString(MediaMetadataRetriever.METADATA_KEY_ARTIST, null)
        art = metadataEditor.getBitmap(RemoteController.MetadataEditor.BITMAP_KEY_ARTWORK, null)
        publish()
    }
}
