package com.scrat.lprhud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class LogicTest {
    @Test fun plates() {
        assertEquals("ABC1234", PlateText.normalize("ABC 1234"))
        assertEquals("7XYZ123", PlateText.normalize("7xyz-123"))
        assertNull(PlateText.normalize("TOYOTA"))
        assertNull(PlateText.normalize("2021"))
        assertNull(PlateText.normalize("AB1"))
        assertNull(PlateText.normalize("ABCDEFGH123"))
    }

    private fun utc(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(y, mo - 1, d, h, mi) }.timeInMillis

    @Test fun sunNoonChicago() {
        // Chicago, 2026-06-21 ~ solar noon (17:50 UTC): elevation ~ 71.6°, azimuth ~ 180°
        val p = SunCalc.position(utc(2026, 6, 21, 17, 50), 41.88, -87.63)
        assertEquals(71.6, p.elevationDeg, 1.0)
        assertEquals(180.0, p.azimuthDeg, 6.0)
        assertEquals("S", SunCalc.compass(p.azimuthDeg))
    }

    @Test fun sunsetChicagoDecember() {
        // 2026-12-03 14:02 CST (20:02 UTC), sunset ~16:20 CST (22:20 UTC)
        val now = utc(2026, 12, 3, 20, 2)
        val set = SunCalc.nextSunset(now, 41.88, -87.63)
        assertNotNull(set)
        val diffMin = (set!! - utc(2026, 12, 3, 22, 20)) / 60000.0
        assertTrue("sunset off by $diffMin min", kotlin.math.abs(diffMin) < 6)
        val p = SunCalc.position(now, 41.88, -87.63)
        assertTrue(p.elevationDeg in 15.0..25.0)
        assertTrue(SunCalc.compass(p.azimuthDeg) in setOf("SSW", "SW", "S"))
    }

    @Test fun noSunsetWhenDown() {
        assertNull(SunCalc.nextSunset(utc(2026, 12, 4, 6, 0), 41.88, -87.63))
    }
}
