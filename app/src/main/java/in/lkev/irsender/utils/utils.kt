package `in`.lkev.irsender.utils

import android.content.Context
import android.hardware.ConsumerIrManager

class IRManager(context: Context) {
    private val irManager: ConsumerIrManager? =
            context.getSystemService(ConsumerIrManager::class.java)

    fun hasIrEmitter(): Boolean {
        return irManager?.hasIrEmitter() ?: false
    }

    fun transmit(freqHz: Int, data: String) {
        Thread {
            try {

            }
        }
    }
}
