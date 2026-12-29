package `in`.lkev.irsender

import android.content.res.ColorStateList
import android.view.View
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.MenuItemCompat
import androidx.core.view.isVisible
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.slider.Slider

/** The song playing: the lit field, its show strip and the track controls. */
class ShowPage(
    root: View,
    private val controller: ShowController,
    onPickSong: () -> Unit,
    onPickShow: () -> Unit,
    onSpotifyOption: () -> Unit,
    onCast: () -> Unit,
    onSettings: () -> Unit,
) {
    val field: LightFieldView = root.findViewById(R.id.field)
    val toolbar: MaterialToolbar = root.findViewById(R.id.showToolbar)
    private val context = root.context
    private val title: TextView = root.findViewById(R.id.songTitle)
    private val artist: TextView = root.findViewById(R.id.songArtist)
    private val pickSong: MaterialButton = root.findViewById(R.id.pickSongButton)
    private val songBlock: View = root.findViewById(R.id.songBlock)
    private val panel: View = root.findViewById(R.id.panel)
    private val strip: ShowStripView = root.findViewById(R.id.strip)
    private val stripNote: TextView = root.findViewById(R.id.stripNote)
    private val seek: Slider = root.findViewById(R.id.seek)
    private val position: TextView = root.findViewById(R.id.positionText)
    private val length: TextView = root.findViewById(R.id.durationText)
    private val prev: MaterialButton = root.findViewById(R.id.prevButton)
    private val play: MaterialButton = root.findViewById(R.id.playButton)
    private val next: MaterialButton = root.findViewById(R.id.nextButton)
    private val cast = toolbar.menu.findItem(R.id.actionCast)
    private var dragging = false

    init {
        toolbar.setOnMenuItemClickListener {
            if (it.itemId == R.id.actionCast) onCast() else onSettings()
            true
        }
        // with a song playing that has no show, the button gives it one
        pickSong.setOnClickListener {
            when {
                needsShow() -> onPickShow()
                needsSpotify() -> onSpotifyOption()
                else -> onPickSong()
            }
        }
        play.setOnClickListener { controller.togglePlay() }
        prev.setOnClickListener { controller.previous() }
        next.setOnClickListener { controller.next() }
        seek.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {
                dragging = true
            }

            override fun onStopTrackingTouch(slider: Slider) {
                dragging = false
                controller.seekTo(slider.value.toLong())
            }
        })
        seek.addOnChangeListener { _, value, fromUser -> if (fromUser) position.text = clock(value.toLong()) }
        for (v in listOf(songBlock, panel)) {
            v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> field.place(toolbar.bottom, songBlock.top, panel.top) }
        }
    }

    fun update() {
        val waiting = controller.waiting
        val has = controller.hasSong
        title.text = waiting?.show?.title ?: controller.title ?: context.getString(if (needsSpotify()) R.string.spotify_setup else R.string.no_song)
        artist.text = when {
            waiting != null -> context.getString(R.string.waiting, waiting.show.title, controller.music.app?.label.orEmpty())
            has -> controller.artist.orEmpty()
            needsSpotify() -> context.getString(R.string.spotify_setup_hint)
            controller.music.app != null -> context.getString(R.string.no_song_hint, controller.music.app?.label)
            else -> context.getString(R.string.no_song_hint_free)
        }
        val entry = controller.current
        pickSong.isVisible = (!has && waiting == null) || needsShow()
        pickSong.setText(
            when {
                needsShow() -> R.string.pick_show
                needsSpotify() -> R.string.spotify_open_option
                else -> R.string.pick_song
            },
        )
        field.groups = controller.running?.entry?.show?.groups.orEmpty()
        strip.show = entry?.show
        stripNote.isVisible = has && entry == null
        stripNote.setText(R.string.no_show_for_song)
        prev.isEnabled = controller.canSkip
        next.isEnabled = controller.canSkip
        val playing = controller.isPlaying
        play.setIconResource(if (playing) R.drawable.ic_pause_fill else R.drawable.ic_play_arrow_fill)
        play.contentDescription = context.getString(if (playing) R.string.pause else R.string.play)
        // only Symfonium moves to a Chromecast when asked
        cast.isVisible = controller.music.isSymfonium && controller.music.connected
        cast.setIcon(if (controller.music.casting) R.drawable.ic_cast_connected else R.drawable.ic_cast)
        tick()
    }

    private fun needsShow() = controller.music.title != null && controller.current == null && controller.waiting == null

    /** Nothing ever came from Spotify: its option is off. */
    private fun needsSpotify() = controller.music.spotify?.heard == false && !controller.hasSong && controller.waiting == null

    /** Position, several times a second. */
    fun tick() {
        val len = controller.lengthMs ?: 0
        val pos = controller.positionMs
        val has = controller.hasSong
        strip.lengthMs = len
        strip.positionMs = if (has) pos else -1
        seek.isEnabled = has && len > 0 && controller.canSeek
        if (len > 0 && !dragging) {
            if (seek.value > len) seek.value = 0f
            seek.valueTo = len.toFloat()
            seek.value = pos.coerceIn(0, len).toFloat()
        }
        if (!dragging) position.text = if (has) clock(pos) else ""
        length.text = if (has && len > 0) clock(len) else ""
    }

    fun apply(r: Ramp) {
        toolbar.setTitleTextColor(r.onTop)
        for (item in listOf(cast, toolbar.menu.findItem(R.id.actionSettings))) MenuItemCompat.setIconTintList(item, ColorStateList.valueOf(r.onTop))
        title.setTextColor(r.onField)
        artist.setTextColor(r.onFieldMuted)
        pickSong.backgroundTintList = ColorStateList.valueOf(r.panel)
        pickSong.setTextColor(r.onPanel)
        panel.backgroundTintList = ColorStateList.valueOf(r.panel)
        strip.trackColor = r.panelHigh
        strip.markColor = r.onPanel
        strip.invalidate()
        stripNote.setTextColor(r.onPanelMuted)
        seek.trackActiveTintList = ColorStateList.valueOf(r.onPanel)
        seek.trackInactiveTintList = ColorStateList.valueOf(r.panelHigh)
        seek.haloTintList = ColorStateList.valueOf(ColorUtils.setAlphaComponent(r.onPanel, 50))
        position.setTextColor(r.onPanelMuted)
        length.setTextColor(r.onPanelMuted)
        val tint = ColorStateList(
            arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(ColorUtils.setAlphaComponent(r.onPanel, 90), r.onPanel),
        )
        seek.thumbTintList = tint
        prev.iconTint = tint
        next.iconTint = tint
        play.backgroundTintList = ColorStateList.valueOf(r.accent)
        play.iconTint = ColorStateList.valueOf(r.onAccent)
    }
}
