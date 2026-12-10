package io.github.vijaykumar1e.flightloop.logic

import io.github.vijaykumar1e.flightloop.model.FlightPhase
import io.github.vijaykumar1e.flightloop.model.FlightSnapshot
import io.github.vijaykumar1e.flightloop.model.Progress
import io.github.vijaykumar1e.flightloop.model.Settings
import io.github.vijaykumar1e.flightloop.model.TrackedFlight
import java.time.Instant
import java.time.ZoneOffset

/** When to send the "left the airport" text: after landing, unless the traveller is connecting. */
object AirportExit {
    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE

    const val RADIUS_METRES = 2_500f

    /** How long after landing the phone's position is still compared with the airport. */
    const val WATCH_MS = 3 * HOUR
    private const val SETTLE_MS = 45 * MINUTE
    private const val CONNECTION_MS = 12 * HOUR

    fun landedAt(s: FlightSnapshot): Long? = s.actualOn ?: s.actualIn

    /** True while the phone's position is worth checking against the arrival airport. */
    fun isWatching(flight: TrackedFlight, all: List<TrackedFlight>, settings: Settings, now: Long): Boolean {
        val s = flight.snapshot ?: return false
        val told = flight.announced
        if (!settings.sendLeftAirport || !told.shared || told.leftAirport) return false
        // A diverted flight lands somewhere other than the airport whose position was looked up.
        if (s.cancelled || s.diverted || s.progress < Progress.LANDED) return false
        if (flight.destLat == null || flight.destLon == null) return false
        val landed = landedAt(s) ?: return false
        return now <= landed + WATCH_MS && !hasConnection(flight, all)
    }

    /** Another tracked flight leaves the arrival airport within hours, so the traveller is staying put. */
    fun hasConnection(flight: TrackedFlight, all: List<TrackedFlight>): Boolean {
        val s = flight.snapshot ?: return false
        val landed = landedAt(s) ?: s.plannedLanding ?: return false
        val codes = setOf(s.destination.code.uppercase(), s.destination.lookupCode.uppercase())
        val zone = TimeFmt.zoneOrNull(s.destination.timezone) ?: ZoneOffset.UTC
        val landedDate = Instant.ofEpochMilli(landed).atZone(zone).toLocalDate().toString()
        return all.any { other ->
            if (other.id == flight.id || other.phase == FlightPhase.DONE) return@any false
            val next = other.snapshot
            if (next == null) {
                // Not listed yet: only its date is known, and the airport if one was typed in.
                other.date == landedDate && (other.originFilter == null || other.originFilter.uppercase() in codes)
            } else {
                val departs = next.plannedDeparture
                !next.cancelled && departs != null && departs in landed..landed + CONNECTION_MS &&
                    (next.origin.code.uppercase() in codes || next.origin.lookupCode.uppercase() in codes)
            }
        }
    }

    /**
     * A runway can lie further from the terminal than [RADIUS_METRES]. So being outside it only
     * counts once the phone has been seen at the airport, or long enough after landing to be off
     * the aircraft.
     */
    fun hasLeft(distanceMetres: Float, seenAtAirport: Boolean, landedAt: Long, now: Long): Boolean =
        distanceMetres > RADIUS_METRES && (seenAtAirport || now - landedAt >= SETTLE_MS)
}
