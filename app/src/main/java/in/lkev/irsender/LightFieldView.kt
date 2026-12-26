package `in`.lkev.irsender

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LightingColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import `in`.lkev.pixmob.Command
import `in`.lkev.pixmob.Rgb
import `in`.lkev.pixmob.WristbandModel
import kotlin.random.Random

/**
 * The wristband's frosted shell, lit from inside by its four LEDs: shows what a wristband shows
 * for the frames the phone sends, fading with their own envelopes.
 */
class LightFieldView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    /** Called when the color the wristband falls back to changes. */
    var onStableColor: ((Rgb) -> Unit)? = null

    /** Bottom of the part left uncovered, where the LEDs center. */
    var visibleBottom = 0
        set(value) {
            field = value
            invalidate()
        }

    private val band = WristbandModel()
    private var stable = Rgb.BLACK
    private val glow = glowBitmap()
    private val glowPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val grainPaint = Paint().apply {
        shader = BitmapShader(grainBitmap(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
            setLocalMatrix(Matrix().apply { setScale(3f, 3f) })
        }
        alpha = 30
    }
    private val edgePaint = Paint()
    private val dst = RectF()
    private var glowColor = 0

    fun receive(commands: List<Command>) {
        val now = SystemClock.uptimeMillis()
        commands.forEach { band.receive(it, now) }
        if (band.background != stable) {
            stable = band.background
            onStableColor?.invoke(stable)
        }
        postInvalidateOnAnimation()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        edgePaint.shader = RadialGradient(
            w / 2f, h * 0.38f, maxOf(w, h) * 0.7f,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(110, 0, 0, 0)),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val c = band.colorAt(now, fades = animationsOn())
        val argb = Color.rgb(c.r, c.g, c.b)
        canvas.drawColor(argb)
        val level = maxOf(c.r, c.g, c.b) / 255f
        if (level > 0.02f) {
            val hot = ColorUtils.blendARGB(argb, Color.WHITE, 0.72f)
            if (hot != glowColor) {
                glowColor = hot
                glowPaint.colorFilter = LightingColorFilter(hot, 0)
            }
            glowPaint.alpha = (255 * level).toInt()
            val bottom = if (visibleBottom > 0) visibleBottom else height
            val y = bottom * 0.42f
            val r = width * 0.21f
            for (x in LED_X) {
                dst.set(width * x - r, y - r, width * x + r, y + r)
                canvas.drawBitmap(glow, null, dst, glowPaint)
            }
        }
        canvas.drawPaint(grainPaint)
        canvas.drawPaint(edgePaint)
        if (band.isChanging(now)) postInvalidateOnAnimation()
    }

    private fun animationsOn() = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()

    private companion object {
        /** Four LEDs in a row, as on the X4 board firmware 0x02 drives. */
        val LED_X = floatArrayOf(0.24f, 0.413f, 0.587f, 0.76f)

        fun glowBitmap(): Bitmap {
            val size = 256
            val bitmap = createBitmap(size, size)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    size / 2f, size / 2f, size / 2f,
                    intArrayOf(Color.WHITE, Color.argb(190, 255, 255, 255), Color.argb(70, 255, 255, 255), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.2f, 0.5f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            Canvas(bitmap).drawCircle(size / 2f, size / 2f, size / 2f, paint)
            return bitmap
        }

        /** Molded plastic grain. */
        fun grainBitmap(): Bitmap {
            val size = 96
            val random = Random(42)
            val pixels = IntArray(size * size) {
                val v = random.nextInt(256)
                Color.argb(random.nextInt(256), v, v, v)
            }
            return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
        }
    }
}
