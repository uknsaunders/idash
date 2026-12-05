package me.hufman.androidautoidrive

import android.app.*
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.PermissionChecker
import com.bmwgroup.connected.car.app.BrandType
import io.bimmergestalt.idriveconnectkit.CDS
import io.bimmergestalt.idriveconnectkit.android.CarAPIAppInfo
import io.bimmergestalt.idriveconnectkit.android.CarAppAssetResources
import io.bimmergestalt.idriveconnectkit.android.IDriveConnectionReceiver
import io.bimmergestalt.idriveconnectkit.android.security.SecurityAccess
import me.hufman.androidautoidrive.addons.AddonsService
import me.hufman.androidautoidrive.carapp.*
import me.hufman.androidautoidrive.carapp.carinfo.CarInformationDiscoveryService
import me.hufman.androidautoidrive.cds.CDSEventHandler
import me.hufman.androidautoidrive.cds.CDSVehicleLanguage
import me.hufman.androidautoidrive.connections.BtStatus
import me.hufman.androidautoidrive.connections.MyBmwLink
import me.hufman.androidautoidrive.connections.UsbStatus
import me.hufman.androidautoidrive.phoneui.DonationRequest
import me.hufman.androidautoidrive.phoneui.NavHostActivity
import java.util.*

class MainService: Service() {
	companion object {
		const val TAG = "MainService"

		const val ACTION_START = "me.hufman.androidautoidrive.MainService.start"
		const val ACTION_STOP = "me.hufman.androidautoidrive.MainService.stop"
		const val ACTION_SERVICE_MODULE = "me.hufman.androidautoidrive.carconnection.service"
		const val EXTRA_FOREGROUND = "EXTRA_FOREGROUND"

		const val CONNECTED_PROBE_TIMEOUT: Long = 2 * 60 * 1000     // if Bluetooth is connected
		const val DISCONNECTED_PROBE_TIMEOUT: Long = 20 * 1000      // if Bluetooth is not connected
		const val STARTUP_DEBOUNCE = 1500
		const val SECURITY_RETRY_DELAY = 5000L
		const val SERVICE_START_DEBOUNCE = 1500
	}

	val ONGOING_NOTIFICATION_ID = 20503
	val NOTIFICATION_CHANNEL_ID = "ConnectionNotification"

	var foregroundNotification: Notification? = null

	val appSettings by lazy { MutableAppSettingsReceiver(applicationContext) }
	val securityAccess by lazy { SecurityAccess.getInstance(applicationContext) }
	val iDriveConnectionReceiver = IDriveConnectionReceiver()   // start listening to car connection, if the AndroidManifest listener didn't start
	var carProberThread: CarProber? = null
	private var proberWaitLogged = false
	/** Starts in a row where the link dropped soon after connecting; reset once i3D gets onto the car screen */
	private var quickDrops = 0
	private var settleLogged: Long? = null
	private var connectedAt = 0L
	/** i3D: MyBMW's own reports on its link to the car; a change of state is a reason to look again */
	val myBmwLink by lazy { MyBmwLink(applicationContext) { handler.post { combinedCallback() } } }
	private var linkHoldLogged: Long? = null
	/** i3D: whether the car link was there at the last look, and since when, for the connection log */
	private var linkUp = false
	private var linkUpAt = 0L

	val securityServiceThread by lazy { SecurityServiceThread(securityAccess) }

	val carInformationObserver = CarInformationObserver()
	val carInformationUpdater by lazy { CarInformationUpdater(appSettings) }
	val cdsObserver = CDSEventHandler { _, _ -> combinedCallback() }

	val moduleServiceTimes = HashMap<String, Long>()
	val moduleServiceBindings = HashMap<String, ServiceConnection>()
	var addonsService: AddonsService? = null

	// reschedule a combinedCallback to make sure enough time has passed
	var connectionTime: Long? = null
	val combinedCallbackRunnable = Runnable {
		combinedCallback()
	}

	// detect if the phone has suspended or destroyed the app
	val backgroundInterruptionDetection by lazy { BackgroundInterruptionDetection.build(applicationContext) }

	// shut down probing after a timeout
	val handler = Handler(Looper.getMainLooper())
	var shutdownDeferredOnce = false        // whether we rescheduled shutdown after noticing Bluetooth still connected
	val shutdownTimeout = Runnable {
		if (!iDriveConnectionReceiver.isConnected || !securityAccess.isConnected()) {
			if (carLinkPresent()) {
				// i3D: the phone is still plugged into or paired with the car, so the link is likely
				// to come back (MyBMW restarting, a USB blip): keep trying instead of giving up
				if (!shutdownDeferredOnce) {
					ConnectionLog.problem("Still waiting for the car link - will keep trying while the phone is connected to the car")
				}
				shutdownDeferredOnce = true
				scheduleShutdownTimeout()
			} else {
				ConnectionLog.event("Phone no longer connected to the car, stopping")
				stopSelf()
			}
		}
	}

	// i3D: whether the phone is still plugged into the car, or connected to it over Bluetooth
	val usbStatus by lazy { UsbStatus(applicationContext) {}.apply { register() } }
	fun carLinkPresent(): Boolean = btStatus.isBTConnected || usbStatus.isUsbAccessoryConnected

	// i3D: if MyBMW's security service went away, keep asking for it again
	val securityRetry: Runnable by lazy { Runnable {
		if (!securityAccess.isConnected()) {
			Log.i(TAG, "Security service still missing, reconnecting")
			securityAccess.connect()
			handler.postDelayed(securityRetry, SECURITY_RETRY_DELAY)
		}
	} }
	// i3D: what was last written to the connection log, so each change is written once
	private var loggedState: String? = null

	// triggers repeated BLUETOOTH_UUID responses to the Connected app
	// which should trigger it to connect to the car
	val btStatus by lazy { BtStatus(applicationContext, {}).apply { register() } }
	val btfetchUuidsWithSdp: Runnable by lazy { Runnable {
		handler.removeCallbacks(btfetchUuidsWithSdp)
		if (!iDriveConnectionReceiver.isConnected) {
			btStatus.fetchUuidsWithSdp()

			// schedule as long as the car is connected
			if (btStatus.isA2dpConnected) {
				handler.postDelayed(btfetchUuidsWithSdp, 5000)
			}
		}
	} }

	override fun onCreate() {
		super.onCreate()
		CarTurn.serviceRunning = true

		backgroundInterruptionDetection.detectKilledPreviously()

		// only register listeners a single time

		// subscribe to configuration changes
		appSettings.callback = {
			combinedCallback()
		}
		// set up connection listeners
		securityAccess.callback = {
			combinedCallback()
		}
		iDriveConnectionReceiver.callback = {
			combinedCallback()
		}
		// start some more services as the capabilities are known
		carInformationObserver.callback = {
			combinedCallback()
		}
		// start some more services as the car language is discovered
		carInformationObserver.cdsData.addEventHandler(CDS.VEHICLE.LANGUAGE, 1000, cdsObserver)
	}

	override fun onBind(intent: Intent?): IBinder? {
		return null
	}

	override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
		AppSettings.loadSettings(applicationContext)
		if (AppSettings[AppSettings.KEYS.ENABLED_ANALYTICS].toBoolean()) {
			Analytics.init(applicationContext)
		}

		// show the notification, so we can be startForegroundService'd
		createNotificationChannel()
		startServiceNotification(iDriveConnectionReceiver.brand,
				ChassisCode.fromCode(carInformationObserver.capabilities["vehicle.type"] ?: "Unknown"),
				true)

		val action = intent?.action ?: ""
		if (action == ACTION_START || intent == null) {
			// i3D: a null intent means Android restarted this service after stopping it,
			// so carry on connecting instead of sitting idle until the next drive
			if (intent == null) ConnectionLog.event("Android restarted the connection service")
			handleActionStart()
		} else if (action == ACTION_STOP) {
			handleActionStop()
			stopSelf()
		}
		return START_STICKY
	}

	/**
	 * Android 15 and later: the "data sync" allowance for the day has run out. The service has to stop
	 * within a few seconds or Android stops the app with a crash. It starts again with the next drive.
	 */
	override fun onTimeout(startId: Int, fgsType: Int) {
		ConnectionLog.event("Android's daily time limit for the connection service ran out, so it stopped until the next drive")
		try {
			handleActionStop()
		} catch (e: Exception) {
			Log.w(TAG, "Problem stopping after the time limit", e)
		}
		stopForeground(STOP_FOREGROUND_REMOVE)
		stopSelf()
	}

	override fun onDestroy() {
		CarTurn.serviceRunning = false
		handleActionStop()
		// undo one time things
		carInformationObserver.cdsData.removeEventHandler(CDS.VEHICLE.LANGUAGE, cdsObserver)
		carInformationObserver.callback = { }
		iDriveConnectionReceiver.callback = { }
		try {
			iDriveConnectionReceiver.unsubscribe(applicationContext)
		} catch (e: IllegalArgumentException) {
			// never started?
		}
		securityAccess.callback = {}
		appSettings.callback = null

		carProberThread?.quitSafely()
		myBmwLink.stop()
		btStatus.unregister()
		usbStatus.unregister()
		handler.removeCallbacks(securityRetry)

		backgroundInterruptionDetection.stop()

		// close the notification
		stopServiceNotification()
		super.onDestroy()
	}

	/**
	 * Start the service
	 */
	private fun handleActionStart() {
		Log.i(TAG, "Starting up service $this")
		// i3D and the Android Auto app both hear the car: only the chosen one connects, or neither gets in
		if (!CarTurn.myTurn(applicationContext)) {
			val other = CarTurn.sibling(applicationContext) ?: ""
			ConnectionLog.event("${CarTurn.name(packageName).replaceFirstChar { it.uppercase() }} is letting ${CarTurn.name(other)} connect to the car. " +
					"Change this on either app's home screen.")
			androidx.core.app.ServiceCompat.stopForeground(this, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE)
			stopSelf()
			return
		}
		if (CarTurn.installed(applicationContext, CarTurn.ORIGINAL)) {
			ConnectionLog.problem("The original AAIdrive app is installed too. It signs in to the car at the same time, " +
					"which can stop this app connecting. Uninstall it, or force stop it in Android's app settings.")
		}
		// try connecting to the security service
		if (!securityServiceThread.isAlive) {
			securityServiceThread.start()
		}
		securityServiceThread.connect()
		// start up car connection listener
		announceCarAPI()
		iDriveConnectionReceiver.subscribe(applicationContext)
		// i3D: which MyBMW is on the phone (some versions break the car's apps), and what it says about its link
		MyBmwLink.carAppVersions(applicationContext).takeIf { it.isNotEmpty() }?.let {
			ConnectionLog.event("On the phone: ${it.joinToString(", ")}")
		}
		myBmwLink.start()
		// i3D: make sure the notification listener is running, for the car's Alerts page and calls
		try {
			me.hufman.androidautoidrive.notifications.NotificationListenerServiceImpl.startService(applicationContext)
		} catch (e: Exception) {
			Log.w(TAG, "Couldn't start the notification listener", e)
		}
		startCarProber()
		combinedCallback()
	}

	private fun createNotificationChannel() {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			val channel = NotificationChannel(NOTIFICATION_CHANNEL_ID,
					getString(R.string.notification_channel_connection),
					NotificationManager.IMPORTANCE_MIN)

			val notificationManager = getSystemService(NotificationManager::class.java)
			notificationManager.createNotificationChannel(channel)
		}
	}

	private fun announceCarAPI() {
		val myApp = CarAPIAppInfo(
				id = packageName,
				title = "Android Auto IDrive",
				category = "OnlineServices",
				brandType = BrandType.ALL,
				version = "v2",
				rhmiVersion = "v2",
				connectIntentName = "me.hufman.androidautoidrive.CarConnectionListener_START",
				disconnectIntentName = "me.hufman.androidautoidrive.CarConnectionListener_STOP",
				appIcon = null
		)
		myApp.announceApp(applicationContext)
	}

	private fun startCarProber() {
		if (carProberThread?.isAlive != true) {
			carProberThread = CarProber(securityAccess, appSettings,
				CarAppAssetResources(applicationContext, "smartthings").getAppCertificateRaw("bmw")?.readBytes(),
				CarAppAssetResources(applicationContext, "smartthings").getAppCertificateRaw("mini")?.readBytes(),
				CarAppAssetResources(applicationContext, "cdsbaseapp").getAppCertificateRaw("")?.readBytes()
			).apply {
				myBmwLink = this@MainService.myBmwLink
				start()
			}
		} else {
			carProberThread?.schedule(1000)
		}
	}

	private fun startServiceNotification(brand: String?, chassisCode: ChassisCode?, force: Boolean) {
		val notifyIntent = Intent(applicationContext, NavHostActivity::class.java).apply {
			flags = Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK
		}
		val shutdownIntent = Intent(applicationContext, MainService::class.java).apply {
			action = ACTION_STOP
		}
		val shutdownAction = NotificationCompat.Action.Builder(null, getString(R.string.notification_shutdown),
				PendingIntent.getService(this, 40, shutdownIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
		).build()
		val foregroundNotificationBuilder = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
				.setOngoing(true)
				.setContentTitle(getText(R.string.notification_title))
				.setContentText(getText(R.string.notification_description))
				.setSmallIcon(R.drawable.ic_notify)
				.setPriority(NotificationCompat.PRIORITY_LOW)
				.setContentIntent(PendingIntent.getActivity(applicationContext, 0, notifyIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
				.addAction(shutdownAction)

		if (!iDriveConnectionReceiver.isConnected) {
			// show a notification even if we aren't connected, in case we were called with startForegroundService
			foregroundNotificationBuilder.setContentText(getString(R.string.connectionStatusWaiting))
			foregroundNotificationBuilder.setOngoing(false) // able to swipe away if we aren't currently connected
		} else {
			if (brand?.lowercase(Locale.ROOT) == "bmw") foregroundNotificationBuilder.setContentText(getText(R.string.notification_description_bmw))
			if (brand?.lowercase(Locale.ROOT) == "mini") foregroundNotificationBuilder.setContentText(getText(R.string.notification_description_mini))

			if (chassisCode != null) {
				foregroundNotificationBuilder.setContentText(resources.getString(R.string.notification_description_chassiscode, chassisCode.toString()))
			}
		}

		val foregroundNotification = foregroundNotificationBuilder.build()
		if (force ||
				this.foregroundNotification?.extras?.getCharSequence(Notification.EXTRA_TEXT) !=
				foregroundNotification.extras?.getCharSequence(Notification.EXTRA_TEXT)) {
			Log.i(TAG, "Creating foreground notification")
			startForegroundService(ONGOING_NOTIFICATION_ID, foregroundNotification)

			this.foregroundNotification = foregroundNotification
		}
	}

	/** Whether the service was allowed to use the microphone in the background, for voice input from the car */
	@Volatile var micInBackground = false

	fun startForegroundService(id: Int, notification: Notification) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
			// "Connected device" has no time limit, so it's used on its own whenever it's allowed.
			// "Data sync" is only the fallback: from Android 15 it may run for 6 hours a day, and adding it
			// alongside meant the always-on service was stopped with a crash after 6 hours.
			val bluetoothOk = PermissionChecker.checkSelfPermission(this, android.Manifest.permission.BLUETOOTH_CONNECT) == PermissionChecker.PERMISSION_GRANTED
			val flags = if (bluetoothOk) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
					else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
			// i3D listens for spoken places and names. Since Android 14 an app in the background only hears the
			// microphone if its service says so, and Android only allows that when the service starts while the
			// app is open on the phone. So it's asked for every time, and left out when Android says no.
			val micOk = PermissionChecker.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) == PermissionChecker.PERMISSION_GRANTED
			val withMic = if (micOk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) flags or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else flags
			try {
				super.startForeground(id, notification, withMic)
				if (withMic != flags) micInBackground = true
			} catch (e: Exception) {
				// already running with the microphone: keep it, and only change the notification's words
				if (micInBackground) {
					try { androidx.core.app.NotificationManagerCompat.from(this).notify(id, notification) } catch (e: SecurityException) { }
					return
				}
				try {
					super.startForeground(id, notification, flags)
					if (withMic != flags) ConnectionLog.event("Voice: Android only lets i3D hear the microphone from the car if the i3D app was opened on the phone once since it last started")
				} catch (e: Exception) {
					Log.e(TAG, "Failed to startForeground", e)
					stopSelf()      // not allowed at this time, for some reason
				}
			}
		} else {
			super.startForeground(id, notification)
		}
	}

	fun combinedCallback() {
		synchronized(MainService::class.java) {
			noteLinkChange()
			handler.removeCallbacks(shutdownTimeout)
			startServiceNotification(iDriveConnectionReceiver.brand,
					ChassisCode.fromCode(carInformationObserver.capabilities["vehicle.type"] ?: "Unknown"),
					false)
			if (iDriveConnectionReceiver.isConnected && securityAccess.isConnected()) {
				// make sure we are subscribed for an instance id
				if ((iDriveConnectionReceiver.instanceId ?: -1) <= 0) {
					iDriveConnectionReceiver.subscribe(applicationContext)
				}

				// record when we first see the connection
				if (connectionTime == null) {
					connectionTime = System.currentTimeMillis()
				}
				// i3D: MyBMW reports on its own link to the car. While it says the link is still starting,
				// nothing sent down it is answered yet, so wait for it to say it is working
				// (MyBmwLink stops holding off after 20 s, in case a newer MyBMW names its states differently)
				if (myBmwLink.holdOff) {
					if (linkHoldLogged != connectionTime) {
						linkHoldLogged = connectionTime
						ConnectionLog.event("Waiting for MyBMW's link to the car to start working (it says ${myBmwLink.state})")
					}
					handler.removeCallbacks(combinedCallbackRunnable)
					handler.postDelayed(combinedCallbackRunnable, 500)
					return
				}
				// wait until it's connected long enough. In i3's connection logs, every start that failed was one where
				// MyBMW announced the car and i3D signed in within a couple of seconds; every one that worked had i3D's
				// own check sign in and close first, which shows the link is answering. So: straight away when the
				// check has just proven the link, otherwise give MyBMW's link time to settle, longer after each failure.
				val proven = System.currentTimeMillis() - (carProberThread?.provenAt ?: 0L) < 20000
				val settle = if (proven) STARTUP_DEBOUNCE.toLong() else minOf(60000L, 8000L + 15000L * quickDrops)
				// counted from MyBMW's announcement, or from when MyBMW's link started working if that was later
				val settleFrom = maxOf(connectionTime ?: 0L, myBmwLink.workingSince)
				if (!proven && System.currentTimeMillis() - settleFrom < settle && settleLogged != connectionTime) {
					settleLogged = connectionTime
					ConnectionLog.event("Giving MyBMW's link ${settle / 1000} s to settle before signing in")
				}
				if (System.currentTimeMillis() - settleFrom < settle) {
					handler.removeCallbacks(combinedCallbackRunnable)
					handler.postDelayed(combinedCallbackRunnable, 1000)
					return
				}

				// i3D's own check is part-way through signing in: wait for it to finish and close its connection,
				// or the two sign-ins overlap and the car stops answering both
				if (carProberThread?.signingIn == true) {
					if (!proberWaitLogged) ConnectionLog.event("Waiting for i3D's check connection to close before starting")
					proberWaitLogged = true
					handler.removeCallbacks(combinedCallbackRunnable)
					handler.postDelayed(combinedCallbackRunnable, 500)
					return
				}
				proberWaitLogged = false
				if (loggedState != "connected") connectedAt = System.currentTimeMillis()
				AppSettings.loadSettings(applicationContext)
				handler.removeCallbacks(securityRetry)
				shutdownDeferredOnce = false
				logState("connected", "Connected to the car (${iDriveConnectionReceiver.brand ?: "unknown brand"}) ${linkKind()}")

				// set the car app languages
				val locale = if (appSettings[AppSettings.KEYS.FORCE_CAR_LANGUAGE].isNotBlank()) {
					Locale.forLanguageTag(appSettings[AppSettings.KEYS.FORCE_CAR_LANGUAGE])
				} else if (appSettings[AppSettings.KEYS.PREFER_CAR_LANGUAGE].toBoolean() &&
							carInformationObserver.cdsData[CDS.VEHICLE.LANGUAGE] != null) {
					CDSVehicleLanguage.fromCdsProperty(carInformationObserver.cdsData[CDS.VEHICLE.LANGUAGE]).locale
				} else {
					null
				}
				L.loadResources(applicationContext, locale)

				// report car capabilities
				// also loads the car language
				startCarCapabilities()

				if (appSettings[AppSettings.KEYS.PREFER_CAR_LANGUAGE].toBoolean() &&
						carInformationObserver.cdsData[CDS.VEHICLE.LANGUAGE] == null) {
					// still waiting for language
					Log.d(TAG, "Waiting for the car's language to be confirmed")
				} else {
					startModuleServices()

					// start navigation handler
					startNavigationListener()

					// start addons
					startAddons()

					backgroundInterruptionDetection.start()
				}
			} else {
				Log.d(TAG, "Not fully connected: IDrive:${iDriveConnectionReceiver.isConnected} SecurityService:${securityAccess.isConnected()}")
				if (!securityAccess.isConnected()) {
					logState("nosecurity", "MyBMW's security service isn't answering - asking again every few seconds")
					handler.removeCallbacks(securityRetry)
					handler.postDelayed(securityRetry, SECURITY_RETRY_DELAY)
				} else if (loggedState == "connected") {
					// dropped within a minute of connecting: next time, wait longer before signing in
					val upFor = System.currentTimeMillis() - connectedAt
					if (upFor < 60000) quickDrops += 1 else quickDrops = 0
					logState("dropped", "The car link dropped ${upFor / 1000} s after i3D signed in - reconnecting (MyBMW's link: ${myBmwLink.summary()})")
				} else {
					logState("waiting", "Waiting for the car link from MyBMW ${linkKind()}")
				}
				if (connectionTime != null) {
					// record that we successfully disconnected
					backgroundInterruptionDetection.safelyStop()

					// show a donation popup, if it's time
					DonationRequest(this).countUsage()
				}
				connectionTime = null
				stopCarApps()
				scheduleShutdownTimeout()
				handler.post(btfetchUuidsWithSdp)
			}
			carInformationUpdater.connectionBrand = iDriveConnectionReceiver.brand
			carInformationUpdater.isConnected = iDriveConnectionReceiver.isConnected && securityAccess.isConnected()
		}
	}

	/**
	 * i3D: writes down when the car link appears and goes. MyBMW's announcement names the brand in
	 * capitals ("BMW"); i3D's own check names it in lower case. A link that goes before i3D has signed in
	 * isn't otherwise in the log, and that is the pattern of the failed starts: MyBMW announces the car,
	 * the car doesn't answer, and MyBMW takes the link away a few seconds later.
	 */
	private fun noteLinkChange() {
		val now = System.currentTimeMillis()
		val up = iDriveConnectionReceiver.isConnected
		if (up == linkUp) return
		linkUp = up
		if (up) {
			linkUpAt = now
			val brand = iDriveConnectionReceiver.brand ?: ""
			// (left out while MyBMW's link keeps failing the same way: MyBmwLink sums those up instead)
			if (brand != brand.lowercase(Locale.ROOT) && !myBmwLink.quiet) {
				ConnectionLog.change("MyBMW announced the car on port ${iDriveConnectionReceiver.port} (its link: ${myBmwLink.summary()})")
			}
		} else {
			if (loggedState != "connected" && linkUpAt > 0 && !myBmwLink.quiet) {
				ConnectionLog.change("The car link went away ${(now - linkUpAt) / 1000} s after it appeared, before i3D signed in (MyBMW's link: ${myBmwLink.summary()})")
			}
			linkUpAt = 0
		}
	}

	/** i3D: how the phone is attached to the car, for the connection log */
	private fun linkKind(): String = when {
		usbStatus.isUsbAccessoryConnected && btStatus.isBTConnected -> "over USB (Bluetooth also connected)"
		usbStatus.isUsbAccessoryConnected -> "over USB"
		btStatus.isBTConnected -> "over Bluetooth only (no USB)"
		else -> "(phone not attached to the car by USB or Bluetooth)"
	}

	private fun logState(state: String, message: String) {
		if (state == loggedState) return
		loggedState = state
		when (state) {
			"connected" -> ConnectionLog.connected(message)
			"dropped" -> ConnectionLog.dropped(message)
			"waiting" -> ConnectionLog.event(message)
			else -> ConnectionLog.problem(message)
		}
	}

	fun scheduleShutdownTimeout() {
		val timeout = if (btStatus.isBTConnected) CONNECTED_PROBE_TIMEOUT else DISCONNECTED_PROBE_TIMEOUT
		handler.removeCallbacks(shutdownTimeout)
		handler.postDelayed(shutdownTimeout, timeout)
	}

	fun startModuleService(clsName: String) {
		val connectionIntent = Intent(ACTION_SERVICE_MODULE)
				.setComponent(ComponentName(applicationContext.packageName, clsName))
		connectionIntent.putExtra("EXTRA_BRAND", iDriveConnectionReceiver.brand)
		connectionIntent.putExtra("EXTRA_HOST", iDriveConnectionReceiver.host)
		connectionIntent.putExtra("EXTRA_PORT", iDriveConnectionReceiver.port)
		connectionIntent.putExtra("EXTRA_INSTANCE_ID", iDriveConnectionReceiver.instanceId)

		synchronized(this) {
			try {
				if (!moduleServiceBindings.containsKey(clsName)) {
					val bindFlags = if (Build.VERSION.SDK_INT >= 34) {
						Context.BIND_AUTO_CREATE or Context.BIND_ALLOW_ACTIVITY_STARTS
					} else { Context.BIND_AUTO_CREATE }
					val serviceConnection = ModuleServiceConnection(clsName)
					bindService(connectionIntent, serviceConnection, bindFlags)
					moduleServiceBindings[clsName] = serviceConnection
					moduleServiceTimes[clsName] = System.currentTimeMillis()
				} else {
					// Android seems to get cranky if we start the same service too often
					// usually happens with the CarInformationDiscoveryService
					if ((moduleServiceTimes[clsName] ?: 0) + SERVICE_START_DEBOUNCE < System.currentTimeMillis() ) {
						startService(connectionIntent)
						moduleServiceTimes[clsName] = System.currentTimeMillis()
					}
				}
			} catch (e: Exception) {
				// try again later
				Log.d(TAG, "Error while starting module service $clsName: $e")
				Unit        // so we aren't using the Log.d return code in the try/if blocks
			}
		}
	}

	fun stopModuleService(clsName: String) {
		val connectionIntent = Intent(ACTION_SERVICE_MODULE)
				.setComponent(ComponentName(applicationContext.packageName, clsName))
		connectionIntent.putExtra("EXTRA_BRAND", iDriveConnectionReceiver.brand)
		connectionIntent.putExtra("EXTRA_HOST", iDriveConnectionReceiver.host)
		connectionIntent.putExtra("EXTRA_PORT", iDriveConnectionReceiver.port)
		connectionIntent.putExtra("EXTRA_INSTANCE_ID", iDriveConnectionReceiver.instanceId)

		synchronized(this) {
			moduleServiceTimes.remove(clsName)
			val connection = moduleServiceBindings.remove(clsName)
			if (connection != null) {
				unbindService(connection)
			}
			stopService(connectionIntent)
		}
	}

	fun startModuleServices() {
		// RHMI apps are not supported in J29
		val j29Services = setOf(
				"me.hufman.androidautoidrive.carapp.assistant.AssistantAppService",
				"me.hufman.androidautoidrive.carapp.carinfo.CarInformationDiscoveryService"
		)
		val intentService = Intent(ACTION_SERVICE_MODULE)
				.setPackage(applicationContext.packageName)
		val results = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			packageManager.queryIntentServices(intentService, PackageManager.ResolveInfoFlags.of(0))
		} else {
			@Suppress("DEPRECATION")
			packageManager.queryIntentServices(intentService, 0)
		}
		// i3D: MyBMW 6.11 announces the car as "BMW" in capitals, and only i3D's own check says "bmw". Compared
		// exactly, a start announced by MyBMW only read the car's details and never put i3D on the car screen.
		val brand = iDriveConnectionReceiver.brand?.lowercase(Locale.ROOT)
		results.forEach { resolveInfo ->
			if (brand == "bmw" || brand == "mini" ||
					resolveInfo.serviceInfo.name in j29Services) {
				startModuleService(resolveInfo.serviceInfo.name)
			}
		}
	}

	fun stopModuleServices() {
		val intentService = Intent(ACTION_SERVICE_MODULE)
				.setPackage(applicationContext.packageName)
		val results = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			packageManager.queryIntentServices(intentService, PackageManager.ResolveInfoFlags.of(0))
		} else {
			@Suppress("DEPRECATION")
			packageManager.queryIntentServices(intentService, 0)
		}
		results.forEach { resolveInfo ->
			stopModuleService(resolveInfo.serviceInfo.name)
		}
	}
	fun startCarCapabilities() {
		startModuleService(CarInformationDiscoveryService::class.java.name)
	}
	fun stopCarCapabilities() {
		stopModuleService(CarInformationDiscoveryService::class.java.name)
	}

	fun startNavigationListener() {
		if (carInformationObserver.capabilities["navi"] == "true") {
			if (iDriveConnectionReceiver.brand?.lowercase(Locale.ROOT) == "bmw") {
				packageManager.setComponentEnabledSetting(
						ComponentName(BuildConfig.APPLICATION_ID, "me.hufman.androidautoidrive.phoneui.NavActivityBMW"),
						PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP
				)
			} else if (iDriveConnectionReceiver.brand?.lowercase(Locale.ROOT) == "mini") {
				packageManager.setComponentEnabledSetting(
						ComponentName(BuildConfig.APPLICATION_ID, "me.hufman.androidautoidrive.phoneui.NavActivityMINI"),
						PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP
				)
			}
		}
	}

	fun stopNavigationListener() {
		packageManager.setComponentEnabledSetting(
				ComponentName(BuildConfig.APPLICATION_ID, "me.hufman.androidautoidrive.phoneui.NavActivityBMW"),
				PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP
		)
		packageManager.setComponentEnabledSetting(
				ComponentName(BuildConfig.APPLICATION_ID, "me.hufman.androidautoidrive.phoneui.NavActivityMINI"),
				PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP
		)
	}

	fun startAddons(): Boolean {
		if (carInformationObserver.capabilities.isNotEmpty() && addonsService == null) {
			addonsService = AddonsService(applicationContext, iDriveConnectionReceiver, securityAccess)
		}
		return addonsService?.start() ?: false
	}

	fun stopAddons() {
		addonsService?.stop()
	}

	private fun stopCarApps() {
		stopCarCapabilities()
		stopModuleServices()
		stopNavigationListener()
		stopAddons()
	}

	/**
	 * Stop the service
	 */
	private fun handleActionStop() {
		Log.i(TAG, "Shutting down apps")
		synchronized(MainService::class.java) {
			stopCarApps()
		}
	}

	private fun stopServiceNotification() {
		Log.i(TAG, "Hiding foreground notification")
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
			stopForeground(STOP_FOREGROUND_REMOVE)
		} else {
			@Suppress("DEPRECATION")
			stopForeground(true)
		}
		foregroundNotification = null
	}

	/** Receive updates about the connection status */
	class ModuleServiceConnection(val name: String): ServiceConnection {
		var connected = false
			private set

		override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
			Log.i(TAG, "Successful connection to $name module")
			connected = true
		}
		override fun onNullBinding(name: ComponentName?) {
			Log.i(TAG, "Successful null connection to $name module")
			connected = true
		}
		override fun onServiceDisconnected(name: ComponentName?) {
			Log.i(TAG, "Disconnected from $name module")
			connected = false
		}
	}
}