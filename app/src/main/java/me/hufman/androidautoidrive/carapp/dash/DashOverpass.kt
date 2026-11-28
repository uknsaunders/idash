package me.hufman.androidautoidrive.carapp.dash

import android.util.Log
import me.hufman.androidautoidrive.ConnectionLog
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * i3D: OpenStreetMap lookups (chargers, public toilets, speed limits) done on the phone side.
 * From the car screen these could hang with no answer, so here each server gets a time limit,
 * and if the main Overpass server is busy or broken, two community mirrors are tried.
 */
object DashOverpass {
	private const val TAG = "i3DOverpass"
	private const val AGENT = "i3D/1.0 (BMW i3 dashboard; github.com/uknsaunders/idash)"
	private val SERVERS = listOf(
		"https://overpass-api.de/api/interpreter",
		"https://overpass.private.coffee/api/interpreter",
		"https://overpass.kumi.systems/api/interpreter")

	/** The answer as JSON text, or null and what went wrong with each server */
	fun query(query: String, what: String): Pair<String?, String?> {
		val problems = ArrayList<String>()
		// the Overpass servers were timing out most of the day, so each kind of lookup first tries a service
		// that answers quickly: the route server for speed limits, Nominatim for chargers and toilets
		try {
			val quick = when (what) {
				"speed limits" -> valhallaLimit(query)
				"toilets" -> nominatim(query, "toilets", "toilets")
				"chargers" -> nominatim(query, "charging station", "charging_station")
				else -> null
			}
			if (quick != null) {
				if (what != "speed limits") ConnectionLog.event("OpenStreetMap: ${quick.getJSONArray("elements").length()} $what from Nominatim")
				return Pair(quick.toString(), null)
			}
		} catch (e: Exception) {
			problems.add("${if (what == "speed limits") "Valhalla" else "Nominatim"}: ${e.javaClass.simpleName} ${e.message ?: ""}".trim())
		}
		for (server in SERVERS) {
			val host = URL(server).host
			try {
				val connection = URL(server).openConnection() as HttpURLConnection
				connection.connectTimeout = 6000
				connection.readTimeout = 12000
				connection.requestMethod = "POST"
				connection.doOutput = true
				connection.setRequestProperty("User-Agent", AGENT)
				connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
				connection.outputStream.use { it.write(("data=" + URLEncoder.encode(query, "UTF-8")).toByteArray()) }
				val code = connection.responseCode
				val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
					?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
				connection.disconnect()
				if (code !in 200..299) { problems.add("$host HTTP $code"); continue }
				val json = JSONObject(body)
				val count = json.optJSONArray("elements")?.length() ?: 0
				if (what != "speed limits") ConnectionLog.event("OpenStreetMap: $count $what from $host")
				return Pair(json.toString(), null)
			} catch (e: Exception) {
				Log.w(TAG, "$host didn't answer", e)
				problems.add("$host: ${e.javaClass.simpleName} ${e.message ?: ""}".trim())
			}
		}
		val message = problems.joinToString("; ")
		ConnectionLog.problem("OpenStreetMap lookup for $what failed: $message".take(300))
		return Pair(null, message)
	}

	private fun around(query: String): Triple<Double, Double, Int> {
		val at = Regex("around:(\\d+),(-?[\\d.]+),(-?[\\d.]+)").find(query) ?: throw Exception("no position in the question")
		return Triple(at.groupValues[2].toDouble(), at.groupValues[3].toDouble(), at.groupValues[1].toInt())
	}

	private fun get(address: String, body: String? = null): String {
		val connection = URL(address).openConnection() as HttpURLConnection
		connection.connectTimeout = 6000
		connection.readTimeout = 10000
		connection.setRequestProperty("User-Agent", AGENT)
		if (body != null) {
			connection.requestMethod = "POST"
			connection.doOutput = true
			connection.setRequestProperty("Content-Type", "application/json")
			connection.outputStream.use { it.write(body.toByteArray()) }
		}
		try {
			val code = connection.responseCode
			if (code !in 200..299) throw Exception("HTTP $code")
			return connection.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
		} finally { connection.disconnect() }
	}

	/** Places of one kind around the point in the question, from Nominatim, shaped like an Overpass answer */
	private fun nominatim(query: String, words: String, type: String): JSONObject {
		val (lat, lon, metres) = around(query)
		val dLat = metres / 111000.0
		val dLon = dLat / Math.cos(Math.toRadians(lat))
		val box = "${lon - dLon},${lat + dLat},${lon + dLon},${lat - dLat}"
		val list = org.json.JSONArray(get("https://nominatim.openstreetmap.org/search?format=jsonv2&q=" + URLEncoder.encode(words, "UTF-8") +
				"&viewbox=$box&bounded=1&limit=50&extratags=1"))
		val elements = org.json.JSONArray()
		for (i in 0 until list.length()) {
			val p = list.getJSONObject(i)
			if (p.optString("type") != type) continue
			val tags = p.optJSONObject("extratags") ?: JSONObject()
			p.optString("name").takeIf { it.isNotBlank() }?.let { tags.put("name", it) }
			elements.put(JSONObject().put("lat", p.optString("lat").toDouble()).put("lon", p.optString("lon").toDouble()).put("tags", tags))
		}
		if (elements.length() == 0) throw Exception("none found")
		return JSONObject().put("elements", elements)
	}

	/**
	 * The speed limit of the road at the point in the question, from the Valhalla route server's map,
	 * shaped like an Overpass answer. Jersey's limits are in mph; roads there tagged with just a number
	 * are read by Valhalla as km/h, so a number that only makes sense as mph is taken as mph.
	 */
	private fun valhallaLimit(query: String): JSONObject? {
		val (lat, lon, _) = around(query)
		val ask = JSONObject().put("costing", "auto").put("verbose", true)
			.put("locations", org.json.JSONArray().put(JSONObject().put("lat", lat).put("lon", lon).put("radius", 25)))
		val answer = org.json.JSONArray(get("https://valhalla1.openstreetmap.de/locate", ask.toString()))
		val edges = answer.optJSONObject(0)?.optJSONArray("edges") ?: return JSONObject().put("elements", org.json.JSONArray())
		val elements = org.json.JSONArray()
		val jersey = lat in 49.15..49.28 && lon in -2.27..-1.98
		for (i in 0 until edges.length()) {
			val kph = edges.getJSONObject(i).optJSONObject("edge")?.optInt("speed_limit", 0) ?: 0
			if (kph <= 0 || kph >= 250) continue
			val maxspeed = if (jersey) {
				val mph = Math.round(kph / 1.609344 / 5.0).toInt() * 5
				val sets = listOf(15, 20, 30, 40)
				"${if (mph in sets || kph !in sets) mph else kph} mph"
			} else kph.toString()
			elements.put(JSONObject().put("tags", JSONObject().put("maxspeed", maxspeed)))
		}
		return JSONObject().put("elements", elements)
	}
}
