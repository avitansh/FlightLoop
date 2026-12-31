package io.github.vijaykumar1e.flightloop.logic

import io.github.vijaykumar1e.flightloop.model.AppState
import io.github.vijaykumar1e.flightloop.model.TrackedFlight
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * A flight found in the phone's calendar, such as the "Flight to Denver (UA 486)" events Gmail adds for
 * bookings. [origin] is the departure airport code from the event's location, when it has one.
 */
data class CalendarFlight(
    val airline: String,
    val number: String,
    val origin: String?,
    val originCity: String?,
    val destination: String,
    val departure: Long,
    val timezone: String?,
) {
    val ident: String get() = FlightMatcher.normaliseIdent(airline + number)

    /** The departure date in the event's own time zone, else [fallback]. Gmail uses the calendar's zone, not the airport's. */
    fun date(fallback: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(departure).atZone(TimeFmt.zoneOrNull(timezone) ?: fallback).toLocalDate()
}

object CalendarFlights {
    private val TITLE = Regex("""^Flight to (.+) \(([A-Z0-9]{2}) ?(\d{1,4})\)$""")
    private val PLACE = Regex("""^(.*?)\s*\b([A-Z]{3})$""")
    private val AIRPORT_SUFFIX = Regex("""-[\w ]*Intl$""")

    /** A flight can still be waiting to leave this long after its planned time; past it, texts would be old news. */
    private val DEPARTED_GRACE = Duration.ofHours(3)

    /** Null when the event is not a flight in that format. */
    fun parse(title: String?, location: String?, start: Long, timezone: String?): CalendarFlight? {
        val match = TITLE.matchEntire(title?.trim().orEmpty()) ?: return null
        val (destination, airline, number) = match.destructured
        val place = location?.trim()?.let { PLACE.matchEntire(it) }
        return CalendarFlight(
            airline = airline,
            number = number,
            origin = place?.groupValues?.get(2),
            originCity = place?.groupValues?.get(1)?.takeIf { it.isNotEmpty() },
            destination = destination.replace(AIRPORT_SUFFIX, ""),
            departure = start,
            timezone = timezone,
        )
    }

    /** Earliest first, with repeats of one flight on one day dropped, and flights that are already tracked left out. */
    fun untracked(found: List<CalendarFlight>, tracked: List<TrackedFlight>, fallback: ZoneId = ZoneId.systemDefault()): List<CalendarFlight> {
        val have = tracked.map { FlightMatcher.normaliseIdent(it.ident) to it.date }.toSet()
        return found.sortedBy { it.departure }
            .distinctBy { it.ident to it.date(fallback) }
            .filter { (it.ident to it.date(fallback).toString()) !in have }
    }

    /** Names one flight on one day. */
    fun key(ident: String, date: String): String = "${FlightMatcher.normaliseIdent(ident)} $date"

    /**
     * The flights to add by themselves: leaving today by the phone's clock ([zone]), not long gone, and
     * neither tracked already nor removed by the user.
     */
    fun today(found: List<CalendarFlight>, state: AppState, now: Instant, zone: ZoneId = ZoneId.systemDefault()): List<CalendarFlight> {
        val today = now.atZone(zone).toLocalDate()
        val known = state.flights.map { key(it.ident, it.date) }.toSet() + state.removed
        val earliest = now.minus(DEPARTED_GRACE).toEpochMilli()
        return found
            .filter { it.departure >= earliest && Instant.ofEpochMilli(it.departure).atZone(zone).toLocalDate() == today }
            // Flights picked from the calendar by hand are saved under the event's own date, which can differ from today.
            .filter { key(it.ident, today.toString()) !in known && key(it.ident, it.date(zone).toString()) !in known }
            .sortedBy { it.departure }
            .distinctBy { it.ident }
    }
}
