package io.github.vijaykumar1e.flightloop

import io.github.vijaykumar1e.flightloop.logic.CalendarFlights
import io.github.vijaykumar1e.flightloop.model.TrackedFlight
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
