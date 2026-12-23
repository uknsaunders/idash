package me.hufman.androidautoidrive.connections

import android.content.Context
import android.os.Build
import android.os.SystemClock
import io.bimmergestalt.idriveconnectkit.android.security.KnownSecurityServices
import me.hufman.androidautoidrive.ConnectionLog
import java.text.NumberFormat
import java.util.Locale

/**
 * i3D: MyBMW's own reports on its link to the car.
 *
 * While MyBMW has a link to the car, it broadcasts the link's state about once a second: "WORKING" when
 * data flows through to the car, other states (such as "SESSION_INIT_BYTES_SEND") while it is still being
 * set up with the car. i3D used to miss these, because the listener only took broadcasts from i3D itself.
 *
 * Each change of state goes in the connection log, with how much came back from the car, so a failed
 * start shows whether MyBMW's link ever worked. While the link says it is still starting, i3D holds off
 * signing in, for up to [HOLD_MAX_MS] in case a newer MyBMW names its states differently.
 */
class MyBmwLink(context: Context, private val onChange: () -> Unit) {
	companion object {
		/** A report older than this is out of date: MyBMW has stopped reporting */
		const val FRESH_MS = 4000L
		/** The longest i3D holds off for a link that says it is still starting */
		const val HOLD_MAX_MS = 20000L
		/** At most this many state lines a minute, in case the state flickers */
		private const val LINES_PER_MINUTE = 12
		/** After this many failed starts in a row, the log gets a summary every few minutes instead of every line */
		const val QUIET_AFTER = 3
		private const val SUMMARY_EVERY_MS = 5 * 60 * 1000L

		/** Which of BMW's car apps are on the phone, and their versions, e.g. "MyBMW 5.9.3" */
		fun carAppVersions(context: Context): List<String> {
			return KnownSecurityServices.values().map { it.packageName to it.name }.distinctBy { it.first }.mapNotNull { (pkg, name) ->
				try {
					val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
						context.packageManager.getPackageInfo(pkg, android.content.pm.PackageManager.PackageInfoFlags.of(0))
					} else {
						@Suppress("DEPRECATION")
						context.packageManager.getPackageInfo(pkg, 0)
					}
					val label = when {
						name.startsWith("BMWMine") -> "MyBMW"
						name.startsWith("MiniMine") -> "MINI app"
						name.startsWith("J29Mine") -> "Toyota Supra app"
						name.startsWith("BMWClassic") -> "BMW Connected Classic"
						name.startsWith("MiniClassic") -> "MINI Connected Classic"
						name.startsWith("BMWConnected") -> "BMW Connected"
						name.startsWith("MiniConnected") -> "MINI Connected"
						else -> name
					}
					"$label ${info.versionName ?: "?"}"
				} catch (e: Exception) { null }
			}
		}
	}

	private val listener = BclStatusListener(context) { heard() }
	private val numbers: NumberFormat = NumberFormat.getIntegerInstance(Locale.UK)

	@Volatile private var lastHeard = 0L          // uptime of the last report
	@Volatile private var lastState: String? = null
	@Volatile private var stateSince = 0L         // uptime when the current state began
	@Volatile private var startingSince = 0L      // uptime when the link last went from working (or nothing) to starting
	@Volatile private var lastTransport: String? = null
	@Volatile private var holdExpiredLogged = false
	private var minuteStart = 0L
	private var minuteLines = 0
	private var quietLogged = false
	// one start of MyBMW's link: whether it reached ATTACHED, and whether it went on to WORKING
	private var cycleStarted = false
	private var cycleAttached = false
	private var cycleWorked = false
	private var runStartedAt = 0L
	private var lastSummaryAt = 0L

	/**
	 * Starts in a row where MyBMW's link got to ATTACHED but never to WORKING: the car did the handshake and then
	 * didn't answer MyBMW's own sign-in, so MyBMW gave up. While this keeps happening, the log only gets a summary.
	 */
	@Volatile var failedRun = 0
		private set
	val quiet: Boolean get() = failedRun >= QUIET_AFTER

	/** Whether MyBMW has sent any report since i3D started listening */
	@Volatile var heardAny = false
		private set
	/** Wall-clock time the link last started working, or 0 while it isn't */
	@Volatile var workingSince = 0L
		private set

	fun start() = listener.subscribe()
	fun stop() = listener.unsubscribe()

	val fresh: Boolean get() = heardAny && SystemClock.uptimeMillis() - lastHeard < FRESH_MS
	/** MyBMW's latest state for its link, if it has reported lately */
	val state: String? get() = if (fresh) lastState else null
	val working: Boolean get() = fresh && lastState == "WORKING"
	/** MyBMW says the link is there, but not working yet */
	val starting: Boolean get() = fresh && isStarting(lastState)

	// MyBMW 6.11 goes INITIAL, SESSION_INIT_BYTES_SEND, GOT_HANDSHAKE, SELECT_PROTOCOL, ATTACHED, then WORKING once the
	// car has accepted MyBMW's own sign-in. A link that stops at ATTACHED never gets an answer from the car.
	private fun isStarting(state: String?) = state != null && state !in setOf("WORKING", "DETACHED", "UNKNOWN")

	/** Hold off signing in: the link says it is still starting, and hasn't been saying so for too long */
	val holdOff: Boolean get() {
		if (!starting) return false
		if (SystemClock.uptimeMillis() - startingSince < HOLD_MAX_MS) return true
		if (!holdExpiredLogged) {
			holdExpiredLogged = true
			ConnectionLog.problem("MyBMW's link still says $lastState after ${HOLD_MAX_MS / 1000} s, so i3D is trying anyway")
		}
		return false
	}

	/** A short description for the connection log, e.g. "WORKING for 12 s, 3 connections" */
	fun summary(): String {
		if (!heardAny) return "no reports from MyBMW"
		val age = (SystemClock.uptimeMillis() - stateSince) / 1000
		val s = if (fresh) "${lastState ?: "?"} for $age s" else "no report for ${(SystemClock.uptimeMillis() - lastHeard) / 1000} s, last ${lastState ?: "?"}"
		return "$s, ${listener.numConnections} connections, ${numbers.format(listener.bytesRead)} bytes from the car"
	}

	private fun heard() {
		val now = SystemClock.uptimeMillis()
		lastHeard = now
		val state = listener.state
		val transport = listener.transport
		var changed = false
		if (!heardAny) {
			heardAny = true
			ConnectionLog.event("Hearing MyBMW's reports on its link to the car")
		}
		if (state != lastState) {
			val was = lastState
			val wasFor = if (was != null && stateSince > 0) (now - stateSince) else -1L
			val wasStarting = isStarting(was)
			lastState = state
			stateSince = now
			// one stretch of starting, however many starting states it goes through
			if (isStarting(state) && !wasStarting) {
				startingSince = now
				holdExpiredLogged = false
			}
			workingSince = if (state == "WORKING") System.currentTimeMillis() else 0L
			if (state == "SESSION_INIT_BYTES_SEND") cycleStarted = true
			if (state == "ATTACHED") cycleAttached = true
			if (state == "WORKING") {
				if (quiet) ConnectionLog.change("MyBMW's link is working again, after $failedRun failed starts since ${clock(runStartedAt)}")
				failedRun = 0
				cycleWorked = true
			}
			val line = StringBuilder("MyBMW's link to the car: ${state ?: "no state"}")
			if (state == "SESSION_INIT_BYTES_SEND") line.append(" (waiting for the car to answer)")
			if (was != null) {
				line.append(" - was $was")
				if (wasFor >= 0) line.append(" for ${seconds(wasFor)}")
			}
			// how much the car sent back tells whether the link ever carried anything
			line.append("; ${numbers.format(listener.bytesRead)} bytes from the car, ${numbers.format(listener.bytesWritten)} to it")
			if (listener.watchdogRtt >= 0 && state == "WORKING") line.append(", ${listener.watchdogRtt} ms round trip")
			// whether the car acknowledged what was sent, and how much it said it could take
			if (state == "DETACHED") line.append("; ${numbers.format(listener.remainingAckBytes)} not acknowledged, car's buffer ${numbers.format(listener.huBufsize.toLong())}")
			if (!quiet) log(line.toString())
			if (state == "DETACHED" || state == "UNKNOWN") endOfStart()
			changed = true
		}
		if (transport != null && transport != lastTransport) {
			lastTransport = transport
			log("MyBMW's link to the car is over $transport")
			changed = true
		}
		if (changed) onChange()
	}

	/** MyBMW's link has gone: count it if it never worked, and say so in the log and on the phone */
	private fun endOfStart() {
		// a start that got no answer at all counts too: on 3 December those filled the whole log
		val answered = cycleAttached
		val failed = (cycleStarted || cycleAttached) && !cycleWorked
		cycleStarted = false
		cycleAttached = false
		cycleWorked = false
		if (!failed) return
		failedRun += 1
		val now = System.currentTimeMillis()
		if (failedRun == 1) runStartedAt = now
		if (failedRun == QUIET_AFTER) {
			lastSummaryAt = now
			ConnectionLog.problem("The car isn't answering MyBMW ($failedRun tries in a row). Restart the car's screen: hold the volume knob for 30 to 60 seconds until it goes blank, then let it start again.")
			ConnectionLog.change("MyBMW's link keeps failing the same way, so from now on the log sums it up every 5 minutes")
		} else if (failedRun > QUIET_AFTER && now - lastSummaryAt >= SUMMARY_EVERY_MS) {
			lastSummaryAt = now
			ConnectionLog.change("MyBMW's link has failed $failedRun times in a row since ${clock(runStartedAt)}: " +
				if (answered) "the car does the handshake, then never answers MyBMW's sign-in" else "the car doesn't answer MyBMW at all")
		}
	}

	private fun clock(wall: Long) = java.text.SimpleDateFormat("HH:mm", Locale.UK).format(java.util.Date(wall))

	private fun log(message: String) {
		val now = SystemClock.uptimeMillis()
		if (now - minuteStart > 60000) {
			minuteStart = now
			minuteLines = 0
			quietLogged = false
		}
		minuteLines += 1
		if (minuteLines <= LINES_PER_MINUTE) {
			ConnectionLog.change(message)
		} else if (!quietLogged) {
			quietLogged = true
			ConnectionLog.change("MyBMW's link keeps changing state; leaving it out of the log for a minute")
		}
	}

	private fun seconds(ms: Long) = if (ms < 10000) String.format(Locale.UK, "%.1f s", ms / 1000.0) else "${ms / 1000} s"
}
