package com.example.sportapp.util

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeFormatTest {

    @Test
    fun formatsMinutesSecondsAndMilliseconds() {
        assertEquals("0:00.000", TimeFormat.format(0L))
        assertEquals("0:12.345", TimeFormat.format(12_345L))
        assertEquals("1:23.456", TimeFormat.format(83_456L))
    }

    @Test
    fun negativeTimeIsClampedToZero() {
        assertEquals("0:00.000", TimeFormat.format(-50L))
    }
}
