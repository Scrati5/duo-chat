package com.scrat.lprhud

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** NOAA-style solar position. Accurate to well under a degree, plenty for a HUD. */
object SunCalc {
    data class Pos(val elevationDeg: Double, val azimuthDeg: Double)

    private fun rad(d: Double) = d * PI / 180.0
    private fun deg(r: Double) = r * 180.0 / PI

    fun position(epochMs: Long, lat: Double, lon: Double): Pos {
        val jd = epochMs / 86400000.0 + 2440587.5
        val t = (jd - 2451545.0) / 36525.0
        val l0 = (280.46646 + t * (36000.76983 + t * 0.0003032)).mod(360.0)
        val m = 357.52911 + t * (35999.05029 - 0.0001537 * t)
        val e = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)
        val c = sin(rad(m)) * (1.914602 - t * (0.004817 + 0.000014 * t)) +
            sin(rad(2 * m)) * (0.019993 - 0.000101 * t) + sin(rad(3 * m)) * 0.000289
        val trueLong = l0 + c
        val omega = 125.04 - 1934.136 * t
        val appLong = trueLong - 0.00569 - 0.00478 * sin(rad(omega))
        val eps0 = 23.0 + (26.0 + (21.448 - t * (46.815 + t * (0.00059 - t * 0.001813))) / 60.0) / 60.0
        val eps = eps0 + 0.00256 * cos(rad(omega))
        val decl = asin(sin(rad(eps)) * sin(rad(appLong)))
        val y = tan(rad(eps / 2)).let { it * it }
        val eqTime = 4 * deg(
            y * sin(2 * rad(l0)) - 2 * e * sin(rad(m)) + 4 * e * y * sin(rad(m)) * cos(2 * rad(l0)) -
                0.5 * y * y * sin(4 * rad(l0)) - 1.25 * e * e * sin(2 * rad(m))
        )
        val minutesUtc = (epochMs / 60000.0).mod(1440.0)
        val tst = (minutesUtc + eqTime + 4 * lon).mod(1440.0)
        var ha = tst / 4 - 180
        if (ha < -180) ha += 360
        val latR = rad(lat)
        val cosZen = (sin(latR) * sin(decl) + cos(latR) * cos(decl) * cos(rad(ha))).coerceIn(-1.0, 1.0)
        val zen = acos(cosZen)
        val elev = 90 - deg(zen)
        val az = (deg(atan2(sin(rad(ha)), cos(rad(ha)) * sin(latR) - tan(decl) * cos(latR))) + 180).mod(360.0)
        // Rough refraction correction near the horizon
        val refr = if (elev > -0.575 && elev < 85) 1.02 / tan(rad(elev + 10.3 / (elev + 5.11))) / 60.0 else 0.0
        return Pos(elev + refr, az)
    }

    /** Next time (epoch ms) the sun sets, or null if it is already down / doesn't set in 24h. */
    fun nextSunset(fromMs: Long, lat: Double, lon: Double): Long? {
        if (position(fromMs, lat, lon).elevationDeg < -0.833) return null
        var t = fromMs
        val end = fromMs + 24 * 3600_000L
        while (t < end) {
            val next = t + 5 * 60_000L
            if (position(next, lat, lon).elevationDeg < -0.833) {
                var lo = t; var hi = next
                while (hi - lo > 1000) {
                    val mid = (lo + hi) / 2
                    if (position(mid, lat, lon).elevationDeg < -0.833) hi = mid else lo = mid
                }
                return hi
            }
            t = next
        }
        return null
    }

    fun compass(az: Double): String {
        val names = arrayOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
        return names[(((az + 11.25) / 22.5).toInt()).mod(16)]
    }
}
