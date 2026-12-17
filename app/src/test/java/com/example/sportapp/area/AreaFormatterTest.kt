package com.example.sportapp.area

import org.junit.Assert.assertEquals
import org.junit.Test

class AreaFormatterTest {

    @Test
    fun formatsSquareMetersAndHectares() {
        assertEquals("150 m²", AreaFormatter.formatArea(150.0))
        assertEquals("2.50 ha", AreaFormatter.formatArea(25_000.0))
        assertEquals("12.3 m²", AreaFormatter.formatArea(12.34))
        assertEquals("5.00 m²", AreaFormatter.formatArea(5.0))
    }

    @Test
    fun formatsDistancesAndAccuracy() {
        assertEquals("1,234.6 m", AreaFormatter.formatDistance(1234.56))
        assertEquals("—", AreaFormatter.formatAccuracy(null))
        assertEquals("±5 m", AreaFormatter.formatAccuracy(5.2f))
    }
}
