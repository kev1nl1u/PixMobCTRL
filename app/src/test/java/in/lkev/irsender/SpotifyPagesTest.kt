package `in`.lkev.irsender

import android.Manifest
import android.app.Application
import android.content.Intent
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** The app on a phone where Spotify is the only music app. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class SpotifyPagesTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun install() {
        FakeSpotify.install()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun later(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun MainActivity.text(id: Int) = findViewById<TextView>(id).text.toString()

    private fun MainActivity.tap(song: String) {
        findViewById<BottomNavigationView>(R.id.nav).selectedItemId = R.id.navSongs
        findViewById<TextView>(R.id.songSearch).text = song
        later(0)
        findViewById<RecyclerView>(R.id.songList).getChildAt(0).performClick()
        later(0)
    }

    private fun stoppedServices() = generateSequence { shadowOf(app).nextStoppedService }.count { it.component?.className == LightsService::class.java.name }

    @Test
    fun leadsToTheOptionUntilSpotifyIsHeard() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { a ->
                assertEquals(a.getString(R.string.spotify_setup), a.text(R.id.songTitle))
                val button = a.findViewById<MaterialButton>(R.id.pickSongButton)
                assertEquals(a.getString(R.string.spotify_open_option), button.text)
                button.performClick()
                assertEquals("spotify:settings:item:deviceBroadcastStatus", shadowOf(app).nextStartedActivity.dataString)
                FakeSpotify.says(true, 61_000)
                assertEquals("Yellow", a.text(R.id.songTitle))
                assertEquals("Coldplay", a.text(R.id.songArtist))
                assertEquals("1:01", a.text(R.id.positionText))
                assertFalse(button.isVisible)
                assertNotNull(a.findViewById<ShowStripView>(R.id.strip).show)
                assertEquals(a.getString(R.string.pause), a.findViewById<View>(R.id.playButton).contentDescription)
                assertFalse("no seeks", a.findViewById<View>(R.id.seek).isEnabled)
            }
        }
    }

    @Test
    fun aTapInSongsPlaysTheSongInSpotify() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { a ->
                FakeSpotify.says(false, track = "Clocks")
                a.tap("yellow")
                assertEquals("${FakeSpotify.YELLOW}:play", shadowOf(app).nextStartedActivity.dataString)
                assertEquals(a.getString(R.string.waiting, "Yellow", "Spotify"), a.text(R.id.songArtist))
                // Free may play ads first
                later(50_000)
                assertEquals(a.getString(R.string.waiting, "Yellow", "Spotify"), a.text(R.id.songArtist))
                FakeSpotify.says(true)
                assertEquals("Coldplay", a.text(R.id.songArtist))
            }
        }
    }

    @Test
    fun aSongThatNeverStartsLeadsToTheOption() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { a ->
                a.tap("yellow")
                assertEquals("Yellow", a.text(R.id.songTitle))
                later(13_000)
                assertEquals(a.getString(R.string.spotify_setup), a.text(R.id.songTitle))
                assertTrue(a.findViewById<View>(R.id.pickSongButton).isVisible)
            }
        }
    }

    @Test
    fun lightsGoOnWithSpotifyInFront() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            FakeSpotify.says(true)
            assertNull(shadowOf(app).nextStartedService)
            stoppedServices()
            scenario.moveToState(Lifecycle.State.STARTED)
            assertEquals(LightsService::class.java.name, shadowOf(app).nextStartedService.component?.className)
            // the next song goes on, however long the music
            repeat(5) {
                later(240_000)
                FakeSpotify.says(true)
            }
            assertEquals(0, stoppedServices())
            scenario.moveToState(Lifecycle.State.RESUMED)
            assertEquals(1, stoppedServices())
            scenario.onActivity { a -> assertEquals("Yellow", a.text(R.id.songTitle)) }
        }
    }

    @Test
    fun lightsGoOutAfterALongSilence() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            FakeSpotify.says(false, 60_000)
            scenario.moveToState(Lifecycle.State.STARTED)
            stoppedServices()
            later(540_000)
            assertEquals(0, stoppedServices())
            later(120_000)
            assertEquals(1, stoppedServices())
            // nothing is followed until the app is opened
            FakeSpotify.says(true, track = "Fix You")
            scenario.onActivity { a -> assertFalse(a.text(R.id.songTitle) == "Fix You") }
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { a -> assertEquals("Fix You", a.text(R.id.songTitle)) }
        }
    }

    @Test
    fun theNotificationStopsTheLights() {
        var stopped = 0
        LightsService.start(app, "Spotify") { stopped++ }
        val running = Robolectric.buildService(LightsService::class.java, shadowOf(app).nextStartedService).create().startCommand(0, 1).get()
        val notification = shadowOf(running).lastForegroundNotification
        assertEquals(app.getString(R.string.lights_follow, "Spotify"), notification.extras.getString("android.title"))
        val stop = notification.actions.single()
        assertEquals(app.getString(R.string.stop), stop.title)
        val pressed: Intent = shadowOf(stop.actionIntent).savedIntent
        val service = Robolectric.buildService(LightsService::class.java, pressed).create().startCommand(0, 2).get()
        assertEquals(1, stopped)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }
}
