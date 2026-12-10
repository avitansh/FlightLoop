package io.github.vijaykumar1e.flightloop.logic

import io.github.vijaykumar1e.flightloop.model.FlightSnapshot
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

sealed interface LookupWindow {
    /** Providers only list flights a limited time ahead. */
    data object TooEarly : LookupWindow
    data object TooOld : LookupWindow

    /** [complete] is false when the two-day limit cuts off part of the travel date. */
    data class Range(val start: Instant, val end: Instant, val complete: Boolean) : LookupWindow
}

object FlightMatcher {
    /**
     * How far back and ahead a provider can list flights. [partialIsFinal] is for providers that
     * return their whole listing regardless of dates, so a cut-off day still counts as complete.
     */
    data class Limits(val past: Duration, val future: Duration, val partialIsFinal: Boolean = false)

    val AERO_LIMITS = Limits(past = Duration.ofDays(10).minusHours(1), future = Duration.ofDays(2).minusMinutes(10))

    /** Upper case, no spaces, and no leading zeros in the number: "dl 0808" becomes "DL808", as flights are listed. */
    fun normaliseIdent(input: String): String {
        val clean = input.uppercase().filter { it.isLetterOrDigit() }
        // The airline code is two characters (which may include a digit), or three letters in the ICAO form.
        val codeLength = if (clean.length > 3 && clean.take(3).all { it.isLetter() } && clean[3].isDigit()) 3 else 2
        if (clean.length <= codeLength) return clean
        return clean.take(codeLength) + clean.drop(codeLength).trimStart('0').ifEmpty { "0" }
    }

    /** The UTC span that covers [date] in every time zone, clamped to what the provider accepts. */
    fun window(date: LocalDate, now: Instant, limits: Limits = AERO_LIMITS): LookupWindow {
        val rawStart = date.atStartOfDay(ZoneOffset.UTC).toInstant().minus(Duration.ofHours(14))
        val rawEnd = date.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().plus(Duration.ofHours(12))
        val minStart = now.minus(limits.past)
        val maxEnd = now.plus(limits.future)
        if (rawEnd <= minStart) return LookupWindow.TooOld
        if (rawStart >= maxEnd) return LookupWindow.TooEarly
        return LookupWindow.Range(
            start = maxOf(rawStart, minStart),
            end = minOf(rawEnd, maxEnd),
            complete = limits.partialIsFinal || rawEnd <= maxEnd,
        )
    }

    /** Flights departing on [date] in the origin's local time, earliest first. */
    fun candidates(flights: List<FlightSnapshot>, date: LocalDate, originFilter: String?): List<FlightSnapshot> {
        val origin = originFilter?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        return flights
            .filter { s ->
                val dep = s.scheduledDeparture ?: return@filter false
                val zone = TimeFmt.zoneOrNull(s.origin.timezone) ?: ZoneOffset.UTC
                Instant.ofEpochMilli(dep).atZone(zone).toLocalDate() == date
            }
            .filter { s -> origin == null || s.origin.code.uppercase() == origin || s.origin.lookupCode.uppercase() == origin }
            .distinctBy { it.faFlightId }
            .sortedBy { it.scheduledDeparture }
    }

    /** That day's flights from any airport, for when [originFilter] was given but matched none of them. */
    fun elsewhere(flights: List<FlightSnapshot>, date: LocalDate, originFilter: String?): List<FlightSnapshot> =
        if (originFilter.isNullOrBlank() || candidates(flights, date, originFilter).isNotEmpty()) {
            emptyList()
        } else {
            candidates(flights, date, null)
        }
}
