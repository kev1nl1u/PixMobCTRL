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

    private fun air(command: Command) = command.timings().sum() / 1000L

    /** The frames the app sends over [untilMs] of [show], with when each lands. */
    private fun sent(show: Show, untilMs: Long): List<Pair<Long, SingleColorExt>> {
        val p = ShowPlayer(show, Random(1))
        val frames = ArrayList<Pair<Long, SingleColorExt>>()
        var now = 0L
        while (now <= untilMs) {
            var airUs = 0L
            for ((i, frame) in p.frames(now, now).withIndex()) {
                airUs += (if (i > 0) IrPattern.GAP_US else 0) + frame.timings().sum()
                frames += now + airUs / 1000 to frame as SingleColorExt
            }
            now += airUs / 1000 + ShowPlayer.TICK_MS
        }
        return frames
    }

    /** What a wristband shows every 10 ms over [untilMs] of [show]: one on [channel], or one that hears every frame. */
    private fun watch(show: Show, untilMs: Long, channel: Int? = null): Map<Long, Rgb> {
        val band = WristbandModel(Random(1))
        val landings = ArrayDeque(sent(show, untilMs).filter { (_, frame) -> channel == null || frame.group == 0 || frame.group == channel })
        return (0..untilMs step 10).associateWith { t ->
            while (landings.isNotEmpty() && landings.first().first <= t) landings.removeFirst().let { (at, frame) -> band.receive(frame, at) }
            band.colorAt(t)
        }
    }

    private fun watch(untilMs: Long, vararg cues: Cue) = watch(Show("Test", "", cues.toList()), untilMs)

    /** A show with a row for channel 3 and one for channel 8. */
    private fun channels(vararg cues: Cue) = Show("Test", "", cues.toList(), groups = listOf(3, 8))

    private fun Map<Long, Rgb>.during(range: LongProgression) = range.map { getValue(it) }.toSet()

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
        assertEquals(listOf(Programs.background(Rgb.BLACK), Effect.POLICE.frame(0, 250, white)), p.at(1000))
        assertEquals(emptyList<Command>(), p.at(1249))
        assertEquals(listOf(Effect.POLICE.frame(1, 250, white)), p.at(1250))
        // a late tick skips to the current step
        assertEquals(listOf(Effect.POLICE.frame(3, 250, white)), p.at(1800))
        assertEquals(emptyList<Command>(), p.at(1999))
        assertEquals(listOf(Effect.POLICE.frame(4, 250, white)), p.at(2000))
    }

    @Test
    fun aFlashFadesIntoTheHold() {
        val flash = SingleColorExt(white, Time.T0, Time.T96, Time.T480)
        val p = player(HoldCue(0, red), FlashCue(2000, flash), FlashCue(5000, flash))
        p.at(0)
        assertEquals(listOf(Programs.hold(red)), p.at(1500))
        assertEquals(listOf(Programs.background(red), flash, flash), p.at(2000))
        assertEquals(emptyList<Command>(), p.at(2999))
        assertEquals(listOf(Programs.hold(red)), p.at(3000))
        // the background is still the hold's
        assertEquals(listOf(flash, flash), p.at(5000))
    }

    @Test
    fun holdRefreshWaitsForTheFlash() {
        val flash = SingleColorExt(white, Time.T0, Time.T96, Time.T480)
        val p = player(HoldCue(0, red), FlashCue(1400, flash))
        p.at(0)
        assertEquals(3, p.at(1400).size)
        // the second copy lands while the first is full and starts it over
        val gap = IrPattern.GAP_US / 1000L
        val fadeEnd = 1400 + air(Programs.background(red)) + 2 * (gap + air(flash)) + 96 + 480
        val refresh = (1500L..3000L step 10).first { p.at(it).isNotEmpty() }
        // the refresh due at 1500 would cut the flash: it lands once the flash has faded
        assertTrue("$refresh", refresh + air(Programs.hold(red)) in fadeEnd - 5..fadeEnd + 40)
    }

    @Test
    fun aLightUnderAFlashShowsAsItEnds() {
        // as in Breakaway: green, its fade-out, a purple flash, green again as the flash fades
        val green = Rgb(0, 252, 0)
        val purple = Rgb.hex("#8000FC")
        val flash = SingleColorExt(purple, Time.T0, Time.T32, Time.T480)
        val seen = watch(
            2400,
            HoldCue(0, green), HoldCue(370, Rgb.BLACK, 96), FlashCue(420, flash),
            HoldCue(930, green), HoldCue(1310, Rgb.BLACK, 96), FlashCue(1360, flash),
            HoldCue(1870, green),
        )
        assertTrue(purple in seen.during(500L..700L step 10))
        // the flash fades into the green
        val between = seen.getValue(800)
        assertTrue("$between", between.g in 1..251 && between.b in 1..251)
        assertEquals(setOf(green), seen.during(1100L..1300L step 10))
        assertEquals(setOf(green), seen.during(2050L..2400L step 10))
    }

    @Test
    fun aLightStartingUnderTheFlashWaitsForItsEnd() {
        val seen = watch(2600, HoldCue(0, red), FlashCue(1000, SingleColorExt(white, Time.T0, Time.T480, Time.T480)), HoldCue(1200, blue))
        assertEquals(setOf(white), seen.during(1200L..1600L step 10))
        // the flash fades into blue
        val between = seen.getValue(1900)
        assertTrue("$between", between.r in 1..251 && between.b == 252)
        assertEquals(setOf(blue), seen.during(2200L..2600L step 10))
    }

    @Test
    fun aLightComingInGoesOnAfterTheFlash() {
        val seen = watch(3000, HoldCue(0, Rgb.BLACK), HoldCue(1000, red, fadeMs = 960), FlashCue(1300, SingleColorExt(white, Time.T0, Time.T96, Time.T480)))
        // coming in until the flash, white over it, red full once the flash is over
        val before = seen.getValue(1250)
        assertTrue("$before", before.r in 1..251 && before.g == 0)
        assertTrue(white in seen.during(1400L..1550L step 10))
        assertEquals(setOf(red), seen.during(2200L..3000L step 10))
    }

    @Test
    fun aFlashLandsOnTheBeatWithALight() {
        val flash = SingleColorExt(white, Time.T0, Time.T96, Time.T480)
        val oneRow = Show("Test", "", listOf(HoldCue(0, red), HoldCue(2000, blue), FlashCue(2000, flash)))
        val twoChannels = channels(HoldCue(0, red), HoldCue(2000, blue, group = 3), HoldCue(2000, white, group = 8), FlashCue(2000, flash))
        val fromTheStart = Show("Test", "", listOf(HoldCue(0, red, fadeMs = 960), FlashCue(0, flash)))
        for ((show, at) in listOf(oneRow to 2000L, twoChannels to 2000L, fromTheStart to 0L)) {
            val lands = sent(show, at + 1000).first { it.second == flash }.first
            // the player's step and one frame, with the background's before it only when nothing could go ahead
            assertTrue("$lands", lands - at <= ShowPlayer.TICK_MS + air(flash) + if (at == 0L) 70 else 0)
        }
        assertEquals(setOf(blue), watch(oneRow, 3500).during(2800L..3500L step 10))
        assertEquals(setOf(red), watch(fromTheStart, 2000).during(1100L..2000L step 10))
    }

    @Test
    fun theColorAFlashFadesIntoShowsJustBeforeIt() {
        val flash = SingleColorExt(white, Time.T0, Time.T96, Time.T480)
        for (at in 2000L..2090L step 10) {
            val frames = sent(Show("Test", "", listOf(HoldCue(0, red), FlashCue(at, flash), HoldCue(2200, blue))), 2500)
            val i = frames.indexOfFirst { it.second == flash }
            assertEquals(blue, frames[i - 1].second.color)
            assertTrue("$frames", frames[i].first - frames[i - 1].first <= 70)
        }
    }

    @Test
    fun aRollOfFlashesKeepsTheBeat() {
        val flash = SingleColorExt(white, Time.T0, Time.T96, Time.T480)
        val roll = (0L until 8L).map { FlashCue(2000 + it * 500, flash) }.toTypedArray()
        for (show in listOf(Show("Test", "", listOf(HoldCue(0, red), *roll)), channels(HoldCue(0, red), HoldCue(1000, blue, group = 3), *roll))) {
            val lands = sent(show, 6500).filter { it.second.color == white }.map { it.first }.chunked(2) { it.first() }
            assertEquals(8, lands.size)
            for ((a, b) in lands.zipWithNext()) assertTrue("$lands", b - a in 480L..520L)
        }
    }

    @Test
    fun aNewerFlashReplacesTheOneWaiting() {
        val seen = watch(
            3000,
            FlashCue(1000, SingleColorExt(red, Time.T480, Time.T96, Time.T96)),
            // both come while the first is fading in
            FlashCue(1100, SingleColorExt(blue, Time.T0, Time.T96, Time.T96)),
            FlashCue(1200, SingleColorExt(white, Time.T0, Time.T96, Time.T96)),
        )
        assertTrue(white in seen.values)
        assertTrue(seen.values.none { it.b > it.r })
    }

    @Test
    fun anEffectStepLeavesRoomForTheNextLight() {
        val green = Rgb(0, 252, 0)
        for (at in 1600L..1900L step 20) {
            val seen = watch(at + 900, EffectCue(0, Effect.STROBE, white, 256), HoldCue(at, green))
            assertEquals("hold at $at", setOf(green), seen.during(at + 150..at + 900 step 10))
        }
    }

    @Test
    fun confettiFlashesItsColorsInTurn() {
        val yellow = Rgb.hex("#CCAC00")
        val magenta = Rgb.hex("#CC0078")
        val p = player(EffectCue(1000, Effect.CONFETTI, white, bpm = 60, colors = listOf(yellow, magenta, white)))
        // two steps a beat at 60 BPM
        val colors = listOf(1000L, 1500L, 2000L, 2500L).map { (p.at(it).last() as SingleColorExt).color }
        assertEquals(listOf(yellow, magenta, white, yellow), colors)
    }

    @Test
    fun everyEffectTakesItsColorsInTurn() {
        val yellow = Rgb.hex("#CCAC00")
        val magenta = Rgb.hex("#CC0078")
        val color = { effect: Effect, step: Int, colors: List<Rgb> -> (effect.frame(step, 500, white, colors = colors) as SingleColorExt).color }
        for (effect in Effect.entries) {
            assertEquals("$effect", listOf(yellow, magenta, yellow), (0..2).map { color(effect, it, listOf(yellow, magenta)) })
        }
        // without them, their own
        assertEquals(white, color(Effect.PULSE, 1, emptyList()))
        assertEquals(Rgb(0, 0, 252), color(Effect.POLICE, 1, emptyList()))
        assertEquals(hue(60), color(Effect.RAINBOW, 2, emptyList()))
    }

    @Test
    fun flashWithNothingRunningEndsDark() {
        val flash = SingleColorExt(white, Time.T0, Time.T96, Time.T480, group = 8)
        val p = player()
        p.at(0)
        p.live(FlashCue(100, flash))
        assertEquals(listOf(Programs.background(Rgb.BLACK, 8), flash, flash), p.at(100))
    }

    @Test
    fun aChannelShowsItsOwnLightsOverTheOnesForAll() {
        val flash = FlashCue(8000, SingleColorExt(white, Time.T0, Time.T96, Time.T480))
        val show = channels(HoldCue(0, red), HoldCue(2000, blue, group = 3), OffCue(5000, 480, group = 3), flash)
        assertEquals(listOf(HoldCue(0, red), HoldCue(2000, blue, group = 3), HoldCue(5000, red, 480), flash), show.turns(3))
        assertEquals(listOf(HoldCue(0, red), null, null, flash), show.turns(8))

        val frames = sent(show, 10_000)
        fun colors(times: LongRange) = frames.filter { it.first in times }.map { it.second.group to it.second.color }.toSet()
        // alike, one frame reaches both
        assertEquals(setOf(0 to red), colors(0L..2000L))
        assertEquals(setOf(3 to blue, 8 to red), colors(2001L..5000L))
        assertTrue(Programs.hold(red, 3, Time.T480) in frames.filter { it.first in 5001L..5200L }.map { it.second })
        assertEquals(setOf(0 to red), colors(6500L..8000L))

        val own = watch(show, 10_000, channel = 3)
        assertEquals(setOf(blue), own.during(2150L..5000L step 10))
        val between = own.getValue(5300)
        assertTrue("$between", between.r in 1..251 && between.b in 1..251)
        assertEquals(setOf(red), own.during(5700L..8000L step 10))
        val all = watch(show, 10_000, channel = 8)
        assertEquals(setOf(red), all.during(100L..8000L step 10))
        assertTrue(white in all.during(8050L..8200L step 10) && white in own.during(8050L..8200L step 10))
    }

    @Test
    fun aFlashFadesIntoTheLightOfEachChannel() {
        val all = SingleColorExt(white, Time.T0, Time.T96, Time.T480)
        val one = SingleColorExt(white, Time.T0, Time.T96, Time.T480, group = 3)
        val show = channels(HoldCue(0, red), HoldCue(1000, blue, group = 3), FlashCue(3000, all), FlashCue(6000, one))
        val frames = sent(show, 8000)
        val first = frames.indexOfFirst { it.second == all }
        assertEquals(
            listOf(Programs.background(blue, 3), Programs.background(red, 8), all, all),
            frames.subList(first - 2, first + 2).map { it.second },
        )
        assertEquals(setOf(blue), watch(show, 8000, channel = 3).during(3800L..5900L step 10))
        // the flash on 3 leaves 8 alone
        assertEquals(setOf(red), watch(show, 8000, channel = 8).during(3800L..8000L step 10))
    }

    @Test
    fun aChannelsLightsReachNoOtherWristband() {
        val lights = arrayOf(
            HoldCue(0, red), HoldCue(2000, blue, group = 3), FlashCue(3000, SingleColorExt(white, Time.T0, Time.T96, Time.T480)),
            EffectCue(5000, Effect.POLICE, white, 120, group = 3), OffCue(7000, 480, group = 3),
        )
        val alone = Show("Test", "", lights.toList(), groups = listOf(3))
        // both channels alike, still not for the others
        val both = channels(*lights, *lights.filter { it.group == 3 }.map { if (it is HoldCue) it.copy(group = 8) else if (it is EffectCue) it.copy(group = 8) else OffCue(7000, 480, 8) }.toTypedArray())
        for (show in listOf(alone, both)) {
            for (t in listOf(2500L, 4500L)) assertEquals(blue, watch(show, 9000, channel = 3)[t])
            assertTrue(watch(show, 9000, channel = 5).values.none { it.b > it.r })
            assertEquals(setOf(red), watch(show, 9000, channel = 5).during(7600L..9000L step 10))
        }
    }

    @Test
    fun anEffectForAllSkipsAChannelWithItsOwnLight() {
        val show = channels(EffectCue(0, Effect.POLICE, white, 120), HoldCue(2000, white, group = 3), OffCue(4000, group = 3))
        val steps = sent(show, 6000).filter { it.second.color.g == 0 && it.second.color != Rgb.BLACK }
        assertEquals(setOf(0), steps.filter { it.first < 2000 }.map { it.second.group }.toSet())
        assertEquals(setOf(8), steps.filter { it.first in 2100L..4000L }.map { it.second.group }.toSet())
        // back in step with the others
        assertEquals(setOf(0), steps.filter { it.first > 4400 }.map { it.second.group }.toSet())
        assertEquals(setOf(white), watch(show, 6000, channel = 3).during(2200L..3900L step 10))
    }

    @Test
    fun aChannelGoesBackToALightStillComingIn() {
        val show = channels(HoldCue(1000, white, group = 8), HoldCue(2000, red, fadeMs = 2400), OffCue(3000, 480, group = 8))
        val seen = watch(show, 6000, channel = 8)
        val all = watch(show, 6000, channel = 3)
        assertEquals(setOf(white), seen.during(1200L..2900L step 10))
        // from there on the same red as the others, still coming in
        for (t in 3700L..6000L step 100) {
            val (a, b) = seen.getValue(t) to all.getValue(t)
            assertTrue("$t $a $b", a.g == 0 && kotlin.math.abs(a.r - b.r) <= 24)
        }
        assertEquals(setOf(red), seen.during(4700L..6000L step 10))
    }

    @Test
    fun aLightRightAfterAFlashGetsThrough() {
        val magenta = Rgb.hex("#CC0078")
        val show = channels(
            HoldCue(0, blue),
            FlashCue(3880, SingleColorExt(red, Time.T32, Time.T192, Time.T192)),
            HoldCue(4030, magenta, 96, group = 8), OffCue(4310, 96, group = 8),
            HoldCue(4400, Rgb.BLACK, 480),
        )
        assertEquals(setOf(Rgb.BLACK), watch(show, 6500, channel = 8).during(5200L..6500L step 10))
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
        // a seek back lands right on the flash, which fades into the hold
        assertEquals(listOf(Programs.background(red), flash, flash), p.frames(5000, 60))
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
    fun aLiveCueLightsAChannelWithoutARow() {
        val green = Rgb(0, 252, 0)
        val p = ShowPlayer(channels(HoldCue(0, red), HoldCue(4000, blue)), Random(1))
        p.at(0)
        p.live(HoldCue(1000, green, group = 5))
        assertEquals(List(2) { Programs.hold(green, 5) }, p.at(1000))
        assertEquals(List(2) { Programs.hold(blue) }, p.at(4000))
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
    fun channelsRoundTrip() {
        val cues = listOf(mapOf("at" to "0:01.00", "type" to "hold", "color" to "#FC0000", "group" to 3), mapOf("at" to "0:02.00", "type" to "off", "fade" to 480, "group" to 3))
        val show = ShowSpec.fromMap(mapOf("title" to "Yellow", "groups" to listOf(8, 3, 3, 0, 40), "cues" to cues))
        assertEquals(listOf(3, 8), show.groups)
        // a channel left out of the list has a row all the same
        val all = List(2) { mapOf("at" to it, "type" to "off") }
        assertEquals(listOf(3, 8), ShowSpec.fromMap(mapOf("title" to "Yellow", "groups" to listOf(8), "cues" to cues + all)).groups)
        assertEquals(listOf(HoldCue(1000, red, group = 3), OffCue(2000, 480, group = 3)), show.cues)
        assertEquals(cues, show.cues.map(ShowSpec::toMap))
        // without channels it turns the light off
        assertEquals(HoldCue(2000, Rgb.BLACK, 480, group = 3), ShowSpec.fromMap(mapOf("title" to "Yellow", "cues" to cues)).cues.last())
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
    fun wristbandMissesFramesWhileItFades() {
        val green = Rgb(0, 252, 0)
        val band = WristbandModel(Random(1))
        band.receive(SingleColorExt(blue, Time.T0, Time.T32, Time.T480), 0)
        band.receive(Programs.hold(green), 300)
        assertEquals(Rgb.BLACK, band.colorAt(600))
        band.receive(Programs.hold(green), 600)
        assertEquals(green, band.colorAt(700))
        // nor while it fades in
        band.receive(Programs.hold(red, fade = Time.T960), 1000)
        band.receive(Programs.hold(blue), 1500)
        assertEquals(red, band.colorAt(2000))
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
