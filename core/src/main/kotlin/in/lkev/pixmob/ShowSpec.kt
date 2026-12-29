package `in`.lkev.pixmob

import java.util.Locale
import kotlin.math.roundToLong

/**
 * Shows from JSON-like maps:
 * `{"title": "Yellow", "artist": "Coldplay", "bpm": 87, "cues": [{"at": "0:33.4", "type": "hold", "color": "#CCAC00", "fade": 2400}]}`.
 * Cue types: `hold`, `off`, `effect`, `flash`, or any [CommandSpec] type, sent once. `at` is
 * `m:ss.s` or seconds, fades and envelopes in ms; an effect takes its `colors` in turn. An optional
 * `program` goes out when the show starts, an optional `duration` is the song's length. `groups` lists the
 * channels with a row of their own: there an `off` on a `group` gives it back to the lights for all.
 */
object ShowSpec {
    private val WHITE = Rgb(252, 252, 252)

    fun fromMap(m: Map<String, Any?>): Show {
        val bpm = (m["bpm"] as Number?)?.toInt() ?: 120
        fun rows(groups: List<Int>) = groups.filter { it in 1..31 }.distinct().sorted()
        val listed = rows((m["groups"] as List<*>? ?: emptyList<Any>()).map { (it as Number).toInt() })
        val cues = maps(m["cues"]).map { cue(it, bpm, listed.isNotEmpty()) }
        return Show(
            title = m["title"] as String? ?: missing("title"),
            artist = m["artist"] as String? ?: "",
            cues = cues,
            setup = maps(m["program"]).map(CommandSpec::fromMap),
            durationMs = m["duration"]?.let(::parseTime),
            // a channel left out of the list has a row too
            groups = if (listed.isEmpty()) listed else rows(listed + cues.map { it.group }),
        )
    }

    /** [bpm] is the show's, for effects without their own; with [channels] an `off` on a group is an [OffCue]. */
    fun cue(m: Map<String, Any?>, bpm: Int = 120, channels: Boolean = false): Cue {
        fun int(key: String, default: Int) = (m[key] as Number?)?.toInt() ?: default
        fun color(default: Rgb? = null) = (m["color"] as String?)?.let(Rgb::hex) ?: default ?: missing("color")
        fun time(key: String, default: Int) = Time.nearest(int(key, default))

        val at = parseTime(m["at"] ?: missing("at"))
        val group = int("group", 0)
        return when (val type = m["type"]) {
            "hold" -> HoldCue(at, color(), int("fade", 0), group)
            "off" -> if (channels && group != 0) OffCue(at, int("fade", 0), group) else HoldCue(at, Rgb.BLACK, int("fade", 0), group)
            "effect" -> EffectCue(at, effect(m["effect"]), color(WHITE), int("bpm", bpm), group, colors(m["colors"]))
            "flash" -> FlashCue(
                at,
                SingleColorExt(
                    color(), time("attack", 0), time("sustain", 96), time("release", 480),
                    Chance.nearest(int("chance", 100)), group,
                ),
            )
            null -> missing("type")
            else -> SendCue(at, m - "at").also { require(type is String) { "Bad cue type: $type" } }
        }
    }

    /** Inverse of [cue], defaults left out. */
    fun toMap(cue: Cue): Map<String, Any?> = buildMap {
        put("at", time(cue.atMs))
        when (cue) {
            is HoldCue -> {
                // on a channel an off may give it back to the lights for all
                if (cue.color == Rgb.BLACK && cue.group == 0) {
                    put("type", "off")
                } else {
                    put("type", "hold")
                    put("color", cue.color.toString())
                }
                if (cue.fadeMs != 0) put("fade", cue.fadeMs)
                if (cue.group != 0) put("group", cue.group)
            }
            is EffectCue -> {
                put("type", "effect")
                put("effect", cue.effect.name.lowercase())
                put("color", cue.color.toString())
                put("bpm", cue.bpm)
                if (cue.group != 0) put("group", cue.group)
                if (cue.colors.isNotEmpty()) put("colors", cue.colors.map { it.toString() })
            }
            is OffCue -> {
                put("type", "off")
                if (cue.fadeMs != 0) put("fade", cue.fadeMs)
                put("group", cue.group)
            }
            is FlashCue -> with(cue.flash) {
                put("type", "flash")
                put("color", color.toString())
                if (attack != Time.T0) put("attack", attack.ms)
                if (sustain != Time.T96) put("sustain", sustain.ms)
                if (release != Time.T480) put("release", release.ms)
                if (chance != Chance.P100) put("chance", chance.percent)
                if (group != 0) put("group", group)
            }
            is SendCue -> putAll(cue.spec)
        }
    }

    /** `m:ss.ss`, as music apps show the position. */
    fun time(ms: Long): String = String.format(Locale.ROOT, "%d:%05.2f", ms / 60_000, ms % 60_000 / 1000.0)

    fun parseTime(value: Any): Long = when (value) {
        is Number -> (value.toDouble() * 1000).roundToLong()
        is String -> {
            val parts = value.trim().split(':')
            require(parts.size <= 3) { "Bad time: $value" }
            (parts.fold(0.0) { acc, part -> acc * 60 + part.toDouble() } * 1000).roundToLong()
        }
        else -> throw IllegalArgumentException("Bad time: $value")
    }.also { require(it >= 0) { "Negative time: $value" } }

    private fun effect(name: Any?): Effect {
        val s = name as String? ?: missing("effect")
        return Effect.entries.firstOrNull { it.name.equals(s, ignoreCase = true) }
            ?: throw IllegalArgumentException("Unknown effect: $s, one of ${Effect.entries.joinToString { it.name.lowercase() }}")
    }

    private fun colors(value: Any?) = (value as List<*>? ?: emptyList<Any>()).map { Rgb.hex(it as String) }

    @Suppress("UNCHECKED_CAST")
    private fun maps(value: Any?) = (value as List<*>? ?: emptyList<Any>()).map { it as Map<String, Any?> }

    private fun missing(key: String): Nothing = throw IllegalArgumentException("Missing '$key'")
}
