package `in`.lkev.irsender

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar

/** Every song with a show, each with its real strip at one shared time scale; one tap plays it. */
class SongsPage(private val root: View, private val controller: ShowController, onSettings: () -> Unit, private val onPlay: () -> Unit) {
    val toolbar: MaterialToolbar = root.findViewById(R.id.songsToolbar)
    private val list: RecyclerView = root.findViewById(R.id.songList)
    private val adapter = Adapter()
    private var ramp = Ramp.UNLIT

    init {
        toolbar.setOnMenuItemClickListener {
            onSettings()
            true
        }
        list.layoutManager = LinearLayoutManager(root.context)
        list.adapter = adapter
        list.itemAnimator = null
    }

    fun update() {
        adapter.items = controller.library.entries
        adapter.notifyDataSetChanged()
    }

    /** Moves the playhead on the song playing. */
    fun tick() {
        val i = adapter.items.indexOfFirst { ShowController.sameShow(it, controller.current) }
        if (i >= 0) adapter.notifyItemChanged(i, TICK)
    }

    fun apply(r: Ramp) {
        ramp = r
        root.setBackgroundColor(r.ground)
        adapter.notifyDataSetChanged()
    }

    private inner class Adapter : RecyclerView.Adapter<Holder>() {
        var items = emptyList<ShowLibrary.Entry>()

        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_song, parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position], items.maxOf(::lengthOf))

        override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
            if (payloads.contains(TICK)) holder.tick(items[position]) else onBindViewHolder(holder, position)
        }
    }

    private inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.songItemTitle)
        private val state: TextView = view.findViewById(R.id.songItemState)
        private val meta: TextView = view.findViewById(R.id.songItemMeta)
        private val strip: ShowStripView = view.findViewById(R.id.songItemStrip)

        fun bind(entry: ShowLibrary.Entry, scaleMs: Long) {
            val context = itemView.context
            val show = entry.show
            title.text = show.title
            meta.text = context.getString(R.string.song_meta, show.artist, clock(lengthOf(entry)))
            val label = when {
                ShowController.sameShow(entry, controller.waiting) -> R.string.starting
                ShowController.sameShow(entry, controller.current) && controller.hasSong -> R.string.playing_now
                entry.saved -> R.string.your_version
                else -> 0
            }
            state.isVisible = label != 0
            if (label != 0) state.setText(label)
            state.setTextColor(if (label == R.string.your_version) ramp.onPanelMuted else ramp.onPanel)
            title.setTextColor(ramp.onPanel)
            meta.setTextColor(ramp.onPanelMuted)
            strip.show = show
            strip.scaleMs = scaleMs
            strip.trackColor = ramp.panelHigh
            strip.markColor = ramp.onPanel
            strip.lengthMs = lengthOf(entry)
            itemView.setOnClickListener {
                controller.play(entry)
                onPlay()
            }
            tick(entry)
        }

        fun tick(entry: ShowLibrary.Entry) {
            strip.positionMs = if (ShowController.sameShow(entry, controller.current) && controller.hasSong) controller.positionMs else -1
        }
    }

    private companion object {
        const val TICK = "tick"

        fun lengthOf(entry: ShowLibrary.Entry) =
            entry.show.durationMs ?: ((entry.show.cues.maxOfOrNull { it.atMs } ?: 0) + 10_000)
    }
}
