package me.hufman.androidautoidrive.carapp.dash

import android.util.Log
import me.hufman.androidautoidrive.ConnectionLog
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * i3D: driving routes, asked for on the phone so each server gets a time limit and the answer is logged.
 *
 * First choice is Valhalla on the FOSSGIS community server (the one openstreetmap.org's own directions use).
 * Asked for in OSRM's layout, it also sends, for each stretch of the route, the speed limit, and for each turn,
 * the lanes and a ready-written spoken direction in British English. It can offer up to two other routes.
 * If Valhalla doesn't answer, the OSRM demo server and then the FOSSGIS OSRM server give a plain route.
 *
 * Every answer is OSRM-shaped JSON with the line as GeoJSON, plus "source": "valhalla" or "osrm".
 */
object DashRouting {
	private const val TAG = "i3DRouting"
	private const val AGENT = "i3D/1.0 (BMW i3 dashboard; github.com/uknsaunders/idash)"
	private const val VALHALLA = "https://valhalla1.openstreetmap.de/route"

	/** [ask] is {from:[lon,lat], to:[lon,lat], heading?, miles?, alternates?} from the car page */
	fun route(ask: JSONObject): Pair<JSONObject?, String?> {
		val from = ask.getJSONArray("from")
		val to = ask.getJSONArray("to")
		val problems = ArrayList<String>()
		val started = System.currentTimeMillis()
		try {
			val answer = valhalla(from, to, ask)
			ConnectionLog.event("Route from Valhalla in ${(System.currentTimeMillis() - started) / 100 / 10.0} s: " +
					"${answer.optJSONArray("routes")?.length() ?: 0} route(s)")
			return Pair(answer.put("source", "valhalla"), null)
		} catch (e: Exception) {
			Log.w(TAG, "Valhalla didn't give a route", e)
			problems.add("Valhalla: ${e.message ?: e.javaClass.simpleName}")
		}
		for (server in listOf("https://router.project-osrm.org/route/v1/driving/", "https://routing.openstreetmap.de/routed-car/route/v1/driving/")) {
			val host = URL(server).host
			try {
				val url = server + "${from.getDouble(0)},${from.getDouble(1)};${to.getDouble(0)},${to.getDouble(1)}" +
						"?overview=full&geometries=geojson&steps=true"
				val (code, body) = send(url, null, 15000)
				if (code !in 200..299) throw Exception("HTTP $code")
				val answer = JSONObject(body)
				if ((answer.optJSONArray("routes")?.length() ?: 0) == 0) throw Exception(answer.optString("message", "no route"))
				ConnectionLog.problem("Route came from $host instead (no speed limits or lanes): ${problems.joinToString("; ")}".take(250))
				return Pair(answer.put("source", "osrm"), null)
			} catch (e: Exception) {
				Log.w(TAG, "$host didn't give a route", e)
				problems.add("$host: ${e.message ?: e.javaClass.simpleName}")
			}
		}
		val message = problems.joinToString("; ")
		ConnectionLog.problem("No route: $message".take(300))
		return Pair(null, message)
	}

	private fun valhalla(from: JSONArray, to: JSONArray, ask: JSONObject): JSONObject {
		val start = JSONObject().put("lat", from.getDouble(1)).put("lon", from.getDouble(0))
		// which way the car is facing, so a new route after a wrong turn doesn't begin with a U-turn
		if (ask.has("heading") && !ask.isNull("heading")) {
			start.put("heading", ((ask.getDouble("heading") % 360) + 360) % 360).put("heading_tolerance", 60)
		}
		val body = JSONObject()
			.put("locations", JSONArray().put(start).put(JSONObject().put("lat", to.getDouble(1)).put("lon", to.getDouble(0))))
			.put("costing", "auto")
			.put("units", if (ask.optBoolean("miles", true)) "miles" else "kilometers")
			.put("language", "en-GB")
			.put("format", "osrm")
			.put("shape_format", "geojson")
			.put("banner_instructions", true)
			.put("voice_instructions", true)
			.put("filters", JSONObject().put("action", "include").put("attributes", JSONArray()
				.put("shape_attributes.speed_limit").put("shape_attributes.length")))
		val alternates = ask.optInt("alternates", 2)
		if (alternates > 0) body.put("alternates", alternates)
		val (code, reply) = send(VALHALLA, body.toString(), 20000)
		val json = try { JSONObject(reply) } catch (e: Exception) { null }
		if (code !in 200..299) {
			val why = json?.optString("error")?.takeIf { it.isNotBlank() } ?: reply.take(80)
			throw Exception("HTTP $code $why".trim())
		}
		if (json == null || (json.optJSONArray("routes")?.length() ?: 0) == 0) throw Exception("no route in the answer")
		return json
	}

	/** GET (body null) or POST JSON; the status and the body, even for an error */
	private fun send(address: String, body: String?, readMs: Int): Pair<Int, String> {
		val connection = URL(address).openConnection() as HttpURLConnection
		connection.connectTimeout = 8000
		connection.readTimeout = readMs
		connection.setRequestProperty("User-Agent", AGENT)
		try {
			if (body != null) {
				connection.requestMethod = "POST"
				connection.doOutput = true
				connection.setRequestProperty("Content-Type", "application/json")
				connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
			}
			val code = connection.responseCode
			val text = (if (code in 200..299) connection.inputStream else connection.errorStream)
				?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
			return Pair(code, text)
		} finally {
			connection.disconnect()
		}
	}
}
