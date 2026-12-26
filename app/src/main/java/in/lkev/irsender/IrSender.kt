package `in`.lkev.irsender

import android.content.Context
import android.hardware.ConsumerIrManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import `in`.lkev.pixmob.Command
import `in`.lkev.pixmob.Cue
import `in`.lkev.pixmob.IrPattern
import `in`.lkev.pixmob.PixMobCodec
import `in`.lkev.pixmob.ShowPlayer
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** Every transmission runs on one background thread, so frames never overlap. Call from the main thread. */
class IrSender(context: Context, private val listener: Listener) {
    interface Listener {
        fun onLog(message: String)
        fun onSecurityError()

        /** On the main thread once [commands] are out, as a wristband gets them. */
        fun onSent(commands: List<Command>) {}
    }

    private val ir: ConsumerIrManager? = context.getSystemService(ConsumerIrManager::class.java)
    private val worker = Executors.newSingleThreadScheduledExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val pending = mutableListOf<ScheduledFuture<*>>()
    private var loop: ScheduledFuture<*>? = null
    private var player: ShowPlayer? = null

    val hasEmitter get() = ir?.hasIrEmitter() == true

    val carrierRanges: String
        get() = runCatching {
            ir?.carrierFrequencies?.joinToString { "${it.minFrequency / 1000}-${it.maxFrequency / 1000} kHz" }
        }.getOrNull() ?: "?"

    /** [onSent] runs on the main thread once the frames are out. */
    fun send(commands: List<Command>, repeats: Int = 2, delayMs: Long = 0, onSent: (() -> Unit)? = null) {
        pending.removeAll { it.isDone }
        pending += worker.schedule({
            if (transmit(commands, repeats)) onSent?.let { main.post(it) }
        }, delayMs, TimeUnit.MILLISECONDS)
    }

    fun sendRaw(pattern: IntArray) {
        worker.execute {
            if (transmitChunks(listOf(pattern))) log("→ raw, ${pattern.size} values, ${pattern.sum() / 1000} ms")
        }
    }

    /** Runs [player] at the song position [songMs] reads (null while paused) until [stopLoop]. */
    fun show(player: ShowPlayer, songMs: () -> Long?) {
        stopLoop()
        this.player = player
        loop = worker.scheduleWithFixedDelay({
            // an exception would silently end the schedule
            try {
                val frames = player.frames(songMs(), SystemClock.elapsedRealtime())
                if (frames.isNotEmpty()) transmit(frames, 1, quiet = true)
            } catch (e: RuntimeException) {
                log("Show error: ${e.localizedMessage ?: e}")
            }
        }, 0, TICK_MS, TimeUnit.MILLISECONDS)
    }

    /** Runs [cue] on the running show right away. */
    fun live(cue: Cue) {
        val p = player ?: return
        worker.execute { p.live(cue) }
    }

    /** Drops the running show's cues after [ms], to record over them. */
    fun clearAfter(ms: Long) {
        val p = player ?: return
        worker.execute { p.clearAfter(ms) }
    }

    fun stopLoop() {
        loop?.cancel(false)
        loop = null
        player = null
    }

    fun cancelPending() {
        pending.forEach { it.cancel(false) }
        pending.clear()
    }

    fun shutdown() {
        worker.shutdownNow()
    }

    private fun transmit(commands: List<Command>, repeats: Int, quiet: Boolean = false): Boolean {
        val ok = transmitChunks(IrPattern.chunks(IrPattern.frames(commands, repeats)))
        if (ok) main.post { listener.onSent(commands) }
        if (ok && !quiet) commands.forEach { log("→ $it ×$repeats") }
        return ok
    }

    private fun transmitChunks(chunks: List<IntArray>): Boolean {
        val mgr = ir
        if (mgr == null || !mgr.hasIrEmitter()) {
            log("No IR emitter")
            return false
        }
        return try {
            chunks.forEachIndexed { i, chunk ->
                if (i > 0) Thread.sleep(IrPattern.GAP_US / 1000L)
                // blocks until the pattern is out
                mgr.transmit(PixMobCodec.CARRIER_HZ, chunk)
            }
            true
        } catch (_: SecurityException) {
            main.post { listener.onSecurityError() }
            false
        } catch (_: InterruptedException) {
            false
        } catch (e: Exception) {
            log("IR transmit failed: ${e.localizedMessage ?: e}")
            false
        }
    }

    private fun log(message: String) {
        main.post { listener.onLog(message) }
    }

    private companion object {
        const val TICK_MS = 20L
    }
}
