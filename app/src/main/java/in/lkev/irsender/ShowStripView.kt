package `in`.lkev.irsender

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import `in`.lkev.pixmob.Effect
import `in`.lkev.pixmob.EffectCue
import `in`.lkev.pixmob.FlashCue
import `in`.lkev.pixmob.HoldCue
import `in`.lkev.pixmob.Rgb
import `in`.lkev.pixmob.Show
import `in`.lkev.pixmob.hue

/**
 * A show along its song: holds as solid blocks, effects hatched in their colors, flashes as ticks,
 * each as long as it lasts. The cue playing stays outlined until the next one.
 */
class ShowStripView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    var show: Show? = null
        set(value) {
            field = value
            invalidate()
        }
    var lengthMs = 0L
        set(value) {
            field = value
            invalidate()
        }

    /** Negative hides the playhead and the outline. */
    var positionMs = -1L
        set(value) {
            field = value
            invalidate()
        }

    /** Song length that fills the width; shorter songs draw shorter. 0 fills the width. */
    var scaleMs = 0L
    var trackColor = Color.DKGRAY
    var markColor = Color.WHITE

    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        val length = lengthMs
        if (length <= 0) return
        val full = width.toFloat()
        val w = if (scaleMs > 0) full * minOf(1f, length.toFloat() / scaleMs) else full
        val top = height * 0.2f
        val bottom = height * 0.8f
        fun x(ms: Long) = w * ms.coerceIn(0, length) / length

        paint.style = Paint.Style.FILL
        paint.color = trackColor
        rect.set(0f, top, w, bottom)
        canvas.drawRoundRect(rect, 4 * dp, 4 * dp, paint)

        val s = show ?: return
        val spans = s.spans(length)
        for (span in spans) {
            val left = x(span.startMs)
            val right = x(span.endMs)
            when (val cue = span.cue) {
                is HoldCue -> if (cue.color != Rgb.BLACK) {
                    paint.color = cue.color.argb()
                    rect.set(left, top, right, bottom)
                    canvas.drawRoundRect(rect, 2 * dp, 2 * dp, paint)
                }
                is EffectCue -> hatch(canvas, cue, left, right, top, bottom)
                else -> {}
            }
        }
        val position = positionMs
        if (position >= 0) {
            spans.firstOrNull { position in it }?.let { now ->
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2 * dp
                paint.color = markColor
                rect.set(x(now.startMs) - 2 * dp, top - 2 * dp, x(now.endMs) + 2 * dp, bottom + 2 * dp)
                canvas.drawRoundRect(rect, 4 * dp, 4 * dp, paint)
                paint.style = Paint.Style.FILL
            }
        }
        for (accent in s.accents) {
            paint.color = (accent as? FlashCue)?.flash?.color?.argb() ?: markColor
            val ax = x(accent.atMs)
            rect.set(ax - dp, 0f, ax + dp, height.toFloat())
            canvas.drawRect(rect, paint)
        }
        if (position >= 0) {
            paint.color = markColor
            val px = x(position)
            rect.set(px - 1.5f * dp, 0f, px + 1.5f * dp, height.toFloat())
            canvas.drawRoundRect(rect, dp, dp, paint)
        }
    }

    private fun hatch(canvas: Canvas, cue: EffectCue, left: Float, right: Float, top: Float, bottom: Float) {
        val step = 6 * dp
        var i = 0
        var x = left
        while (x < right) {
            paint.color = stripeColor(cue, i).argb()
            rect.set(x, top, minOf(x + step / 2, right), bottom)
            canvas.drawRect(rect, paint)
            x += step
            i++
        }
    }

    private fun stripeColor(cue: EffectCue, i: Int): Rgb = when (cue.effect) {
        Effect.RAINBOW -> hue(i * 30)
        Effect.CONFETTI -> if (cue.colors.isEmpty()) hue(i * 7 % 12 * 30) else cue.colors[i % cue.colors.size]
        Effect.POLICE -> if (i % 2 == 0) Rgb(252, 0, 0) else Rgb(0, 0, 252)
        Effect.FIRE -> Rgb(252, i * 37 % 32 * 4, 0)
        else -> cue.color
    }

    private fun Rgb.argb() = Color.rgb(r, g, b)
}
