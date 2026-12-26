package `in`.lkev.pixmob

import kotlin.random.Random

/** Live effects streamed from the sender: one [frame] per step, [stepsPerBeat] steps per beat. */
enum class Effect(val stepsPerBeat: Int) {
    STROBE(1), PULSE(1), RAINBOW(1), POLICE(2), TWINKLE(4), FIRE(2), CONFETTI(2), GLOW(1);

    /** Step length at [bpm], no shorter than [MIN_STEP_MS]. */
    fun stepMs(bpm: Int) = (60_000 / bpm / stepsPerBeat).coerceAtLeast(MIN_STEP_MS)

    /** [colors]: confetti flashes them in turn, or random hues without them. */
    fun frame(step: Int, stepMs: Int, color: Rgb, group: Int = 0, random: Random = Random.Default, colors: List<Rgb> = emptyList()): Command = when (this) {
        STROBE -> SingleColorExt(color, Time.T0, Time.nearest(stepMs / 3), Time.T32, group = group)
        PULSE -> SingleColorExt(color, Time.nearest(stepMs * 2 / 5), Time.T32, Time.nearest(stepMs * 2 / 5), group = group)
        // each step fades from the current color into the next, the long sustain bridges the gap
        RAINBOW -> SingleColorExt(hue(step * 30), Time.nearest(stepMs / 2), Time.T2400, Time.T480, group = group)
        POLICE -> SingleColorExt(if (step % 2 == 0) RED else BLUE, Time.T0, Time.nearest(stepMs / 2), Time.T32, group = group)
        TWINKLE -> SingleColorExt(color, Time.T32, Time.T96, Time.T192, Chance.P16, group)
        FIRE -> SingleColorExt(Rgb(252, random.nextInt(32) * 4, 0), Time.T96, Time.nearest(stepMs / 2), Time.T96, group = group)
        CONFETTI -> SingleColorExt(
            if (colors.isEmpty()) hue(random.nextInt(12) * 30) else colors[step % colors.size],
            Time.T0, Time.nearest(stepMs / 3), Time.T96, group = group,
        )
        // slow swells: each wristband joins a step with 32% chance, as in Coldplay show captures
        GLOW -> SingleColorExt(color, Time.T960, Time.T192, Time.T960, Chance.P32, group)
    }

    override fun toString() = name.lowercase().replaceFirstChar(Char::titlecase)

    companion object {
        /** About the fastest one IR frame per step can go. */
        const val MIN_STEP_MS = 120

        private val RED = Rgb(252, 0, 0)
        private val BLUE = Rgb(0, 0, 252)
    }
}

/** Full saturation and brightness [degrees] around the color wheel, on the 6-bit grid IR carries. */
fun hue(degrees: Int): Rgb {
    val h = (degrees % 360 + 360) % 360
    val x = (h % 60) * 63 / 60 * 4
    return when (h / 60) {
        0 -> Rgb(252, x, 0)
        1 -> Rgb(252 - x, 252, 0)
        2 -> Rgb(0, 252, x)
        3 -> Rgb(0, 252 - x, 252)
        4 -> Rgb(x, 0, 252)
        else -> Rgb(252, 0, 252 - x)
    }
}
