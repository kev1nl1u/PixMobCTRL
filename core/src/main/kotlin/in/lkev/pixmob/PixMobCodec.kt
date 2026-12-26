package `in`.lkev.pixmob

import kotlin.math.roundToInt

/**
 * Line coding: each 6-bit byte after the magic goes through a 64-entry table to an 8-bit symbol,
 * the checksum is the table entry of bits 7..2 of the symbol sum. Bits go out LSB first, one
 * ~694µs slot each, 1 = 38 kHz carrier; leading and trailing zeros are dropped.
 */
object PixMobCodec {
    const val BIT_US = 694
    const val CARRIER_HZ = 38_000

    /** Slot length from PixMob's patent, for decoding captures. */
    const val BIT_US_EXACT = 694.44

    /** Longest zero run inside a frame is 4 slots. */
    private const val SPLIT_SLOTS = 6

    private val ENC = intArrayOf(
        0x21, 0x32, 0x54, 0x65, 0xa9, 0x9a, 0x6d, 0x29,
        0x56, 0x92, 0xa1, 0xb4, 0xb2, 0x84, 0x66, 0x2a,
        0x4c, 0x6a, 0xa6, 0x95, 0x62, 0x51, 0x42, 0x24,
        0x35, 0x46, 0x8a, 0xac, 0x8c, 0x6c, 0x2c, 0x4a,
        0x59, 0x86, 0xa4, 0xa2, 0x91, 0x64, 0x55, 0x44,
        0x22, 0x31, 0xb1, 0x52, 0x85, 0x96, 0xa5, 0x69,
        0x5a, 0x2d, 0x4d, 0x89, 0x45, 0x34, 0x61, 0x25,
        0x36, 0xad, 0x94, 0xaa, 0x8d, 0x49, 0x99, 0x26,
    )

    private val DEC = IntArray(256) { -1 }.also { dec -> ENC.forEachIndexed { i, e -> dec[e] = i } }

    /** Payload to on-air bytes, checksum included. */
    fun encode(payload: IntArray): IntArray {
        val out = payload.copyOf()
        var sum = 0
        for (i in 2 until out.size) {
            out[i] = ENC[payload[i] and 0x3F]
            sum += out[i]
        }
        out[1] = ENC[(sum shr 2) and 0x3F]
        return out
    }

    fun bits(payload: IntArray): IntArray {
        val bits = ArrayList<Int>(payload.size * 8)
        for (byte in encode(payload)) {
            for (i in 0 until 8) {
                val bit = (byte shr i) and 1
                if (bit == 1 || bits.isNotEmpty()) bits.add(bit)
            }
        }
        while (bits.last() == 0) bits.removeAt(bits.lastIndex)
        return bits.toIntArray()
    }

    /** Alternating mark/space durations in µs, starting and ending with a mark. */
    fun timings(bits: IntArray, bitUs: Int = BIT_US): IntArray {
        val out = ArrayList<Int>()
        var i = 0
        while (i < bits.size) {
            var j = i
            while (j < bits.size && bits[j] == bits[i]) j++
            out.add((j - i) * bitUs)
            i = j
        }
        return out.toIntArray()
    }

    fun decodeBits(bits: IntArray): Command {
        val start = bits.indexOf(1)
        require(start >= 0) { "No mark in frame" }
        val n = bits.lastIndexOf(1) - start + 1
        // the first mark is bit 7 of the magic byte
        val bytes = IntArray((n + 14) / 8)
        for (k in 0 until n) {
            if (bits[start + k] == 1) {
                val pos = k + 7
                bytes[pos / 8] = bytes[pos / 8] or (1 shl (pos % 8))
            }
        }
        require(bytes.size == 6 || bytes.size == 9) { "Invalid frame length: ${bytes.size} bytes" }
        val payload = IntArray(bytes.size)
        payload[0] = bytes[0]
        var sum = 0
        for (i in 2 until bytes.size) {
            payload[i] = DEC[bytes[i]]
            require(payload[i] >= 0) { "Invalid symbol %02X at byte %d".format(bytes[i], i) }
            sum += bytes[i]
        }
        val expected = ENC[(sum shr 2) and 0x3F]
        require(bytes[1] == expected) { "Checksum mismatch: expected %02X, got %02X".format(expected, bytes[1]) }
        return Command.fromPayload(payload)
    }

    /** Raw durations (mark first) to slots. Rounds mark+space pairs, which absorbs receiver skew. */
    fun toBits(durations: IntArray, bitUs: Double = BIT_US_EXACT): IntArray {
        val bits = ArrayList<Int>()
        for (i in durations.indices step 2) {
            val mark = durations[i]
            val marks = maxOf(1, (mark / bitUs).roundToInt())
            repeat(marks) { bits.add(1) }
            if (i + 1 < durations.size) {
                val spaces = maxOf(1, ((mark + durations[i + 1]) / bitUs).roundToInt() - marks)
                repeat(spaces) { bits.add(0) }
            }
        }
        return bits.toIntArray()
    }

    fun decodeTimings(durations: IntArray, bitUs: Double = BIT_US_EXACT) = decodeBits(toBits(durations, bitUs))

    /** Splits a raw recording at long gaps and decodes every valid frame. */
    fun decodeAll(durations: IntArray, bitUs: Double = BIT_US_EXACT): List<Command> {
        val frames = mutableListOf<IntArray>()
        var start = 0
        for (i in 1 until durations.size step 2) {
            if (durations[i] > SPLIT_SLOTS * bitUs) {
                frames.add(durations.copyOfRange(start, i))
                start = i + 1
            }
        }
        if (start < durations.size) frames.add(durations.copyOfRange(start, durations.size))
        return frames.mapNotNull { runCatching { decodeTimings(it, bitUs) }.getOrNull() }
    }
}
