package `in`.lkev.irsender

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat

/**
 * Keeps the lights going while the music app is in front: without it Android soon freezes this one.
 * [ShowController] does the work; here is the notification, with Stop.
 */
class LightsService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            stopSelf()
            onStop?.invoke()
            return START_NOT_STICKY
        }
        try {
            val notification = notification(intent?.getStringExtra(APP).orEmpty())
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (_: RuntimeException) {
            // refused in the background: the lights go on until the freeze
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun notification(app: String): Notification {
        val channel = NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
            .setName(getString(R.string.lights_channel))
            .setShowBadge(false)
            .build()
        NotificationManagerCompat.from(this).createNotificationChannel(channel)
        val open = Intent(this, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val stop = Intent(this, LightsService::class.java).setAction(STOP)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_wristband)
            .setContentTitle(getString(R.string.lights_follow, app))
            .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, getString(R.string.stop), PendingIntent.getService(this, 0, stop, PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
            .build()
    }

    companion object {
        private const val CHANNEL = "lights"
        private const val NOTIFICATION_ID = 1
        private const val STOP = "in.lkev.irsender.STOP"
        private const val APP = "app"

        private var onStop: (() -> Unit)? = null

        /** Call while the activity is still in front. [onStop]: Stop pressed in the notification. */
        fun start(context: Context, app: String, onStop: () -> Unit) {
            this.onStop = onStop
            try {
                context.startService(Intent(context, LightsService::class.java).putExtra(APP, app))
            } catch (_: IllegalStateException) {
                // already in the background
            }
        }

        fun stop(context: Context) {
            onStop = null
            context.stopService(Intent(context, LightsService::class.java))
        }
    }
}
