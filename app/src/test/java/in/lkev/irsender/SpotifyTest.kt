package `in`.lkev.irsender

import android.app.Application
import android.app.SearchManager
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import android.provider.MediaStore
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast
import java.time.Duration

/** What [Spotify] makes of the broadcasts, and what it asks the real one to do. */
@RunWith(AndroidJUnit4::class)
class SpotifyTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var changes = 0
    private val spotify = Spotify(app) { changes++ }

    private fun later(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    /** The broadcasts carry the real clock, which runs during the test. */
    private fun assertAt(ms: Long) = assertEquals(ms.toDouble(), spotify.positionMs()!!.toDouble(), 500.0)

    @Test
    fun followsTheSong() {
        spotify.start()
        assertFalse(spotify.heard)
        assertNull(spotify.title)
        FakeSpotify.says(true, 60_000, agoMs = 2_000)
        assertTrue(spotify.heard && spotify.isPlaying)
        assertEquals("Yellow", spotify.title)
        assertEquals("Coldplay", spotify.artist)
        assertEquals(FakeSpotify.YELLOW, spotify.link)
        assertEquals(FakeSpotify.YELLOW_MS, spotify.lengthMs)
        assertAt(62_000)
        later(10_000)
        assertAt(72_000)
        FakeSpotify.says(false, 72_000)
        later(10_000)
        assertFalse(spotify.isPlaying)
        assertAt(72_000)
    }

    @Test
    fun theNextSongGoesOnPlaying() {
        spotify.start()
        FakeSpotify.says(true, 60_000)
        FakeSpotify.says(null, track = "Fix You")
        assertTrue(spotify.isPlaying)
        assertEquals("Fix You", spotify.title)
        assertAt(0)
    }

    /** Both of its last broadcasts wait for the app, in no order: the state is older, sent for the song before. */
    @Test
    fun startsFromTheLastBroadcasts() {
        FakeSpotify.says(true, 0, track = "Fix You", agoMs = 200_000)
        FakeSpotify.says(null, 0, agoMs = 10_000)
        startsInYellow()
    }

    @Test
    fun startsFromTheLastBroadcastsTheOtherWayRound() {
        FakeSpotify.says(null, 0, agoMs = 10_000)
        FakeSpotify.says(true, 0, track = "Fix You", agoMs = 200_000)
        startsInYellow()
    }

    private fun startsInYellow() {
        spotify.start()
        assertEquals("Yellow", spotify.title)
        assertTrue(spotify.isPlaying)
        assertAt(10_000)
    }

    /** Spotify says nothing of ads, nor when it closes. */
    @Test
    fun aSongPastItsEndIsOver() {
        spotify.start()
        FakeSpotify.says(true, 266_000)
        later(3_000)
        assertEquals("Yellow", spotify.title)
        assertEquals(FakeSpotify.YELLOW_MS, spotify.positionMs())
        changes = 0
        later(4_000)
        assertNull(spotify.title)
        assertNull(spotify.positionMs())
        assertFalse(spotify.isPlaying)
        assertEquals(1, changes)
    }

    @Test
    fun playsASongAtItsLink() {
        assertTrue(spotify.play("Yellow", "Coldplay", FakeSpotify.YELLOW))
        val opened = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, opened.action)
        assertEquals("${FakeSpotify.YELLOW}:play", opened.dataString)
        assertEquals(Spotify.PACKAGE, opened.`package`)
    }

    @Test
    fun searchesASongWithoutLink() {
        for (link in listOf(null, "spotify:album:4VzzEviJGYUtAeSsJlI9QB")) {
            assertFalse(spotify.play("Yellow", "Coldplay", link))
            val opened = shadowOf(app).nextStartedActivity
            assertEquals(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH, opened.action)
            assertEquals("Coldplay Yellow", opened.getStringExtra(SearchManager.QUERY))
            assertEquals(Spotify.PACKAGE, opened.`package`)
            assertEquals(app.getString(R.string.spotify_tap_song, "Yellow"), ShadowToast.getTextOfLatestToast())
        }
    }

    @Test
    fun saysWhenItDoesNotOpen() {
        shadowOf(app).checkActivities(true)
        assertFalse(spotify.play("Yellow", "Coldplay", FakeSpotify.YELLOW))
        assertEquals(app.getString(R.string.spotify_not_opening), ShadowToast.getTextOfLatestToast())
        assertFalse(spotify.silent())
    }

    @Test
    fun silentOnceItsOptionIsOff() {
        spotify.start()
        FakeSpotify.says(false, 60_000)
        spotify.play("Yellow", "Coldplay", FakeSpotify.YELLOW)
        FakeSpotify.says(true)
        assertFalse(spotify.silent())
        FakeSpotify.says(false, 60_000)
        spotify.play("Fix You", "Coldplay", FakeSpotify.YELLOW)
        assertTrue(spotify.silent())
        assertFalse(spotify.heard)
        assertNull(spotify.title)
        assertFalse(Spotify(app) {}.heard)
    }

    @Test
    fun learnsTheLinkOfTheSameVersion() {
        val yellow = ShowLibrary(app).apply { load() }.find("Yellow", "Coldplay")!!
        val link = "spotify:track:" + "1".repeat(22)
        spotify.start()
        FakeSpotify.says(true, link = link, lengthMs = 300_000)
        spotify.learn(yellow)
        assertNull("a live version", spotify.linkOf(yellow))
        FakeSpotify.says(true, link = link)
        spotify.learn(yellow)
        assertEquals(link, spotify.linkOf(yellow))
    }

    @Test
    fun pressesMediaKeys() {
        spotify.press(KeyEvent.KEYCODE_MEDIA_NEXT)
        val keys = shadowOf(app.getSystemService(AudioManager::class.java)).dispatchedMediaKeyEvents
        assertEquals(listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP), keys.map { it.action })
        assertTrue(keys.all { it.keyCode == KeyEvent.KEYCODE_MEDIA_NEXT })
    }
}
