package `in`.lkev.irsender

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Looper
import android.service.media.MediaBrowserService
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows.shadowOf

/** Spotify as other apps see it: installed, and with its option on telling what plays. */
object FakeSpotify {
    const val YELLOW = "spotify:track:3AJwUDP919kvQ9QcozQPxg"
    const val YELLOW_MS = 266_773L

    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    fun install() {
        val pm = shadowOf(app.packageManager)
        pm.installPackage(
            PackageInfo().apply {
                packageName = Spotify.PACKAGE
                applicationInfo = ApplicationInfo().apply {
                    packageName = Spotify.PACKAGE
                    nonLocalizedLabel = "Spotify"
                }
            },
        )
        val service = ComponentName(Spotify.PACKAGE, "com.spotify.mediabrowserservice.SpotifyMediaBrowserService")
        pm.addServiceIfNotPresent(service)
        pm.addIntentFilterForService(service, IntentFilter(MediaBrowserService.SERVICE_INTERFACE))
    }

    /** One of its two broadcasts, [agoMs] old: without [playing] the one for the song, which does not say it. */
    fun says(
        playing: Boolean?,
        positionMs: Long = 0,
        track: String = "Yellow",
        artist: String = "Coldplay",
        link: String = YELLOW,
        lengthMs: Long = YELLOW_MS,
        agoMs: Long = 0,
    ) {
        val intent = Intent("${Spotify.PACKAGE}.${if (playing == null) "metadatachanged" else "playbackstatechanged"}")
            .putExtra("id", link)
            .putExtra("track", track)
            .putExtra("artist", artist)
            .putExtra("duration", lengthMs)
            .putExtra("position", positionMs)
            .putExtra("timeSent", System.currentTimeMillis() - agoMs)
        if (playing != null) intent.putExtra("playing", playing)
        @Suppress("DEPRECATION")
        app.sendStickyBroadcast(intent)
        shadowOf(Looper.getMainLooper()).idle()
    }
}
