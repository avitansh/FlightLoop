package io.github.vijaykumar1e.flightloop

import io.github.vijaykumar1e.flightloop.model.AirportRef
import io.github.vijaykumar1e.flightloop.model.FlightSnapshot
import java.time.Instant

const val MINUTE = 60_000L
const val HOUR = 60 * MINUTE

/** Scheduled departure of the sample flight: 2:30 PM in Newark on Monday 7 December 2026. */
val DEPARTURE: Long = Instant.parse("2026-12-07T19:30:00Z").toEpochMilli()

/** Scheduled arrival: 5:45 PM in San Francisco the same day. */
val ARRIVAL: Long = DEPARTURE + 375 * MINUTE

fun sampleFlight(): FlightSnapshot = FlightSnapshot(
    faFlightId = "UAL123-1796000000-schedule-0001",
    ident = "UA123",
    origin = AirportRef("EWR", "KEWR", "Newark", "America/New_York"),
    destination = AirportRef("SFO", "KSFO", "San Francisco", "America/Los_Angeles"),
    scheduledOut = DEPARTURE,
    estimatedOut = DEPARTURE,
    scheduledOff = DEPARTURE + 20 * MINUTE,
    scheduledOn = ARRIVAL - 10 * MINUTE,
    scheduledIn = ARRIVAL,
    estimatedIn = ARRIVAL,
    gateOrigin = "C92",
)
