package `in`.lkev.pixmob

import kotlin.random.Random

/**
 * What one wristband shows for the frames it receives, at any moment: the attack fades from the
 * current color, release 0 keeps the color on as background, any other release fades back to it.
 * Each wristband rolls its own chance, so this one does too.
 */
class WristbandModel(private val random: Random = Random.Default) {
    private var from = Rgb.BLACK
    private var target = Rgb.BLACK
    private var startMs = 0L
    private var attackMs = 0
    private var sustainMs = 0
    private var releaseMs = 0

    /** Color the wristband falls back to after an effect. */
    var background = Rgb.BLACK
        private set

    fun receive(command: Command, nowMs: Long) {
        when (command) {
            is SingleColorExt -> if (random.nextInt(100) < command.chance.percent) {
                start(command.color, command.attack.ms, command.sustain.ms, command.release.ms, nowMs)
            }
            is SingleColor -> start(command.color, 0, SINGLE_COLOR_SUSTAIN_MS, Time.T32.ms, nowMs)
            else -> {}
        }
    }

    /** Without [fades], colors cut where the wristband would start fading. */
    fun colorAt(nowMs: Long, fades: Boolean = true): Rgb {
        val t = nowMs - startMs
        return when {
            t < attackMs -> if (fades) mix(from, target, t.toFloat() / attackMs) else target
            t < attackMs + sustainMs || releaseMs == 0 -> target
            fades && t < attackMs + sustainMs + releaseMs -> mix(target, background, (t - attackMs - sustainMs).toFloat() / releaseMs)
            else -> background
        }
    }

    /** False once the color stays put until the next frame. */
    fun isChanging(nowMs: Long): Boolean {
        val t = nowMs - startMs
        return t < attackMs || (releaseMs > 0 && t < attackMs + sustainMs + releaseMs)
    }

    private fun start(color: Rgb, attack: Int, sustain: Int, release: Int, nowMs: Long) {
        from = colorAt(nowMs)
        target = color
        startMs = nowMs
        attackMs = attack
        sustainMs = sustain
        releaseMs = release
        if (release == 0) background = color
    }

    private companion object {
        /** Single Color without the GST flag. */
        const val SINGLE_COLOR_SUSTAIN_MS = 384

        fun mix(a: Rgb, b: Rgb, f: Float): Rgb {
            val k = f.coerceIn(0f, 1f)
            fun ch(x: Int, y: Int) = (x + (y - x) * k).toInt().coerceIn(0, 255)
            return Rgb(ch(a.r, b.r), ch(a.g, b.g), ch(a.b, b.b))
        }
    }
}
