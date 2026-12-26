package `in`.lkev.irsender

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.SystemClock
import android.text.method.ScrollingMovementMethod
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.edit
import androidx.core.view.MenuItemCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import `in`.lkev.pixmob.Chance
import `in`.lkev.pixmob.Effect
import `in`.lkev.pixmob.PixMobCodec
import `in`.lkev.pixmob.Rgb
import `in`.lkev.pixmob.Time

/**
 * Light by hand. Simple: a color holds in one tap, Flash, Hold, Off, effects on their chips.
 * Advanced: color, envelope, group, effects with tempo, the technical tools and the log.
 * Rec, in the bar, records either over the song playing.
 */
class ManualPage(private val root: View, private val controller: ShowController, onSettings: () -> Unit, onMessage: (String) -> Unit) {
    val toolbar: MaterialToolbar = root.findViewById(R.id.manualToolbar)
    private val prefs = root.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val simple: View = root.findViewById(R.id.manualSimple)
    private val advanced: View = root.findViewById(R.id.manualAdvanced)
    private val simpleEffects: ChipGroup = root.findViewById(R.id.simpleEffects)
    private val simpleChips = mutableMapOf<Int, Effect>()
    private var syncing = false
    private val context = root.context
    private val dp = context.resources.displayMetrics.density
    private val status: TextView = root.findViewById(R.id.emitterStatus)
    private val preview: View = root.findViewById(R.id.colorPreview)
    private val hex: TextView = root.findViewById(R.id.colorHex)
    private val channels: List<Slider> = listOf(R.id.seekRed, R.id.seekGreen, R.id.seekBlue).map { root.findViewById(it) }
    private val bpmSeek: Slider = root.findViewById(R.id.bpmSeek)
    private val bpmLabel: TextView = root.findViewById(R.id.bpmLabel)
    private val log: TextView = root.findViewById(R.id.logTextView)
    private val taps = ArrayDeque<Long>()

    private val color get() = Rgb(channels[0].value.toInt() shl 2, channels[1].value.toInt() shl 2, channels[2].value.toInt() shl 2)

    init {
        toolbar.setOnMenuItemClickListener {
            if (it.itemId == R.id.actionRec) controller.toggleRec() else onSettings()
            true
        }
        root.findViewById<MaterialButtonToggleGroup>(R.id.manualMode).apply {
            val isAdvanced = prefs.getBoolean(PREF_ADVANCED, false)
            check(if (isAdvanced) R.id.modeAdvanced else R.id.modeSimple)
            showMode(isAdvanced)
            addOnButtonCheckedListener { _, id, checked ->
                if (!checked) return@addOnButtonCheckedListener
                val toAdvanced = id == R.id.modeAdvanced
                prefs.edit { putBoolean(PREF_ADVANCED, toAdvanced) }
                showMode(toAdvanced)
            }
        }
        setupSimple()
        log.movementMethod = ScrollingMovementMethod()
        showStatus()

        val touch = object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}
            override fun onStopTrackingTouch(slider: Slider) = useColor()
        }
        channels.forEach {
            it.addOnChangeListener { _, _, _ -> showColor() }
            it.addOnSliderTouchListener(touch)
        }
        val presets: LinearLayout = root.findViewById(R.id.presets)
        val size = (40 * dp).toInt()
        for (preset in ShowController.PRESETS.map(Rgb::hex)) {
            presets.addView(View(context).apply {
                setBackgroundResource(R.drawable.swatch)
                backgroundTintList = ColorStateList.valueOf(Color.rgb(preset.r, preset.g, preset.b))
                contentDescription = preset.toString()
                layoutParams = LinearLayout.LayoutParams(size, size).apply { marginEnd = (12 * dp).toInt() }
                setOnClickListener {
                    setColor(preset)
                    useColor()
                }
            })
        }
        setColor(controller.color)

        dropdown(R.id.attackInput, Time.entries, controller.attack) { controller.attack = it }
        dropdown(R.id.sustainInput, Time.entries, controller.sustain) { controller.sustain = it }
        dropdown(R.id.releaseInput, Time.entries, controller.release) { controller.release = it }
        dropdown(R.id.chanceInput, Chance.entries, controller.chance) { controller.chance = it }
        root.findViewById<TextInputEditText>(R.id.groupInput).apply {
            setText(controller.group.toString())
            doAfterTextChanged { controller.group = it.toString().toIntOrNull()?.coerceIn(0, 31) ?: 0 }
        }
        button(R.id.flashButton) { controller.flash() }
        button(R.id.holdButton) { controller.hold() }
        button(R.id.offButton) { controller.off() }

        val effects: ChipGroup = root.findViewById(R.id.effectChips)
        for (fx in Effect.entries) {
            effects.addView(Chip(context).apply {
                id = View.generateViewId()
                text = fx.toString()
                isCheckable = true
                isChecked = fx == controller.effect
                setOnCheckedChangeListener { _, checked ->
                    if (checked) {
                        controller.effect = fx
                        controller.restartEffectIfOn()
                    }
                }
            }, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        bpmSeek.value = controller.bpm.toFloat()
        bpmSeek.addOnChangeListener { _, value, _ -> bpmLabel.text = context.getString(R.string.bpm, value.toInt()) }
        bpmSeek.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}
            override fun onStopTrackingTouch(slider: Slider) = useBpm()
        })
        bpmLabel.text = context.getString(R.string.bpm, controller.bpm)
        button(R.id.tapButton) { tap() }
        button(R.id.playEffectButton) { controller.playEffect() }
        button(R.id.stopEffectButton) { controller.stopEffect() }

        button(R.id.firmwareButton) { controller.scanFirmware { status.text = it } }
        button(R.id.groupScanButton) { controller.scanGroups { status.text = it } }
        button(R.id.stopAllButton) {
            controller.stopAll()
            showStatus()
        }

        val input: TextInputEditText = root.findViewById(R.id.decInput)
        button(R.id.sendDecButton) {
            parse(input.text.toString(), onMessage)?.let(controller.sender::sendRaw)
        }
        button(R.id.decodeButton) {
            val pattern = parse(input.text.toString(), onMessage) ?: return@button
            val commands = PixMobCodec.decodeAll(pattern)
            if (commands.isEmpty()) log("No valid PixMob frame") else commands.forEach { log("= $it") }
        }
        button(R.id.clearLogButton) { log.text = "" }
    }

    /** Rec and the effect playing, as the show changes. */
    fun update() {
        val recording = controller.recording != null
        toolbar.menu.findItem(R.id.actionRec)?.apply {
            setTitle(if (recording) R.string.rec_stop else R.string.rec)
            setIcon(if (recording) R.drawable.ic_stop else R.drawable.ic_fiber_manual_record)
            MenuItemCompat.setIconTintList(this, ColorStateList.valueOf(REC_RED))
        }
        syncing = true
        val playing = simpleChips.entries.firstOrNull { it.value == controller.effect }?.key
        if (controller.effectOn && playing != null) simpleEffects.check(playing) else simpleEffects.clearCheck()
        syncing = false
    }

    fun log(message: String) {
        log.append(message + "\n")
        if (log.lineCount > MAX_LOG_LINES) log.text = log.text.lines().takeLast(MAX_LOG_LINES / 2).joinToString("\n")
        log.post {
            val overflow = (log.layout?.getLineTop(log.lineCount) ?: 0) - log.height + log.totalPaddingTop + log.totalPaddingBottom
            log.scrollTo(0, overflow.coerceAtLeast(0))
        }
    }

    fun apply(r: Ramp) = root.setBackgroundColor(r.ground)

    private fun showMode(isAdvanced: Boolean) {
        simple.isVisible = !isAdvanced
        advanced.isVisible = isAdvanced
        // a color picked in Simple shows on the sliders
        if (isAdvanced) setColor(controller.color)
    }

    private fun setupSimple() {
        val grid: GridLayout = root.findViewById(R.id.simplePresets)
        val size = (56 * dp).toInt()
        for (preset in ShowController.PRESETS.map(Rgb::hex)) {
            grid.addView(View(context).apply {
                setBackgroundResource(R.drawable.swatch)
                backgroundTintList = ColorStateList.valueOf(Color.rgb(preset.r, preset.g, preset.b))
                contentDescription = preset.toString()
                layoutParams = GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED),
                    GridLayout.spec(GridLayout.UNDEFINED, 1f),
                ).apply {
                    width = size
                    height = size
                    setGravity(Gravity.CENTER)
                    bottomMargin = (16 * dp).toInt()
                }
                setOnClickListener {
                    controller.color = preset
                    if (controller.effectOn) controller.restartEffectIfOn() else controller.hold()
                }
            })
        }
        button(R.id.simpleFlash) { controller.flash() }
        button(R.id.simpleHold) { controller.hold() }
        button(R.id.simpleOff) {
            controller.off()
            update()
        }
        for (fx in Effect.entries) {
            val chip = Chip(context).apply {
                id = View.generateViewId()
                text = fx.toString()
                isCheckable = true
                isCheckedIconVisible = false
            }
            simpleChips[chip.id] = fx
            simpleEffects.addView(chip, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        simpleEffects.setOnCheckedStateChangeListener { _, ids ->
            if (syncing) return@setOnCheckedStateChangeListener
            val fx = ids.firstOrNull()?.let(simpleChips::get)
            if (fx != null) controller.playEffect(fx) else controller.stopEffect()
        }
    }

    private fun showStatus() {
        val sender = controller.sender
        status.text = if (sender.hasEmitter) context.getString(R.string.emitter_ok, sender.carrierRanges) else context.getString(R.string.no_emitter)
    }

    private fun setColor(c: Rgb) {
        channels[0].value = (c.r shr 2).toFloat()
        channels[1].value = (c.g shr 2).toFloat()
        channels[2].value = (c.b shr 2).toFloat()
        showColor()
    }

    private fun showColor() {
        val c = color
        preview.backgroundTintList = ColorStateList.valueOf(Color.rgb(c.r, c.g, c.b))
        hex.text = c.toString()
    }

    private fun useColor() {
        controller.color = color
        controller.restartEffectIfOn()
    }

    private fun useBpm() {
        controller.bpm = bpmSeek.value.toInt()
        controller.restartEffectIfOn()
    }

    /** Average of the last taps; a restart also puts the beat on the last tap. */
    private fun tap() {
        val now = SystemClock.elapsedRealtime()
        if (taps.isNotEmpty() && now - taps.last() > 2000) taps.clear()
        taps.addLast(now)
        if (taps.size > 5) taps.removeFirst()
        if (taps.size < 2) return
        val beatMs = (taps.last() - taps.first()) / (taps.size - 1)
        bpmSeek.value = (60_000 / beatMs).toInt().coerceIn(MIN_BPM, MAX_BPM).toFloat()
        useBpm()
    }

    private fun <T> dropdown(id: Int, values: List<T>, initial: T, onPick: (T) -> Unit) {
        root.findViewById<MaterialAutoCompleteTextView>(id).apply {
            setSimpleItems(values.map { it.toString() }.toTypedArray())
            setText(initial.toString(), false)
            setOnItemClickListener { _, _, position, _ -> onPick(values[position]) }
        }
    }

    private fun button(id: Int, action: () -> Unit) {
        root.findViewById<MaterialButton>(id).setOnClickListener { action() }
    }

    private fun parse(input: String, onMessage: (String) -> Unit): IntArray? = try {
        parseDecPattern(input)
    } catch (e: IllegalArgumentException) {
        onMessage(e.localizedMessage ?: e.toString())
        null
    }

    private fun parseDecPattern(input: String): IntArray {
        val tokens = input
            .replace("\n", " ")
            .replace(",", " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
        if (tokens.isEmpty()) throw IllegalArgumentException("No numbers provided")
        if (tokens.size > 4096) throw IllegalArgumentException("Pattern too long")

        val values = ArrayList<Int>(tokens.size)
        for (t in tokens) {
            val n = try { t.toLong() } catch (_: NumberFormatException) { throw IllegalArgumentException("Invalid number: $t") }
            if (n <= 0) throw IllegalArgumentException("Durations must be > 0: $t")
            // Limitiamo a un range ragionevole per evitare overflow int e valori assurdi
            values.add(n.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        }
        // patterns start and end with a mark; a trailing space carries nothing
        if (values.size % 2 == 0) values.removeAt(values.lastIndex)
        if (values.isEmpty()) throw IllegalArgumentException("Pattern is empty")
        return values.toIntArray()
    }

    private companion object {
        const val MIN_BPM = 40
        const val MAX_BPM = 240
        const val MAX_LOG_LINES = 400
        const val PREFS = "manual"
        const val PREF_ADVANCED = "advanced"

        /** Recording state, on top of the world's palette. */
        val REC_RED = Color.rgb(0xFF, 0x6E, 0x5C)
    }
}
