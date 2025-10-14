package `in`.lkev.irsender.utils

import android.content.Context
import android.hardware.ConsumerIrManager
import android.widget.TextView

class IRManager(context: Context) {
    private val irManager: ConsumerIrManager? =
            context.getSystemService(ConsumerIrManager::class.java)

    fun hasIrEmitter(): Boolean {
        return irManager?.hasIrEmitter() ?: false
    }

    fun transmit(freqHz: Int, pattern: IntArray, log: TextView): Boolean {
        val mgr = irManager ?: return false
        mgr.transmit(freqHz, pattern)
        // Post su UI thread per evitare CalledFromWrongThreadException
        log.post {
            log.append("Transmitted: ${pattern.joinToString(" ")}\n")
        }
        return true
    }
}
