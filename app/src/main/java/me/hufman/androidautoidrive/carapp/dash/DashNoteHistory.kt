package me.hufman.androidautoidrive.carapp.dash

import android.app.Notification
import android.content.Context
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject

/**
 * i3D: messages from the last day, kept on the phone, so the car's Alerts page still has them after
 * they've been read or swiped away on the phone, and ones that arrived before the car was connected.
 * Recorded by the notification listener whenever a notification arrives, car or no car.
 */
object DashNoteHistory {
	private const val PREFS = "i3d_note_history"
	private const val KEY = "notes"
	private const val KEEP_MS = 24 * 60 * 60 * 1000L
	private const val MAX = 25

	private val SKIP = setOf(Notification.CATEGORY_CALL, Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_PROGRESS,
		Notification.CATEGORY_SERVICE, Notification.CATEGORY_SYSTEM, Notification.CATEGORY_STATUS,
		Notification.CATEGORY_NAVIGATION, Notification.CATEGORY_ALARM, Notification.CATEGORY_STOPWATCH)

	/** The same rule as the Alerts page: a person-to-person kind of notification, not a player or a progress bar */
	fun worthKeeping(context: Context, sbn: StatusBarNotification): Boolean {
		val n = sbn.notification
		return !sbn.isOngoing && sbn.packageName != context.packageName && n.category !in SKIP &&
			(n.flags and Notification.FLAG_GROUP_SUMMARY) == 0
	}

	@Synchronized
	fun record(context: Context, sbn: StatusBarNotification, app: String) {
		if (!worthKeeping(context, sbn)) return
		val extras = sbn.notification.extras
		val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
		val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: ""
		if (title.isBlank() && text.isBlank()) return
		// an update to the same conversation replaces its earlier entry
		val kept = load(context).filter { it.optString("key") != sbn.key }
		val entry = JSONObject().put("app", app).put("title", title).put("text", text.take(160)).put("when", sbn.postTime).put("key", sbn.key)
		save(context, (listOf(entry) + kept))
	}

	/** Messages from the last day, newest first */
	@Synchronized
	fun recent(context: Context): List<JSONObject> = load(context)

	private fun load(context: Context): List<JSONObject> {
		val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
		val since = System.currentTimeMillis() - KEEP_MS
		return try {
			val array = JSONArray(raw)
			(0 until array.length()).map { array.getJSONObject(it) }.filter { it.optLong("when") > since }
		} catch (e: Exception) { emptyList() }
	}

	private fun save(context: Context, list: List<JSONObject>) {
		val array = JSONArray()
		list.sortedByDescending { it.optLong("when") }.take(MAX).forEach { array.put(it) }
		context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
	}
}
