package io.github.vijaykumar1e.flightloop

import io.github.vijaykumar1e.flightloop.logic.Airline
import io.github.vijaykumar1e.flightloop.logic.Airlines
import io.github.vijaykumar1e.flightloop.logic.FlightMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AirlinesTest {
    private val delta = Airlines.byCode("DL")!!
    private val endeavor = Airlines.byCode("9E")!!

    @Test
    fun theNumberAloneIsEnoughOnceAnAirlineIsChosen() {
        assertEquals("DL1006", Airlines.flightNumber(delta, "1006"))
        assertEquals("DL1006", Airlines.flightNumber(delta, " 10 06 "))
        // The lookup drops leading zeros, as it does for a number typed in full.
        assertEquals("DL808", FlightMatcher.normaliseIdent(Airlines.flightNumber(delta, "0808")))
        assertEquals("9E3200", Airlines.flightNumber(endeavor, "3200"))
        assertEquals("", Airlines.flightNumber(delta, ""))
    }

    @Test
    fun aNumberTypedInFullIsKeptWhateverAirlineIsChosen() {
        assertEquals("DL1006", Airlines.flightNumber(delta, "dl 1006"))
        assertEquals("UA435", Airlines.flightNumber(delta, "UA435"))
        assertEquals("9E3200", Airlines.flightNumber(endeavor, "9e3200"))
        // With no airline chosen, the text is the whole number, as before.
        assertEquals("AC123", Airlines.flightNumber(null, "ac 123"))
    }

    @Test
    fun theListHasNoDuplicatesAndCanBeLookedUpByCode() {
        assertEquals(Airlines.ALL, Airlines.GROUPS.flatMap { it.second })
        assertEquals(listOf("UA", "AA", "DL", "WN"), Airlines.POPULAR.map { it.code })
        assertEquals(Airlines.ALL.size, Airlines.ALL.map { it.code }.toSet().size)
        assertEquals(Airlines.ALL.size, Airlines.ALL.map { it.name }.toSet().size)
        assertTrue(Airlines.ALL.all { it.code.length == 2 })
        assertEquals(Airline("United Airlines", "UA"), Airlines.byCode("UA"))
        assertEquals("Fiji Airways (FJ)", Airlines.byCode("FJ")?.label)
        assertEquals("Icelandair (FI)", Airlines.byCode("FI")?.label)
        assertEquals("Air India Express (IX)", Airlines.byCode("IX")?.label)
        assertEquals("IndiGo (6E)", Airlines.byCode("6E")?.label)
        assertEquals("Delta Air Lines (DL)", delta.label)
        assertNull(Airlines.byCode("ZZ"))
        assertNull(Airlines.byCode(null))
    }

    @Test
    fun aCodeThatIsAlsoAnotherAirlinesNumberStartIsStillTreatedAsTheNumber() {
        val indigo = Airlines.byCode("6E")!!
        assertEquals("6E201", Airlines.flightNumber(indigo, "201"))
        assertEquals("6E201", Airlines.flightNumber(indigo, "6e201"))
        assertEquals("AC8", FlightMatcher.normaliseIdent(Airlines.flightNumber(Airlines.byCode("AC"), "008")))
    }
}
