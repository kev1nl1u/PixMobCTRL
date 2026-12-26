package `in`.lkev.irsender

import java.util.Locale

/** `m:ss`, as music apps show times. */
fun clock(ms: Long): String {
    val s = (ms.coerceAtLeast(0) / 1000).toInt()
    return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
}
