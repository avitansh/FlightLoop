package io.github.vijaykumar1e.flightloop

import io.github.vijaykumar1e.flightloop.logic.CalendarFlights
import io.github.vijaykumar1e.flightloop.logic.TimeFmt
import io.github.vijaykumar1e.flightloop.model.AppState
import io.github.vijaykumar1e.flightloop.model.TrackedFlight
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarFlightsTest {
    private val pacific = "America/Los_Angeles"

    @Test
    fun aGmailFlightEventIsReadAsAFlight() {
        val f = CalendarFlights.parse("Flight to Denver (UA 486)", "Cleveland CLE", DEPARTURE, pacific)!!
        assertEquals("UA", f.airline)
        assertEquals("486", f.number)
        assertEquals("UA486", f.ident)
        assertEquals("CLE", f.origin)
        assertEquals("Cleveland", f.originCity)
        assertEquals("Denver", f.destination)
    }

    @Test
    fun untidyNamesAreHandled() {
        val f = CalendarFlights.parse("Flight to Cleveland-hopkins Intl (DL 2855)", "Salt Lake City SLC", DEPARTURE, pacific)!!
        assertEquals("Cleveland", f.destination)
        assertEquals("SLC", f.origin)
        assertEquals("Chicago (Midway)", CalendarFlights.parse("Flight to Chicago (Midway) (WN 1220)", "Cleveland CLE", DEPARTURE, pacific)!!.destination)
        assertEquals("WN4022", CalendarFlights.parse("Flight to San Diego (WN 4022)", null, DEPARTURE, pacific)!!.ident)
        assertNull(CalendarFlights.parse("Flight to San Diego (WN 4022)", null, DEPARTURE, pacific)!!.origin)
    }

    @Test
    fun otherEventsAreIgnored() {
        assertNull(CalendarFlights.parse("Daylight Saving Time ends", "", DEPARTURE, "UTC"))
        assertNull(CalendarFlights.parse("Flight school lesson", "Airfield", DEPARTURE, pacific))
        assertNull(CalendarFlights.parse(null, null, DEPARTURE, null))
    }

    @Test
    fun repeatsAndFlightsAlreadyTrackedAreLeftOut() {
        val ua = CalendarFlights.parse("Flight to Denver (UA 486)", "Cleveland CLE", DEPARTURE, pacific)!!
        val wn = CalendarFlights.parse("Flight to Denver (WN 1435)", "San Diego SAN", DEPARTURE + HOUR, pacific)!!
        val zone = ZoneId.of(pacific)
        val date = ua.date(zone).toString()

        assertEquals(listOf(ua, wn), CalendarFlights.untracked(listOf(wn, ua, ua), emptyList(), zone))
        val tracked = listOf(TrackedFlight(id = "f", ident = "UA486", date = date))
        assertEquals(listOf(wn), CalendarFlights.untracked(listOf(ua, wn), tracked, zone))
    }

    private val zone = ZoneId.of(pacific)
    private val noon = Instant.parse("2026-12-31T20:00:00Z")

    private fun flight(number: String, departure: Instant, timezone: String = pacific) =
        CalendarFlights.parse("Flight to Denver (UA $number)", "San Diego SAN", departure.toEpochMilli(), timezone)!!

    @Test
    fun onlyTodaysFlightsAreAddedByThemselves() {
        val delayed = flight("1", noon.minusSeconds(2 * 3600))
        val tonight = flight("2", noon.plusSeconds(11 * 3600))
        val longGone = flight("3", noon.minusSeconds(4 * 3600))
        val tomorrow = flight("4", noon.plusSeconds(13 * 3600))
        val found = listOf(tonight, longGone, tomorrow, delayed, tonight)

        assertEquals(listOf(delayed, tonight), CalendarFlights.today(found, AppState(), noon, zone))
    }

    @Test
    fun flightsTrackedOrRemovedAreNotAddedAgain() {
        // An evening flight in a calendar kept on New York time is saved by hand under the next day's date.
        val evening = flight("0486", noon.plusSeconds(10 * 3600), "America/New_York")
        for (date in listOf("2026-12-31", "2027-01-01")) {
            val tracked = AppState(flights = listOf(TrackedFlight(id = "f", ident = "UA486", date = date)))
            val removed = AppState(removed = listOf(CalendarFlights.key("UA486", date)))
            assertTrue(CalendarFlights.today(listOf(evening), tracked, noon, zone).isEmpty())
            assertTrue(CalendarFlights.today(listOf(evening), removed, noon, zone).isEmpty())
        }
        assertEquals(listOf(evening), CalendarFlights.today(listOf(evening), AppState(), noon, zone))
    }

    @Test
    fun aTextStartsWithItsTimeToTheSecond() {
        assertEquals("[12:00:07] UA486 landed.", TimeFmt.stamped("UA486 landed.", noon.plusSeconds(7).toEpochMilli(), zone))
    }
}
