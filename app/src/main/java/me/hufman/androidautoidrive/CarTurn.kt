package me.hufman.androidautoidrive

import android.content.BroadcastReceiver
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.util.Log

/**
 * i3D and the i3 Android Auto app are separate apps built from the same code, and both hear MyBMW when the
 * car connects. If both sign in to the car at the same moment, the car stops answering either of them.
 * So only one of them takes the car. The choice is kept by i3D (the Android Auto app asks i3D for it), and
 * it can be changed on either app's home screen. With only one of the two installed, that one always connects.
 */
object CarTurn {
	private const val TAG = "CarTurn"
	const val I3D = "me.hufman.androidautoidrive.i3dash"
	const val ANDROID_AUTO = "me.hufman.androidautoidrive.androidauto"
	/** The original AAIdrive from the Play Store, which connects whenever it's installed */
	const val ORIGINAL = "me.hufman.androidautoidrive"
	const val ACTION_CHANGED = "me.hufman.androidautoidrive.CAR_TURN_CHANGED"
	private const val PREFS = "i3_car_turn"
	private const val KEY = "app"

	/** Whether MainService is running in this app, so a change only stops a service that is there */
	@Volatile var serviceRunning = false

	private fun uri(pkg: String) = Uri.parse("content://$pkg.carturn")

	fun name(pkg: String) = if (pkg == ANDROID_AUTO) "the i3 Android Auto app" else "i3D"

	fun installed(context: Context, pkg: String): Boolean = try {
		val info = context.packageManager.getApplicationInfo(pkg, 0)
		info.enabled
	} catch (e: PackageManager.NameNotFoundException) { false }

	/** The other one of i3D and the Android Auto app, or null for any other build of the app */
	fun sibling(context: Context): String? = when (context.packageName) {
		I3D -> ANDROID_AUTO
		ANDROID_AUTO -> I3D
		else -> null
	}

	/** Both are installed, so the choice matters */
	fun bothInstalled(context: Context): Boolean = sibling(context)?.let { installed(context, it) } == true

	internal fun localChoice(context: Context): String =
		context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, I3D) ?: I3D

	internal fun setLocalChoice(context: Context, app: String) {
		context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, app).apply()
	}

	/** Which app takes the car: I3D or ANDROID_AUTO */
	fun chosen(context: Context): String {
		if (context.packageName == I3D) return localChoice(context)
		if (!installed(context, I3D)) return context.packageName
		return try {
			context.contentResolver.call(uri(I3D), "get", null, null)?.getString(KEY) ?: localChoice(context)
		} catch (e: Exception) {
			// an older i3D without the choice: it always connects, so this app stands aside
			Log.w(TAG, "Couldn't ask i3D which app takes the car", e)
			I3D
		}
	}

	/** True when this app should connect to the car */
	fun myTurn(context: Context): Boolean {
		if (!bothInstalled(context)) return true
		return chosen(context) == context.packageName
	}

	/** Gives the car to [app], tells the other app, and starts or stops this app's connection to match */
	fun choose(context: Context, app: String) {
		setLocalChoice(context, app)
		if (context.packageName != I3D && installed(context, I3D)) {
			try {
				context.contentResolver.call(uri(I3D), "set", app, null)
			} catch (e: Exception) {
				Log.w(TAG, "Couldn't tell i3D the choice", e)
			}
		}
		ConnectionLog.event("Chosen on the phone: ${name(app)} connects to the car")
		sibling(context)?.let { other ->
			context.sendBroadcast(Intent(ACTION_CHANGED).setPackage(other))
		}
		follow(context)
	}

	/** Starts this app's connection if it now has the car, or stops it if it doesn't */
	fun follow(context: Context) {
		try {
			if (myTurn(context)) {
				val intent = Intent(context, MainService::class.java).setAction(MainService.ACTION_START)
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent) else context.startService(intent)
			} else if (serviceRunning) {
				context.startService(Intent(context, MainService::class.java).setAction(MainService.ACTION_STOP))
			}
		} catch (e: Exception) {
			// Android doesn't let an app in the background start its service: it connects with the next drive
			Log.w(TAG, "Couldn't change the connection now", e)
			ConnectionLog.event("${name(context.packageName)} will connect next time the phone is plugged into the car")
		}
	}

	/** The other app changed the choice */
	class Receiver: BroadcastReceiver() {
		override fun onReceive(context: Context, intent: Intent) {
			if (intent.action == ACTION_CHANGED) follow(context.applicationContext)
		}
	}

	/** i3D keeps the choice, and the Android Auto app (signed with the same key) reads and sets it here */
	class Provider: ContentProvider() {
		override fun onCreate() = true

		override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
			val context = context ?: return null
			if (context.packageManager.checkSignatures(Binder.getCallingUid(), Process.myUid()) != PackageManager.SIGNATURE_MATCH) {
				throw SecurityException("Only i3D's own apps may ask")
			}
			when (method) {
				"get" -> {}
				"set" -> if (arg == I3D || arg == ANDROID_AUTO) setLocalChoice(context, arg)
				else -> return null
			}
			return Bundle().apply { putString(KEY, localChoice(context)) }
		}

		override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
		override fun getType(uri: Uri): String? = null
		override fun insert(uri: Uri, values: ContentValues?): Uri? = null
		override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
		override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
	}
}
