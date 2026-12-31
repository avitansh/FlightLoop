package io.github.vijaykumar1e.flightloop.logic

import io.github.vijaykumar1e.flightloop.model.AirportRef
import io.github.vijaykumar1e.flightloop.model.FlightSnapshot
import io.github.vijaykumar1e.flightloop.model.Progress
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Formats times in the airport's own time zone. Patterns are ASCII-only so texts stay in one SMS segment. */
class TimeFmt(use24h: Boolean) {
    private val timeFormatter = DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mm a", Locale.US)
    private val dateFormatter = DateTimeFormatter.ofPattern("EEE d MMM", Locale.US)

    fun time(epochMs: Long, timezone: String?): String {
        val zone = zoneOrNull(timezone)
        val text = timeFormatter.format(Instant.ofEpochMilli(epochMs).atZone(zone ?: ZoneOffset.UTC))
        return if (zone == null) "$text UTC" else text
    }

    fun date(epochMs: Long, timezone: String?): String =
        dateFormatter.format(Instant.ofEpochMilli(epochMs).atZone(zoneOrNull(timezone) ?: ZoneOffset.UTC))

    companion object {
        private val stampFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)

        /** Puts the time an update was made, by the phone's clock, in front of its text. */
        fun stamped(text: String, epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
            "[${stampFormatter.format(Instant.ofEpochMilli(epochMs).atZone(zone))}] $text"

        fun zoneOrNull(timezone: String?): ZoneId? =
            timezone?.let { runCatching { ZoneId.of(it) }.getOrNull() }
    }
}

/** Wording of every text. Departure times are local to the origin, arrival times local to the destination. */
class Messages(val fmt: TimeFmt) {

    /** With [atAirport], the traveller is already there, so this one text stands in for a separate "At the airport" text. */
    fun shared(s: FlightSnapshot, atAirport: Boolean = false): String {
        val route = "${s.ident} ${s.origin.code} to ${s.destination.code}"
        if (s.cancelled) return cancelled(s)
        if (s.progress != Progress.NONE) return "Flying $route. ${progress(s, s.progress)}"
        val dep = s.plannedDeparture
        val arr = s.plannedArrival
        return buildString {
            append("Flying $route")
            if (dep != null) append(" on ${fmt.date(dep, s.origin.timezone)}")
            append(".")
            if (atAirport) append(" At ${s.origin.code} airport now.")
            if (dep != null) append(" Departs ${depTime(s, dep)}${fromGate(s)}")
            if (dep != null && arr != null) append(", arrives ${arrTime(s, arr)}.") else if (dep != null) append(".")
            append(" FlightLoop will text updates.")
        }
    }

    fun delay(s: FlightSnapshot, previousDeparture: Long): String {
        val dep = s.plannedDeparture ?: previousDeparture
        val lead = if (dep > previousDeparture) "${s.ident} is delayed. Now departs" else "${s.ident} now departs earlier:"
        return buildString {
            append("$lead ${s.origin.code} at ${depTime(s, dep)} (was ${depTime(s, previousDeparture)})${fromGate(s)}.")
            s.plannedArrival?.let { append(" Arrives ${s.destination.code} about ${arrTime(s, it)}.") }
        }
    }

    fun gate(s: FlightSnapshot, previousGate: String?): String =
        if (previousGate == null) {
            "${s.ident} departs ${s.origin.code} from gate ${s.gateOrigin}."
        } else {
            "${s.ident} gate change at ${s.origin.code}: now gate ${s.gateOrigin} (was $previousGate)."
        }

    fun cancelled(s: FlightSnapshot): String {
        val date = s.scheduledDeparture?.let { " on ${fmt.date(it, s.origin.timezone)}" }.orEmpty()
        return "${s.ident} ${s.origin.code} to ${s.destination.code}$date has been cancelled."
    }

    fun diverted(s: FlightSnapshot): String =
        "${s.ident} to ${s.destination.code} has been diverted. More when it lands."

    fun progress(s: FlightSnapshot, progress: Progress): String = when (progress) {
        Progress.NONE -> statusLine(s)
        // Pushback and take-off are reported as one "departed" text.
        Progress.LEFT_GATE, Progress.TOOK_OFF -> buildString {
            append("${s.ident} departed ${s.origin.code}")
            (s.actualOut ?: s.actualOff)?.let { append(" at ${depTime(s, it)}") }
            append(".")
            s.plannedArrival?.let { append(" Arrives ${s.destination.code} about ${arrTime(s, it)}.") }
        }
        Progress.LANDED -> buildString {
            append("${s.ident} landed ${place(s.destination)}")
            s.actualOn?.let { append(" at ${arrTime(s, it)}") }
            append(".")
        }
        Progress.ARRIVED -> buildString {
            val gate = s.gateDestination?.let { "gate $it" } ?: "the gate"
            if (s.actualOn != null) {
                append("${s.ident} landed ${place(s.destination)} at ${arrTime(s, s.actualOn)} and is at $gate")
            } else {
                append("${s.ident} is at $gate ${place(s.destination)}")
            }
            s.actualIn?.let { append(" (${arrTime(s, it)})") }
            append(".")
            s.baggageClaim?.let { append(" Baggage claim $it.") }
        }
    }

    fun leftAirport(s: FlightSnapshot): String = "Left ${s.destination.code} airport after ${s.ident}."

    fun atAirport(s: FlightSnapshot): String =
        "At ${s.origin.code} airport for ${s.ident} to ${s.destination.code}.${departsSentence(s, withGate = true)}"

    fun atGate(s: FlightSnapshot): String {
        val gate = s.gateOrigin?.let { "gate $it" } ?: "the gate"
        return "At $gate for ${s.ident} to ${s.destination.code}.${departsSentence(s, withGate = false)}"
    }

    fun boarded(s: FlightSnapshot): String = buildString {
        append("Boarded ${s.ident} to ${s.destination.code}.")
        val dep = s.plannedDeparture
        val arr = s.plannedArrival
        if (dep != null) {
            append(" Departs ${depTime(s, dep)}")
            if (arr != null) append(", arrives about ${arrTime(s, arr)}")
            append(".")
        }
    }

    /** Short status for the app screen and the notification; never sent as a text on its own. */
    fun statusLine(s: FlightSnapshot): String = when {
        s.cancelled -> "Cancelled"
        s.progress == Progress.NONE -> buildString {
            val dep = s.plannedDeparture
            val arr = s.plannedArrival
            if (dep != null) append("Departs ${depTime(s, dep)}") else append("Departure time not published yet")
            s.gateOrigin?.let { append(", gate $it") }
            if (arr != null) append(". Arrives ${arrTime(s, arr)}")
        }
        s.progress == Progress.LEFT_GATE -> "Left the gate" + s.actualOut?.let { " at ${depTime(s, it)}" }.orEmpty()
        s.progress == Progress.TOOK_OFF ->
            "In the air" + s.plannedLanding?.let { ". Lands about ${arrTime(s, it)}" }.orEmpty()
        s.progress == Progress.LANDED -> "Landed" + s.actualOn?.let { " at ${arrTime(s, it)}" }.orEmpty()
        else -> "Arrived" + s.actualIn?.let { " at ${arrTime(s, it)}" }.orEmpty()
    }

    private fun departsSentence(s: FlightSnapshot, withGate: Boolean): String {
        val dep = s.plannedDeparture ?: return ""
        return " Departs ${depTime(s, dep)}${if (withGate) fromGate(s) else ""}."
    }

    /** Where the flight came down: the city when known, else the airport's name, else just its code. */
    private fun place(airport: AirportRef): String {
        val city = airport.city?.let(::plain)
        val name = airport.name?.let(::plain)
        return when {
            city != null -> "in $city (${airport.code})"
            name != null -> "at $name (${airport.code})"
            else -> "at ${airport.code}"
        }
    }

    /** Accents are dropped so the text stays in one SMS; a name that still is not ASCII is left out. */
    private fun plain(text: String): String? {
        val stripped = Normalizer.normalize(text.trim(), Normalizer.Form.NFD)
            .filterNot { Character.getType(it) == Character.NON_SPACING_MARK.toInt() }
        return stripped.takeIf { it.isNotEmpty() && it.all { c -> c.code in 32..126 } }
    }

    private fun fromGate(s: FlightSnapshot): String = s.gateOrigin?.let { " from gate $it" }.orEmpty()
    private fun depTime(s: FlightSnapshot, epochMs: Long): String = fmt.time(epochMs, s.origin.timezone)
    private fun arrTime(s: FlightSnapshot, epochMs: Long): String = fmt.time(epochMs, s.destination.timezone)
}
