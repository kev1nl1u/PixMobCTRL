package `in`.lkev.irsender

import android.graphics.Color
import androidx.core.graphics.ColorUtils
import `in`.lkev.pixmob.Rgb

/** Every chrome tone as a step of one ramp built from the light's stable color, so the shell belongs to the light. */
data class Ramp(
    val ground: Int,
    val nav: Int,
    val navIndicator: Int,
    val panel: Int,
    val panelHigh: Int,
    val onPanel: Int,
    val onPanelMuted: Int,
    val onField: Int,
    val onFieldMuted: Int,
    /** On the field at the top of the page, light or not. */
    val onTop: Int,
    val accent: Int,
    val onAccent: Int,
    val lightTop: Boolean,
) {
    companion object {
        private val LED = Color.rgb(0xF5, 0xF2, 0xE7)

        val UNLIT = of(Rgb.BLACK)

        /** [top]: the light at the top of the page, where it differs. */
        fun of(c: Rgb, top: Rgb = c): Ramp {
            val argb = Color.rgb(c.r, c.g, c.b)
            val hsl = FloatArray(3).also { ColorUtils.colorToHSL(argb, it) }
            fun tone(saturation: Float, lightness: Float) =
                ColorUtils.HSLToColor(floatArrayOf(hsl[0], minOf(hsl[1], saturation), lightness))
            val luminance = ColorUtils.calculateLuminance(argb)
            val lightField = luminance > 0.3
            val onField = if (lightField) tone(0.85f, 0.10f) else tone(0.18f, 0.95f)
            val accent = if (luminance < 0.01) LED else argb
            val above = if (top == c) null else of(top)
            return Ramp(
                ground = tone(0.22f, 0.07f),
                nav = tone(0.28f, 0.09f),
                navIndicator = tone(0.32f, 0.21f),
                panel = tone(0.36f, 0.11f),
                panelHigh = tone(0.32f, 0.19f),
                onPanel = tone(0.25f, 0.93f),
                onPanelMuted = tone(0.18f, 0.72f),
                onField = onField,
                onFieldMuted = if (lightField) tone(0.75f, 0.24f) else tone(0.16f, 0.80f),
                onTop = above?.onTop ?: onField,
                accent = accent,
                onAccent = if (ColorUtils.calculateLuminance(accent) > 0.3) tone(0.6f, 0.10f) else LED,
                lightTop = above?.lightTop ?: lightField,
            )
        }

        fun mix(a: Ramp, b: Ramp, f: Float): Ramp {
            fun m(x: Int, y: Int) = ColorUtils.blendARGB(x, y, f)
            return Ramp(
                m(a.ground, b.ground), m(a.nav, b.nav), m(a.navIndicator, b.navIndicator), m(a.panel, b.panel),
                m(a.panelHigh, b.panelHigh), m(a.onPanel, b.onPanel), m(a.onPanelMuted, b.onPanelMuted),
                m(a.onField, b.onField), m(a.onFieldMuted, b.onFieldMuted), m(a.onTop, b.onTop), m(a.accent, b.accent), m(a.onAccent, b.onAccent),
                if (f < 0.5f) a.lightTop else b.lightTop,
            )
        }
    }
}
