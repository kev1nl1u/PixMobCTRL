package `in`.lkev.irsender

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class NowPlayingTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val music = NowPlaying(app) {}

    @Test
    fun playOnAsksSymfoniumForTheChromecast() {
        music.playOn(CastDevices.symfoniumId("com.google.android.gms/.cast.media.CastMediaRouteProviderService:8f2a7c41d0b9"))
        val sent = shadowOf(app).broadcastIntents.single()
        assertEquals("app.symfonium.api.SELECT_RENDERER", sent.action)
        assertEquals("app.symfonik.music.player/app.symfonium.remote.api.ApiReceiver", sent.component?.flattenToString())
        // Symfonium reads the type with getInt
        assertEquals(3, sent.extras?.getInt("TYPE", -1))
        assertEquals("8f2a7c41d0b9", sent.getStringExtra("IDENTIFIER"))
    }

    @Test
    fun playOnThisPhoneSendsOnlyTheType() {
        music.playOn(null)
        val sent = shadowOf(app).broadcastIntents.single()
        assertEquals(0, sent.extras?.getInt("TYPE", -1))
        assertFalse(sent.hasExtra("IDENTIFIER"))
    }
}
