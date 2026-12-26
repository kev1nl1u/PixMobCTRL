package `in`.lkev.pixmob

/** Packs frames into transmit patterns that fit Android's ConsumerIrManager (2s per call). */
object IrPattern {
    /** Silence between frames, as used by pixmob-ir-esphome. */
    const val GAP_US = 25_000
    const val MAX_TOTAL_US = 2_000_000
    const val MAX_ENTRIES = 1024

    /** Each command sent [repeats] times: a sleeping wristband can miss the first frame. */
    fun frames(commands: List<Command>, repeats: Int = 2, bitUs: Int = PixMobCodec.BIT_US): List<IntArray> =
        commands.flatMap { command -> command.timings(bitUs).let { t -> List(repeats) { t } } }

    fun chunks(
        frames: List<IntArray>,
        gapUs: Int = GAP_US,
        maxTotalUs: Int = MAX_TOTAL_US,
        maxEntries: Int = MAX_ENTRIES,
    ): List<IntArray> {
        val chunks = mutableListOf<IntArray>()
        val current = ArrayList<Int>()
        var total = 0L
        for (frame in frames) {
            val length = frame.sum()
            val full = total + gapUs + length > maxTotalUs || current.size + 1 + frame.size > maxEntries
            if (current.isNotEmpty() && full) {
                chunks.add(current.toIntArray())
                current.clear()
                total = 0
            }
            if (current.isNotEmpty()) {
                current.add(gapUs)
                total += gapUs
            }
            frame.forEach { current.add(it) }
            total += length
        }
        if (current.isNotEmpty()) chunks.add(current.toIntArray())
        return chunks
    }
}
