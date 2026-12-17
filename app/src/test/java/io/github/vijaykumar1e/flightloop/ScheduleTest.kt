package io.github.vijaykumar1e.flightloop

import io.github.vijaykumar1e.flightloop.logic.AirportExit
import io.github.vijaykumar1e.flightloop.logic.FlightMatcher
import io.github.vijaykumar1e.flightloop.logic.FlightStep
import io.github.vijaykumar1e.flightloop.logic.FlightSteps
import io.github.vijaykumar1e.flightloop.logic.LookupWindow
import io.github.vijaykumar1e.flightloop.logic.PollSchedule
import io.github.vijaykumar1e.flightloop.logic.SentText
import io.github.vijaykumar1e.flightloop.model.AirportRef
import io.github.vijaykumar1e.flightloop.model.Announced
import io.github.vijaykumar1e.flightloop.model.EventKind
import io.github.vijaykumar1e.flightloop.model.FlightPhase
import io.github.vijaykumar1e.flightloop.model.FlightSnapshot
import io.github.vijaykumar1e.flightloop.model.Progress
import io.github.vijaykumar1e.flightloop.model.Settings
import io.github.vijaykumar1e.flightloop.model.SmsStatus
import io.github.vijaykumar1e.flightloop.model.TrackedFlight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class FlightMatcherTest {
    private val now = Instant.parse("2026-12-07T13:00:00Z")

    @Test
    fun aFlightNumberIsTidiedAndLosesItsLeadingZeros() {
        assertEquals("DL808", FlightMatcher.normaliseIdent("dl 0808"))
        assertEquals("DL808", FlightMatcher.normaliseIdent("DL808"))
        assertEquals("AA1", FlightMatcher.normaliseIdent("AA-0001"))
        // Airline codes with a digit in them keep it; only the flight number is trimmed.
        assertEquals("B6123", FlightMatcher.normaliseIdent("B6 0123"))
        assertEquals("9E5141", FlightMatcher.normaliseIdent("9e5141"))
        assertEquals("UAL123", FlightMatcher.normaliseIdent("UAL0123"))
        assertEquals("DL1080", FlightMatcher.normaliseIdent("DL1080"))
        assertEquals("DL", FlightMatcher.normaliseIdent("dl"))
    }

    @Test
    fun datesBeyondTwoDaysAheadAreTooEarlyAndOldOnesTooOld() {
        assertEquals(LookupWindow.TooEarly, FlightMatcher.window(LocalDate.parse("2026-12-20"), now))
        assertEquals(LookupWindow.TooOld, FlightMatcher.window(LocalDate.parse("2026-11-20"), now))
    }

    @Test
    fun windowCoversTheDateInEveryTimeZoneAndFlagsACutOffDay() {
        val tomorrow = FlightMatcher.window(LocalDate.parse("2026-12-08"), now) as LookupWindow.Range
        assertEquals(Instant.parse("2026-12-07T10:00:00Z"), tomorrow.start)
        assertEquals(Instant.parse("2026-12-09T12:00:00Z"), tomorrow.end)
        assertTrue(tomorrow.complete)

        val dayAfter = FlightMatcher.window(LocalDate.parse("2026-12-09"), now) as LookupWindow.Range
        assertEquals(Instant.parse("2026-12-09T12:50:00Z"), dayAfter.end)
        assertFalse(dayAfter.complete)
    }

    @Test
    fun candidatesUseTheOriginsLocalDateAndTheAirportFilter() {
        // 11:30 PM on 7 December in Los Angeles is already 8 December in UTC.
        val lateFromLax = sampleFlight().copy(
            faFlightId = "late",
            origin = AirportRef("LAX", "KLAX", "Los Angeles", "America/Los_Angeles"),
            scheduledOut = Instant.parse("2026-12-08T07:30:00Z").toEpochMilli(),
        )
        val fromNewark = sampleFlight()
        val all = listOf(lateFromLax, fromNewark, fromNewark)

        assertEquals(
            listOf(fromNewark.faFlightId, "late"),
            FlightMatcher.candidates(all, LocalDate.parse("2026-12-07"), null).map { it.faFlightId },
        )
        assertTrue(FlightMatcher.candidates(all, LocalDate.parse("2026-12-08"), null).isEmpty())
        assertEquals(
            listOf("late"),
            FlightMatcher.candidates(all, LocalDate.parse("2026-12-07"), " klax ").map { it.faFlightId },
        )
    }

    @Test
    fun anAirportThatMatchesNothingStillReportsTheFlightsFromOtherAirports() {
        val all = listOf(sampleFlight())
        val date = LocalDate.parse("2026-12-07")

        assertTrue(FlightMatcher.candidates(all, date, "Newark").isEmpty())
        assertEquals(listOf(sampleFlight().faFlightId), FlightMatcher.elsewhere(all, date, "Newark").map { it.faFlightId })
        assertTrue("a matching airport needs no fallback", FlightMatcher.elsewhere(all, date, "EWR").isEmpty())
        assertTrue("no airport asked for, nothing to fall back from", FlightMatcher.elsewhere(all, date, null).isEmpty())
        assertTrue(FlightMatcher.elsewhere(all, LocalDate.parse("2026-12-09"), "Newark").isEmpty())
    }
}

class PollScheduleTest {
    private fun tracked(snapshot: io.github.vijaykumar1e.flightloop.model.FlightSnapshot) =
        TrackedFlight(id = "f", ident = "UA123", date = "2026-12-07", phase = FlightPhase.ACTIVE, snapshot = snapshot)

    @Test
    fun checksGetMoreFrequentAsDepartureNears() {
        val flight = tracked(sampleFlight())

        assertEquals(6 * HOUR, PollSchedule.nextDelay(flight, DEPARTURE - 40 * HOUR))
        assertEquals(HOUR, PollSchedule.nextDelay(flight, DEPARTURE - 10 * HOUR))
        assertEquals(10 * MINUTE, PollSchedule.nextDelay(flight, DEPARTURE - 2 * HOUR))
        assertEquals(5 * MINUTE, PollSchedule.nextDelay(flight, DEPARTURE - 30 * MINUTE))
    }

    @Test
    fun longFlightWithPhoneOfflineKeepsCheckingUntilAfterArrival() {
        val longHaul = sampleFlight().copy(scheduledIn = DEPARTURE + 14 * HOUR, estimatedIn = DEPARTURE + 14 * HOUR)
        val flight = tracked(longHaul)

        assertEquals(5 * MINUTE, PollSchedule.nextDelay(flight, DEPARTURE + 13 * HOUR))
        assertEquals(30 * MINUTE, PollSchedule.nextDelay(flight, DEPARTURE + 18 * HOUR))
    }

    @Test
    fun notificationAppearsSixHoursBeforeDeparture() {
        val flight = tracked(sampleFlight())

        assertFalse(PollSchedule.inForegroundWindow(flight, DEPARTURE - 7 * HOUR))
        assertTrue(PollSchedule.inForegroundWindow(flight, DEPARTURE - 5 * HOUR))
        assertFalse(PollSchedule.inForegroundWindow(flight.copy(phase = FlightPhase.DONE), DEPARTURE - 5 * HOUR))
    }

    @Test
    fun aFlightDueToLandIsCheckedEveryMinuteUntilItIsReportedDown() {
        val flight = tracked(sampleFlight().copy(actualOff = DEPARTURE + 25 * MINUTE))
        val landing = ARRIVAL - 10 * MINUTE

        assertEquals(10 * MINUTE, PollSchedule.nextDelay(flight, landing - 40 * MINUTE))
        assertEquals(3 * MINUTE, PollSchedule.nextDelay(flight, landing - 20 * MINUTE))
        assertEquals(MINUTE, PollSchedule.nextDelay(flight, landing - 3 * MINUTE))
        assertEquals(MINUTE, PollSchedule.nextDelay(flight, landing + 20 * MINUTE))
        assertEquals(3 * MINUTE, PollSchedule.nextDelay(flight, landing + 40 * MINUTE))
    }

    @Test
    fun anOldTookOffReadingDoesNotCloseTheFlightButAFreshOneDoes() {
        val airborne = sampleFlight().copy(actualOff = DEPARTURE + 25 * MINUTE)
        val longAfterLanding = ARRIVAL + 8 * HOUR

        assertFalse(PollSchedule.isExpired(airborne, longAfterLanding))
        assertTrue(PollSchedule.isFinished(airborne, longAfterLanding))
    }

    @Test
    fun aLandedFlightStaysOpenWhileWatchingForTheTravellerToLeave() {
        val atGate = tracked(sampleFlight().copy(actualOn = ARRIVAL - 15 * MINUTE, actualIn = ARRIVAL - 5 * MINUTE))

        assertEquals(null, PollSchedule.nextDelay(atGate, ARRIVAL))
        assertEquals(3 * MINUTE, PollSchedule.nextDelay(atGate, ARRIVAL, watchingExit = true))
        assertFalse(PollSchedule.inForegroundWindow(atGate, ARRIVAL))
        assertTrue(PollSchedule.inForegroundWindow(atGate, ARRIVAL, watchingExit = true))
    }

    @Test
    fun flightClosesFortyFiveMinutesAfterLandingOrAtTheGate() {
        val landed = sampleFlight().copy(actualOn = ARRIVAL - 15 * MINUTE)

        assertFalse(PollSchedule.isFinished(landed, ARRIVAL))
        assertTrue(PollSchedule.isFinished(landed, ARRIVAL + 31 * MINUTE))
        assertTrue(PollSchedule.isFinished(landed.copy(actualIn = ARRIVAL - 5 * MINUTE), ARRIVAL))
    }
}

class FlightStepsTest {
    private val settings = Settings()

    private fun flight(
        snapshot: FlightSnapshot = sampleFlight(),
        told: Announced = Announced(shared = true),
        phase: FlightPhase = FlightPhase.ACTIVE,
    ) = TrackedFlight(id = "f", ident = "UA123", date = "2026-12-07", phase = phase, snapshot = snapshot, announced = told)

    private fun text(kind: EventKind, status: SmsStatus = SmsStatus.SENT) = SentText("t", 0, status, emptyList(), kind)

    private fun shown(steps: List<FlightStep>) = steps.map { "${it.label}:${it.state}" }

    @Test
    fun beforeDepartureWhatWasSentIsMarkedAndTheTwoManualStagesCanBeTapped() {
        val steps = FlightSteps.of(flight(), settings, listOf(text(EventKind.SHARED)))

        assertEquals(
            listOf(
                "Flight:SENT", "At gate:CAN_TAP", "Boarded:CAN_TAP",
                "Departed:UPCOMING", "Landed:UPCOMING", "Left airport:UPCOMING",
            ),
            shown(steps),
        )
        assertEquals(EventKind.AT_GATE, steps[1].tap)
    }

    @Test
    fun aStageThatWillNotBeTextedIsLeftOut() {
        val quiet = Settings(sendBoarded = false, sendLeftAirport = false)
        assertEquals(
            listOf("Flight", "At gate", "Departed", "Landed"),
            FlightSteps.of(flight(), quiet, listOf(text(EventKind.SHARED))).map { it.label },
        )

        // Phone offline from the gate until after landing: boarded and departed were never texted.
        val landed = flight(
            sampleFlight().copy(actualOff = DEPARTURE + 25 * MINUTE, actualOn = ARRIVAL - 15 * MINUTE),
            Announced(shared = true, atGate = true, progress = Progress.LANDED),
        )
        val waiting = listOf(text(EventKind.SHARED), text(EventKind.AT_GATE), text(EventKind.LANDED, SmsStatus.PENDING))
        assertEquals(
            listOf("Flight:SENT", "At gate:SENT", "Landed:UPCOMING", "Left airport:UPCOMING"),
            shown(FlightSteps.of(landed, settings, waiting)),
        )
        assertEquals(
            listOf("Flight:SENT", "At gate:SENT", "Landed:UPCOMING"),
            shown(FlightSteps.of(landed, settings, waiting, connecting = true)),
        )

        // Once the flight is finished only what was actually sent remains.
        val allSent = listOf(text(EventKind.SHARED), text(EventKind.AT_GATE), text(EventKind.LANDED))
        assertEquals(
            listOf("Flight:SENT", "At gate:SENT", "Landed:SENT"),
            shown(FlightSteps.of(landed.copy(phase = FlightPhase.DONE), settings, allSent)),
        )
    }
}

class AirportExitTest {
    private val landedAt = ARRIVAL - 15 * MINUTE
    private val settings = Settings()
    private val flight = TrackedFlight(
        id = "a",
        ident = "UA123",
        date = "2026-12-07",
        phase = FlightPhase.ACTIVE,
        snapshot = sampleFlight().copy(actualOff = DEPARTURE + 25 * MINUTE, actualOn = landedAt),
        announced = Announced(shared = true, progress = Progress.LANDED),
        destLat = 37.62,
        destLon = -122.38,
    )

    private fun watching(
        subject: TrackedFlight = flight,
        others: List<TrackedFlight> = emptyList(),
        with: Settings = settings,
        now: Long = landedAt + HOUR,
    ) = AirportExit.isWatching(subject, others + subject, with, now)

    @Test
    fun watchesForThreeHoursAfterLandingAndOnlyWhenThereIsSomethingToSend() {
        assertTrue(watching())
        assertFalse(watching(now = landedAt + 4 * HOUR))
        assertFalse(watching(with = Settings(sendLeftAirport = false)))
        assertFalse("the airport's position is not known", watching(flight.copy(destLat = null)))
        assertFalse(watching(flight.copy(announced = flight.announced.copy(leftAirport = true))))
        assertFalse(watching(flight.copy(snapshot = sampleFlight().copy(actualOff = DEPARTURE + 25 * MINUTE))))
    }

    @Test
    fun aConnectionFromTheSameAirportMeansTheTravellerIsNotLeaving() {
        val onward = sampleFlight().copy(
            faFlightId = "next",
            ident = "UA456",
            origin = AirportRef("SFO", "KSFO", "San Francisco", "America/Los_Angeles"),
            destination = AirportRef("SEA", "KSEA", "Seattle", "America/Los_Angeles"),
            scheduledOut = landedAt + 2 * HOUR,
            estimatedOut = landedAt + 2 * HOUR,
        )
        fun tracked(snapshot: FlightSnapshot?, date: String = "2026-12-07", origin: String? = null) = TrackedFlight(
            id = "b",
            ident = "UA456",
            date = date,
            originFilter = origin,
            phase = if (snapshot == null) FlightPhase.PENDING else FlightPhase.ACTIVE,
            snapshot = snapshot,
        )
        val returnTrip = onward.copy(scheduledOut = landedAt + 72 * HOUR, estimatedOut = landedAt + 72 * HOUR)
        val elsewhere = onward.copy(origin = AirportRef("LAX", "KLAX", "Los Angeles", "America/Los_Angeles"))

        assertFalse(watching(others = listOf(tracked(onward))))
        assertTrue("a return flight days later is not a connection", watching(others = listOf(tracked(returnTrip))))
        assertTrue(watching(others = listOf(tracked(elsewhere))))

        // A flight that is not listed yet is judged by its date and the airport typed in, if any.
        assertFalse(watching(others = listOf(tracked(null))))
        assertTrue(watching(others = listOf(tracked(null, origin = "LAX"))))
        assertTrue(watching(others = listOf(tracked(null, date = "2026-12-14"))))
    }

    @Test
    fun aFlightWaitsWhileAnotherIsStillInTheAirTowardsItsAirport() {
        val feeder = sampleFlight().copy(
            faFlightId = "feeder",
            ident = "UA486",
            origin = AirportRef("CLE", "KCLE", "Cleveland", "America/New_York"),
            destination = AirportRef("EWR", "KEWR", "Newark", "America/New_York"),
            scheduledOut = null,
            estimatedOut = null,
            scheduledOff = DEPARTURE - 3 * HOUR,
            actualOff = DEPARTURE - 3 * HOUR,
            scheduledOn = DEPARTURE - 30 * MINUTE,
            scheduledIn = null,
            estimatedIn = null,
        )
        fun tracked(id: String, snapshot: FlightSnapshot, phase: FlightPhase = FlightPhase.ACTIVE) =
            TrackedFlight(id = id, ident = snapshot.ident, date = "2026-12-07", phase = phase, snapshot = snapshot)
        val next = tracked("next", sampleFlight())
        val inbound = tracked("feeder", feeder)
        val now = DEPARTURE - 20 * MINUTE

        assertTrue(AirportExit.awaitsInbound(next, listOf(inbound, next), now))
        assertFalse("the first flight has nothing ahead of it", AirportExit.awaitsInbound(inbound, listOf(inbound, next), now))

        val landed = inbound.copy(snapshot = feeder.copy(actualOn = DEPARTURE - 25 * MINUTE))
        assertFalse(AirportExit.awaitsInbound(next, listOf(landed, next), now))
        assertFalse(AirportExit.awaitsInbound(next, listOf(inbound.copy(phase = FlightPhase.DONE), next), now))
        assertFalse("a flight that never reports landing cannot hold the next one for ever",
            AirportExit.awaitsInbound(next, listOf(inbound, next), DEPARTURE + 2 * HOUR))
        assertFalse(AirportExit.awaitsInbound(next.copy(snapshot = sampleFlight().copy(actualOff = DEPARTURE)), listOf(inbound, next), now))
    }

    @Test
    fun aFarRunwayDoesNotCountAsLeavingButDrivingAwayDoes() {
        assertFalse(AirportExit.hasLeft(4_000f, seenAtAirport = false, landedAt = landedAt, now = landedAt + 5 * MINUTE))
        assertFalse(AirportExit.hasLeft(800f, seenAtAirport = true, landedAt = landedAt, now = landedAt + 2 * HOUR))
        assertTrue(AirportExit.hasLeft(4_000f, seenAtAirport = true, landedAt = landedAt, now = landedAt + 40 * MINUTE))
        // Never placed at the terminal, but long enough after landing to be off the aircraft.
        assertTrue(AirportExit.hasLeft(4_000f, seenAtAirport = false, landedAt = landedAt, now = landedAt + HOUR))
    }
}
