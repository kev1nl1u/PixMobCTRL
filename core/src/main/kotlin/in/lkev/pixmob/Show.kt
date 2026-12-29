package `in`.lkev.pixmob

import kotlin.random.Random

/** Light show for one song: [setup] goes out once when it starts, each cue at its song position. */
data class Show(
    val title: String,
    val artist: String,
    val cues: List<Cue>,
    val setup: List<Command> = emptyList(),
    val durationMs: Long? = null,
    /** Channels with a row of their own, see [turns]. None: all lights run in one row, whatever channels they address. */
    val groups: List<Int> = emptyList(),
) {
    /**
     * The cues in time order. Where a channel goes back to a light for all that is still coming in,
     * a second [OffCue] takes it through the rest of that fade.
     */
    val timeline: List<Cue> by lazy {
        val sorted = cues.sortedBy { it.atMs }
        val rests = sorted.filterIsInstance<OffCue>().mapNotNull { off ->
            val fadeOut = Time.nearest(off.fadeMs).ms
            val at = off.atMs + fadeOut + REST_MS
            val light = sorted.lastOrNull { it.isLight && it.group == 0 && it.atMs <= at } as? HoldCue
            if (light == null || light.atMs > at - REST_MS || fadeOut == 0 && light.atMs >= off.atMs - SOON_MS) return@mapNotNull null
            val left = light.atMs + Time.nearest(light.fadeMs).ms - at
            OffCue(at, left.toInt(), off.group).takeIf { left >= MIN_REST_MS && sorted.none { it.group == off.group && it.isLight && it.atMs in off.atMs + 1..at } }
        }
        (sorted + rests).sortedBy { it.atMs }
    }

    /** Holds and effects up to [endMs], each lasting until the next one; with [group], as that channel shows them. */
    fun spans(endMs: Long, group: Int? = if (groups.isEmpty()) null else 0): List<Span> {
        val turns = if (group == null) timeline else turns(group)
        val lights = timeline.indices.mapNotNull { i -> turns[i]?.takeIf { it.isLight }?.let { timeline[i].atMs to it } }
        return lights.mapIndexedNotNull { i, (start, cue) ->
            val end = minOf(lights.getOrNull(i + 1)?.first ?: endMs, endMs)
            if (end > start) Span(cue, start, end) else null
        }
    }

    /** Flashes and commands, sent once each. */
    val accents get() = cues.filter { it is FlashCue || it is SendCue }.sortedBy { it.atMs }

    /**
     * What each cue of the [timeline] does on channel [group]; null where nothing changes for it. The
     * channel's own lights cover the ones for all until an [OffCue] gives it back: it fades into the
     * light for all as it stands when the fade ends, and lights that start meanwhile wait for it. An
     * effect already running takes over at once, in step with the other channels, and so does a light
     * for all that starts just as the channel's own ends: it comes in from that one.
     */
    fun turns(group: Int): List<Cue?> {
        var own = false
        var busyUntil = Long.MIN_VALUE
        return timeline.mapIndexed { i, cue ->
            val soon = timeline.subList(i + 1, timeline.size).takeWhile { it.atMs <= cue.atMs + SOON_MS }.filter { it.isLight }
            when {
                !cue.isLight -> cue.takeIf { it.group == 0 || it.group == group }
                cue.group == 0 -> cue.takeIf { !own && it.atMs > busyUntil && (group == 0 || soon.none { s -> s.group == group && s !is OffCue }) }
                cue.group != group -> null
                cue !is OffCue -> cue.also { own = true }
                // the channel's next light is already here
                soon.any { it.group == group } -> null
                else -> {
                    val rest = !own
                    own = false
                    val fade = Time.nearest(cue.fadeMs).ms
                    val end = cue.atMs + fade
                    val light = timeline.lastOrNull { it.isLight && it.group == 0 && it.atMs <= if (rest) cue.atMs else end }
                    when {
                        fade == 0 && soon.any { it.group == 0 } -> null
                        light is EffectCue && light.atMs <= cue.atMs -> light
                        fade == 0 && light != null && light.atMs >= cue.atMs - SOON_MS -> light
                        light is EffectCue -> {
                            busyUntil = light.atMs - 1
                            HoldCue(cue.atMs, Rgb.BLACK, fade)
                        }
                        else -> {
                            if (!rest) busyUntil = end
                            HoldCue(cue.atMs, if (rest) (light as? HoldCue)?.color ?: Rgb.BLACK else forAll(end), fade)
                        }
                    }
                }
            }
        }
    }

    /** The color the lights for all show at [t], or are about to. Effects count as black, the background their steps end on. */
    private fun forAll(t: Long): Rgb {
        val lights = timeline.filter { it.isLight && it.group == 0 && it.atMs <= t }
        val hold = lights.lastOrNull() as? HoldCue ?: return Rgb.BLACK
        val fade = Time.nearest(hold.fadeMs).ms
        val into = t + REST_MS - hold.atMs
        if (into + MIN_REST_MS > fade) return hold.color
        val before = lights.getOrNull(lights.size - 2) as? HoldCue
        return (before?.color ?: Rgb.BLACK).mix(hold.color, into.toFloat() / fade)
    }

    private companion object {
        /** Lights this close to each other start together. */
        const val SOON_MS = 20L

        /** A fade needs this much after its end not to be cut short by the next cue. */
        const val REST_MS = 60L

        /** What is left of a fade is worth a frame of its own from here on. */
        const val MIN_REST_MS = 80L
    }
}

/** A hold or effect from [startMs] to [endMs]. */
data class Span(val cue: Cue, val startMs: Long, val endMs: Long) {
    operator fun contains(ms: Long) = ms in startMs until endMs
}

/** Something that happens [atMs] into the song. */
sealed class Cue {
    abstract val atMs: Long

    /** Channel it is for, 0 = all. */
    abstract val group: Int

    /** Lights last until the next one. */
    val isLight get() = this is HoldCue || this is EffectCue || this is OffCue

    final override fun toString() = ShowSpec.toMap(this).entries.joinToString(" ") { (k, v) ->
        when (k) {
            "at", "type" -> "$v"
            else -> "$k=$v"
        }
    }
}

/** Keeps [color] on, fading in over [fadeMs], until the next hold or effect. Black is off. */
data class HoldCue(override val atMs: Long, val color: Rgb, val fadeMs: Int = 0, override val group: Int = 0) : Cue()

/** Streams [effect] at [bpm], steps counted from [atMs], until the next hold or effect, taking [colors] in turn. */
data class EffectCue(
    override val atMs: Long,
    val effect: Effect,
    val color: Rgb,
    val bpm: Int,
    override val group: Int = 0,
    val colors: List<Rgb> = emptyList(),
) : Cue() {
    init {
        require(bpm in 20..400) { "BPM must be 20..400: $bpm" }
    }
}

/** Gives channel [group] back to the lights for all, fading into them over [fadeMs]: [Show.turns] says how. */
data class OffCue(override val atMs: Long, val fadeMs: Int = 0, override val group: Int = 0) : Cue()

/** One flash over the lights: [ShowPlayer] says which covers which. */
data class FlashCue(override val atMs: Long, val flash: SingleColorExt) : Cue() {
    override val group get() = flash.group
}

/** Any other command, sent once. [spec] is in [CommandSpec] format. */
data class SendCue(override val atMs: Long, val spec: Map<String, Any?>) : Cue() {
    val command = CommandSpec.fromMap(spec)
    override val group get() = 0
}

/**
 * Plays a [Show]: [frames] is called every few tens of ms and returns what to transmit. Cues and
 * effect steps follow the song position, hold refresh the wall clock, so a paused song keeps its
 * color. Not thread-safe: call it from one thread.
 *
 * A wristband hears nothing while it fades, so the player tracks where its frames land and sends
 * nothing that would land mid-fade: a fade still running when the next cue lands is cut short,
 * and the lights wait for the wristband to listen. A flash covers the lights all through and fades
 * into them as they stand when it ends; a light that starts or changes under it waits for its end,
 * then goes on.
 *
 * A show with channels has a [Lane] for each. A light for all that they all show goes out once, to
 * every channel; while one is on a light of its own each gets its own frames, and wristbands on
 * channels the show does not list hear only the flashes for all.
 */
class ShowPlayer(
    private val show: Show,
    private val random: Random = Random.Default,
    private val onCue: (Cue) -> Unit = {},
) {
    private val setup = show.setup
    private var cues = show.timeline
    private val live = ArrayList<Cue>()
    private var songMs: Long? = null
    private var playing = false

    /** One for each channel of the show, a single one without. */
    private var lanes = if (show.groups.isEmpty()) listOf(Lane(null, cues)) else show.groups.map { Lane(it, show.turns(it)) }

    /** Flashes that found the wristbands fading, by channel, sent as soon as they listen. */
    private val late = LinkedHashMap<Int, FlashCue>()

    /** The last step of each effect: lanes on the same one share its random colors. */
    private val drawn = HashMap<EffectCue, Pair<Int, Command>>()

    /** Runs [cue] on the next [frames]: a hold or effect lasts until the show's next one. */
    fun live(cue: Cue) {
        live += cue
    }

    /** Drops the cues after [ms], to record over them. */
    fun clearAfter(ms: Long) {
        cues = cues.filter { it.atMs <= ms }
        lanes.forEach { it.turns = it.turns.take(cues.size) }
    }

    /** Frames due at song position [ms], null while paused, and wall clock [nowMs]. */
    fun frames(ms: Long?, nowMs: Long): List<Command> {
        val out = Batch(nowMs)
        playing = ms != null
        if (ms != null) {
            val last = songMs
            if (last == null || ms < last - SEEK_BACK_MS || ms > last + SEEK_AHEAD_MS) {
                if (last == null) setup.forEach { out.twice(it) }
                songMs = ms
                seek(ms, out)
            } else if (ms > last) {
                songMs = ms
                // small steps back are jitter in the position estimate: they wait here
                for ((i, cue) in cues.withIndex()) if (cue.atMs > last && cue.atMs <= ms) run(cue, i + 1, ms, out) { it.turns[i] }
            }
        }
        for (cue in live) (songMs ?: cue.atMs).let { at ->
            // a button lights a channel without a row too
            if (cue.isLight && lanes.none { it.hears(cue.group) }) {
                lanes = lanes + Lane(cue.group, show.turns(cue.group).take(cues.size)).also { it.seek(at, upcoming(at)) }
            }
            run(cue, upcoming(at), at, out) { l -> cue.takeIf { l.hears(it.group) } }
            light(waiting(at), at, upcoming(at), out)
        }
        live.clear()
        lights(out)
        if (playing) prepare(out)
        return out.commands
    }

    /** Start or jump: takes over the hold or effect running at [ms], flashes just before it included. */
    private fun seek(ms: Long, out: Batch) {
        late.clear()
        drawn.clear()
        val next = upcoming(ms)
        cues.subList(0, next).lastOrNull { it.isLight }?.let(onCue)
        lanes.forEach { it.seek(ms, next) }
        for ((i, cue) in cues.withIndex()) if (cue.atMs in ms - FRESH_MS..ms && !cue.isLight) run(cue, i + 1, ms, out) { it.turns[i] }
    }

    /**
     * Runs [cue] at song position [ms]: [turn] is what it does on a lane, [next] the index of the
     * show's cue after it. Lights go out at the end of the call, after the flashes that cover them.
     */
    private fun run(cue: Cue, next: Int, ms: Long, out: Batch, turn: (Lane) -> Cue?) {
        onCue(cue)
        when (cue) {
            is HoldCue, is EffectCue, is OffCue -> for (l in lanes) turn(l)?.let { l.take(it, fadeless = false) }
            is FlashCue -> flash(cue, ms, next, out)
            is SendCue -> {
                light(waiting(ms), ms, next, out)
                out.twice(cue.command)
                for (l in lanes) if (l.base is HoldCue) l.refreshAt = out.now + COMMAND_MS
            }
        }
    }

    /** Lanes whose light has yet to go out, no flash in the way. */
    private fun waiting(ms: Long) = lanes.filter { l -> !l.shown && (!playing || ms >= l.waitMs) && late.keys.none(l::hears) }

    /** Sends the lights of [some] as they stand at song position [ms], where the wristbands hear them. */
    private fun light(some: List<Lane>, ms: Long, next: Int, out: Batch) {
        send(some, out) { it.black(out) }
        send(some, out) { it.light(ms, next, out) }
    }

    /** Late flashes, the lights waiting to go out, the effects' steps, the holds' refresh. */
    private fun lights(out: Batch) {
        val ms = songMs ?: 0
        val next = upcoming(ms)
        late.values.toList().forEach { flash(it, ms, next, out) }
        val steady = lanes.filter { l -> l.shown && late.keys.none(l::hears) }
        light(waiting(ms), ms, next, out)
        if (playing) send(steady.filter { it.base is EffectCue && ms >= it.nextStepMs }, out) { it.step(it.base as EffectCue, ms, next, out) }
        // one hold at a time, a cue may be due; all together when they show the same color
        val due = steady.filter { it.base is HoldCue && out.now >= it.refreshAt }.minByOrNull { it.refreshAt } ?: return
        val color = (due.base as HoldCue).color
        val alike = steady.size == lanes.size && lanes.any { it.shared } && lanes.all { (it.base as? HoldCue)?.color == color && it.refresh(out) != null }
        send(if (alike) lanes else listOf(due), out) { it.refresh(out) }
    }

    /**
     * Sends [cue]'s flash at song position [ms], fading into the lights as they stand when it ends:
     * a background frame before it sets that color, unless the last one did.
     */
    private fun flash(cue: FlashCue, ms: Long, next: Int, out: Batch) {
        val f = cue.flash
        late.keys.removeAll { f.group == 0 || it == f.group }
        val hit = lanes.filter { it.hears(f.group) }
        val backFrame = Programs.background(Rgb.BLACK, f.group)
        // paused, the cues ahead do not come
        val ahead = if (playing) next else cues.size

        // when its first copy lands, after [backs] background frames
        fun first(backs: Int) = if (backs == 0) out.landing(f) else out.landing(backFrame) + (backs - 1) * airMs(backFrame) + airMs(f)

        var backs = 0
        var ending = ending(cue, hit, first(0), ms, ahead, ahead, out)
        // every background frame moves the flash
        while (ending.frames > backs) {
            backs = ending.frames
            ending = ending(cue, hit, first(backs), ms, ahead, ahead, out, ending.backs.keys)
        }
        if (hit.any { !it.band.hears(if (it in ending.backs) out.landing(backFrame) else first(backs)) }) {
            late[f.group] = cue
            return
        }
        backgrounds(ending, f.group, out)
        out.twice(f.copy(release = ending.release), hit, counted = true)
        for (l in hit) l.lightsFrom = ending.fullUntil + ending.release.ms
    }

    /**
     * Where [cue]'s flash leaves the lanes in [hit] when its first copy lands at [first], [next] being
     * the first cue still to run and [after] the first one after the flash. Lanes in [again] get a
     * background frame in any case.
     */
    private fun ending(cue: FlashCue, hit: List<Lane>, first: Long, ms: Long, next: Int, after: Int, out: Batch, again: Set<Lane> = emptySet()): Ending {
        val f = cue.flash
        val air = airMs(f)
        val a = f.attack.ms
        val s = f.sustain.ms
        // release 0 would leave the flash on: it fades back at once instead
        val own = if (f.release == Time.T0) Time.T32 else f.release
        val r = own.ms
        // a second copy that lands while it is full starts it over
        val fullUntil = (if (air.toInt() in a until a + s) first + air else first) + a + s
        val fadeFrom = ms + (fullUntil - out.now)
        var release = own
        val backs = LinkedHashMap<Lane, Rgb>()
        for (l in hit) {
            var back = l.lightColor(fadeFrom + r, next)
            val cut = l.nextFlash(after, fadeFrom + r)
            if (cut != null) {
                // over before the next flash lands, showing what it would by then
                val lands = maxOf(out.now + (cut - ms), first + air + TICK_MS) + MIN_FRAME_MS
                release = minOf(release, Time.entries[Time.floor(lands - SLACK_MS - fullUntil).ordinal.coerceIn(Time.T32.ordinal, own.ordinal)])
                back = f.color.mix(back, ((cut - fadeFrom).toFloat() / r).coerceAtLeast(0f))
            }
            // a cut one shows its last color just for a moment: close is enough
            val set = l.bg?.takeIf { it == l.band.background && if (cut == null) it == back else it.isNear(back) }
            if (l.readyFor !== cue && (l in again || set == null)) backs[l] = back
        }
        val alike = backs.size == lanes.size && backs.values.distinct().size == 1 && backs.keys.any { it.sharedAt(fadeFrom + r, next) }
        return Ending(fullUntil, release, backs, alike)
    }

    /** What a flash leaves behind: when it stops being full, its release, and the backgrounds to change for it, one for all when [alike]. */
    private class Ending(val fullUntil: Long, val release: Time, val backs: Map<Lane, Rgb>, val alike: Boolean) {
        val frames = if (alike) 1 else backs.size
    }

    private fun backgrounds(ending: Ending, group: Int, out: Batch) {
        val backs = ending.backs
        if (ending.alike) out.add(Programs.background(backs.values.first(), group))
        else for ((l, color) in backs) out.add(Programs.background(color, l.group ?: group), listOf(l))
        for ((l, color) in backs) l.bg = color
    }

    /** The backgrounds of the next flash go out ahead of it, for it to land on time. */
    private fun prepare(out: Batch) {
        val ms = songMs ?: return
        val next = upcoming(ms)
        val i = (next until cues.size).firstOrNull { cues[it] is FlashCue } ?: return
        val cue = cues[i] as FlashCue
        val hit = lanes.filter { it.hears(cue.group) }
        val due = out.now + (cue.atMs - ms)
        val frame = Programs.background(Rgb.BLACK, cue.group)
        val lands = out.landing(frame)

        // so many frames can still wait for the next call
        fun early(frames: Int) = due - TICK_MS - lands > (frames - 1) * airMs(frame)

        if (early(hit.size)) return
        val ending = ending(cue, hit, due + airMs(cue.flash), ms, next, i + 1, out)
        if (ending.frames == 0 || early(ending.frames) || ending.backs.keys.any { !it.listens(lands) }) return
        backgrounds(ending, cue.group, out)
        for (l in hit) l.readyFor = cue
    }

    /** Whether [command] would hold up a flash about to come on one of [lanes], less than [room] after it. */
    private fun holdsUp(command: Command, lanes: List<Lane>, out: Batch, room: Long = TICK_MS): Boolean {
        val ms = songMs ?: return false
        val until = ms + (out.landing(command) - out.now) + room
        return playing && lanes.any { it.nextFlash(upcoming(ms), until) != null }
    }

    /** Sends what [some] lanes want: once to every channel when all want the same and it is for all, else to each its own, second copies last. */
    private fun send(some: List<Lane>, out: Batch, want: (Lane) -> Frame?) {
        val wants = some.map(want)
        val first = wants.firstOrNull()
        if (first != null && some.size == lanes.size && some.any { it.shared } && wants.all { it?.command == first.command }) {
            out.add(first.command)
            if (first.twice && !holdsUp(first.command, lanes, out)) out.add(first.command)
            wants.forEach { it?.sent?.invoke() }
            return
        }
        val again = ArrayList<Pair<Command, Lane>>()
        for ((i, lane) in some.withIndex()) {
            if (wants[i] == null) continue
            // the frames before it may have changed what it wants
            val frame = want(lane) ?: continue
            val command = frame.command.let { if (lane.group != null && it is SingleColorExt) it.copy(group = lane.group) else it }
            out.add(command, listOf(lane))
            frame.sent()
            if (frame.twice) again += command to lane
        }
        for ((command, lane) in again) if (!holdsUp(command, lanes, out)) out.add(command, listOf(lane))
    }

    /** Index of the first cue after [ms]. */
    private fun upcoming(ms: Long) = cues.indexOfFirst { it.atMs > ms }.let { if (it < 0) cues.size else it }

    private fun fadeOf(cue: HoldCue) = Time.nearest(cue.fadeMs).ms

    /** On-air time of [command] and the gap before it. */
    private fun airMs(command: Command) = (IrPattern.GAP_US + command.timings().sum()) / 1000L

    /** What a lane sends next, addressed by [send]; [sent] runs once it is out. */
    private class Frame(val command: Command, val twice: Boolean = false, val sent: () -> Unit = {})

    /** The wristbands on channel [group], or all the cues address when null. [turns] are the show's cues as they see them. */
    private inner class Lane(val group: Int?, var turns: List<Cue?>) {
        var base: Cue? = null

        /** False while the base waits to go out, or to finish a fade cut short. */
        var shown = true

        /** A base taken over by a seek shows at once, without its fade. */
        private var fadeless = false

        /** Song position the base waits for: the cue its cut-short fade made room for. */
        var waitMs = Long.MIN_VALUE
        var refreshAt = Long.MAX_VALUE
        var nextStepMs = Long.MAX_VALUE

        /** Where the frames land, on the wall clock. */
        val band = WristbandModel()

        /** When the last flash is over, wall clock: the lights land no earlier. */
        var lightsFrom = Long.MIN_VALUE

        /**
         * The color the last background frame set, null since a seek: the color flashes fade into. A
         * frame with release 0 may set it too, as [band] has it: a background frame is left out only
         * when both agree.
         */
        var bg: Rgb? = null

        /** The flash to come whose background is already set. */
        var readyFor: FlashCue? = null
        private val dark get() = bg == Rgb.BLACK && band.background == Rgb.BLACK

        fun hears(to: Int) = group == null || to == 0 || to == group

        /** Whether its light is one for all, which every wristband may hear. */
        val shared get() = shared(base)

        private fun shared(light: Cue?) = group == null || light == null || light.group == 0

        private fun to(cue: Cue) = if (group == null) cue.group else 0

        fun seek(ms: Long, next: Int) {
            lightsFrom = Long.MIN_VALUE
            bg = null
            readyFor = null
            base = null
            shown = true
            turns.subList(0, next).lastOrNull { it?.isLight == true }?.let { take(it, fadeless = ms - it.atMs > FRESH_MS) }
        }

        /** [cue] becomes the base, to go out as soon as the wristband listens. */
        fun take(cue: Cue, fadeless: Boolean) {
            base = cue
            shown = false
            this.fadeless = fadeless
            waitMs = Long.MIN_VALUE
        }

        /** Effects end on the background, which a flash may have set: black goes out before the first step. */
        fun black(out: Batch): Frame? {
            val b = base as? EffectCue ?: return null
            if (dark) return null
            val black = Programs.background(Rgb.BLACK, to(b))
            return if (listens(out.landing(black))) Frame(black) { bg = Rgb.BLACK } else null
        }

        /** The base as it stands at song position [ms], unless the wristband would not hear it yet. */
        fun light(ms: Long, next: Int, out: Batch): Frame? {
            val b = base
            if (b is HoldCue) return hold(b, ms, next, out)
            if (b is EffectCue && !dark) return null
            shown = true
            return if (b is EffectCue) step(b, ms, next, out) else null
        }

        private fun hold(cue: HoldCue, ms: Long, next: Int, out: Batch): Frame? {
            val left = cue.atMs + (if (fadeless) 0 else fadeOf(cue)) - ms
            val hold = Programs.hold(cue.color, to(cue), if (left > 0) Time.nearest(left.toInt()) else Time.T0)
            val at = out.landing(hold)
            if (!listens(at) || holdsUp(hold, listOf(this), out)) return null
            // after a flash that faded into it, the wristband already shows it: the refresh keeps it
            if (left <= 0 && bg == cue.color && band.colorAt(at) == cue.color) {
                shown = true
                return null
            }
            val room = landing(next, ms, out, at) - at
            if (hold.attack.ms + SLACK_MS > room) {
                // the fade stops where it would be when the next cue lands, and goes on after it;
                // release 0 would set the background, which a flash coming next may fade into
                shown = false
                waitMs = coming(next)?.let { cues[it].atMs } ?: Long.MIN_VALUE
                val cut = Time.floor(room - SLACK_MS)
                val color = band.colorAt(at).mix(cue.color, room.toFloat() / left)
                return if (cut == Time.T0) null else Frame(SingleColorExt(color, cut, Time.T3840, Time.T32, group = to(cue)))
            }
            return Frame(hold, twice = true) {
                shown = true
                refreshAt = out.now + hold.attack.ms + REFRESH_MS
            }
        }

        fun step(cue: EffectCue, ms: Long, next: Int, out: Batch): Frame? {
            val period = cue.effect.stepMs(cue.bpm)
            val n = ((ms - cue.atMs) / period).coerceAtLeast(0).toInt()
            nextStepMs = cue.atMs + (n + 1L) * period
            val frame = drawn[cue]?.takeIf { it.first == n }?.second
                ?: cue.effect.frame(n, period, cue.color, to(cue), random, cue.colors).also { drawn[cue] = n to it }
            val at = out.landing(frame)
            if (!listens(at) || holdsUp(frame, listOf(this), out)) return null
            // a step still fading when the next cue lands would make the wristband miss it
            if (frame is SingleColorExt && frame.chance == Chance.P100 && fading(frame, at, landing(next, ms, out, at))) return null
            return Frame(frame)
        }

        /** The hold again, before its sustain runs out. */
        fun refresh(out: Batch): Frame? {
            val b = base as? HoldCue ?: return null
            val hold = Programs.hold(b.color, to(b))
            return if (listens(out.landing(hold)) && !holdsUp(hold, lanes, out, FLASH_ROOM_MS)) Frame(hold) { refreshAt = out.now + REFRESH_MS } else null
        }

        /** The next flash, if it comes before [until]. */
        fun nextFlash(next: Int, until: Long): Long? =
            (next until cues.size).firstOrNull { turns[it] is FlashCue }?.let { cues[it].atMs }?.takeIf { it < until }

        /** The color the lights show at song position [t]. Effects count as black, the background their steps end on. */
        fun lightColor(t: Long, next: Int): Rgb {
            val b = baseAt(t, next) as? HoldCue ?: return Rgb.BLACK
            val fade = fadeOf(b)
            if (t >= b.atMs + fade) return b.color
            val before = cues.indices.lastOrNull { turns[it]?.isLight == true && cues[it].atMs < b.atMs }?.let { turns[it] } as? HoldCue
            return (before?.color ?: Rgb.BLACK).mix(b.color, (t - b.atMs).toFloat() / fade)
        }

        /** Whether the light at song position [t] is one for all. */
        fun sharedAt(t: Long, next: Int) = shared(baseAt(t, next))

        /** The hold or effect running at song position [t], looking ahead from cue [next]. */
        private fun baseAt(t: Long, next: Int): Cue? {
            var b = base
            for (i in next until cues.size) {
                if (cues[i].atMs > t) break
                turns[i]?.let { if (it.isLight) b = it }
            }
            return b
        }

        /** Whether a light landing at [at] gets through and leaves the flash alone. */
        fun listens(at: Long) = at >= lightsFrom && band.hears(at)

        /** Whether [frame], landing at [at], is still coming in or fading at [t]. */
        private fun fading(frame: SingleColorExt, at: Long, t: Long): Boolean {
            val d = t - at
            val a = frame.attack.ms
            val end = a + frame.sustain.ms
            return d < a + SLACK_MS || (frame.release.ms > 0 && d >= end - SLACK_MS && d < end + frame.release.ms + SLACK_MS)
        }

        /** The first cue from [next] on that does something here. */
        private fun coming(next: Int) = (next until cues.size).firstOrNull { turns[it] != null }

        /** When the next cue lands at the earliest: at its time, and after this call's frames, the one landing at [after] included. */
        private fun landing(next: Int, ms: Long, out: Batch, after: Long): Long {
            val cue = coming(next)?.let { cues[it] }
            if (cue == null || !playing) return Long.MAX_VALUE
            val goes = if (cue.atMs <= ms) after + IrPattern.GAP_US / 1000 else maxOf(out.now + (cue.atMs - ms), after + TICK_MS)
            return goes + MIN_FRAME_MS
        }
    }

    /** One call's frames, and when each lands on the wristbands. */
    private inner class Batch(val now: Long) {
        val commands = ArrayList<Command>()
        private var airUs = 0L

        /** When [command] lands if it goes out next. */
        fun landing(command: Command) = now + (airUs + gapUs() + command.timings().sum()) / 1000

        /** [command] goes out to the lanes in [to]. A flash left to chance is [counted] as if it lit: the lights wait for it all the same. */
        fun add(command: Command, to: List<Lane> = lanes, counted: Boolean = false) {
            val at = landing(command)
            airUs += gapUs() + command.timings().sum()
            commands += command
            if (command !is SingleColorExt || command.chance == Chance.P100) to.forEach { it.band.receive(command, at) }
            else if (counted) command.copy(chance = Chance.P100).let { lit -> to.forEach { it.band.receive(lit, at) } }
        }

        fun twice(command: Command, to: List<Lane> = lanes, counted: Boolean = false) {
            add(command, to, counted)
            add(command, to, counted)
        }

        private fun gapUs() = if (commands.isEmpty()) 0L else IrPattern.GAP_US.toLong()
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

        /** Pause between a transmission and the next call of [frames]. */
        const val TICK_MS = 20L

        /** A refresh leaves this long to a flash and its backgrounds. */
        private const val FLASH_ROOM_MS = 250L

        /** Shortest frame on air, and the margin a frame lands within. */
        private const val MIN_FRAME_MS = 40L
        private const val SLACK_MS = 20L
    }
}
