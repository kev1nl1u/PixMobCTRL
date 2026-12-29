package `in`.lkev.pixmob

import kotlin.math.abs

/** 8-bit RGB. On the wire only the upper 6 bits (or 4, for compact colors) survive. */
data class Rgb(val r: Int, val g: Int, val b: Int) {
    init {
        require(r in 0..255 && g in 0..255 && b in 0..255) { "RGB out of range: $r, $g, $b" }
    }

    override fun toString() = "#%02X%02X%02X".format(r, g, b)

    /** [f] of the way from this color to [other]. */
    fun mix(other: Rgb, f: Float): Rgb {
        val k = f.coerceIn(0f, 1f)
        fun ch(x: Int, y: Int) = (x + (y - x) * k).toInt().coerceIn(0, 255)
        return Rgb(ch(r, other.r), ch(g, other.g), ch(b, other.b))
    }

    /** Whether it looks about the same as [other]. */
    fun isNear(other: Rgb) = maxOf(abs(r - other.r), abs(g - other.g), abs(b - other.b)) <= 48

    companion object {
        val BLACK = Rgb(0, 0, 0)

        fun hex(s: String): Rgb {
            val digits = s.removePrefix("#")
            require(digits.length == 6) { "Expected #RRGGBB: $s" }
            val v = digits.toInt(16)
            return Rgb(v shr 16 and 0xFF, v shr 8 and 0xFF, v and 0xFF)
        }
    }
}

/** Attack / sustain / release / repeat delay. */
enum class Time(val ms: Int) {
    T0(0), T32(32), T96(96), T192(192), T480(480), T960(960), T2400(2400), T3840(3840);

    override fun toString() = "${ms}ms"

    companion object {
        fun nearest(ms: Int) = entries.minBy { abs(it.ms - ms) }

        /** The longest time that fits in [ms]. */
        fun floor(ms: Long) = entries.last { it.ms <= ms.coerceAtLeast(0) }
    }
}

/** MCU:gst, used instead of sustain when gst_enable is set. 480ms at power-on. */
enum class GlobalSustain(val ms: Int) {
    G64(64), G112(112), G160(160), G208(208), G480(480), G960(960), G2400(2400), G3840(3840);

    override fun toString() = "${ms}ms"

    companion object {
        fun nearest(ms: Int) = entries.minBy { abs(it.ms - ms) }
    }
}

/** Probability that a wristband runs the command. */
enum class Chance(val percent: Int) {
    P100(100), P88(88), P67(67), P50(50), P32(32), P16(16), P10(10), P4(4);

    override fun toString() = "$percent%"

    companion object {
        fun nearest(percent: Int) = entries.minBy { abs(it.percent - percent) }
    }
}
