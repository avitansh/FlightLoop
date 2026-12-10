package io.github.vijaykumar1e.flightloop.tracking

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.vijaykumar1e.flightloop.R
import io.github.vijaykumar1e.flightloop.data.Store
import io.github.vijaykumar1e.flightloop.logic.PollSchedule
import io.github.vijaykumar1e.flightloop.model.AppState
import io.github.vijaykumar1e.flightloop.model.EventKind
import io.github.vijaykumar1e.flightloop.model.FlightPhase
import io.github.vijaykumar1e.flightloop.model.Progress
import io.github.vijaykumar1e.flightloop.ui.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object Notifications {
    const val CHANNEL_ID = "tracking"
    const val NOTIFICATION_ID = 1

    fun ensureChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.channel_tracking),
            NotificationManager.IMPORTANCE_LOW,
        ).apply { description = context.getString(R.string.channel_tracking_description) }
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    fun build(context: Context, state: AppState, now: Long): Notification {
        val focus = state.flights
            .filter { PollSchedule.inForegroundWindow(it, now, Tracker.isWatchingExit(context, it, state, now)) }
            .minByOrNull { it.snapshot?.plannedDeparture ?: Long.MAX_VALUE }
        val s = focus?.snapshot
        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_flight)
            .setContentTitle(if (s != null) "${s.ident} ${s.origin.code} to ${s.destination.code}" else "FlightLoop")
            .setContentText(if (s != null) Tracker.messages(context).statusLine(s) else "Sending flight updates")
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        if (focus != null && s != null && s.progress == Progress.NONE && !s.cancelled && !focus.announced.boarded) {
            if (!focus.announced.atGate && state.settings.sendAtGate) {
                builder.addAction(0, "At gate", manualAction(context, focus.id, EventKind.AT_GATE, 1))
            }
            if (state.settings.sendBoarded) {
                builder.addAction(0, "Boarded", manualAction(context, focus.id, EventKind.BOARDED, 2))
            }
        }
        return builder.build()
    }

    private fun manualAction(context: Context, flightId: String, kind: EventKind, requestCode: Int): PendingIntent =
        PendingIntent.getForegroundService(
            context,
            requestCode,
            TrackingService.manualIntent(context, flightId, kind),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}

/**
 * Keeps tracking alive around departure and arrival, shows the one-tap buttons, and reacts the
 * moment the phone gets a connection back after landing.
 */
class TrackingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var running = 0
    private var inForeground = false
    private var online = false
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Notifications.ensureChannel(this)
        watchNetwork()
        scope.launch { Store.state.collect { if (inForeground) refreshNotification() } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        enterForeground()
        val flightId = intent?.getStringExtra(EXTRA_FLIGHT_ID)
        val kind = intent?.getStringExtra(EXTRA_KIND)?.let { runCatching { EventKind.valueOf(it) }.getOrNull() }
        if (intent?.action == ACTION_MANUAL && flightId != null && kind != null) {
            work { Tracker.manualEvent(this, flightId, kind) }
        } else {
            val force = intent?.getBooleanExtra(EXTRA_FORCE, false) ?: false
            work { Tracker.pollAll(this, force) }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        networkCallback?.let { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(it) }
        scope.cancel()
        super.onDestroy()
    }

    private fun work(block: suspend () -> Unit) {
        running++
        scope.launch {
            try {
                block()
                finishWork()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                finishWork()
            }
        }
    }

    private fun finishWork() {
        running--
        Tracker.scheduleNext(this)
        if (running == 0 && !Tracker.needsForeground(this)) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            inForeground = false
            stopSelf()
        } else {
            refreshNotification()
        }
    }

    private fun enterForeground() {
        val notification = Notifications.build(this, Store.state.value, System.currentTimeMillis())
        inForeground = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    Notifications.NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(Notifications.NOTIFICATION_ID, notification)
            }
            true
        } catch (e: Exception) {
            // Android can refuse when the system restarts the service on its own; the next alarm retries.
            false
        }
    }

    private fun refreshNotification() {
        if (!inForeground) return
        getSystemService(NotificationManager::class.java)?.notify(
            Notifications.NOTIFICATION_ID,
            Notifications.build(this, Store.state.value, System.currentTimeMillis()),
        )
    }

    /** Checks the flight as soon as the phone regains a working connection, such as after landing. */
    private fun watchNetwork() {
        val manager = getSystemService(ConnectivityManager::class.java) ?: return
        online = Net.isOnline(this)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                val usable = Net.isUsable(capabilities)
                if (usable && !online) {
                    work {
                        delay(2_000L)
                        Tracker.pollAll(this@TrackingService)
                    }
                }
                online = usable
            }

            override fun onLost(network: Network) {
                online = false
            }
        }
        manager.registerDefaultNetworkCallback(callback, Handler(Looper.getMainLooper()))
        networkCallback = callback
    }

    companion object {
        private const val ACTION_POLL = "io.github.vijaykumar1e.flightloop.POLL"
        private const val ACTION_MANUAL = "io.github.vijaykumar1e.flightloop.MANUAL"
        private const val EXTRA_FORCE = "force"
        private const val EXTRA_FLIGHT_ID = "flightId"
        private const val EXTRA_KIND = "kind"

        /** Returns false when Android refuses a background start; callers then check without the service. */
        fun start(context: Context, force: Boolean = false): Boolean = try {
            val intent = Intent(context, TrackingService::class.java).setAction(ACTION_POLL).putExtra(EXTRA_FORCE, force)
            ContextCompat.startForegroundService(context, intent)
            true
        } catch (e: Exception) {
            false
        }

        fun manualIntent(context: Context, flightId: String, kind: EventKind): Intent =
            Intent(context, TrackingService::class.java)
                .setAction(ACTION_MANUAL)
                .putExtra(EXTRA_FLIGHT_ID, flightId)
                .putExtra(EXTRA_KIND, kind.name)
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.init(context)
        val app = context.applicationContext
        if (Tracker.needsForeground(app) && TrackingService.start(app)) return
        val pending = goAsync()
        // A broadcast may only run for a few seconds, so the check is cut short rather than risk being killed.
        Tracker.runDetached(app, force = false, timeoutMs = 9_000L) { pending.finish() }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        Store.init(context)
        val hasFlights = Store.state.value.flights.any { it.phase != FlightPhase.DONE }
        if (hasFlights || Tracker.nextDelay(context) != null) Alarms.schedule(context, 10_000L)
    }
}
