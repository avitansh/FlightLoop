package io.github.vijaykumar1e.flightloop

import io.github.vijaykumar1e.flightloop.logic.EventDetector
import io.github.vijaykumar1e.flightloop.logic.Messages
import io.github.vijaykumar1e.flightloop.logic.TimeFmt
import io.github.vijaykumar1e.flightloop.model.Announced
import io.github.vijaykumar1e.flightloop.model.EventKind
import io.github.vijaykumar1e.flightloop.model.FlightSnapshot
import io.github.vijaykumar1e.flightloop.model.Progress
import io.github.vijaykumar1e.flightloop.model.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EventDetectorTest {
    private val messages = Messages(TimeFmt(use24h = false))
    private val settings = Settings()

    private fun shared(s: FlightSnapshot): Announced =
        EventDetector.detect(Announced(), s, settings, messages).announced

    @Test
    fun firstReadingSharesTheFlightInLocalTimes() {
        val detection = EventDetector.detect(Announced(), sampleFlight(), settings, messages)

        assertEquals(listOf(EventKind.SHARED), detection.events.map { it.kind })
        assertEquals(
            "Flying UA123 EWR to SFO on Mon 7 Dec. Departs 2:30 PM from gate C92, arrives 5:45 PM. " +
                "FlightLoop will text updates.",
            detection.events.single().text,
        )
        assertTrue("texts must stay plain ASCII to fit one SMS", detection.events.single().text.all { it.code < 128 })
    }

    @Test
    fun flightDetailsCanSayTheTravellerIsAlreadyAtTheAirport() {
        assertEquals(
            "Flying UA123 EWR to SFO on Mon 7 Dec. At EWR airport now. Departs 2:30 PM from gate C92, " +
                "arrives 5:45 PM. FlightLoop will text updates.",
            messages.shared(sampleFlight(), atAirport = true),
        )
    }

    @Test
    fun firstTextWaitsUntilTwoHoursBeforeDeparture() {
        val s = sampleFlight()
        val fresh = Announced()
        assertTrue(EventDetector.holdingFirstText(fresh, s, DEPARTURE - 5 * HOUR))
        assertTrue(EventDetector.holdingFirstText(fresh, s, DEPARTURE - 2 * HOUR - MINUTE))
        assertFalse(EventDetector.holdingFirstText(fresh, s, DEPARTURE - 2 * HOUR))
        assertFalse(EventDetector.holdingFirstText(fresh, s, DEPARTURE - 90 * MINUTE))
        // Bad news and a flight already under way are not held back.
        assertFalse(EventDetector.holdingFirstText(fresh, s.copy(cancelled = true), DEPARTURE - 5 * HOUR))
        assertFalse(EventDetector.holdingFirstText(fresh, s.copy(actualOut = DEPARTURE), DEPARTURE - 5 * HOUR))
        // A departure moved later keeps the hold in step with it.
        assertTrue(EventDetector.holdingFirstText(fresh, s.copy(estimatedOut = DEPARTURE + 3 * HOUR), DEPARTURE - HOUR))
        // Once sent, there is nothing to hold.
        assertFalse(EventDetector.holdingFirstText(shared(s), s, DEPARTURE - 5 * HOUR))
    }

    @Test
    fun unchangedReadingSendsNothing() {
        val s = sampleFlight()
        assertTrue(EventDetector.detect(shared(s), s, settings, messages).events.isEmpty())
    }

    @Test
    fun delayIsReportedOnceItReachesFifteenMinutes() {
        val s = sampleFlight()
        val told = shared(s)

        val small = EventDetector.detect(told, s.copy(estimatedOut = DEPARTURE + 10 * MINUTE), settings, messages)
        assertTrue(small.events.isEmpty())

        val big = EventDetector.detect(told, s.copy(estimatedOut = DEPARTURE + 40 * MINUTE), settings, messages)
        assertEquals(listOf(EventKind.DELAY), big.events.map { it.kind })
        assertTrue(big.events.single().text.contains("3:10 PM (was 2:30 PM)"))

        // The new time becomes the baseline, so the same delay is not reported again.
        val again = EventDetector.detect(big.announced, s.copy(estimatedOut = DEPARTURE + 45 * MINUTE), settings, messages)
        assertTrue(again.events.isEmpty())
    }

    @Test
    fun gateChangeNamesOldAndNewGate() {
        val s = sampleFlight()
        val detection = EventDetector.detect(shared(s), s.copy(gateOrigin = "C101"), settings, messages)

        assertEquals("UA123 gate change at EWR: now gate C101 (was C92).", detection.events.single().text)
    }

    @Test
    fun delayAndGateChangeTogetherBecomeOneText() {
        val s = sampleFlight()
        val changed = s.copy(estimatedOut = DEPARTURE + 60 * MINUTE, gateOrigin = "C101")
        val detection = EventDetector.detect(shared(s), changed, settings, messages)

        assertEquals(listOf(EventKind.DELAY), detection.events.map { it.kind })
        assertTrue(detection.events.single().text.contains("gate C101"))
        assertEquals("C101", detection.announced.gate)
    }

    @Test
    fun switchedOffUpdatesAreNotSentLaterEither() {
        val s = sampleFlight()
        val quiet = Settings(sendDelays = false, sendGateChanges = false)
        val changed = s.copy(estimatedOut = DEPARTURE + 60 * MINUTE, gateOrigin = "C101")

        val detection = EventDetector.detect(shared(s), changed, quiet, messages)
        assertTrue(detection.events.isEmpty())
        assertTrue(EventDetector.detect(detection.announced, changed, settings, messages).events.isEmpty())
    }

    @Test
    fun phoneOfflineForWholeFlightSendsOnlyTheArrival() {
        val s = sampleFlight()
        val arrived = s.copy(
            actualOut = DEPARTURE + 5 * MINUTE,
            actualOff = DEPARTURE + 25 * MINUTE,
            actualOn = ARRIVAL - 15 * MINUTE,
            actualIn = ARRIVAL - 5 * MINUTE,
            gateDestination = "B12",
            baggageClaim = "5",
        )
        val detection = EventDetector.detect(shared(s), arrived, settings, messages)

        assertEquals(
            listOf("UA123 landed in San Francisco (SFO) at 5:30 PM and is at gate B12 (5:40 PM). Baggage claim 5."),
            detection.events.map { it.text },
        )
        assertEquals(Progress.ARRIVED, detection.announced.progress)
        assertTrue(EventDetector.detect(detection.announced, arrived, settings, messages).events.isEmpty())
    }

    @Test
    fun pushbackAndTakeOffAreOneDepartedTextThenLanded() {
        val s = sampleFlight()
        var told = shared(s)
        val steps = listOf(
            s.copy(actualOut = DEPARTURE + 5 * MINUTE) to
                listOf("UA123 departed EWR at 2:35 PM. Arrives SFO about 5:45 PM."),
            s.copy(actualOut = DEPARTURE + 5 * MINUTE, actualOff = DEPARTURE + 25 * MINUTE) to emptyList(),
            s.copy(actualOff = DEPARTURE + 25 * MINUTE, actualOn = ARRIVAL - 15 * MINUTE) to
                listOf("UA123 landed in San Francisco (SFO) at 5:30 PM."),
        )
        for ((reading, expected) in steps) {
            val detection = EventDetector.detect(told, reading, settings, messages)
            assertEquals(expected, detection.events.map { it.text })
            told = detection.announced
        }

        // A provider that only reports take-off still produces the departed text.
        val airborne = EventDetector.detect(shared(s), s.copy(actualOff = DEPARTURE + 25 * MINUTE), settings, messages)
        assertEquals(listOf(EventKind.DEPARTED), airborne.events.map { it.kind })
    }

    @Test
    fun landingNamesTheAirportWhenTheCityIsNotKnown() {
        val base = sampleFlight().copy(actualOff = DEPARTURE + 25 * MINUTE, actualOn = ARRIVAL - 15 * MINUTE)
        val named = base.copy(
            destination = base.destination.copy(city = null, name = "S\u00e3o Paulo-Guarulhos International Airport"),
        )
        val bare = base.copy(destination = base.destination.copy(city = null))

        assertEquals(
            "UA123 landed at Sao Paulo-Guarulhos International Airport (SFO) at 5:30 PM.",
            messages.progress(named, Progress.LANDED),
        )
        assertEquals("UA123 landed at SFO at 5:30 PM.", messages.progress(bare, Progress.LANDED))
    }

    @Test
    fun switchedOffTextsAreSkippedWithoutLosingTrackOfTheFlight() {
        val off = Settings(sendShared = false, sendCancellations = false, sendDeparted = false, sendLanded = false)
        val s = sampleFlight()
        val landedReading = s.copy(actualOff = DEPARTURE + 25 * MINUTE, actualOn = ARRIVAL - 15 * MINUTE)

        val first = EventDetector.detect(Announced(), s, off, messages)
        assertTrue(first.events.isEmpty())
        assertTrue(first.announced.shared)

        val departed = EventDetector.detect(first.announced, s.copy(actualOut = DEPARTURE + 5 * MINUTE), off, messages)
        assertTrue(departed.events.isEmpty())
        val landed = EventDetector.detect(departed.announced, landedReading, off, messages)
        assertTrue(landed.events.isEmpty())
        assertEquals(Progress.LANDED, landed.announced.progress)
        // Switching the texts back on does not replay what was skipped.
        assertTrue(EventDetector.detect(landed.announced, landedReading, settings, messages).events.isEmpty())

        val cancelled = EventDetector.detect(first.announced, s.copy(cancelled = true), off, messages)
        assertTrue(cancelled.events.isEmpty())
        assertTrue(cancelled.announced.cancelled)
    }

    @Test
    fun cancellationIsSentOnceAndSilencesTheRest() {
        val s = sampleFlight()
        val cancelled = s.copy(cancelled = true, estimatedOut = DEPARTURE + 90 * MINUTE)
        val first = EventDetector.detect(shared(s), cancelled, settings, messages)

        assertEquals("UA123 EWR to SFO on Mon 7 Dec has been cancelled.", first.events.single().text)
        assertTrue(EventDetector.detect(first.announced, cancelled, settings, messages).events.isEmpty())
    }
}
