package `in`.lkev.pixmob

/**
 * PixMob IR command, as documented by jamesw343/PixMob_IR from the NY8A054E firmware.
 *
 * Payload: `[0x80, checksum, header, body...]`, 6 or 9 bytes. From the header on only the lower
 * 6 bits of each byte are used. Colors travel in G, R, B order, 6 bits per channel.
 */
sealed class Command {
    abstract val gstEnable: Boolean

    /** Decoded bytes; the checksum at index 1 is filled in by [PixMobCodec.encode]. */
    abstract fun payload(): IntArray

    fun bits() = PixMobCodec.bits(payload())

    fun timings(bitUs: Int = PixMobCodec.BIT_US) = PixMobCodec.timings(bits(), bitUs)

    companion object {
        fun fromPayload(p: IntArray): Command {
            require(p.size == 6 || p.size == 9) { "Invalid frame length: ${p.size} bytes" }
            return runCatching { parse(p) }.getOrNull() ?: Unknown(p)
        }

        private fun parse(p: IntArray): Command? {
            val h = p[2]
            if (h and 0x20 != 0) return null
            val onStart = h and 1 != 0
            val gst = h and 0x10 != 0
            val type = (h shr 1) and 7
            val long = p.size == 9
            return when {
                type == 0 && !long -> SingleColor(p.color(3), onStart, gst)
                type == 0 -> SingleColorExt(
                    p.color(3),
                    attack = Time.entries[(p[6] shr 3) and 7],
                    sustain = Time.entries[p[7] and 7],
                    release = Time.entries[(p[7] shr 3) and 7],
                    chance = Chance.entries[p[6] and 7],
                    group = p[8] and 0x1F,
                    repeat = p[8] and 0x20 != 0,
                    onStart = onStart,
                    gstEnable = gst,
                )
                type == 2 && long && !onStart -> TwoColors(p.color(3), p.color(6), gst)
                type == 1 && !long -> SetConfig(
                    profileLo = p.profileLo(),
                    profileHi = p.profileHi(),
                    random = p[4] and 4 != 0,
                    attack = Time.entries[(p[4] shr 3) and 7],
                    sustain = Time.entries[p[5] and 7],
                    release = Time.entries[(p[5] shr 3) and 7],
                    onStart = onStart,
                    gstEnable = gst,
                )
                type == 1 && p[6] and 0x38 == 0 && p[7] == 0 && p[8] and 0x20 == 0 -> ProfileColorExt(
                    profileLo = p.profileLo(),
                    profileHi = p.profileHi(),
                    random = p[4] and 4 != 0,
                    attack = Time.entries[(p[4] shr 3) and 7],
                    sustain = Time.entries[p[5] and 7],
                    release = Time.entries[(p[5] shr 3) and 7],
                    chance = Chance.entries[p[6] and 7],
                    group = p[8] and 0x1F,
                    onStart = onStart,
                    gstEnable = gst,
                )
                type == 7 && long && onStart -> parseAction(p, gst)
                else -> null
            }
        }

        private fun parseAction(p: IntArray, gst: Boolean): Command? {
            val group = p[8] and 0x1F
            val skip = p[6] and 0x20 != 0
            return when (p[7] and 0x1F) {
                0 -> SetColor(p.color(3), p[6] and 0xF, p[6] and 0x10 != 0, skip, group, gst)
                1 -> SetGroupSel(p[5] and 7, p.compactColor(), skip, group, gst)
                2 -> SetGroupId(p[5] and 7, p[6] and 0x1F, p.compactColor(), skip, group, gst)
                7 -> SetRepeatDelay(Time.entries[p[6] and 7], group, gst)
                8 -> SetRepeatCount((p[5] and 0x3F) or ((p[6] and 3) shl 6), group, gst)
                9 -> SetGlobalSustain(GlobalSustain.entries[p[4] and 7], group, gst)
                12 -> if (p[5] == 1) IdentifyFirmware(p[6], p.compactColor(), group, gst) else null
                15 -> Reset(p[6] and 0x20 != 0, group, gst)
                else -> null
            }
        }
    }
}

/** Brief flash: no attack, 32ms release, sustain from gst or 384ms. */
data class SingleColor(
    val color: Rgb,
    val onStart: Boolean = false,
    override val gstEnable: Boolean = false,
) : Command() {
    override fun payload() = IntArray(6).also {
        it[0] = MAGIC
        it[2] = header(0, onStart, gstEnable)
        it.putColor(3, color)
    }
}

/** Color with envelope, chance and target group. [Time.T0] release keeps the color on as background. */
data class SingleColorExt(
    val color: Rgb,
    val attack: Time = Time.T480,
    val sustain: Time = Time.T480,
    val release: Time = Time.T480,
    val chance: Chance = Chance.P100,
    val group: Int = 0,
    val repeat: Boolean = false,
    val onStart: Boolean = false,
    override val gstEnable: Boolean = false,
) : Command() {
    init {
        checkGroup(group)
    }

    override fun payload() = IntArray(9).also {
        it[0] = MAGIC
        it[2] = header(0, onStart, gstEnable)
        it.putColor(3, color)
        it[6] = (attack.ordinal shl 3) or chance.ordinal
        it[7] = (release.ordinal shl 3) or sustain.ordinal
        it[8] = (if (repeat) 0x20 else 0) or group
    }
}

/** [first] for ~25ms, then [second] with 32ms attack/release. */
data class TwoColors(
    val first: Rgb,
    val second: Rgb,
    override val gstEnable: Boolean = false,
) : Command() {
    override fun payload() = IntArray(9).also {
        it[0] = MAGIC
        it[2] = header(2, false, gstEnable)
        it.putColor(3, first)
        it.putColor(6, second)
    }
}

/** Cycles EEPROM profiles [profileLo]..[profileHi]; with [onStart] it is saved and replayed at power-on. */
data class SetConfig(
    val profileLo: Int,
    val profileHi: Int,
    val random: Boolean = false,
    val attack: Time = Time.T480,
    val sustain: Time = Time.T480,
    val release: Time = Time.T480,
    val onStart: Boolean = false,
    override val gstEnable: Boolean = false,
) : Command() {
    init {
        checkProfile(profileLo)
        checkProfile(profileHi)
    }

    override fun payload() = IntArray(6).also {
        it[0] = MAGIC
        it[2] = header(1, onStart, gstEnable)
        it.putProfiles(profileLo, profileHi, random, attack)
        it[5] = (release.ordinal shl 3) or sustain.ordinal
    }
}

/**
 * Undocumented 9-byte type 001, frequent in public show captures. Layout inferred from those
 * captures and not verified on hardware: [SetConfig] fields plus chance and target group.
 */
data class ProfileColorExt(
    val profileLo: Int,
    val profileHi: Int,
    val random: Boolean = false,
    val attack: Time = Time.T480,
    val sustain: Time = Time.T480,
    val release: Time = Time.T480,
    val chance: Chance = Chance.P100,
    val group: Int = 0,
    val onStart: Boolean = false,
    override val gstEnable: Boolean = false,
) : Command() {
    init {
        checkProfile(profileLo)
        checkProfile(profileHi)
        checkGroup(group)
    }

    override fun payload() = IntArray(9).also {
        it[0] = MAGIC
        it[2] = header(1, onStart, gstEnable)
        it.putProfiles(profileLo, profileHi, random, attack)
        it[5] = (release.ordinal shl 3) or sustain.ordinal
        it[6] = chance.ordinal
        it[8] = group
    }
}

/** Commands with header type 111: on-start flag always set, action id in byte 7. */
sealed class ActionCommand(private val action: Int) : Command() {
    abstract val group: Int

    protected fun frame() = IntArray(9).also {
        it[0] = MAGIC
        it[2] = header(7, true, gstEnable)
        it[7] = action
        it[8] = group
    }
}

/** Saves [color] into EEPROM profile [profile] (0..15), or as background color. */
data class SetColor(
    val color: Rgb,
    val profile: Int = 0,
    val background: Boolean = false,
    val skipDisplay: Boolean = false,
    override val group: Int = 0,
    override val gstEnable: Boolean = false,
) : ActionCommand(0) {
    init {
        checkProfile(profile)
        checkGroup(group)
    }

    override fun payload() = frame().also {
        it.putColor(3, color)
        it[6] = (if (skipDisplay) 0x20 else 0) or (if (background) 0x10 else 0) or profile
    }
}

/** Makes the wristband use group id slot [sel] (0..7). [color] flashes as acknowledgement. */
data class SetGroupSel(
    val sel: Int,
    val color: Rgb = Rgb.BLACK,
    val skipDisplay: Boolean = false,
    override val group: Int = 0,
    override val gstEnable: Boolean = false,
) : ActionCommand(1) {
    init {
        checkSel(sel)
        checkGroup(group)
    }

    override fun payload() = frame().also {
        it.putCompactColor(color)
        it[5] = sel
        it[6] = if (skipDisplay) 0x20 else 0
    }
}

/** Writes [newId] (1..31) into group id slot [sel]. The active id changes only after [SetGroupSel]. */
data class SetGroupId(
    val sel: Int,
    val newId: Int,
    val color: Rgb = Rgb.BLACK,
    val skipDisplay: Boolean = false,
    override val group: Int = 0,
    override val gstEnable: Boolean = false,
) : ActionCommand(2) {
    init {
        checkSel(sel)
        require(newId in 1..31) { "Group id must be 1..31: $newId" }
        checkGroup(group)
    }

    override fun payload() = frame().also {
        it.putCompactColor(color)
        it[5] = sel
        it[6] = (if (skipDisplay) 0x20 else 0) or newId
    }
}

data class SetRepeatDelay(
    val delay: Time,
    override val group: Int = 0,
    override val gstEnable: Boolean = false,
) : ActionCommand(7) {
    init {
        checkGroup(group)
    }

    override fun payload() = frame().also { it[6] = delay.ordinal }
}

data class SetRepeatCount(
    val count: Int,
    override val group: Int = 0,
    override val gstEnable: Boolean = false,
) : ActionCommand(8) {
    init {
        require(count in 0..255) { "Repeat count must be 0..255: $count" }
        checkGroup(group)
    }

    override fun payload() = frame().also {
        it[5] = count and 0x3F
        it[6] = count shr 6
    }
}

/** Sets MCU:gst. Lives in RAM: back to 480ms at every power-on. */
data class SetGlobalSustain(
    val sustain: GlobalSustain,
    override val group: Int = 0,
    override val gstEnable: Boolean = false,
) : ActionCommand(9) {
    init {
        checkGroup(group)
    }

    override fun payload() = frame().also { it[4] = sustain.ordinal }
}

/** Shows [color] only on wristbands running firmware [version]. */
data class IdentifyFirmware(
    val version: Int,
    val color: Rgb = Rgb(255, 0, 255),
    override val group: Int = 0,
    override val gstEnable: Boolean = false,
) : ActionCommand(12) {
    init {
        require(version in 0..63) { "Firmware version must be 0..63: $version" }
        checkGroup(group)
    }

    override fun payload() = frame().also {
        it.putCompactColor(color)
        it[5] = 1
        it[6] = version
    }
}

/** LEDs off, effects cleared. Unless [keepGlobals], also clears background, repeat settings and gst. */
data class Reset(
    val keepGlobals: Boolean = false,
    override val group: Int = 0,
    override val gstEnable: Boolean = false,
) : ActionCommand(15) {
    init {
        checkGroup(group)
    }

    override fun payload() = frame().also { it[6] = if (keepGlobals) 0x20 else 0 }
}

/** Valid frame that matches no known command. */
class Unknown(private val bytes: IntArray) : Command() {
    override val gstEnable get() = bytes[2] and 0x10 != 0

    override fun payload() = bytes.copyOf()

    override fun equals(other: Any?) = other is Unknown && other.bytes.contentEquals(bytes)

    override fun hashCode() = bytes.contentHashCode()

    override fun toString() = "Unknown(${bytes.joinToString(" ") { "%02X".format(it) }})"
}

private const val MAGIC = 0x80

private fun header(type: Int, onStart: Boolean, gstEnable: Boolean) =
    (if (gstEnable) 0x10 else 0) or (type shl 1) or (if (onStart) 1 else 0)

private fun IntArray.putColor(at: Int, c: Rgb) {
    this[at] = c.g shr 2
    this[at + 1] = c.r shr 2
    this[at + 2] = c.b shr 2
}

private fun IntArray.color(at: Int) = Rgb(this[at + 1] shl 2, this[at] shl 2, this[at + 2] shl 2)

/** 4 bits per channel, packed into bytes 3 and 4. */
private fun IntArray.putCompactColor(c: Rgb) {
    this[3] = (((c.r shr 4) and 3) shl 4) or (c.g shr 4)
    this[4] = ((c.b shr 4) shl 2) or (c.r shr 6)
}

private fun IntArray.compactColor() = Rgb(
    r = (((this[3] shr 4) and 3) or ((this[4] and 3) shl 2)) shl 4,
    g = (this[3] and 0xF) shl 4,
    b = ((this[4] shr 2) and 0xF) shl 4,
)

private fun IntArray.putProfiles(lo: Int, hi: Int, random: Boolean, attack: Time) {
    this[3] = lo or ((hi and 3) shl 4)
    this[4] = (hi shr 2) or (if (random) 4 else 0) or (attack.ordinal shl 3)
}

private fun IntArray.profileLo() = this[3] and 0xF

private fun IntArray.profileHi() = ((this[3] shr 4) and 3) or ((this[4] and 3) shl 2)

private fun checkGroup(group: Int) = require(group in 0..31) { "Group must be 0..31: $group" }

private fun checkProfile(profile: Int) = require(profile in 0..15) { "Profile must be 0..15: $profile" }

private fun checkSel(sel: Int) = require(sel in 0..7) { "Group slot must be 0..7: $sel" }

