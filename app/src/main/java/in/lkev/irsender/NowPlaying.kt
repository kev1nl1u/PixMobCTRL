package `in`.lkev.irsender

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.service.media.MediaBrowserService

/**
 * The music app playing, through its media browser service: the connection Android Auto uses,
 * so no permission is needed. Apps may refuse it; Symfonium accepts any app.
 * Call from the main thread, where [onChange] runs too.
 */
class NowPlaying(private val context: Context, private val onChange: () -> Unit) {
    class App(val label: String, val service: ComponentName) {
        override fun toString() = label
    }

    private var browser: MediaBrowser? = null
    private var controller: MediaController? = null

    @Volatile
    private var state: PlaybackState? = null

    var app: App? = null
        private set
    var refused = false
        private set
    var title: String? = null
        private set
    var artist: String? = null
        private set
    var durationMs: Long? = null
        private set

    val connected get() = controller != null

    val isPlaying get() = state?.state == PlaybackState.STATE_PLAYING

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(s: PlaybackState?) {
            state = s
            onChange()
        }

        override fun onMetadataChanged(m: MediaMetadata?) {
            read(m)
            onChange()
        }

        override fun onSessionDestroyed() = use(null)
    }

    /** Installed apps with a media browser service, Symfonium first. */
    fun apps(): List<App> {
        val pm = context.packageManager
        return pm.queryIntentServices(Intent(MediaBrowserService.SERVICE_INTERFACE), 0)
            .map { App(it.loadLabel(pm).toString(), ComponentName(it.serviceInfo.packageName, it.serviceInfo.name)) }
            .filter { it.service.packageName != context.packageName }
            .sortedWith(compareBy<App> { it.service.packageName != SYMFONIUM }.thenBy { it.label.lowercase() })
    }

    /** Follows [app], or nothing with null. */
    fun connect(app: App?) {
        disconnect()
        this.app = app
        refused = false
        if (app != null) {
            lateinit var b: MediaBrowser
            // a browser left by connect() can still call back
            b = MediaBrowser(context, app.service, object : MediaBrowser.ConnectionCallback() {
                override fun onConnected() {
                    if (browser === b) use(MediaController(context, b.sessionToken))
                }

                override fun onConnectionSuspended() {
                    if (browser === b) lost()
                }

                override fun onConnectionFailed() {
                    if (browser !== b) return
                    refused = true
                    lost()
                }
            }, null)
            browser = b
            b.connect()
        }
        onChange()
    }

    /** After the music app was closed, or refused while not running. */
    fun reconnect() {
        if (browser == null) app?.let(::connect)
    }

    fun disconnect() {
        controller?.unregisterCallback(callback)
        controller = null
        state = null
        read(null)
        browser?.disconnect()
        browser = null
    }

    /** Song position, estimated from the last update. Any thread. */
    fun positionMs(): Long? {
        val s = state ?: return null
        if (s.position < 0) return null
        if (s.state != PlaybackState.STATE_PLAYING || s.lastPositionUpdateTime <= 0) return s.position
        return s.position + ((SystemClock.elapsedRealtime() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong()
    }

    fun play() {
        controller?.transportControls?.play()
    }

    fun pause() {
        controller?.transportControls?.pause()
    }

    fun seekTo(ms: Long) {
        controller?.transportControls?.seekTo(ms)
    }

    fun next() {
        controller?.transportControls?.skipToNext()
    }

    fun previous() {
        controller?.transportControls?.skipToPrevious()
    }

    /** Asks the app to play [title] by [artist]: Symfonium through its API, the others through a search. */
    fun playSong(title: String, artist: String) {
        val c = controller ?: return
        if (c.packageName == SYMFONIUM) {
            context.sendBroadcast(
                Intent("app.symfonium.api.MEDIA_START")
                    .setComponent(ComponentName(SYMFONIUM, "app.symfonium.remote.api.ApiReceiver"))
                    .putExtra("MEDIA_TYPE", "song")
                    .putExtra("NAME", title)
                    .putExtra("ARTIST", artist),
            )
        } else {
            c.transportControls.playFromSearch(
                "$artist $title",
                Bundle().apply {
                    putString(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
                    putString(MediaStore.EXTRA_MEDIA_TITLE, title)
                    putString(MediaStore.EXTRA_MEDIA_ARTIST, artist)
                },
            )
        }
    }

    private fun lost() {
        browser = null
        use(null)
    }

    private fun use(c: MediaController?) {
        controller?.unregisterCallback(callback)
        controller = c
        c?.registerCallback(callback)
        state = c?.playbackState
        read(c?.metadata)
        onChange()
    }

    private fun read(m: MediaMetadata?) {
        title = m?.getString(MediaMetadata.METADATA_KEY_TITLE)
        artist = m?.getString(MediaMetadata.METADATA_KEY_ARTIST)
        durationMs = m?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 }
    }

    private companion object {
        const val SYMFONIUM = "app.symfonik.music.player"
    }
}
