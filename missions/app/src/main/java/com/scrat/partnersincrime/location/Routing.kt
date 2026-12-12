package com.scrat.partnersincrime.location

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** GPS route via the public OSRM demo server. Falls back to a straight line when it's unreachable. */
object Routing {
    suspend fun route(fromLat: Double, fromLng: Double, toLat: Double, toLng: Double): List<Pair<Double, Double>> =
        withContext(Dispatchers.IO) {
            try {
                val url = URL(
                    "https://router.project-osrm.org/route/v1/driving/$fromLng,$fromLat;$toLng,$toLat?overview=full&geometries=geojson",
                )
                val c = url.openConnection() as HttpURLConnection
                c.connectTimeout = 8000; c.readTimeout = 8000
                c.setRequestProperty("User-Agent", "PartnersInCrime-Android")
                val body = c.inputStream.bufferedReader().use { it.readText() }
                val coords = JSONObject(body).getJSONArray("routes").getJSONObject(0)
                    .getJSONObject("geometry").getJSONArray("coordinates")
                (0 until coords.length()).map { val p = coords.getJSONArray(it); p.getDouble(1) to p.getDouble(0) }
                    .ifEmpty { listOf(fromLat to fromLng, toLat to toLng) }
            } catch (e: Exception) {
                listOf(fromLat to fromLng, toLat to toLng)
            }
        }
}
