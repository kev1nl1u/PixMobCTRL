package `in`.lkev.pixmob

import kotlin.random.Random

/**
 * What one wristband shows for the frames it receives, at any moment: the attack fades from the
 * current color, release 0 keeps the color on as background, any other release fades back to it.
 * While it fades in or out it hears nothing, so a frame that reaches it then is lost.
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
        if (!hears(nowMs)) return
        when (command) {
            is SingleColorExt -> if (random.nextInt(100) < command.chance.percent) {
                start(command.color, command.attack.ms, command.sustain.ms, command.release.ms, nowMs)
            }
            is SingleColor -> start(command.color, 0, SINGLE_COLOR_SUSTAIN_MS, Time.T32.ms, nowMs)
            else -> {}
        }
    }

    /** False while it fades in or out. */
    fun hears(nowMs: Long): Boolean {
        val t = nowMs - startMs
        return t < 0 || t >= attackMs && (releaseMs == 0 || t < attackMs + sustainMs || t >= attackMs + sustainMs + releaseMs)
    }

    /** Without [fades], colors cut where the wristband would start fading. */
    fun colorAt(nowMs: Long, fades: Boolean = true): Rgb {
        val t = nowMs - startMs
        return when {
            t < attackMs -> if (fades) from.mix(target, t.toFloat() / attackMs) else target
            t < attackMs + sustainMs || releaseMs == 0 -> target
            fades && t < attackMs + sustainMs + releaseMs -> target.mix(background, (t - attackMs - sustainMs).toFloat() / releaseMs)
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
    }
}
