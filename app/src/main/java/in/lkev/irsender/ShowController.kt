package `in`.lkev.irsender

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import `in`.lkev.pixmob.Chance
import `in`.lkev.pixmob.Command
import `in`.lkev.pixmob.Cue
import `in`.lkev.pixmob.Effect
import `in`.lkev.pixmob.EffectCue
import `in`.lkev.pixmob.FlashCue
import `in`.lkev.pixmob.HoldCue
import `in`.lkev.pixmob.IdentifyFirmware
import `in`.lkev.pixmob.Programs
import `in`.lkev.pixmob.Rgb
import `in`.lkev.pixmob.Show
import `in`.lkev.pixmob.ShowPlayer
import `in`.lkev.pixmob.ShowSpec
import `in`.lkev.pixmob.SingleColorExt
import `in`.lkev.pixmob.Time

/**
 * What every page shares: the music app, the shows, the IR sender, the show running and the
 * light settings of Manual and Quick lights. Main thread only.
 */
class ShowController(private val activity: AppCompatActivity, private val ui: Ui) {
    interface Ui {
        /** Song, show, playback or recording state changed. */
        fun onShowChanged()

        fun onLog(message: String)

        fun onSent(commands: List<Command>)

        /** Short feedback for the person, shown as a snackbar. */
        fun onMessage(text: String)
    }

    val library = ShowLibrary(activity)
    val music = NowPlaying(activity) { onMusicChanged() }
    val sender = IrSender(activity, object : IrSender.Listener {
        override fun onLog(message: String) = ui.onLog(message)
        override fun onSecurityError() = ui.onMessage(activity.getString(R.string.ir_denied))
        override fun onSent(commands: List<Command>) = ui.onSent(commands)
    })

    private val prefs = activity.getPreferences(Context.MODE_PRIVATE)

    init {
        music.castDelayMs = prefs.getLong(PREF_CAST_DELAY, 0)
        music.spotifyDelayMs = prefs.getLong(PREF_SPOTIFY_DELAY, 0)
    }

    private val handler = Handler(Looper.getMainLooper())
    private var track: Pair<String?, String?>? = null

    /** The show playing and the clock it follows. */
    var running: Running? = null
        private set
    var recording: Recording? = null
        private set

    /** Asked the music app for this show's song, not on yet. */
    var waiting: ShowLibrary.Entry? = null
        private set
    private val notStarted = Runnable { giveUp() }

    var color = Rgb.hex(PRESETS[0])
    var attack = Time.T32
    var sustain = Time.T960
    var release = Time.T480
    var chance = Chance.P100
    var group = 0
    var effect = Effect.RAINBOW
    var bpm = 120
    var effectOn = false
        private set

    val apps: List<NowPlaying.App> by lazy { music.apps() }

    /** The show on screen: the one running, else the one for the song playing. */
    val current: ShowLibrary.Entry? get() = running?.entry ?: library.find(music.title, music.artist)

    val hasSong get() = music.title != null || running?.entry != null

    val title: String? get() = music.title ?: running?.entry?.show?.title

    val artist: String? get() = if (music.title != null) music.artist else running?.entry?.show?.artist

    val positionMs: Long get() = running?.clock?.positionMs() ?: music.positionMs() ?: 0

    val lengthMs: Long? get() = music.durationMs?.takeIf { music.title != null } ?: current?.show?.durationMs

    val isPlaying: Boolean get() = if (running?.clock is FreeClock) running?.clock?.playingMs() != null else music.isPlaying

    val canSkip get() = music.connected

    val canSeek get() = !music.connected || music.canSeek

    /** Light while a show plays or a take is recorded. */
    val keepsScreenOn get() = running?.entry != null || recording != null

    fun start() {
        library.load().forEach { ui.onLog("Show not loaded: $it") }
        val saved = prefs.getString(PREF_MUSIC_APP, null)
        // an update of the app can bring another service
        val app = if (saved == null) apps.firstOrNull() else apps.firstOrNull { it.service.flattenToString() == saved }
            ?: apps.firstOrNull { it.service.packageName == saved.substringBefore('/') }
        music.connect(app)
    }

    fun resume() = music.reconnect()

    fun destroy() {
        handler.removeCallbacksAndMessages(null)
        finishRecording(restart = false)
        music.disconnect()
        sender.shutdown()
    }

    /** Lights off and no song followed, until [resume]. */
    fun stop() {
        music.disconnect()
        stopAll()
        sender.send(Programs.off())
    }

    /** Lights held back by this much with Spotify, or while the song plays on a Chromecast. */
    var lightDelayMs: Long
        get() = if (music.spotify != null) music.spotifyDelayMs else music.castDelayMs
        set(value) {
            if (music.spotify != null) music.spotifyDelayMs = value else music.castDelayMs = value
            prefs.edit { putLong(if (music.spotify != null) PREF_SPOTIFY_DELAY else PREF_CAST_DELAY, value) }
        }

    fun useMusicApp(app: NowPlaying.App?) {
        if (app?.service == music.app?.service) return
        prefs.edit { putString(PREF_MUSIC_APP, app?.service?.flattenToString().orEmpty()) }
        stopShow()
        music.connect(app)
    }

    /** One tap from Songs: the music app plays the song and the show follows; without one, the show runs from 0:00. */
    fun play(entry: ShowLibrary.Entry) {
        if (music.connected) {
            if (sameShow(library.find(music.title, music.artist), entry)) {
                waiting = null
                if (running?.entry !== entry) startShow(entry, MusicClock(music))
                music.play()
            } else {
                val link = music.spotify?.linkOf(entry) ?: library.spotifyLink(entry)
                waiting = entry.takeIf { music.playSong(entry.show.title, entry.show.artist, link) }
                handler.removeCallbacks(notStarted)
                handler.postDelayed(notStarted, if (music.spotify?.heard == true) AD_TIMEOUT_MS else START_TIMEOUT_MS)
            }
        } else {
            waiting = null
            ui.onMessage(activity.getString(R.string.free_clock))
            startShow(entry, FreeClock())
        }
        ui.onShowChanged()
    }

    private fun giveUp() {
        val entry = waiting ?: return
        waiting = null
        // the page then says how to connect Spotify
        if (music.spotify?.silent() != true) ui.onMessage(activity.getString(R.string.not_started, entry.show.title, music.app?.label.orEmpty()))
        ui.onShowChanged()
    }

    /** After an import: the show running takes its new version from where it is, the song playing finds its show. */
    fun libraryChanged() {
        val r = running
        val fresh = r?.entry?.let { old -> library.entries.firstOrNull { sameShow(it, old) } }
        if (r != null && fresh != null && fresh !== r.entry) startShow(fresh, r.clock) else followSong()
        ui.onShowChanged()
    }

    /** Makes [entry] the show of the song playing, which runs it from where it is. */
    fun link(entry: ShowLibrary.Entry) {
        val title = music.title ?: return
        val linked = try {
            library.link(entry, title, music.artist.orEmpty(), music.spotify?.link)
        } catch (e: Exception) {
            ui.onMessage(e.localizedMessage ?: e.toString())
            return
        }
        startShow(linked, MusicClock(music))
        ui.onMessage(activity.getString(R.string.linked, linked.toString()))
        ui.onShowChanged()
    }

    fun togglePlay() {
        val r = running
        if (r?.clock is FreeClock && !music.connected) {
            if (r.clock.playingMs() == null) r.clock.play() else r.clock.pause()
        } else if (music.isPlaying) {
            music.pause()
        } else {
            music.play()
        }
        ui.onShowChanged()
    }

    fun seekTo(ms: Long) {
        val clock = running?.clock
        if (clock is FreeClock && !music.connected) clock.seekTo(ms) else music.seekTo(ms)
    }

    fun next() = music.next()

    fun previous() = music.previous()

    fun flash() {
        val flash = SingleColorExt(color, attack, sustain, release, chance, group)
        cue { FlashCue(it, flash) }
    }

    /** Hold and Off fade over the attack time. */
    fun hold(c: Rgb = color) {
        effectOn = false
        val fade = attack.ms
        val g = group
        cue { HoldCue(it, c, fade, g) }
    }

    fun off() = hold(Rgb.BLACK)

    fun playEffect(fx: Effect = effect) {
        effect = fx
        val c = color
        val g = group
        val b = bpm
        cue { EffectCue(it, fx, c, b, g) }
        effectOn = true
    }

    fun stopEffect() {
        effectOn = false
        val g = group
        cue { HoldCue(it, Rgb.BLACK, 0, g) }
    }

    fun restartEffectIfOn() {
        if (effectOn) playEffect()
    }

    fun toggleRec() {
        if (recording == null) startRecording() else finishRecording()
        ui.onShowChanged()
    }

    fun stopAll() {
        sender.cancelPending()
        stopShow()
        ui.onShowChanged()
    }

    fun scanFirmware(onStep: (String) -> Unit) {
        stopAll()
        sender.send(Programs.off())
        ui.onLog("Firmware scan, the wristband lights up only on its own version:")
        FIRMWARE_COLORS.forEachIndexed { i, (name, code) ->
            val version = i + 1
            ui.onLog("  0x%02X = %s".format(version, name))
            sender.send(listOf(IdentifyFirmware(version, Rgb.hex(code))), delayMs = i * 1500L) {
                onStep(activity.getString(R.string.scan_firmware, version, name))
            }
        }
    }

    fun scanGroups(onStep: (String) -> Unit) {
        stopAll()
        sender.send(Programs.off())
        ui.onLog("Channel scan: cyan flash to channels 1..31, one every 1.2s")
        for (g in 1..31) {
            val flash = SingleColorExt(Rgb(0, 252, 252), Time.T0, Time.T480, Time.T96, group = g)
            sender.send(listOf(flash), delayMs = (g - 1) * 1200L) { onStep(activity.getString(R.string.scan_group, g)) }
        }
    }

    private fun onMusicChanged() {
        val now = music.title to music.artist
        val changed = now != track
        if (changed) {
            track = now
            // whatever song starts ends the wait
            if (music.title != null) waiting = null
            finishRecording(restart = false)
        }
        // a song resuming takes over from the buttons played while it was paused
        if (changed || (music.isPlaying && running?.clock !is MusicClock)) followSong()
        ui.onShowChanged()
    }

    /** Runs the show of the song playing, or a show of only buttons when it has none. */
    private fun followSong() {
        if (!music.connected || music.title == null) return
        val match = library.find(music.title, music.artist)
        val r = running
        // a reloaded library has new entries: the new version of a show takes over
        if (r == null || r.clock !is MusicClock || r.entry !== match) startShow(match, MusicClock(music))
    }

    private fun startShow(entry: ShowLibrary.Entry?, clock: SongClock) {
        sender.cancelPending()
        effectOn = false
        val player = ShowPlayer(entry?.show ?: Show("", "", emptyList())) { cue -> activity.runOnUiThread { ui.onLog("♪ $cue") } }
        sender.show(player, clock::playingMs)
        running = Running(entry, clock)
        if (entry == null) return
        ui.onLog("▶ $entry")
        if (clock is MusicClock) music.spotify?.learn(entry)
    }

    private fun stopShow() {
        finishRecording(restart = false)
        waiting = null
        effectOn = false
        sender.stopLoop()
        running = null
    }

    /** A button press, run on the show playing; with the song paused the buttons get a clock of their own. */
    private fun cue(make: (Long) -> Cue) {
        val r = running
        if (r == null || (recording == null && r.clock is MusicClock && !music.isPlaying)) startShow(null, FreeClock())
        val clock = running?.clock ?: return
        val cue = make(clock.positionMs())
        recording?.cues?.add(cue)
        sender.live(cue)
    }

    private fun startRecording() {
        if (running == null) followSong()
        if (running == null) startShow(null, FreeClock())
        val r = running ?: return
        val entry = r.entry ?: library.find(music.title, music.artist)
        val title = entry?.show?.title ?: music.title ?: activity.getString(R.string.new_show)
        val artist = entry?.show?.artist ?: music.artist.orEmpty()
        val start = r.clock.positionMs()
        recording = Recording(entry, title, artist, start)
        sender.clearAfter(start)
        ui.onMessage(activity.getString(R.string.rec_started, ShowSpec.time(start)))
    }

    /** Saves the take into the show it was recorded on, then keeps playing the new version. */
    private fun finishRecording(restart: Boolean = true) {
        val rec = recording ?: return
        recording = null
        val r = running
        if (rec.cues.isEmpty()) {
            ui.onMessage(activity.getString(R.string.nothing_recorded))
            if (restart && r != null) startShow(r.entry, r.clock)
            return
        }
        // a new song resets the position: then the take ends at its last cue
        val end = r?.clock?.positionMs()?.takeIf { it >= rec.startMs }
        val times = rec.cues.map { it.atMs } + listOfNotNull(rec.startMs, end)
        val from = times.min()
        val to = times.max()
        val kept = rec.entry?.show?.cues.orEmpty().filter { it.atMs < from || it.atMs > to }
        val saved = try {
            library.save(rec.entry, rec.title, rec.artist, bpm, kept + rec.cues, music.durationMs)
        } catch (e: Exception) {
            ui.onMessage(e.localizedMessage ?: e.toString())
            return
        }
        ui.onLog("Saved $saved: ${rec.cues.size} cues, ${ShowSpec.time(from)} to ${ShowSpec.time(to)}")
        ui.onMessage(activity.getString(R.string.saved, saved.toString()))
        if (restart && r != null) startShow(saved, r.clock)
    }

    companion object {
        const val PREF_MUSIC_APP = "music_app"
        const val PREF_CAST_DELAY = "cast_delay"
        const val PREF_SPOTIFY_DELAY = "spotify_delay"

        /** Time the music app gets to start a song asked from Songs. */
        const val START_TIMEOUT_MS = 12_000L

        /** Free Spotify may play ads first, and says nothing of them. */
        const val AD_TIMEOUT_MS = 60_000L

        val PRESETS = listOf("#FC0000", "#FC6000", "#FCC000", "#00FC00", "#00FCFC", "#0000FC", "#8000FC", "#FC40A0", "#CCCCCC")

        /** Compact 4-bit colors, one per version probed. */
        val FIRMWARE_COLORS = listOf(
            "red" to "#F00000", "orange" to "#F06000", "yellow" to "#F0C000", "green" to "#00F000", "cyan" to "#00F0F0",
            "blue" to "#0000F0", "purple" to "#8000F0", "magenta" to "#F000F0", "white" to "#F0F0F0", "pink" to "#F06080",
        )

        fun sameShow(a: ShowLibrary.Entry?, b: ShowLibrary.Entry?) = a?.toString() == b?.toString()
    }
}

/** Where the song is: the music app's position, or a stand-in clock from 0:00. */
interface SongClock {
    /** Position in ms, null while paused. Called on the IR thread. */
    fun playingMs(): Long?

    /** Position in ms, also while paused. */
    fun positionMs(): Long

    fun play()

    fun pause()
}

class MusicClock(private val music: NowPlaying) : SongClock {
    override fun playingMs() = if (music.isPlaying) music.positionMs() else null

    override fun positionMs() = music.positionMs() ?: 0

    override fun play() = music.play()

    override fun pause() = music.pause()
}

/** Runs from 0:00 when there is no music app to follow. */
class FreeClock : SongClock {
    @Volatile
    private var startedAt = SystemClock.elapsedRealtime()

    @Volatile
    private var pausedAt: Long? = null

    override fun playingMs() = if (pausedAt == null) SystemClock.elapsedRealtime() - startedAt else null

    override fun positionMs() = pausedAt ?: (SystemClock.elapsedRealtime() - startedAt)

    override fun play() {
        pausedAt?.let { startedAt = SystemClock.elapsedRealtime() - it }
        pausedAt = null
    }

    override fun pause() {
        if (pausedAt == null) pausedAt = positionMs()
    }

    fun seekTo(ms: Long) {
        if (pausedAt != null) pausedAt = ms else startedAt = SystemClock.elapsedRealtime() - ms
    }
}

/** [entry] null: no cues, only what the buttons send. */
class Running(val entry: ShowLibrary.Entry?, val clock: SongClock)

/** Cues pressed from [startMs] on replace the show's. */
class Recording(val entry: ShowLibrary.Entry?, val title: String, val artist: String, val startMs: Long) {
    val cues = mutableListOf<Cue>()
}
