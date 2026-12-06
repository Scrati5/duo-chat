package com.scrat.lprhud

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

/** GPS + weather (Open-Meteo, no key) + sun position. */
class EnvMonitor(private val ctx: Context) {
    @Volatile var location: Location? = null; private set
    @Volatile var tempC: Double? = null; private set
    @Volatile var cloudCover: Int? = null; private set
    @Volatile var weatherCode: Int? = null; private set
    @Volatile var rainChanceToday: Int? = null; private set
    @Volatile var isDay: Boolean = true; private set

    private var sunsetCache: Long? = null
    private var sunsetComputedAt = 0L
    private var lastWeatherAt = 0L
    private var lastWeatherLoc: Location? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fused = LocationServices.getFusedLocationProviderClient(ctx)

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            location = loc
            maybeFetchWeather(loc)
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        try {
            val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
                .setMinUpdateIntervalMillis(500L)
                .build()
            fused.requestLocationUpdates(req, callback, Looper.getMainLooper())
            fused.lastLocation.addOnSuccessListener { if (it != null && location == null) { location = it; maybeFetchWeather(it) } }
        } catch (_: SecurityException) {
        }
    }

    fun stop() {
        fused.removeLocationUpdates(callback)
    }

    fun destroy() {
        stop(); scope.cancel()
    }

    private fun maybeFetchWeather(loc: Location) {
        val now = System.currentTimeMillis()
        val moved = lastWeatherLoc?.distanceTo(loc)?.let { it > 5000 } ?: true
        if (now - lastWeatherAt < 10 * 60_000L && !moved) return
        lastWeatherAt = now
        lastWeatherLoc = loc
        scope.launch {
            try {
                val url = URL(
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f".format(java.util.Locale.US, loc.latitude, loc.longitude) +
                        "&current=temperature_2m,cloud_cover,weather_code,is_day" +
                        "&daily=precipitation_probability_max&timezone=auto&forecast_days=1"
                )
                val conn = url.openConnection() as HttpURLConnection
                conn.connectTimeout = 8000; conn.readTimeout = 8000
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val j = JSONObject(body)
                val cur = j.getJSONObject("current")
                tempC = cur.optDouble("temperature_2m")
                cloudCover = cur.optInt("cloud_cover")
                weatherCode = cur.optInt("weather_code")
                isDay = cur.optInt("is_day", 1) == 1
                val daily = j.optJSONObject("daily")
                rainChanceToday = daily?.optJSONArray("precipitation_probability_max")?.optInt(0)
            } catch (_: Exception) {
                lastWeatherAt = now - 9 * 60_000L // retry in a minute
            }
        }
    }

    fun gpsLine(): String {
        val l = location ?: return "GPS SEARCHING"
        val age = System.currentTimeMillis() - l.time
        if (age > 15_000) return "GPS STALE"
        return "GPS LOCK ±${l.accuracy.roundToInt()} M"
    }

    fun speedMps(): Float = location?.let { if (it.hasSpeed()) it.speed else 0f } ?: 0f

    fun envLine(fahrenheit: Boolean): String {
        val t = tempC ?: return "WX // ACQUIRING"
        val temp = if (fahrenheit) "${(t * 9 / 5 + 32).roundToInt()}°F" else "${t.roundToInt()}°C"
        val sky = describe(weatherCode, cloudCover)
        val rain = rainChanceToday?.let { " // RAIN $it% TODAY" } ?: ""
        return "$temp // $sky$rain"
    }

    fun sunLine(): String {
        val l = location ?: return "-- // NO FIX"
        val now = System.currentTimeMillis()
        val pos = SunCalc.position(now, l.latitude, l.longitude)
        if (now - sunsetComputedAt > 60_000L) {
            sunsetCache = SunCalc.nextSunset(now, l.latitude, l.longitude)
            sunsetComputedAt = now
        }
        val left = sunsetCache?.let { it - now }
        val leftStr = if (left == null || left <= 0) "SUN DOWN" else {
            val s = left / 1000
            "DAYLIGHT LEFT %d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60)
        }
        return "%.1f° %s // %s".format(pos.elevationDeg, SunCalc.compass(pos.azimuthDeg), leftStr)
    }

    fun sunElevation(): Double? = location?.let { SunCalc.position(System.currentTimeMillis(), it.latitude, it.longitude).elevationDeg }

    fun skyRows(): List<Pair<String, String>> {
        val cc = cloudCover
        val elev = sunElevation()
        val cover = when {
            cc == null -> "UNKNOWN"
            cc >= 88 -> "OVERCAST $cc%"
            cc >= 60 -> "MOSTLY CLOUDY $cc%"
            cc >= 30 -> "PARTLY CLOUDY $cc%"
            cc >= 10 -> "MOSTLY CLEAR $cc%"
            else -> "CLEAR $cc%"
        }
        val light = when {
            elev != null && elev < -6 -> "NIGHT // ARTIFICIAL"
            elev != null && elev < 6 -> "GOLDEN // LONG SHADOWS"
            cc != null && cc >= 80 -> "DIFFUSE // NO SHADOWS"
            cc != null && cc >= 40 -> "MIXED // SOFT SHADOWS"
            cc != null -> "DIRECT // HARD SHADOWS"
            else -> "--"
        }
        return listOf("COVER" to cover, "LIGHT" to light)
    }

    fun skyTitle(): String {
        val cc = cloudCover ?: return "SKY // SCANNING"
        val code = weatherCode ?: 0
        return when {
            code in 51..67 || code in 80..82 -> "SKY // PRECIP"
            code in 71..77 || code in 85..86 -> "SKY // SNOW"
            code >= 95 -> "SKY // STORM CELL"
            code == 45 || code == 48 -> "SKY // FOG BANK"
            cc >= 88 -> "SKY // CLOUD DECK"
            cc >= 30 -> "SKY // BROKEN CLOUD"
            else -> "SKY // CLEAR"
        }
    }

    private fun describe(code: Int?, cc: Int?): String = when (code) {
        null -> "--"
        0 -> "CLEAR"
        1 -> "MOSTLY CLEAR"
        2 -> "PARTLY CLOUDY"
        3 -> "CLOUDY"
        45, 48 -> "FOG"
        in 51..57 -> "DRIZZLE"
        in 61..67 -> "RAIN"
        in 71..77 -> "SNOW"
        in 80..82 -> "SHOWERS"
        in 85..86 -> "SNOW SHOWERS"
        in 95..99 -> "T-STORM"
        else -> if ((cc ?: 0) > 60) "CLOUDY" else "FAIR"
    }
}
