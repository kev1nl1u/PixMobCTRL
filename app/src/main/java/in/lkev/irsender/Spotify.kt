package `in`.lkev.irsender

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.view.KeyEvent
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlin.math.abs

/**
 * Spotify, which refuses media browsers. With Device broadcast status on in its settings it tells
 * every app what plays, so no permission is needed; songs start from links, the buttons are media
 * keys. Main thread, where [onChange] runs too; [isPlaying] and [positionMs] on any.
 */
class Spotify(private val context: Context, private val onChange: () -> Unit) {
    /** What a broadcast said: the song was at [positionMs] when the elapsed clock was at [at]. */
    private data class Song(
        val link: String?,
        val title: String?,
        val artist: String?,
        val lengthMs: Long,
        val positionMs: Long,
        val playing: Boolean,
        val at: Long,
        val sentAt: Long,
    ) {
        fun positionNow() = if (playing) positionMs + SystemClock.elapsedRealtime() - at else positionMs
    }

    @Volatile
    private var last: Song? = null

    /** Spotify says nothing when an ad comes or when it closes: a song well past its end is over. */
    private val song get() = last?.takeUnless { it.lengthMs > 0 && it.positionNow() > it.lengthMs + OVER_MS }

    val title get() = song?.title
    val artist get() = song?.artist
    val lengthMs get() = song?.lengthMs?.takeIf { it > 0 }
    val isPlaying get() = song?.playing == true

    /** Null for an episode or a file of the phone. */
    val link get() = song?.link?.takeIf(TRACK::matches)

    private val prefs = context.getSharedPreferences("spotify", Context.MODE_PRIVATE)

    /** False until Spotify says something: its option is off. */
    var heard = prefs.getBoolean(HEARD, false)
        private set(value) {
            field = value
            prefs.edit { putBoolean(HEARD, value) }
        }

    /** Nothing came since [play] asked for a song. */
    private var unanswered = false

    private val handler = Handler(Looper.getMainLooper())
    private val over = Runnable { onChange() }
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val s = read(intent, isInitialStickyBroadcast)
            last = s
            unanswered = false
            if (!heard) heard = true
            handler.removeCallbacks(over)
            if (s.playing && s.lengthMs > 0) handler.postDelayed(over, s.lengthMs + OVER_MS + 1 - s.positionNow())
            onChange()
        }
    }

    fun start() {
        val filter = IntentFilter("$PACKAGE.metadatachanged").apply { addAction("$PACKAGE.playbackstatechanged") }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
    }

    fun stop() {
        context.unregisterReceiver(receiver)
        handler.removeCallbacks(over)
    }

    fun positionMs(): Long? = song?.let { s -> if (s.lengthMs > 0) s.positionNow().coerceAtMost(s.lengthMs) else s.positionNow() }

    /**
     * Plays [link]. Without one Spotify opens on a search for [title] by [artist], where a tap plays
     * it: then false, as when Spotify does not open.
     */
    fun play(title: String, artist: String, link: String?): Boolean {
        if (link != null && TRACK.matches(link)) {
            unanswered = open(Intent(Intent.ACTION_VIEW, "$link:play".toUri()))
            return unanswered
        }
        unanswered = false
        val search = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(SearchManager.QUERY, "$artist $title")
        if (open(search)) toast(context.getString(R.string.spotify_tap_song, title))
        return false
    }

    /**
     * For when the song [play] asked for does not come. True if Spotify has said nothing since and no
     * song plays: its option is off, and what it said before is forgotten.
     */
    fun silent(): Boolean {
        if (!unanswered || isPlaying) return false
        heard = false
        last = null
        onChange()
        return true
    }

    /** Spotify's settings, on the option. */
    fun openOption() {
        open(Intent(Intent.ACTION_VIEW, "spotify:settings:item:deviceBroadcastStatus".toUri()))
    }

    /** A media key, as on headphones: it reaches the last app that played. */
    fun press(key: Int) {
        val audio = context.getSystemService(AudioManager::class.java)
        val now = SystemClock.uptimeMillis()
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) audio.dispatchMediaKeyEvent(KeyEvent(now, now, action, key, 0))
    }

    /** Keeps the link of the song on for [entry], its show. */
    fun learn(entry: ShowLibrary.Entry) {
        val link = link ?: return
        val length = lengthMs ?: return
        // a live or extended version does not match the show
        if (abs(length - (entry.show.durationMs ?: length)) <= SAME_LENGTH_MS) prefs.edit { putString(LINK + entry, link) }
    }

    /** What [learn] kept for [entry]. */
    fun linkOf(entry: ShowLibrary.Entry): String? = prefs.getString(LINK + entry, null)

    private fun read(i: Intent, kept: Boolean): Song {
        val old = last
        val sentAt = i.getLongExtra("timeSent", 0)
        // metadatachanged does not say it
        val playing = i.getBooleanExtra("playing", old?.playing == true)
        // the two sent before the app started come in any order
        if (kept && old != null && sentAt < old.sentAt) return old.copy(playing = playing)
        val age = if (sentAt > 0) (System.currentTimeMillis() - sentAt).coerceAtLeast(0) else 0L
        return Song(
            link = i.getStringExtra("id"),
            title = i.getStringExtra("track"),
            artist = i.getStringExtra("artist"),
            lengthMs = i.getLongExtra("duration", i.getIntExtra("length", 0).toLong()),
            positionMs = i.getLongExtra("position", i.getIntExtra("playbackPosition", 0).toLong()),
            playing = playing,
            at = SystemClock.elapsedRealtime() - age,
            sentAt = sentAt,
        )
    }

    private fun open(intent: Intent): Boolean = try {
        context.startActivity(intent.setPackage(PACKAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        toast(context.getString(R.string.spotify_not_opening))
        false
    }

    /** Shows over Spotify too. */
    private fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    companion object {
        const val PACKAGE = "com.spotify.music"

        /** A song's link, as in the `spotify` field of a show. */
        val TRACK = Regex("spotify:track:[A-Za-z0-9]{22}")

        private const val HEARD = "heard"
        private const val LINK = "link:"

        /** The next song has this long to come before the last one counts as over. */
        private const val OVER_MS = 5_000L
        private const val SAME_LENGTH_MS = 3_000L
    }
}
