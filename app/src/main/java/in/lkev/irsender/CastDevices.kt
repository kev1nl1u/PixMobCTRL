package `in`.lkev.irsender

import android.content.Context
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent

/** Chromecasts on the network, as Google Play services finds them, between [start] and [stop]. Main thread. */
class CastDevices(context: Context, private val onChange: () -> Unit) {
    /** [id]: what Symfonium calls the device. */
    class Device(val name: String, val id: String)

    private val router = MediaRouter.getInstance(context)
    private val selector = MediaRouteSelector.Builder()
        .addControlCategory(CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID))
        .build()
    private val callback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = onChange()

        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = onChange()

        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = onChange()
    }

    val devices: List<Device>
        get() = router.routes
            .filter { !it.isDefaultOrBluetooth && it.isEnabled && it.matchesSelector(selector) }
            .map { Device(it.name, symfoniumId(it.id)) }
            .sortedBy { it.name.lowercase() }

    fun start() = router.addCallback(selector, callback, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)

    fun stop() = router.removeCallback(callback)

    companion object {
        /** Symfonium names a Chromecast by the end of its route id, after the provider's name. */
        fun symfoniumId(routeId: String) = routeId.substringAfterLast(':')
    }
}
