package `in`.lkev.pixmob

import com.google.gson.GsonBuilder
import com.google.gson.ToNumberPolicy
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import kotlin.random.Random

class ShowTest {
    private val red = Rgb(252, 0, 0)
    private val blue = Rgb(0, 0, 252)
    private val white = Rgb(252, 252, 252)

    private fun player(vararg cues: Cue) = ShowPlayer(Show("Test", "", cues.toList()), Random(1))

    private fun ShowPlayer.at(ms: Long) = frames(ms, ms)

    @Test
    fun holdFadesInThenRefreshes() {
        val p = player(HoldCue(0, red, fadeMs = 960))
        assertEquals(List(2) { Programs.hold(red, fade = Time.T960) }, p.at(0))
        assertEquals(emptyList<Command>(), p.at(2459))
        assertEquals(listOf(Programs.hold(red)), p.at(2460))
        assertEquals(emptyList<Command>(), p.at(3959))
        assertEquals(listOf(Programs.hold(red)), p.at(3960))
    }

    @Test
    fun effectStepsFollowTheSong() {
        val cue = EffectCue(1000, Effect.POLICE, white, bpm = 120)
        val p = player(cue)
        assertEquals(emptyList<Command>(), p.at(0))
        assertEquals(Programs.off() + Effect.POLICE.frame(0, 250, white), p.at(1000))
        assertEquals(emptyList<Command>(), p.at(1249))
        assertEquals(listOf(Effect.POLICE.frame(1, 250, white)), p.at(1250))
        // a late tick skips to the current step
        assertEquals(listOf(Effect.POLICE.frame(3, 250, white)), p.at(1800))
        assertEquals(emptyList<Command>(), p.at(1999))
        assertEquals(listOf(Effect.POLICE.frame(4, 250, white)), p.at(2000))
    }

    @Test
    fun flashFadesBackIntoTheHold() {
        val flash = SingleColorExt(white, Time.T0, Time.T96, Time.T480)
        val p = player(HoldCue(0, red), FlashCue(2000, flash))
        p.at(0)
        assertEquals(listOf(Programs.hold(red)), p.at(1500))
        assertEquals(listOf(Programs.background(red), flash, flash), p.at(2000))
        assertEquals(emptyList<Command>(), p.at(2000))
        assertEquals(listOf(Programs.hold(red)), p.at(2576))
        assertEquals(emptyList<Command>(), p.at(4075))
        assertEquals(listOf(Programs.hold(red)), p.at(4076))
    }

    @Test
    fun holdRefreshWaitsForTheFlash() {
        val flash = SingleColorExt(white, Time.T0, Time.T96, Time.T480)
        val p = player(HoldCue(0, red), FlashCue(1400, flash))
        p.at(0)
        assertEquals(listOf(Programs.background(red), flash, flash), p.at(1400))
        // the refresh due at 1500 would cut the flash
        assertEquals(emptyList<Command>(), p.at(1500))
        assertEquals(emptyList<Command>(), p.at(1975))
        assertEquals(listOf(Programs.hold(red)), p.at(1976))
    }

    @Test
    fun confettiFlashesItsColorsInTurn() {
        val yellow = Rgb.hex("#CCAC00")
        val magenta = Rgb.hex("#CC0078")
        val p = player(EffectCue(1000, Effect.CONFETTI, white, bpm = 120, colors = listOf(yellow, magenta, white)))
        // two steps a beat at 120 BPM
        val colors = listOf(1000L, 1250L, 1500L, 1750L).map { (p.at(it).last() as SingleColorExt).color }
        assertEquals(listOf(yellow, magenta, white, yellow), colors)
    }

    @Test
    fun flashWithNothingRunningEndsDark() {
        val flash = SingleColorExt(white, Time.T0, Time.T96, Time.T480, group = 8)
        val p = player()
        p.at(0)
        p.live(FlashCue(100, flash))
        assertEquals(Programs.off(8) + flash + flash, p.at(100))
    }

    @Test
    fun seekTakesOverTheRunningCue() {
        val flash = SingleColorExt(white, Time.T0, Time.T96, Time.T480)
        val p = player(HoldCue(0, red, fadeMs = 960), FlashCue(5000, flash), HoldCue(10_000, blue, fadeMs = 2400))
        // starting mid-cue: no fade
        assertEquals(List(2) { Programs.hold(blue) }, p.frames(12_000, 0))
        // jitter back and forth fires nothing again
        assertEquals(emptyList<Command>(), p.frames(11_500, 20))
        assertEquals(emptyList<Command>(), p.frames(12_020, 40))
        // a seek back lands right on the flash
        assertEquals(List(2) { Programs.hold(red) } + listOf(Programs.background(red), flash, flash), p.frames(5000, 60))
        assertEquals(List(2) { Programs.hold(blue, fade = Time.T2400) }, p.frames(10_000, 80))
    }

    @Test
    fun liveCuesRunUntilTheNextShowCue() {
        val green = Rgb(0, 252, 0)
        val p = player(HoldCue(0, red), HoldCue(10_000, blue))
        p.at(0)
        p.live(HoldCue(3000, green))
        assertEquals(List(2) { Programs.hold(green) }, p.at(3000))
        assertEquals(List(2) { Programs.hold(blue) }, p.at(10_000))
    }

    @Test
    fun clearAfterDropsLaterCues() {
        val p = player(HoldCue(0, red), HoldCue(10_000, blue))
        p.at(0)
        p.clearAfter(5000)
        val frames = (1..60).flatMap { p.at(it * 200L) }
        assertTrue(frames.isNotEmpty() && frames.all { it == Programs.hold(red) })
    }

    @Test
    fun pausedSongKeepsTheHoldOn() {
        val p = player(HoldCue(0, red), EffectCue(1000, Effect.STROBE, white, 120))
        p.frames(0, 0)
        assertEquals(listOf(Programs.hold(red)), p.frames(null, 1500))
        assertEquals(emptyList<Command>(), p.frames(null, 2000))
        assertEquals(listOf(Programs.hold(red)), p.frames(null, 3000))
    }

    @Test
    fun setupGoesOutOnce() {
        val setColor = SetColor(red, profile = 2, skipDisplay = true)
        val p = ShowPlayer(Show("Test", "", emptyList(), listOf(setColor)))
        assertEquals(listOf(setColor, setColor), p.at(0))
        assertEquals(emptyList<Command>(), p.at(20_000))
    }

    @Test
    fun cueSpecsRoundTrip() {
        val cues = listOf(
            HoldCue(88_370, Rgb.hex("#CCAC00"), 960),
            HoldCue(0, Rgb.BLACK),
            HoldCue(1000, Rgb.BLACK, 3840, group = 8),
            EffectCue(2500, Effect.CONFETTI, white, 125),
            EffectCue(2600, Effect.CONFETTI, white, 125, colors = listOf(Rgb.hex("#CCAC00"), Rgb.hex("#CC0078"))),
            FlashCue(3000, SingleColorExt(white, Time.T0, Time.T192, Time.T960, Chance.P50, 3)),
            FlashCue(3500, SingleColorExt(red, Time.T0, Time.T96, Time.T480)),
            SendCue(4000, mapOf("type" to "setColor", "color" to "#FC0000", "profile" to 2, "skipDisplay" to true)),
        )
        for (cue in cues) assertEquals(cue, ShowSpec.cue(ShowSpec.toMap(cue)))
        assertEquals(mapOf("at" to "0:03.50", "type" to "flash", "color" to "#FC0000"), ShowSpec.toMap(cues[6]))
        assertEquals("1:28.37 hold color=#CCAC00 fade=960", cues[0].toString())
    }

    @Test
    fun parsesShows() {
        val show = ShowSpec.fromMap(
            mapOf(
                "title" to "Yellow", "artist" to "Coldplay", "bpm" to 87,
                "cues" to listOf(mapOf("at" to "0:33.4", "type" to "effect", "effect" to "Glow")),
            ),
        )
        assertEquals(EffectCue(33_400, Effect.GLOW, white, 87), show.cues.single())
        assertThrows(IllegalArgumentException::class.java) { ShowSpec.cue(mapOf("at" to 1, "type" to "effect", "effect" to "lasers")) }
        assertThrows(IllegalArgumentException::class.java) { ShowSpec.cue(mapOf("type" to "off")) }
        assertThrows(IllegalArgumentException::class.java) { ShowSpec.cue(mapOf("at" to 1, "type" to "spin")) }
    }

    @Test
    fun timesInMinutesOrSeconds() {
        val default = Locale.getDefault()
        try {
            // Italian would print a decimal comma
            Locale.setDefault(Locale.ITALY)
            assertEquals("1:28.37", ShowSpec.time(88_370))
            assertEquals("0:00.00", ShowSpec.time(0))
            assertEquals("61:01.00", ShowSpec.time(3_661_000))
        } finally {
            Locale.setDefault(default)
        }
        assertEquals(88_370L, ShowSpec.parseTime("1:28.37"))
        assertEquals(88_370L, ShowSpec.parseTime(88.37))
        assertEquals(3_723_500L, ShowSpec.parseTime("1:02:03.5"))
        assertThrows(IllegalArgumentException::class.java) { ShowSpec.parseTime("1:x") }
        assertThrows(IllegalArgumentException::class.java) { ShowSpec.parseTime("-1") }
    }

    @Test
    fun spansRunUntilTheNextHoldOrEffect() {
        val flash = FlashCue(2000, SingleColorExt(white, Time.T0, Time.T96, Time.T480))
        val show = Show("Test", "", listOf(HoldCue(0, red), flash, EffectCue(5000, Effect.GLOW, white, 87), HoldCue(9000, Rgb.BLACK)), durationMs = 10_000)
        val spans = show.spans(show.durationMs!!)
        assertEquals(listOf(0L to 5000L, 5000L to 9000L, 9000L to 10_000L), spans.map { it.startMs to it.endMs })
        assertTrue(4999L in spans[0] && 5000L !in spans[0])
        assertEquals(listOf<Cue>(flash), show.accents)
        assertEquals(267_000L, ShowSpec.fromMap(mapOf("title" to "Yellow", "duration" to "4:27")).durationMs)
    }

    @Test
    fun wristbandFadesLikeTheEnvelope() {
        val band = WristbandModel(Random(1))
        band.receive(SingleColorExt(Rgb(200, 0, 0), Time.T960, Time.T3840, Time.T0), 0)
        assertEquals(Rgb(100, 0, 0), band.colorAt(480))
        assertEquals(Rgb(200, 0, 0), band.colorAt(60_000))
        assertTrue(band.isChanging(500))
        assertTrue(!band.isChanging(1000))
        // a flash fades back into the held color
        band.receive(SingleColorExt(Rgb(0, 0, 200), Time.T0, Time.T96, Time.T480), 70_000)
        assertEquals(Rgb(0, 0, 200), band.colorAt(70_050))
        assertEquals(Rgb(100, 0, 100), band.colorAt(70_336))
        assertEquals(Rgb(200, 0, 0), band.colorAt(71_000))
        assertEquals(Rgb(200, 0, 0), band.background)
    }

    @Test
    fun wristbandRollsItsChance() {
        val band = WristbandModel(Random(7))
        var lit = 0
        repeat(1000) {
            band.receive(SingleColorExt(white, Time.T0, Time.T96, Time.T32, Chance.P16), it * 1000L)
            if (band.colorAt(it * 1000L + 10) == white) lit++
        }
        assertTrue("lit $lit", lit in 110..210)
    }

    @Test
    fun bundledShowsParse() {
        val gson = GsonBuilder().setObjectToNumberStrategy(ToNumberPolicy.LONG_OR_DOUBLE).create()
        val type = object : TypeToken<List<Map<String, Any?>>>() {}.type
        val files = File("../app/src/main/assets/shows").listFiles { f -> f.name.endsWith(".json") }.orEmpty()
        assertTrue("no bundled shows", files.isNotEmpty())
        for (file in files) {
            val maps: List<Map<String, Any?>> = gson.fromJson(file.readText(), type)
            for (map in maps) {
                val show = ShowSpec.fromMap(map)
                val name = "${file.name}: ${show.title}"
                assertTrue(name, show.cues.isNotEmpty())
                assertEquals(name, show.cues.sortedBy { it.atMs }, show.cues)
                for (cue in show.cues) assertEquals(name, cue, ShowSpec.cue(ShowSpec.toMap(cue)))
            }
        }
    }
}
