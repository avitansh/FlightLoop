package io.github.vijaykumar1e.flightloop

import io.github.vijaykumar1e.flightloop.logic.BadgeTone
import io.github.vijaykumar1e.flightloop.logic.FlightBadge
import io.github.vijaykumar1e.flightloop.logic.FlightSummary
import io.github.vijaykumar1e.flightloop.logic.SentText
import io.github.vijaykumar1e.flightloop.model.EventKind
import io.github.vijaykumar1e.flightloop.model.FlightPhase
import io.github.vijaykumar1e.flightloop.model.FlightSnapshot
import io.github.vijaykumar1e.flightloop.model.SmsStatus
import io.github.vijaykumar1e.flightloop.model.TrackedFlight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlightSummaryTest {
    @Test
    fun badgeFollowsTheFlightFromScheduleToArrival() {
        val s = sampleFlight()

        assertEquals(FlightBadge("On time", BadgeTone.GOOD), FlightSummary.badge(s))
        assertEquals(FlightBadge("On time", BadgeTone.GOOD), FlightSummary.badge(s.copy(estimatedOut = DEPARTURE + 14 * MINUTE)))
        assertEquals(FlightBadge("Delayed 40 min", BadgeTone.WARN), FlightSummary.badge(s.copy(estimatedOut = DEPARTURE + 40 * MINUTE)))
        assertEquals(FlightBadge("Delayed 2 h 5 min", BadgeTone.WARN), FlightSummary.badge(s.copy(estimatedOut = DEPARTURE + 125 * MINUTE)))
        assertEquals(FlightBadge("Delayed 1 h", BadgeTone.WARN), FlightSummary.badge(s.copy(estimatedOut = DEPARTURE + HOUR)))
        assertEquals(FlightBadge("Early 20 min", BadgeTone.WARN), FlightSummary.badge(s.copy(estimatedOut = DEPARTURE - 20 * MINUTE)))

        val airborne = s.copy(actualOut = DEPARTURE + 5 * MINUTE, actualOff = DEPARTURE + 25 * MINUTE)
        assertEquals(FlightBadge("Left the gate", BadgeTone.GOOD), FlightSummary.badge(s.copy(actualOut = DEPARTURE)))
        assertEquals(FlightBadge("In the air", BadgeTone.GOOD), FlightSummary.badge(airborne))
        assertEquals(FlightBadge("Landed", BadgeTone.QUIET), FlightSummary.badge(airborne.copy(actualOn = ARRIVAL - 15 * MINUTE)))
        // A cancellation outranks whatever else the reading says.
        assertEquals(FlightBadge("Cancelled", BadgeTone.BAD), FlightSummary.badge(airborne.copy(cancelled = true)))
    }

    @Test
    fun theCardGreetsTheTravellerAtEachStage() {
        val s = sampleFlight()
        fun flight(snapshot: FlightSnapshot?, phase: FlightPhase = FlightPhase.ACTIVE) =
            TrackedFlight(id = "f", ident = "UA123", date = "2026-12-07", phase = phase, snapshot = snapshot)

        assertEquals("Have a safe trip!", FlightSummary.greeting(flight(null, FlightPhase.PENDING)))
        assertEquals("Have a safe trip!", FlightSummary.greeting(flight(s)))
        assertEquals("Have a safe flight!", FlightSummary.greeting(flight(s.copy(actualOut = DEPARTURE))))
        assertEquals("Have a safe flight!", FlightSummary.greeting(flight(s.copy(actualOff = DEPARTURE + 20 * MINUTE))))
        val landed = s.copy(actualOff = DEPARTURE + 20 * MINUTE, actualOn = ARRIVAL - 10 * MINUTE)
        assertEquals("Welcome to San Francisco! Hope you enjoyed the trip.", FlightSummary.greeting(flight(landed)))
        assertEquals(
            "Welcome! Hope you enjoyed the trip.",
            FlightSummary.greeting(flight(landed.copy(destination = landed.destination.copy(city = null)), FlightPhase.DONE)),
        )
        assertEquals(null, FlightSummary.greeting(flight(s.copy(cancelled = true))))
        assertEquals(null, FlightSummary.greeting(flight(null, FlightPhase.DONE)))
    }

    @Test
    fun aDelayIsMeasuredAgainstTheSameKindOfTime() {
        // AirLabs gives take-off times only. An expected gate time must not be compared with a scheduled take-off.
        val takeOffOnly = sampleFlight().copy(scheduledOut = null, estimatedOut = null, estimatedOff = DEPARTURE + 50 * MINUTE)
        assertEquals("Delayed 30 min", FlightSummary.badge(takeOffOnly).label)
        assertTrue(FlightSummary.departureMoved(takeOffOnly))

        val mixed = sampleFlight().copy(scheduledOut = null, estimatedOut = DEPARTURE)
        assertEquals("On time", FlightSummary.badge(mixed).label)
        assertFalse(FlightSummary.departureMoved(mixed))
        assertFalse("once it has left, the schedule is history", FlightSummary.departureMoved(takeOffOnly.copy(actualOff = DEPARTURE + 55 * MINUTE)))
    }

    @Test
    fun theCardShowsActualTimesOnceTheyAreKnown() {
        val s = sampleFlight()
        assertEquals(DEPARTURE, FlightSummary.departureTime(s))
        assertEquals(ARRIVAL, FlightSummary.arrivalTime(s))

        val landed = s.copy(actualOff = DEPARTURE + 25 * MINUTE, actualOn = ARRIVAL - 15 * MINUTE)
        assertEquals(DEPARTURE + 25 * MINUTE, FlightSummary.departureTime(landed))
        assertEquals(ARRIVAL - 15 * MINUTE, FlightSummary.arrivalTime(landed))
    }

    @Test
    fun foldedTextsAreSummedUpInOneLine() {
        fun text(status: SmsStatus) = SentText("x", 0, status, emptyList(), EventKind.SHARED)

        assertEquals("1 text sent", FlightSummary.textsLine(listOf(text(SmsStatus.SENT))))
        assertEquals("3 texts sent", FlightSummary.textsLine(List(3) { text(SmsStatus.SENT) }))
        assertEquals(
            "4 texts: 2 sent, 1 waiting, 1 not sent",
            FlightSummary.textsLine(listOf(text(SmsStatus.SENT), text(SmsStatus.SENT), text(SmsStatus.PENDING), text(SmsStatus.FAILED))),
        )
        assertEquals("1 text: 1 skipped", FlightSummary.textsLine(listOf(text(SmsStatus.SKIPPED))))
    }
}
