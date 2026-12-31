package io.github.vijaykumar1e.flightloop.tracking

import android.content.Context
import android.os.PowerManager
import android.text.format.DateFormat
import io.github.vijaykumar1e.flightloop.api.AirportLocation
import io.github.vijaykumar1e.flightloop.api.FlightApiException
import io.github.vijaykumar1e.flightloop.api.FlightSource
import io.github.vijaykumar1e.flightloop.data.Store
import io.github.vijaykumar1e.flightloop.logic.AirportExit
import io.github.vijaykumar1e.flightloop.logic.CalendarFlights
import io.github.vijaykumar1e.flightloop.logic.Detection
import io.github.vijaykumar1e.flightloop.logic.Event
import io.github.vijaykumar1e.flightloop.logic.EventDetector
import io.github.vijaykumar1e.flightloop.logic.FlightMatcher
import io.github.vijaykumar1e.flightloop.logic.LookupWindow
import io.github.vijaykumar1e.flightloop.logic.Messages
import io.github.vijaykumar1e.flightloop.logic.OutboxPlanner
import io.github.vijaykumar1e.flightloop.logic.PollSchedule
import io.github.vijaykumar1e.flightloop.logic.TimeFmt
import io.github.vijaykumar1e.flightloop.model.AppState
import io.github.vijaykumar1e.flightloop.model.EventKind
import io.github.vijaykumar1e.flightloop.model.FlightPhase
import io.github.vijaykumar1e.flightloop.model.FlightSnapshot
import io.github.vijaykumar1e.flightloop.model.Progress
import io.github.vijaykumar1e.flightloop.model.Settings
import io.github.vijaykumar1e.flightloop.model.TrackedFlight
import io.github.vijaykumar1e.flightloop.sms.SmsSender
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

sealed interface LookupResult {
    data object TooEarly : LookupResult
    data object TooOld : LookupResult
    /** [elsewhere] lists that day's flights from other airports when the airport asked for matched none. */
    data class Found(
        val flights: List<FlightSnapshot>,
        val complete: Boolean,
        val elsewhere: List<FlightSnapshot> = emptyList(),
    ) : LookupResult
}

object FlightLookup {
    /** Blocking. Finds the flights with this number departing on [date]. */
    fun find(ident: String, date: LocalDate, originFilter: String?, now: Instant): LookupResult {
        val provider = FlightSource.provider
        return when (val window = FlightMatcher.window(date, now, provider.limits)) {
            LookupWindow.TooEarly -> LookupResult.TooEarly
            LookupWindow.TooOld -> LookupResult.TooOld
            is LookupWindow.Range -> {
                val listed = provider.flightsByIdent(FlightSource.key, ident, window.start, window.end)
                LookupResult.Found(
                    FlightMatcher.candidates(listed, date, originFilter),
                    window.complete,
                    FlightMatcher.elsewhere(listed, date, originFilter),
                )
            }
        }
    }
}

/** Checks flights, works out what changed and queues the texts. Everything else calls into this. */
object Tracker {
    private const val MIN_POLL_GAP_MS = 45_000L
    private const val AIRPORT_RADIUS_METRES = 2_500f
    private const val HOUR = 3_600_000L
    private const val MAX_REMOVED = 50

    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun messages(context: Context): Messages = Messages(TimeFmt(DateFormat.is24HourFormat(context)))

    fun addResolved(ident: String, date: LocalDate, originFilter: String?, snapshot: FlightSnapshot) {
        Store.update { state ->
            if (state.flights.any { it.snapshot?.faFlightId == snapshot.faFlightId }) return@update state
            state.copy(
                flights = state.flights + TrackedFlight(
                    id = UUID.randomUUID().toString(),
                    ident = ident,
                    date = date.toString(),
                    originFilter = originFilter,
                    phase = FlightPhase.ACTIVE,
                    snapshot = snapshot,
                ),
            )
        }
    }

    fun addPending(ident: String, date: LocalDate, originFilter: String?) {
        Store.update { state ->
            state.copy(
                flights = state.flights + TrackedFlight(
                    id = UUID.randomUUID().toString(),
                    ident = ident,
                    date = date.toString(),
                    originFilter = originFilter,
                ),
            )
        }
    }

    /** The app was opened: adds today's flights from the calendar, then checks every flight. */
    fun opened(context: Context) {
        val app = context.applicationContext
        scope.launch {
            val now = Instant.now()
            val zone = ZoneId.systemDefault()
            val found = withContext(Dispatchers.IO) {
                CalendarReader.read(app, now, ahead = Duration.ofDays(1), ownOnly = true)
            }
            Store.update { state ->
                val added = CalendarFlights.today(found, state, now, zone).map {
                    TrackedFlight(
                        id = UUID.randomUUID().toString(),
                        ident = it.ident,
                        date = now.atZone(zone).toLocalDate().toString(),
                        originFilter = it.origin,
                    )
                }
                state.copy(flights = state.flights + added)
            }
            kick(app)
        }
    }

    /** Removes a flight and its texts from the app, including any text not yet sent. */
    fun remove(flightId: String) {
        Store.update { state ->
            val gone = state.flights.filter { it.id == flightId }.map { CalendarFlights.key(it.ident, it.date) }
            val flights = state.flights.filterNot { it.id == flightId }
            val kept = flights.map { it.id }.toSet()
            state.copy(
                flights = flights,
                // Texts whose flight is gone go too; test texts, which belong to no flight, stay.
                outbox = state.outbox.filter { it.flightId == null || it.flightId in kept },
                removed = (state.removed + gone).takeLast(MAX_REMOVED),
            )
        }
    }

    /** Clears the texts sent from "Send a test text", which belong to no flight. */
    fun clearTestTexts() {
        Store.update { state -> state.copy(outbox = state.outbox.filterNot { it.flightId == null }) }
    }

    /** True while a flight is close enough to departure, or in progress, to deserve the persistent notification. */
    fun needsForeground(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        val state = Store.state.value
        if (state.flights.any { PollSchedule.inForegroundWindow(it, now, isWatchingExit(context, it, state, now)) }) {
            return true
        }
        if (!SmsSender.hasPermission(context)) return false
        val newest = OutboxPlanner.newestWaiting(state.outbox, now) ?: return false
        return now - newest <= OutboxPlanner.RECENT_MS
    }

    fun nextDelay(context: Context, now: Long = System.currentTimeMillis()): Long? {
        val state = Store.state.value
        val flights = state.flights.mapNotNull {
            PollSchedule.nextDelay(it, now, isWatchingExit(context, it, state, now))
        }
        val outbox = if (SmsSender.hasPermission(context)) OutboxPlanner.retryDelay(state.outbox, now) else null
        return (flights + listOfNotNull(outbox)).minOrNull()
    }

    /** True while a landed flight is kept open to notice the traveller leaving the airport. */
    fun isWatchingExit(context: Context, flight: TrackedFlight, state: AppState, now: Long): Boolean =
        LocationCheck.hasPermission(context) && AirportExit.isWatching(flight, state.flights, state.settings, now)

    fun scheduleNext(context: Context) {
        val delay = nextDelay(context)
        if (delay == null) Alarms.cancel(context) else Alarms.schedule(context, delay)
    }

    /** Starts a check without waiting for it. Uses the foreground service when a flight is close. */
    fun kick(context: Context, force: Boolean = false) {
        val app = context.applicationContext
        if (needsForeground(app) && TrackingService.start(app, force)) return
        runDetached(app, force, timeoutMs = null)
    }

    /** Runs a check outside the service; [onDone] always fires, so a broadcast can be released. */
    fun runDetached(context: Context, force: Boolean, timeoutMs: Long?, onDone: () -> Unit = {}) {
        val app = context.applicationContext
        scope.launch {
            try {
                if (timeoutMs != null) withTimeoutOrNull(timeoutMs) { pollAll(app, force) } else pollAll(app, force)
            } finally {
                scheduleNext(app)
                if (needsForeground(app)) TrackingService.start(app)
                onDone()
            }
        }
    }

    fun manual(context: Context, flightId: String, kind: EventKind) {
        val app = context.applicationContext
        scope.launch {
            try {
                manualEvent(app, flightId, kind)
            } finally {
                scheduleNext(app)
            }
        }
    }

    fun sendTest(context: Context) {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        val text = "FlightLoop test. Flight updates from this number are sent automatically."
        Store.update { state ->
            state.copy(
                outbox = OutboxPlanner.append(
                    state.outbox, null, listOf(Event(EventKind.TEST, text)), state.settings.activeRecipients, now,
                    state.settings.groupText,
                ),
            )
        }
        scope.launch {
            SmsSender.flush(app)
            scheduleNext(app)
        }
    }

    suspend fun pollAll(context: Context, force: Boolean = false) = withContext(Dispatchers.Default) {
        val app = context.applicationContext
        val wakeLock = acquireWakeLock(app)
        try {
            mutex.withLock {
                retireFinished(app, System.currentTimeMillis())
                if (FlightSource.key.isNotBlank() && Net.isOnline(app)) {
                    val messages = messages(app)
                    // Earliest departure first, so a connecting flight's landing is texted before the next flight's texts.
                    val flights = Store.state.value.flights.sortedBy { it.snapshot?.plannedDeparture ?: Long.MAX_VALUE }
                    for (flight in flights) {
                        if (flight.phase == FlightPhase.DONE) continue
                        val last = flight.lastPollAt
                        if (!force && last != null && System.currentTimeMillis() - last < MIN_POLL_GAP_MS) continue
                        pollFlight(app, flight.id, messages)
                    }
                }
                SmsSender.flush(app)
            }
        } finally {
            if (wakeLock.isHeld) wakeLock.release()
        }
    }

    suspend fun manualEvent(context: Context, flightId: String, kind: EventKind) = withContext(Dispatchers.Default) {
        val app = context.applicationContext
        val messages = messages(app)
        val now = System.currentTimeMillis()
        mutex.withLock {
            Store.update { state ->
                val flight = state.flights.firstOrNull { it.id == flightId } ?: return@update state
                val s = flight.snapshot ?: return@update state
                if (s.cancelled || flight.announced.boarded) return@update state
                // A tap before the flight-details text has gone out sends that text first, so the tap makes sense.
                val first = if (flight.announced.shared) null else EventDetector.firstText(flight.announced, s, state.settings, messages)
                val told = first?.announced ?: flight.announced
                val (event, announced) = when (kind) {
                    EventKind.AT_GATE -> {
                        if (told.atGate || !state.settings.sendAtGate) return@update state
                        Event(kind, messages.atGate(s)) to told.copy(atAirport = true, atGate = true)
                    }
                    EventKind.BOARDED -> {
                        if (!state.settings.sendBoarded) return@update state
                        Event(kind, messages.boarded(s)) to told.copy(atAirport = true, atGate = true, boarded = true)
                    }
                    else -> return@update state
                }
                state.copy(
                    flights = state.flights.map { if (it.id == flightId) it.copy(announced = announced) else it },
                    outbox = OutboxPlanner.append(
                        state.outbox, flightId, first?.events.orEmpty() + event, state.settings.activeRecipients, now, state.settings.groupText,
                    ),
                )
            }
            SmsSender.flush(app)
        }
    }

    /** Closes flights that are over, judged from the last reading, so they stop costing queries. */
    private fun retireFinished(context: Context, now: Long) {
        Store.update { state ->
            state.copy(
                flights = state.flights.map { f ->
                    val s = f.snapshot
                    if (f.phase == FlightPhase.ACTIVE && s != null && f.announced.shared &&
                        PollSchedule.isExpired(s, now) && !isWatchingExit(context, f, state, now)
                    ) {
                        f.copy(phase = FlightPhase.DONE)
                    } else {
                        f
                    }
                },
            )
        }
    }

    private suspend fun pollFlight(context: Context, flightId: String, messages: Messages) {
        val flight = Store.state.value.flights.firstOrNull { it.id == flightId } ?: return
        val settings = Store.state.value.settings
        val now = System.currentTimeMillis()
        val known = flight.snapshot
        if (known != null && PollSchedule.isExpired(known, now) && isWatchingExit(context, flight, Store.state.value, now)) {
            // The flight's own data is final, so no query is spent: only the phone's position is checked.
            apply(context, flight, known, settings, now, messages)
            return
        }
        try {
            val fresh = withContext(Dispatchers.IO) { fetch(flight, now) }
            if (fresh == null) {
                updateFlight(flightId) { it.copy(lastPollAt = now, lastError = null) }
            } else {
                apply(context, flight, fresh, settings, now, messages)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: FlightGoneException) {
            updateFlight(flightId) { it.copy(phase = FlightPhase.DONE, lastPollAt = now, lastError = e.message) }
        } catch (e: Exception) {
            val reason = if (e is FlightApiException) e.message else "Could not reach ${FlightSource.provider.name}."
            updateFlight(flightId) { it.copy(lastPollAt = now, lastError = reason) }
        }
    }

    private class FlightGoneException(message: String) : Exception(message)

    /** Returns the latest reading, or null when the flight is not listed yet. */
    private fun fetch(flight: TrackedFlight, now: Long): FlightSnapshot? {
        val provider = FlightSource.provider
        val known = flight.snapshot
        if (known != null) {
            return provider.flightById(FlightSource.key, known.faFlightId)
                ?: throw FlightApiException(404, "${provider.name} no longer lists this flight.")
        }
        val date = LocalDate.parse(flight.date)
        val instant = Instant.ofEpochMilli(now)
        return when (val result = FlightLookup.find(flight.ident, date, flight.originFilter, instant)) {
            LookupResult.TooEarly -> null
            LookupResult.TooOld -> throw FlightGoneException("No flight was found for that date.")
            is LookupResult.Found -> {
                val match = result.flights.firstOrNull()
                val dayIsOver = instant.atZone(ZoneOffset.UTC).toLocalDate().isAfter(date.plusDays(1))
                when {
                    match == null && result.complete && dayIsOver ->
                        throw FlightGoneException("No flight was found for that date.")
                    // With part of the day still out of range, the first match could be an earlier leg of the same number.
                    result.complete || flight.originFilter != null -> match
                    else -> null
                }
            }
        }
    }

    private suspend fun apply(
        context: Context,
        flight: TrackedFlight,
        reading: FlightSnapshot,
        settings: Settings,
        now: Long,
        messages: Messages,
    ) {
        val provider = FlightSource.provider
        val key = FlightSource.key

        var location = flight.originLat?.let { lat -> flight.originLon?.let { lon -> AirportLocation(lat, lon) } }
        var airportChecked = flight.airportChecked
        if (location == null && !airportChecked && settings.sendAirportArrival && reading.progress == Progress.NONE) {
            try {
                location = withContext(Dispatchers.IO) { provider.airport(key, reading.origin.lookupCode) }
                airportChecked = true
            } catch (e: IOException) {
                // Network hiccup: try again on the next check.
            } catch (e: Exception) {
                airportChecked = true
            }
        }

        var arrival = flight.destLat?.let { lat -> flight.destLon?.let { lon -> AirportLocation(lat, lon, flight.destName) } }
        var destChecked = flight.destChecked
        if (arrival == null && !destChecked && wantsDestination(reading, settings)) {
            try {
                arrival = withContext(Dispatchers.IO) { provider.airport(key, reading.destination.lookupCode) }
                destChecked = true
            } catch (e: IOException) {
                // Network hiccup: try again on the next check.
            } catch (e: Exception) {
                destChecked = true
            }
        }
        // The airport's name lets the landing text say where, for providers that give no city.
        val s = reading.copy(destination = reading.destination.copy(name = reading.destination.name ?: arrival?.name))

        val airport = location
        val nearAirport = airport != null &&
            !AirportExit.awaitsInbound(flight.copy(snapshot = s), Store.state.value.flights, now) &&
            wantsAirportCheck(flight, s, settings, now) &&
            LocationCheck.isWithin(context, airport.latitude, airport.longitude, AIRPORT_RADIUS_METRES)

        val canLocate = LocationCheck.hasPermission(context)
        val probe = flight.copy(snapshot = s, destLat = arrival?.latitude, destLon = arrival?.longitude)
        val exitDistance =
            if (arrival != null && canLocate && AirportExit.isWatching(probe, Store.state.value.flights, settings, now)) {
                LocationCheck.distanceTo(context, arrival.latitude, arrival.longitude)
            } else {
                null
            }

        Store.update { state ->
            val current = state.flights.firstOrNull { it.id == flight.id } ?: return@update state
            val waiting = AirportExit.awaitsInbound(current.copy(snapshot = s), state.flights, now)
            val detection = if (EventDetector.holdingFirstText(current.announced, s, now) || (waiting && !s.cancelled)) {
                Detection(emptyList(), current.announced)
            } else {
                EventDetector.detect(current.announced, s, state.settings, messages)
            }
            var announced = detection.announced
            var events = detection.events
            if (nearAirport && !waiting && !announced.atAirport && !announced.atGate && !announced.boarded) {
                val first = events.indexOfFirst { it.kind == EventKind.SHARED }
                if (first >= 0) {
                    // The flight details and the arrival at the airport would read as the same text twice.
                    events = events.toMutableList().also { it[first] = Event(EventKind.SHARED, messages.shared(s, atAirport = true)) }
                } else {
                    events = events + Event(EventKind.AT_AIRPORT, messages.atAirport(s))
                }
                announced = announced.copy(atAirport = true)
            }
            var seenAtDestination = current.seenAtDestination
            val landedAt = AirportExit.landedAt(s)
            if (exitDistance != null && landedAt != null && !announced.leftAirport) {
                if (AirportExit.hasLeft(exitDistance, seenAtDestination, landedAt, now)) {
                    events = events + Event(EventKind.LEFT_AIRPORT, messages.leftAirport(s))
                    announced = announced.copy(leftAirport = true)
                } else if (exitDistance <= AirportExit.RADIUS_METRES) {
                    seenAtDestination = true
                }
            }
            val updated = current.copy(
                snapshot = s,
                announced = announced,
                originLat = airport?.latitude,
                originLon = airport?.longitude,
                airportChecked = airportChecked,
                destLat = arrival?.latitude,
                destLon = arrival?.longitude,
                destName = arrival?.name,
                destChecked = destChecked,
                seenAtDestination = seenAtDestination,
                lastPollAt = now,
                lastError = null,
            )
            // A landed flight stays open while the traveller may still be seen leaving the airport.
            val watching = canLocate && AirportExit.isWatching(updated, state.flights, state.settings, now)
            val phase = if (PollSchedule.isFinished(s, now) && !watching) FlightPhase.DONE else FlightPhase.ACTIVE
            state.copy(
                flights = state.flights.map { if (it.id == flight.id) updated.copy(phase = phase) else it },
                outbox = OutboxPlanner.append(
                    state.outbox, flight.id, events, state.settings.activeRecipients, now, state.settings.groupText,
                ),
            )
        }
    }

    /** The arrival airport is looked up once: its position for the "left the airport" text, its name for "landed". */
    private fun wantsDestination(s: FlightSnapshot, settings: Settings): Boolean =
        !s.cancelled && (settings.sendLeftAirport || (settings.sendLanded && s.destination.city.isNullOrBlank()))

    /** Only look at the phone's location in the hours around departure, and not while the first text is still being held. */
    private fun wantsAirportCheck(flight: TrackedFlight, s: FlightSnapshot, settings: Settings, now: Long): Boolean {
        val told = flight.announced
        if (!settings.sendAirportArrival || told.atAirport || told.atGate || told.boarded) return false
        if (s.cancelled || s.progress != Progress.NONE) return false
        // Before the flight is shared, the phone's position only matters once the first text is due to go out.
        if (EventDetector.holdingFirstText(told, s, now)) return false
        val untilDeparture = (s.plannedDeparture ?: return false) - now
        return untilDeparture in -2 * HOUR..6 * HOUR
    }

    private fun updateFlight(flightId: String, change: (TrackedFlight) -> TrackedFlight) {
        Store.update { state -> state.copy(flights = state.flights.map { if (it.id == flightId) change(it) else it }) }
    }

    private fun acquireWakeLock(context: Context): PowerManager.WakeLock {
        val manager = context.getSystemService(PowerManager::class.java)
        return manager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FlightLoop:poll").apply {
            setReferenceCounted(false)
            acquire(60_000L)
        }
    }
}
