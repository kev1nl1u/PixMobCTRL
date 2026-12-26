package `in`.lkev.pixmob

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PixMobCodecTest {
    private fun String.toBits() = map { it - '0' }.toIntArray()

    @Test
    fun encodesLikeReference() {
        for ((bits, command) in GOLDEN) assertEquals(command.toString(), bits, command.bits().joinToString(""))
    }

    @Test
    fun decodesReferenceBits() {
        for ((bits, command) in GOLDEN) assertEquals(command, PixMobCodec.decodeBits(bits.toBits()))
    }

    @Test
    fun decodesSkewedCaptures() {
        for ((durations, command) in CAPTURES) assertEquals(command, PixMobCodec.decodeTimings(durations))
    }

    @Test
    fun documentationExample() {
        // docs/ir_protocol.md: Display Single Color rgb(0, 252, 192)
        assertEquals("1010110101000010001100100100001000101101", SingleColor(Rgb(0, 252, 192)).bits().joinToString(""))
    }

    @Test
    fun higherPowerDumpRoundTrips() {
        // raw patterns of the first app version
        val dumps = listOf(
            intArrayOf(1388, 1388, 694, 694, 1388, 1388, 694, 694, 694, 694, 694, 1388, 694, 1388, 694, 2082, 1388, 694, 694, 2776, 694, 694, 694, 2082, 694, 1388, 694, 2776, 694, 1388, 694, 2776, 694, 1388, 694, 2776, 694),
            intArrayOf(1388, 1388, 694, 2082, 694, 694, 694, 694, 694, 694, 694, 1388, 694, 694, 694, 1388, 1388, 694, 694, 1388, 694, 694, 694, 694, 694, 694, 694, 2082, 694, 2082, 694, 1388, 1388, 1388, 694, 2776, 694, 1388, 694, 2776, 694),
            intArrayOf(1388, 2776, 694, 694, 694, 694, 694, 694, 694, 694, 694, 1388, 694, 2776, 694, 2082, 1388, 1388, 694, 1388, 694, 2776, 694, 2776, 694, 694, 694, 694, 694, 694, 694, 2776, 694, 1388, 694, 2776, 694),
            intArrayOf(1388, 694, 1388, 1388, 694, 694, 694, 694, 694, 694, 694, 1388, 1388, 1388, 1388, 694, 694, 1388, 1388, 694, 694, 694, 694, 2082, 694, 2776, 694),
        )
        val expected = listOf(
            SetColor(Rgb(176, 204, 160), profile = 0),
            SetColor(Rgb(16, 12, 160), profile = 1),
            SetColor(Rgb(252, 0, 0), profile = 2),
            SetConfig(0, 2, attack = Time.T32, sustain = Time.T960, release = Time.T32, onStart = true, gstEnable = true),
        )
        dumps.zip(expected).forEach { (raw, command) ->
            assertEquals(command, PixMobCodec.decodeTimings(raw))
            assertArrayEquals(raw, command.timings())
        }
    }

    @Test
    fun profileColorExtMatchesCaptures() {
        // frequent at Coldplay: random profile 0..15, 96ms envelope, 32% chance
        val payload = intArrayOf(0x80, 0, 0x02, 0x30, 0x17, 0x12, 0x04, 0x00, 0x00)
        val command = Command.fromPayload(payload)
        val expected = ProfileColorExt(0, 15, random = true, attack = Time.T96, sustain = Time.T96, release = Time.T96, chance = Chance.P32)
        assertEquals(expected, command)
        assertArrayEquals(payload, command.payload())
    }

    @Test
    fun unknownFramesRoundTrip() {
        val command = Command.fromPayload(intArrayOf(0x80, 0, 0x2E, 0x27, 0x0D, 0x00))
        assertTrue(command is Unknown)
        assertEquals(command, PixMobCodec.decodeBits(command.bits()))
    }

    @Test
    fun rejectsBadChecksum() {
        val bits = SetGlobalSustain(GlobalSustain.G960).bits()
        bits[5] = 1 - bits[5]
        assertThrows(IllegalArgumentException::class.java) { PixMobCodec.decodeBits(bits) }
    }

    @Test
    fun decodeAllSplitsRecordings() {
        val first = SetColor(Rgb(252, 0, 0), profile = 2)
        val second = SetGlobalSustain(GlobalSustain.G960)
        // start marker "1000000000", as sent by PixMob's transmitters
        val recording = intArrayOf(694, 6250) + first.timings() + intArrayOf(25_000) + second.timings()
        assertEquals(listOf(first, second), PixMobCodec.decodeAll(recording))
    }

    @Test
    fun chunksFitConsumerIrManager() {
        val commands = Programs.factoryReset()
        val chunks = IrPattern.chunks(IrPattern.frames(commands, repeats = 3))
        assertTrue(chunks.size > 1)
        for (chunk in chunks) {
            assertTrue(chunk.sum() <= IrPattern.MAX_TOTAL_US)
            assertTrue(chunk.size <= IrPattern.MAX_ENTRIES)
            assertTrue(chunk.size % 2 == 1)
            assertTrue(chunk.all { it > 0 })
        }
        val sent = chunks.flatMap { PixMobCodec.decodeAll(it) }.map { it.payload().toList() }
        assertEquals(commands.flatMap { c -> List(3) { c.payload().toList() } }, sent)
    }

    @Test
    fun programsRoundTrip() {
        val commands = Programs.factoryReset() + Programs.off(8) + Programs.hold(Rgb(0, 252, 252), 8, Time.T960) + Programs.background(Rgb(252, 0, 0), 3)
        for (command in commands) assertEquals(command, PixMobCodec.decodeBits(command.bits()))
    }

    @Test
    fun effectsRoundTrip() {
        for (effect in Effect.entries) for (stepMs in listOf(120, 500, 1500)) for (step in 0..12) {
            val command = effect.frame(step, stepMs, Rgb(252, 64, 160), group = 8, random = Random(step))
            assertEquals(command, PixMobCodec.decodeBits(command.bits()))
        }
        assertEquals(12, (0..11).map { hue(it * 30) }.toSet().size)
        assertEquals(Rgb(252, 0, 0), hue(360))
    }

    @Test
    fun parsesSpecMaps() {
        val config = mapOf(
            "type" to "setConfig", "profiles" to listOf(0.0, 2.0), "attack" to 32.0, "sustain" to 1000.0,
            "release" to 32.0, "onStart" to true, "gstEnable" to true,
        )
        assertEquals(
            SetConfig(0, 2, attack = Time.T32, sustain = Time.T960, release = Time.T32, onStart = true, gstEnable = true),
            CommandSpec.fromMap(config),
        )
        assertEquals(
            SetColor(Rgb(252, 64, 160), profile = 3, skipDisplay = true),
            CommandSpec.fromMap(mapOf("type" to "setColor", "color" to "#FC40A0", "profile" to 3.0, "skipDisplay" to true)),
        )
        assertEquals(SetGlobalSustain(GlobalSustain.G960), CommandSpec.fromMap(mapOf("type" to "setGlobalSustain", "ms" to 960.0)))
    }
}
