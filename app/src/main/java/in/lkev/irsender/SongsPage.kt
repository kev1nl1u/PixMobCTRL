package `in`.lkev.irsender

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.MenuItemCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputLayout

/** Every song with a show, or the ones searched, each with its real strip at one shared time scale; one tap plays it. */
class SongsPage(
    private val root: View,
    private val controller: ShowController,
    onSettings: () -> Unit,
    onImport: () -> Unit,
    private val onPlay: (ShowLibrary.Entry) -> Unit,
) {
    val toolbar: MaterialToolbar = root.findViewById(R.id.songsToolbar)
    private val context = root.context
    private val field: TextInputLayout = root.findViewById(R.id.songSearchField)
    private val search: EditText = root.findViewById(R.id.songSearch)
    private val list: RecyclerView = root.findViewById(R.id.songList)
    private val none: View = root.findViewById(R.id.noSongs)
    private val noneTitle: TextView = root.findViewById(R.id.noSongsTitle)
    private val noneHint: TextView = root.findViewById(R.id.noSongsHint)
    private val importButton: MaterialButton = root.findViewById(R.id.songsImportButton)
    private val adapter = Adapter()
    private var ramp = Ramp.UNLIT

    init {
        ViewCompat.setAccessibilityPaneTitle(root, context.getString(R.string.nav_songs))
        // before Android 9 a page gives focus to its first field as it opens
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) root.isFocusableInTouchMode = true
        toolbar.setOnMenuItemClickListener {
            onSettings()
            true
        }
        list.layoutManager = LinearLayoutManager(context)
        list.adapter = adapter
        list.itemAnimator = null
        search.doAfterTextChanged {
            noneTitle.text = context.getString(R.string.no_songs, it.toString().trim())
            update()
            list.scrollToPosition(0)
        }
        search.setOnEditorActionListener { _, _, _ ->
            ViewCompat.getWindowInsetsController(search)?.hide(WindowInsetsCompat.Type.ime())
            true
        }
        importButton.setOnClickListener { onImport() }
    }

    fun update() {
        val songs = controller.library.search(search.text.toString())
        if (songs == adapter.items) {
            eachRow(Holder::look)
        } else {
            adapter.items = songs
            adapter.scaleMs = controller.library.entries.maxOf(::lengthOf)
            adapter.notifyDataSetChanged()
        }
        none.isVisible = songs.isEmpty()
    }

    /** Back to every song; false if they already are. */
    fun clearSearch(): Boolean {
        if (search.text.isEmpty()) return false
        search.text.clear()
        return true
    }

    /** Moves the playhead on the song playing. */
    fun tick() = eachRow(Holder::tick)

    fun apply(r: Ramp) {
        ramp = r
        val muted = ColorStateList.valueOf(r.onPanelMuted)
        root.setBackgroundColor(r.ground)
        MenuItemCompat.setIconTintList(toolbar.menu.findItem(R.id.actionSettings), ColorStateList.valueOf(r.onPanel))
        field.boxBackgroundColor = r.panel
        field.boxStrokeColor = r.onPanelMuted
        field.setStartIconTintList(muted)
        field.setEndIconTintList(muted)
        search.setTextColor(r.onPanel)
        search.setHintTextColor(muted)
        noneTitle.setTextColor(r.onPanel)
        noneHint.setTextColor(r.onPanelMuted)
        importButton.backgroundTintList = ColorStateList.valueOf(r.panelHigh)
        importButton.setTextColor(r.onPanel)
        eachRow(Holder::look)
    }

    /** Straight to the rows on screen: rebinding them at every step of a crossfade could lose a tap. */
    private fun eachRow(action: Holder.() -> Unit) = list.children.forEach { (list.getChildViewHolder(it) as Holder).action() }

    private inner class Adapter : RecyclerView.Adapter<Holder>() {
        var items = emptyList<ShowLibrary.Entry>()
        var scaleMs = 0L

        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_song, parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position], scaleMs)

        override fun onViewAttachedToWindow(holder: Holder) = holder.look()
    }

    private inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.songItemTitle)
        private val length: TextView = view.findViewById(R.id.songItemLength)
        private val meta: TextView = view.findViewById(R.id.songItemMeta)
        private val state: TextView = view.findViewById(R.id.songItemState)
        private val strip: ShowStripView = view.findViewById(R.id.songItemStrip)
        private lateinit var entry: ShowLibrary.Entry
        private val isPlaying get() = ShowController.sameShow(entry, controller.current) && controller.hasSong

        init {
            view.setOnClickListener { onPlay(entry) }
            ViewCompat.replaceAccessibilityAction(view, AccessibilityActionCompat.ACTION_CLICK, context.getString(R.string.play), null)
        }

        fun bind(item: ShowLibrary.Entry, scaleMs: Long) {
            entry = item
            val show = item.show
            title.text = show.title
            length.text = clock(lengthOf(item))
            meta.text = item.album?.let { context.getString(R.string.song_meta, show.artist, it) } ?: show.artist
            strip.show = show
            strip.scaleMs = scaleMs
            strip.lengthMs = lengthOf(item)
            look()
        }

        /** What follows the song playing and the light. */
        fun look() {
            val label = when {
                ShowController.sameShow(entry, controller.waiting) -> R.string.starting
                isPlaying -> R.string.playing_now
                entry.saved -> R.string.your_version
                else -> 0
            }
            state.isVisible = label != 0
            if (label != 0) state.setText(label)
            state.setTextColor(if (label == R.string.your_version) ramp.onPanelMuted else ramp.onPanel)
            title.setTextColor(ramp.onPanel)
            length.setTextColor(ramp.onPanelMuted)
            meta.setTextColor(ramp.onPanelMuted)
            itemView.backgroundTintList = ColorStateList.valueOf(if (isPlaying) ramp.panel else Color.TRANSPARENT)
            strip.trackColor = ramp.panelHigh
            strip.markColor = ramp.onPanel
            tick()
        }

        fun tick() {
            strip.positionMs = if (isPlaying) controller.positionMs else -1
        }
    }

    private companion object {
        fun lengthOf(entry: ShowLibrary.Entry) =
            entry.show.durationMs ?: ((entry.show.cues.maxOfOrNull { it.atMs } ?: 0) + 10_000)
    }
}
