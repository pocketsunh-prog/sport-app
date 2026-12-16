package com.example.sportapp.util

import java.util.Locale

/** One consistent, readable race-time format everywhere in the app. */
object TimeFormat {

    /** Formats e.g. 12_345 ms as "0:12.345" (minutes:seconds.milliseconds). */
    fun format(ms: Long): String {
        val total = ms.coerceAtLeast(0L)
        val minutes = total / 60_000L
        val seconds = (total % 60_000L) / 1_000L
        val millis = total % 1_000L
        return String.format(Locale.US, "%d:%02d.%03d", minutes, seconds, millis)
    }
}
