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
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import `in`.lkev.pixmob.Command
import `in`.lkev.pixmob.Rgb
import `in`.lkev.pixmob.SingleColorExt
import `in`.lkev.pixmob.WristbandModel
import kotlin.random.Random

/**
 * The wristband's frosted shell, lit from inside by its four LEDs: shows what a wristband shows
 * for the frames the phone sends, fading with their own envelopes. With [groups] there is a
 * wristband for each of those channels, one above the other.
 */
class LightFieldView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    /** Called when the color a wristband falls back to changes, with the lowest one's and the highest one's. */
    var onStableColor: ((Rgb, Rgb) -> Unit)? = null

    /** Channels on screen, from the top down. None: a single wristband, which hears every frame. */
    var groups = emptyList<Int>()
        set(value) {
            if (value == field) return
            field = value
            bands = if (value.isEmpty()) listOf(every) else value.map(byChannel::get)
            labels = value.map { context.getString(R.string.channel, it) }
            contentDescription = labels.joinToString().ifEmpty { null }
            onColors()
            invalidate()
        }

    private val every = WristbandModel()
    private val byChannel = List(32) { WristbandModel() }
    private var bands = listOf(every)
    private var labels = emptyList<String>()
    private var inks = emptyList<Int>()
    private var stable = Rgb.BLACK to Rgb.BLACK
    private var toolbarBottom = 0
    private var titleTop = 0
    private var panelTop = 0
    private val dp = resources.displayMetrics.density
    private val glow = glowBitmap()
    private val glowPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val grainPaint = Paint().apply {
        shader = BitmapShader(grainBitmap(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
            setLocalMatrix(Matrix().apply { setScale(3f, 3f) })
        }
        alpha = 30
    }
    private val edgePaint = Paint()
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        val archivo = ResourcesCompat.getFont(context, R.font.archivo)
        typeface = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Typeface.create(archivo, 600, false) else Typeface.create(archivo, Typeface.BOLD)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14f, resources.displayMetrics)
    }
    private val dst = RectF()
    private var glowColor = 0

    fun receive(commands: List<Command>) {
        val now = SystemClock.uptimeMillis()
        for (command in commands) {
            val group = (command as? SingleColorExt)?.group ?: 0
            every.receive(command, now)
            byChannel.forEachIndexed { i, band -> if (group == 0 || group == i) band.receive(command, now) }
        }
        onColors()
        postInvalidateOnAnimation()
    }

    /** What lies over the field: the LEDs keep clear of it, and the toolbar and the title each stay on one wristband. */
    fun place(toolbarBottom: Int, titleTop: Int, panelTop: Int) {
        this.toolbarBottom = toolbarBottom
        this.titleTop = titleTop
        this.panelTop = panelTop
        invalidate()
    }

    private fun onColors() {
        inks = bands.map { Ramp.of(it.background).onField }
        val now = bands.last().background to bands.first().background
        if (now == stable) return
        stable = now
        onStableColor?.invoke(now.first, now.second)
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
        if (groups.isEmpty()) {
            drawBand(canvas, every, now, 0.42f * if (panelTop > 0) panelTop else height, width * 0.21f)
        } else {
            val tall = maxOf((titleTop - toolbarBottom).toFloat() / bands.size, MIN_ROW * dp)
            bands.forEachIndexed { i, band ->
                val top = toolbarBottom + i * tall
                canvas.save()
                canvas.clipRect(0f, if (i == 0) 0f else top, width.toFloat(), if (i == bands.lastIndex) height.toFloat() else top + tall)
                drawBand(canvas, band, now, top + tall / 2, minOf(width * 0.21f, tall * 0.6f))
                labelPaint.color = inks[i]
                canvas.drawText(labels[i], 24 * dp, top + minOf(24 * dp, tall / 2 + labelPaint.textSize * 0.35f), labelPaint)
                canvas.restore()
            }
        }
        canvas.drawPaint(grainPaint)
        canvas.drawPaint(edgePaint)
        if (bands.any { it.isChanging(now) }) postInvalidateOnAnimation()
    }

    /** Its LEDs are at height [y], glowing [r] around. */
    private fun drawBand(canvas: Canvas, band: WristbandModel, now: Long, y: Float, r: Float) {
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
            for (x in LED_X) {
                dst.set(width * x - r, y - r, width * x + r, y + r)
                canvas.drawBitmap(glow, null, dst, glowPaint)
            }
        }
    }

    private fun animationsOn() = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()

    private companion object {
        /** Four LEDs in a row, as on the X4 board firmware 0x02 drives. */
        val LED_X = floatArrayOf(0.24f, 0.413f, 0.587f, 0.76f)

        /** Least height of a wristband among others, in dp. */
        const val MIN_ROW = 28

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
