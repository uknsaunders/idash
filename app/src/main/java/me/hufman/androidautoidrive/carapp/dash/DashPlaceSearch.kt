package me.hufman.androidautoidrive.carapp.dash

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import me.hufman.androidautoidrive.maps.CarLocationProvider
import me.hufman.androidautoidrive.maps.LatLong
import me.hufman.androidautoidrive.maps.MapPlaceSearch
import me.hufman.androidautoidrive.maps.MapResult

/**
 * Destination search for the iDrive "Search" entry.
 * Saved places come first, then charging points ("charger"), what3words addresses, and OpenStreetMap place names.
 */
class DashPlaceSearch(private val locationProvider: CarLocationProvider,
                      private val context: Context): MapPlaceSearch {
	companion object {
		const val TAG = "i3DashSearch"
		private val CHARGER_WORDS = Regex("charg|ev point|ev station|plug", RegexOption.IGNORE_CASE)
	}

	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

	// the letter wheel asks again with every letter: wait for a pause, and only look up the latest words
	@Volatile private var latestQuery = ""

	/**
	 * Before anything is typed: Home and Work first, then the other saved places and recent destinations,
	 * so a regular trip is one press. One or two letters narrow that list straight away.
	 * From three letters: the matching saved and recent places, then places found as you type
	 * (Google if a key is set, else Photon, which is made for search-as-you-type), nearest the car first.
	 */
	override fun searchLocationsAsync(query: String): Deferred<List<MapResult>> = scope.async {
		latestQuery = query
		val text = query.trim()
		if (text.isEmpty()) me.hufman.androidautoidrive.ConnectionLog.event("Letter wheel opened: showing saved and recent places")
		try {
			val here = locationProvider.currentLocation
			val near = here?.let { Pair(it.latitude, it.longitude) } ?: DashStore.homeArea(context)
			val mine = ownPlaces(text)
			// a saved place's exact name (the one-press list in the car's menu uses these): no need to search
			if (text.length < 3 || mine.any { it.first.name.equals(text, ignoreCase = true) }) {
				return@async mine.map { (place, kind) -> result(place, kind, here) }
			}
			kotlinx.coroutines.delay(600)
			if (query != latestQuery) return@async emptyList<MapResult>()
			DashDestinations.googleKey = DashStore.googleKey(context)
			DashDestinations.w3wKey = DashStore.w3wKey(context)

			val callOnly = text.startsWith("call ", ignoreCase = true)
			val calls = contacts(if (callOnly) text.substring(5).trim() else text)
			if (callOnly) return@async calls

			val found = mutableListOf<Resolved>()
			if (CHARGER_WORDS.containsMatchIn(text) && near != null) {
				found.addAll(DashDestinations.chargers(near.first, near.second).take(8))
			} else {
				val started = System.currentTimeMillis()
				val result = DashDestinations.typeahead(text, near)
				me.hufman.androidautoidrive.ConnectionLog.event("Letter wheel search \"$text\": ${result.items.size} found by ${result.source} " +
						"in ${(System.currentTimeMillis() - started) / 100 / 10.0} s" + (result.error?.let { " - $it" } ?: ""))
				found.addAll(result.items)
			}
			val seen = mine.map { "${it.first.lat.toFloat()},${it.first.lon.toFloat()}" }.toHashSet()
			mine.map { (place, kind) -> result(place, kind, here) } + calls +
				found.filter { seen.add("${it.lat.toFloat()},${it.lon.toFloat()}") }.map { result(it, null, here) }
		} catch (e: Exception) {
			Log.w(TAG, "Search failed for $query", e)
			me.hufman.androidautoidrive.ConnectionLog.problem("Letter wheel search \"$query\" failed: $e".take(200))
			emptyList()
		}
	}

	/** Saved places (Home and Work first) and recent destinations whose name has the text in it, or all of them when nothing is typed */
	private fun ownPlaces(text: String): List<Pair<Resolved, String>> {
		val saved = DashStore.places(context).sortedBy {
			when (it.name.lowercase()) { "home" -> 0; "work" -> 1; else -> 2 }
		}
		val names = saved.map { it.name.lowercase() }.toHashSet()
		val recent = DashStore.recents(context).filter { names.add(it.name.lowercase()) }
		val all = saved.map { Pair(it, "Saved") } + recent.map { Pair(it, "Recent") }
		if (text.isEmpty()) return all.take(12)
		return all.filter { it.first.name.contains(text, ignoreCase = true) }
			.sortedBy { if (it.first.name.startsWith(text, ignoreCase = true)) 0 else 1 }.take(8)
	}

	private fun result(place: Resolved, kind: String?, here: android.location.Location?): MapResult {
		val location = LatLong(place.lat, place.lon)
		val distance = here?.let { LatLong(it.latitude, it.longitude).distanceFrom(location).toFloat() }
		val detail = listOfNotNull(kind, place.detail?.takeIf { it.isNotBlank() }).joinToString(" · ").ifBlank { null }
		return MapResult("${place.lat},${place.lon}", place.name, detail, location, distance)
	}

	/** Phone contacts whose name contains the text, shown as "Call name" rows that the car dials when chosen */
	private fun contacts(text: String): List<MapResult> {
		if (text.length < 2) return emptyList()
		if (context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return emptyList()
		val results = mutableListOf<MapResult>()
		try {
			val phone = android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI
			context.contentResolver.query(phone,
				arrayOf(android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER,
					android.provider.ContactsContract.CommonDataKinds.Phone.TYPE, android.provider.ContactsContract.CommonDataKinds.Phone.LABEL),
				"${android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?", arrayOf("%$text%"),
				"${android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC")?.use { cursor ->
				val seen = HashSet<String>()
				while (cursor.moveToNext() && results.size < 6) {
					val name = cursor.getString(0) ?: continue
					val number = cursor.getString(1) ?: continue
					if (seen.add(number.filter { it.isDigit() || it == '+' })) {
						// say which number this is (Mobile, Work...), for people with more than one
						val kind = try {
							android.provider.ContactsContract.CommonDataKinds.Phone.getTypeLabel(context.resources, cursor.getInt(2), cursor.getString(3))?.toString() ?: ""
						} catch (e: Exception) { "" }
						results.add(MapResult("tel:$number", "Call $name", if (kind.isBlank()) number else "$kind · $number"))
					}
				}
			}
		} catch (e: Exception) {
			Log.w(TAG, "Couldn't look up contacts", e)
		}
		val wanted = "Call $text"
		return results.sortedBy { if (it.name.equals(wanted, ignoreCase = true)) 0 else 1 }
	}

	/** Saved places, then starred contacts as "Call name", for the one-press list in the car menu */
	override fun quickEntries(): List<String> {
		val entries = mutableListOf<String>()
		try {
			entries.addAll(DashStore.places(context).map { it.name }.take(6))
			if (context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
				val phone = android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI
				context.contentResolver.query(phone,
					arrayOf(android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME),
					"${android.provider.ContactsContract.CommonDataKinds.Phone.STARRED} = 1", null,
					"${android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC")?.use { cursor ->
					val seen = LinkedHashSet<String>()
					while (cursor.moveToNext() && seen.size < 8) {
						cursor.getString(0)?.let { seen.add(it) }
					}
					entries.addAll(seen.map { "Call $it" })
				}
			}
		} catch (e: Exception) {
			Log.w(TAG, "Couldn't build the quick list", e)
		}
		return entries
	}

	override fun resultInformationAsync(resultId: String): Deferred<MapResult?> = scope.async {
		val parts = resultId.split(",")
		val lat = parts.getOrNull(0)?.toDoubleOrNull()
		val lon = parts.getOrNull(1)?.toDoubleOrNull()
		if (lat != null && lon != null) {
			MapResult(resultId, "", null, LatLong(lat, lon))
		} else null
	}
}
