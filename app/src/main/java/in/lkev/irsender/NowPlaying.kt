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
import android.view.KeyEvent

/**
 * The music app playing, through its media browser service: the connection Android Auto uses,
 * so no permission is needed. Apps may refuse it: Symfonium accepts any app, Spotify is followed
 * through [Spotify]. Call from the main thread, where [onChange] runs too.
 */
class NowPlaying(private val context: Context, private val onChange: () -> Unit) {
    class App(val label: String, val service: ComponentName) {
        override fun toString() = label
    }

    private var browser: MediaBrowser? = null
    private var controller: MediaController? = null

    @Volatile
    private var state: PlaybackState? = null

    /** Set while Spotify is the app followed. */
    @Volatile
    var spotify: Spotify? = null
        private set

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

    val connected get() = controller != null || spotify != null

    val isPlaying get() = spotify?.isPlaying ?: (state?.state == PlaybackState.STATE_PLAYING)

    /** Spotify takes no seeks from other apps. */
    val canSeek get() = controller != null

    val isSymfonium get() = app?.service?.packageName == SYMFONIUM

    /** Playing on a Chromecast or another device on the network. */
    @Volatile
    var casting = false
        private set

    /** How far a Chromecast's speakers play behind the position it reports. */
    @Volatile
    var castDelayMs = 0L

    /** How far the speakers play behind the position Spotify reports, as Bluetooth ones do. */
    @Volatile
    var spotifyDelayMs = 0L

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(s: PlaybackState?) {
            state = s
            onChange()
        }

        override fun onMetadataChanged(m: MediaMetadata?) {
            read(m)
            onChange()
        }

        override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) {
            casting = info.isRemote()
            onChange()
        }

        override fun onSessionDestroyed() = use(null)
    }

    /** Installed apps with a media browser service, Symfonium and Spotify first. */
    fun apps(): List<App> {
        val pm = context.packageManager
        return pm.queryIntentServices(Intent(MediaBrowserService.SERVICE_INTERFACE), 0)
            .map { App(it.loadLabel(pm).toString(), ComponentName(it.serviceInfo.packageName, it.serviceInfo.name)) }
            .filter { it.service.packageName != context.packageName }
            .sortedWith(compareBy({ it.service.packageName != SYMFONIUM }, { it.service.packageName != Spotify.PACKAGE }, { it.label.lowercase() }))
    }

    /** Follows [app], or nothing with null. */
    fun connect(app: App?) {
        disconnect()
        this.app = app
        refused = false
        if (app?.service?.packageName == Spotify.PACKAGE) {
            val s = Spotify(context, ::readSpotify)
            spotify = s
            s.start()
        } else if (app != null) {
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
        if (browser == null && spotify == null) app?.let(::connect)
    }

    fun disconnect() {
        spotify?.stop()
        spotify = null
        controller?.unregisterCallback(callback)
        controller = null
        state = null
        casting = false
        read(null)
        browser?.disconnect()
        browser = null
    }

    /** Song position, estimated from the last update; casting or with Spotify, where the speakers are. Any thread. */
    fun positionMs(): Long? {
        spotify?.let { s -> return s.positionMs()?.let { (it - spotifyDelayMs).coerceAtLeast(0) } }
        val s = state ?: return null
        if (s.position < 0) return null
        val at = if (s.state != PlaybackState.STATE_PLAYING || s.lastPositionUpdateTime <= 0) {
            s.position
        } else {
            s.position + ((SystemClock.elapsedRealtime() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong()
        }
        return if (casting) (at - castDelayMs).coerceAtLeast(0) else at
    }

    fun play() {
        spotify?.press(KeyEvent.KEYCODE_MEDIA_PLAY) ?: controller?.transportControls?.play()
    }

    fun pause() {
        spotify?.press(KeyEvent.KEYCODE_MEDIA_PAUSE) ?: controller?.transportControls?.pause()
    }

    fun seekTo(ms: Long) {
        controller?.transportControls?.seekTo(if (casting) ms + castDelayMs else ms)
    }

    fun next() {
        spotify?.press(KeyEvent.KEYCODE_MEDIA_NEXT) ?: controller?.transportControls?.skipToNext()
    }

    fun previous() {
        spotify?.press(KeyEvent.KEYCODE_MEDIA_PREVIOUS) ?: controller?.transportControls?.skipToPrevious()
    }

    /**
     * Asks the app to play [title] by [artist]: Symfonium through its API, Spotify at [spotifyLink],
     * the others through a search. False if it is left to the person.
     */
    fun playSong(title: String, artist: String, spotifyLink: String?): Boolean {
        spotify?.let { return it.play(title, artist, spotifyLink) }
        val c = controller ?: return false
        if (c.packageName == SYMFONIUM) {
            context.sendBroadcast(symfonium("MEDIA_START").putExtra("MEDIA_TYPE", "song").putExtra("NAME", title).putExtra("ARTIST", artist))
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
        return true
    }

    /** Asks Symfonium to play on the Chromecast [id] (a [CastDevices.Device]'s), or on this phone with null. */
    fun playOn(id: String?) {
        val select = symfonium("SELECT_RENDERER").putExtra("TYPE", if (id == null) LOCAL else CHROMECAST)
        if (id != null) select.putExtra("IDENTIFIER", id)
        context.sendBroadcast(select)
    }

    private fun symfonium(action: String) =
        Intent("app.symfonium.api.$action").setComponent(ComponentName(SYMFONIUM, "app.symfonium.remote.api.ApiReceiver"))

    private fun lost() {
        browser = null
        use(null)
    }

    private fun use(c: MediaController?) {
        controller?.unregisterCallback(callback)
        controller = c
        c?.registerCallback(callback)
        state = c?.playbackState
        casting = c?.playbackInfo.isRemote()
        read(c?.metadata)
        onChange()
    }

    private fun readSpotify() {
        title = spotify?.title
        artist = spotify?.artist
        durationMs = spotify?.lengthMs
        onChange()
    }

    private fun read(m: MediaMetadata?) {
        title = m?.getString(MediaMetadata.METADATA_KEY_TITLE)
        artist = m?.getString(MediaMetadata.METADATA_KEY_ARTIST)
        durationMs = m?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 }
    }

    private fun MediaController.PlaybackInfo?.isRemote() = this?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE

    private companion object {
        const val SYMFONIUM = "app.symfonik.music.player"

        /** Symfonium's renderer types. */
        const val LOCAL = 0
        const val CHROMECAST = 3
    }
}
