package `in`.lkev.pixmob

import kotlin.random.Random

/** Light show for one song: [setup] goes out once when it starts, each cue at its song position. */
data class Show(
    val title: String,
    val artist: String,
    val cues: List<Cue>,
    val setup: List<Command> = emptyList(),
    val durationMs: Long? = null,
) {
    /** Holds and effects up to [endMs], each lasting until the next one. */
    fun spans(endMs: Long): List<Span> {
        val bases = cues.filter { it is HoldCue || it is EffectCue }.sortedBy { it.atMs }
        return bases.mapIndexedNotNull { i, cue ->
            val end = minOf(bases.getOrNull(i + 1)?.atMs ?: endMs, endMs)
            if (end > cue.atMs) Span(cue, cue.atMs, end) else null
        }
    }

    /** Flashes and commands, sent once each. */
    val accents get() = cues.filter { it is FlashCue || it is SendCue }.sortedBy { it.atMs }
}

/** A hold or effect from [startMs] to [endMs]. */
data class Span(val cue: Cue, val startMs: Long, val endMs: Long) {
    operator fun contains(ms: Long) = ms in startMs until endMs
}

/** Something that happens [atMs] into the song. */
sealed class Cue {
    abstract val atMs: Long

    final override fun toString() = ShowSpec.toMap(this).entries.joinToString(" ") { (k, v) ->
        when (k) {
            "at", "type" -> "$v"
            else -> "$k=$v"
        }
    }
}

/** Keeps [color] on, fading in over [fadeMs], until the next hold or effect. Black is off. */
data class HoldCue(override val atMs: Long, val color: Rgb, val fadeMs: Int = 0, val group: Int = 0) : Cue()

/** Streams [effect] at [bpm], steps counted from [atMs], until the next hold or effect. Confetti flashes [colors] in turn. */
data class EffectCue(
    override val atMs: Long,
    val effect: Effect,
    val color: Rgb,
    val bpm: Int,
    val group: Int = 0,
    val colors: List<Rgb> = emptyList(),
) : Cue() {
    init {
        require(bpm in 20..400) { "BPM must be 20..400: $bpm" }
    }
}

/** One flash over the running hold, which the wristband fades back to. */
data class FlashCue(override val atMs: Long, val flash: SingleColorExt) : Cue()

/** Any other command, sent once. [spec] is in [CommandSpec] format. */
data class SendCue(override val atMs: Long, val spec: Map<String, Any?>) : Cue() {
    val command = CommandSpec.fromMap(spec)
}

/**
 * Plays a [Show]: [frames] is called every few tens of ms and returns what to transmit. Cues and
 * effect steps follow the song position, hold refreshes the wall clock, so a paused song keeps
 * its color. Not thread-safe: call it from one thread.
 */
class ShowPlayer(
    show: Show,
    private val random: Random = Random.Default,
    private val onCue: (Cue) -> Unit = {},
) {
    private val setup = show.setup
    private var cues = show.cues.sortedBy { it.atMs }
    private val live = ArrayList<Cue>()
    private var songMs: Long? = null
    private var base: Cue? = null
    private var refreshAt = Long.MAX_VALUE
    private var nextStepMs = Long.MAX_VALUE

    /** Runs [cue] on the next [frames]: a hold or effect lasts until the show's next one. */
    fun live(cue: Cue) {
        live += cue
    }

    /** Drops the cues after [ms], to record over them. */
    fun clearAfter(ms: Long) {
        cues = cues.filter { it.atMs <= ms }
    }

    /** Frames due at song position [ms], null while paused, and wall clock [nowMs]. */
    fun frames(ms: Long?, nowMs: Long): List<Command> {
        val out = ArrayList<Command>()
        if (ms != null) {
            val last = songMs
            if (last == null || ms < last - SEEK_BACK_MS || ms > last + SEEK_AHEAD_MS) {
                if (last == null) setup.forEach { out.twice(it) }
                seek(ms, nowMs, out)
                songMs = ms
            } else if (ms > last) {
                // small steps back are jitter in the position estimate: they wait here
                for (cue in cues) if (cue.atMs > last && cue.atMs <= ms) run(cue, ms, nowMs, out)
                songMs = ms
            }
        }
        for (cue in live) run(cue, songMs ?: cue.atMs, nowMs, out)
        live.clear()
        when (val b = base) {
            is HoldCue -> if (nowMs >= refreshAt) {
                out += Programs.hold(b.color, b.group)
                refreshAt = nowMs + REFRESH_MS
            }
            is EffectCue -> songMs?.let { if (ms != null && it >= nextStepMs) step(b, it, out) }
            else -> {}
        }
        return out
    }

    /** Start or jump: takes over the hold or effect running at [ms], flashes just before it included. */
    private fun seek(ms: Long, nowMs: Long, out: MutableList<Command>) {
        val current = cues.lastOrNull { (it is HoldCue || it is EffectCue) && it.atMs <= ms }
        if (current == null) {
            base = null
        } else {
            onCue(current)
            enter(current, ms, nowMs, ms - current.atMs <= FRESH_MS, out)
        }
        for (cue in cues) if (cue.atMs in ms - FRESH_MS..ms && cue !is HoldCue && cue !is EffectCue) run(cue, ms, nowMs, out)
    }

    private fun run(cue: Cue, ms: Long, nowMs: Long, out: MutableList<Command>) {
        onCue(cue)
        when (cue) {
            is HoldCue, is EffectCue -> enter(cue, ms, nowMs, true, out)
            is FlashCue -> {
                when (val b = base) {
                    // nothing running: make sure the flash ends dark
                    null -> out += Programs.off(cue.flash.group)
                    // the hold comes back as the flash ends, not before: a refresh would cut it
                    is HoldCue -> {
                        out += Programs.background(b.color, b.group)
                        refreshAt = nowMs + cue.flash.run { attack.ms + sustain.ms + release.ms }
                    }
                    else -> {}
                }
                out.twice(cue.flash)
            }
            is SendCue -> {
                out.twice(cue.command)
                if (base is HoldCue) refreshAt = nowMs + COMMAND_MS
            }
        }
    }

    private fun enter(cue: Cue, ms: Long, nowMs: Long, fresh: Boolean, out: MutableList<Command>) {
        base = cue
        when (cue) {
            is HoldCue -> {
                val fade = if (fresh) Time.nearest(cue.fadeMs) else Time.T0
                out.twice(Programs.hold(cue.color, cue.group, fade))
                refreshAt = nowMs + fade.ms + REFRESH_MS
            }
            is EffectCue -> {
                // effects end on the background, which earlier holds may have set
                out += Programs.off(cue.group)
                step(cue, ms, out)
            }
            else -> {}
        }
    }

    private fun step(cue: EffectCue, ms: Long, out: MutableList<Command>) {
        val period = cue.effect.stepMs(cue.bpm)
        val n = ((ms - cue.atMs) / period).coerceAtLeast(0)
        out += cue.effect.frame(n.toInt(), period, cue.color, cue.group, random, cue.colors)
        nextStepMs = cue.atMs + (n + 1) * period
    }

    private fun MutableList<Command>.twice(command: Command) {
        add(command)
        add(command)
    }

    companion object {
        /** Hold refresh, well inside the 3840ms sustain. */
        const val REFRESH_MS = 1500L

        /** Larger jumps of the song position are seeks: no cues fire in between. */
        const val SEEK_BACK_MS = 1000L
        const val SEEK_AHEAD_MS = 3000L

        /** A cue started this recently still gets its fade and flashes after a seek. */
        const val FRESH_MS = 250L

        /** Time a command from [SendCue] gets before the hold comes back. */
        const val COMMAND_MS = 500L
    }
}
