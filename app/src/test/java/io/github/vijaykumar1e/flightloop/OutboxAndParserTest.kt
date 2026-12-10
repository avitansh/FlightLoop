package io.github.vijaykumar1e.flightloop

import io.github.vijaykumar1e.flightloop.api.AeroApiParser
import io.github.vijaykumar1e.flightloop.api.AirLabsParser
import io.github.vijaykumar1e.flightloop.logic.Event
import io.github.vijaykumar1e.flightloop.logic.OutboxPlanner
import io.github.vijaykumar1e.flightloop.model.EventKind
import io.github.vijaykumar1e.flightloop.model.Progress
import io.github.vijaykumar1e.flightloop.model.Recipient
import io.github.vijaykumar1e.flightloop.model.Settings
import io.github.vijaykumar1e.flightloop.model.SmsEntry
import io.github.vijaykumar1e.flightloop.model.SmsStatus
import io.github.vijaykumar1e.flightloop.sms.MmsPdu
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class OutboxPlannerTest {
    private val now = DEPARTURE

    private fun entry(
        id: String,
        kind: EventKind,
        ageMs: Long,
        status: SmsStatus = SmsStatus.PENDING,
        attempts: Int = 0,
        updatedAgoMs: Long = ageMs,
        to: String = "+15550100",
    ) = SmsEntry(
        id = id, flightId = "f", kind = kind, to = to, toName = "Mum", text = id,
        createdAt = now - ageMs, status = status, attempts = attempts, updatedAt = now - updatedAgoMs,
    )

    @Test
    fun aLateTookOffIsDroppedOnceLandedIsWaitingForTheSamePerson() {
        val entries = listOf(
            entry("tookOff", EventKind.TOOK_OFF, ageMs = 5 * HOUR),
            entry("landed", EventKind.LANDED, ageMs = 0),
            entry("tookOffOther", EventKind.TOOK_OFF, ageMs = 5 * HOUR, to = "+15550199"),
        )
        val plan = OutboxPlanner.plan(entries, now)

        assertEquals(setOf("landed", "tookOffOther"), plan.send)
        assertEquals(setOf("tookOff"), plan.skip.keys)
    }

    @Test
    fun aFlightsTextsAreOneLineEachAndOnlyCountAsSentWhenEveryoneHasThem() {
        fun text(id: String, body: String, at: Long, name: String, status: SmsStatus, flightId: String? = "f") =
            SmsEntry(
                id = id, flightId = flightId, kind = EventKind.LANDED, to = "+1555$id", toName = name, text = body,
                createdAt = at, status = status,
            )
        val entries = listOf(
            text("1", "landed", now, "Mum", SmsStatus.SENT),
            text("2", "landed", now, "Dad", SmsStatus.FAILED),
            text("3", "departed", now - HOUR, "Mum", SmsStatus.SENT),
            text("4", "departed", now - HOUR, "Dad", SmsStatus.SENT),
            text("5", "another flight", now, "Mum", SmsStatus.SENT, flightId = "g"),
            text("6", "test", now, "Mum", SmsStatus.SENT, flightId = null),
        )

        val log = OutboxPlanner.flightLog(entries, "f")

        assertEquals(listOf("departed", "landed"), log.map { it.text })
        assertEquals(listOf(SmsStatus.SENT, SmsStatus.FAILED), log.map { it.status })
        assertEquals(listOf("Dad"), log.last().notSentTo)
    }

    @Test
    fun aGroupTextIsOneEntryForEveryoneAndFallsBackToOneTextEach() {
        val people = listOf(Recipient("1", "Mum", "+15550100"), Recipient("2", "Dad", "+15550199"))
        val event = listOf(Event(EventKind.LANDED, "landed"))

        val grouped = OutboxPlanner.append(emptyList(), "f", event, people, now, asGroup = true).single()
        assertTrue(grouped.group)
        assertEquals("+15550100,+15550199", grouped.to)
        assertEquals("Group (Mum, Dad)", grouped.toName)

        // One person is not a group, and the switch off means one text each as before.
        assertFalse(OutboxPlanner.append(emptyList(), "f", event, people.take(1), now, asGroup = true).single().group)
        assertEquals(2, OutboxPlanner.append(emptyList(), "f", event, people, now).size)

        val separate = OutboxPlanner.ungroup(grouped.copy(status = SmsStatus.SENDING), people)
        assertEquals(listOf("+15550100" to "Mum", "+15550199" to "Dad"), separate.map { it.to to it.toName })
        assertTrue(separate.all { !it.group && it.status == SmsStatus.PENDING && it.attempts == 0 && it.text == "landed" })
        assertEquals(separate.map { it.id }.toSet(), OutboxPlanner.plan(separate, now).send)
    }

    @Test
    fun someoneSwitchedOffGetsNoTextsAndDoesNotMakeAGroup() {
        val settings = Settings(
            recipients = listOf(Recipient("1", "Mum", "+15550100"), Recipient("2", "Dad", "+15550199", enabled = false)),
        )
        val queued = OutboxPlanner.append(
            emptyList(), "f", listOf(Event(EventKind.LANDED, "landed")), settings.activeRecipients, now, asGroup = true,
        )

        assertEquals(listOf("Mum"), queued.map { it.toName })
        assertFalse("one person left is a plain text, not a group", queued.single().group)
    }

    @Test
    fun aGroupTextStuckInFlightIsReplacedByPlainTexts() {
        val people = listOf(Recipient("1", "Mum", "+15550100"), Recipient("2", "Dad", "+15550199"))
        fun inFlight(ageMs: Long) = OutboxPlanner
            .append(emptyList(), "f", listOf(Event(EventKind.LANDED, "landed")), people, now - ageMs, asGroup = true)
            .map { it.copy(status = SmsStatus.SENDING) }

        // Android can take several minutes over a group text, so it is not touched before then.
        val recent = inFlight(5 * MINUTE)
        assertEquals(recent, OutboxPlanner.replaceStuckGroups(recent, people, now))
        assertTrue(OutboxPlanner.plan(recent, now).send.isEmpty())

        val replaced = OutboxPlanner.replaceStuckGroups(inFlight(11 * MINUTE), people, now)
        assertEquals(listOf("Mum", "Dad"), replaced.map { it.toName })
        assertTrue(replaced.none { it.group })
    }

    @Test
    fun flightDetailsAndCancellationsAreNeverDroppedAsStale() {
        val entries = listOf(
            entry("shared", EventKind.SHARED, ageMs = 5 * HOUR),
            entry("cancelled", EventKind.CANCELLED, ageMs = 5 * HOUR),
            entry("landed", EventKind.LANDED, ageMs = 0),
        )
        assertEquals(setOf("shared", "cancelled", "landed"), OutboxPlanner.plan(entries, now).send)
    }

    @Test
    fun failedTextsWaitAMinuteAndStopAfterFiveAttempts() {
        val entries = listOf(
            entry("justFailed", EventKind.LANDED, ageMs = 5 * MINUTE, status = SmsStatus.FAILED, updatedAgoMs = 10_000),
            entry("retryNow", EventKind.SHARED, ageMs = 5 * MINUTE, status = SmsStatus.FAILED, updatedAgoMs = 2 * MINUTE),
            entry("givenUp", EventKind.SHARED, ageMs = 5 * MINUTE, status = SmsStatus.FAILED, attempts = 5),
            entry("alreadySent", EventKind.SHARED, ageMs = 5 * MINUTE, status = SmsStatus.SENT),
        )
        assertEquals(setOf("retryNow"), OutboxPlanner.plan(entries, now).send)
    }

    @Test
    fun aSendThatNeverReportedBackIsRetriedButAFreshOneIsLeftAlone() {
        val entries = listOf(
            entry("stuck", EventKind.SHARED, ageMs = 10 * MINUTE, status = SmsStatus.SENDING, updatedAgoMs = 3 * MINUTE),
            entry("inFlight", EventKind.SHARED, ageMs = 10 * MINUTE, status = SmsStatus.SENDING, updatedAgoMs = 5_000),
        )
        assertEquals(setOf("stuck"), OutboxPlanner.plan(entries, now).send)
    }

    @Test
    fun textsOlderThanADayExpireAndStopTheRetries() {
        val entries = listOf(entry("old", EventKind.SHARED, ageMs = 25 * HOUR))
        val plan = OutboxPlanner.plan(entries, now)

        assertTrue(plan.send.isEmpty())
        assertEquals(setOf("old"), plan.skip.keys)
        assertNull(OutboxPlanner.retryDelay(entries, now))
    }

    @Test
    fun retriesAreQuickAtFirstThenBackOff() {
        assertEquals(2 * MINUTE, OutboxPlanner.retryDelay(listOf(entry("a", EventKind.LANDED, ageMs = 5 * MINUTE)), now))
        assertEquals(15 * MINUTE, OutboxPlanner.retryDelay(listOf(entry("a", EventKind.LANDED, ageMs = 2 * HOUR)), now))
    }
}

class MmsPduTest {
    private fun bytes(vararg parts: Any): ByteArray = parts.flatMap { part ->
        when (part) {
            is Int -> listOf(part.toByte())
            is String -> part.toByteArray(Charsets.US_ASCII).toList()
            else -> error("unsupported")
        }
    }.toByteArray()

    private val partHeaders = bytes(0x03, 0x83, 0x81, 0xEA, 0xC0, "\"<text>", 0, 0x8E, "text.txt", 0)

    @Test
    fun aGroupTextIsASendRequestAddressedToEveryRecipient() {
        val expected = bytes(
            0x8C, 0x80,                         // send request
            0x98, "T1", 0,                      // transaction id
            0x8D, 0x92,                         // version 1.2
            0x85, 0x03, 0x0F, 0x42, 0x40,       // date: 1,000,000 in three bytes
            0x89, 0x01, 0x81,                   // from: filled in by the network
            0x97, "+15550100/TYPE=PLMN", 0,
            0x97, "+15550199/TYPE=PLMN", 0,
            0x8A, 0x80, 0x8F, 0x81, 0x86, 0x81, 0x90, 0x81,
            0x84, 0xA3,                         // multipart/mixed
            0x01, partHeaders.size, 0x02,       // one part: header length, data length
        ) + partHeaders + bytes("Hi")

        assertArrayEquals(expected, MmsPdu.sendRequest(listOf("+15550100", "+15550199"), "Hi", "T1", 1_000_000))
    }

    @Test
    fun theCarriersReplySaysWhetherAGroupTextWasAccepted() {
        fun reply(status: Int) = bytes(0x8C, 0x81, 0x98, "T1", 0, 0x8D, 0x92, 0x92, status, 0x8B, "id-1", 0)

        assertEquals(true, MmsPdu.accepted(reply(0x80)))
        assertEquals("refused, such as an address it cannot resolve", false, MmsPdu.accepted(reply(0x83)))
        // Anything that is not a send confirmation gives no verdict, so Android's own result stands.
        assertNull(MmsPdu.accepted(bytes(0x8C, 0x84, 0x98, "T1", 0)))
        assertNull(MmsPdu.accepted(bytes(0x8C, 0x81, 0x98, "T1", 0, 0x8D, 0x92)))
        assertNull(MmsPdu.accepted(ByteArray(0)))
    }

    @Test
    fun aLongTextWithAccentsIsMeasuredInUtf8BytesWithAMultiByteLength() {
        val text = "\u00e9" + "x".repeat(299)
        val pdu = MmsPdu.sendRequest(listOf("+15550100"), text, "T1", 1_000_000)
        val body = text.toByteArray(Charsets.UTF_8)
        val lengths = pdu.copyOfRange(pdu.size - body.size - partHeaders.size - 4, pdu.size - body.size - partHeaders.size)

        assertEquals(301, body.size)
        // 301 does not fit in seven bits, so it takes two bytes: 0x82 0x2D.
        assertArrayEquals(bytes(0x01, partHeaders.size, 0x82, 0x2D), lengths)
        assertArrayEquals(body, pdu.copyOfRange(pdu.size - body.size, pdu.size))
    }
}

class AirLabsParserTest {
    private val body = """
        {"request": {"lang": "en"}, "response": [
          {"flight_iata": "UA123", "flight_icao": "UAL123",
           "dep_iata": "EWR", "dep_icao": "KEWR", "dep_gate": "C92",
           "dep_time": "2026-12-07 14:30", "dep_time_utc": "2026-12-07 19:30", "dep_time_ts": 1796671800,
           "dep_estimated_ts": 1796672100, "dep_actual_ts": 1796672100,
           "arr_iata": "SFO", "arr_icao": "KSFO", "arr_gate": "", "arr_baggage": "4",
           "arr_time": "2026-12-07 17:35", "arr_time_utc": "2026-12-08 01:35", "arr_time_ts": 1796693700,
           "arr_estimated_ts": 1796692800, "status": "active"},
          {"flight_iata": "UA999", "dep_iata": "EWR", "status": "scheduled"}
        ]}
    """.trimIndent()

    @Test
    fun readsAScheduleEntryAndSkipsOnesWithoutTimesOrAirports() {
        val flight = AirLabsParser.parseFlights(body).single()

        assertEquals("UA123", flight.ident)
        assertEquals("EWR", flight.origin.code)
        assertEquals("KEWR", flight.origin.lookupCode)
        assertEquals("-05:00", flight.origin.timezone)
        assertEquals("-08:00", flight.destination.timezone)
        assertEquals("C92", flight.gateOrigin)
        assertNull("an empty gate is the same as no gate", flight.gateDestination)
        assertEquals("4", flight.baggageClaim)
        assertEquals(1796672100_000L, flight.actualOff)
        assertNull(flight.actualOn)
        assertEquals(Progress.TOOK_OFF, flight.progress)
        assertEquals(1796692800_000L, flight.plannedLanding)
        assertEquals(1796671800_000L, flight.scheduledDeparture)
    }

    @Test
    fun theFlightIdCanBeUsedToFindTheSameFlightAgain() {
        val flight = AirLabsParser.parseFlights(body).single()
        assertEquals("UA123", AirLabsParser.identOfFlightId(flight.faFlightId))
        assertNull(AirLabsParser.identOfFlightId("UAL123-1796000000-schedule-0001"))
    }

    @Test
    fun readsErrorsAndAirportPosition() {
        val error = AirLabsParser.parseError("""{"error": {"message": "Unknown API Key", "code": "unknown_api_key"}}""")
        assertEquals("unknown_api_key", error!!.code)
        assertNull(AirLabsParser.parseError(body))
        val airport = AirLabsParser.parseAirport(
            """{"response": [{"name": "Newark Liberty International Airport", "lat": 40.6925, "lng": -74.168667}]}""",
        )
        assertEquals(-74.168667, airport!!.longitude, 1e-9)
        assertEquals("Newark Liberty International Airport", airport.name)
        assertNull(AirLabsParser.parseAirport("""{"response": []}"""))
    }
}

class AeroApiParserTest {
    @Test
    fun readsAFlightAndSkipsEntriesThatAreNotAirlineFlights() {
        val body = """
            {
              "flights": [
                {
                  "ident": "UAL123", "ident_icao": "UAL123", "ident_iata": "UA123",
                  "fa_flight_id": "UAL123-1796000000-schedule-0001",
                  "operator": "UAL", "blocked": false, "diverted": false, "cancelled": false, "position_only": false,
                  "origin": {"code": "KEWR", "code_icao": "KEWR", "code_iata": "EWR", "code_lid": "EWR",
                             "timezone": "America/New_York", "name": "Newark Liberty Intl", "city": "Newark",
                             "airport_info_url": "/airports/KEWR"},
                  "destination": {"code": "KSFO", "code_icao": "KSFO", "code_iata": "SFO", "code_lid": "SFO",
                                  "timezone": "America/Los_Angeles", "name": "San Francisco Intl",
                                  "city": "San Francisco", "airport_info_url": "/airports/KSFO"},
                  "departure_delay": 300, "arrival_delay": null, "progress_percent": 12, "status": "En Route",
                  "baggage_claim": null, "gate_origin": "C92", "gate_destination": "", "terminal_origin": "C",
                  "scheduled_out": "2026-12-07T19:30:00Z", "estimated_out": "2026-12-07T19:35:00Z",
                  "actual_out": "2026-12-07T19:35:00Z",
                  "scheduled_off": "2026-12-07T19:50:00Z", "estimated_off": "2026-12-07T19:55:00Z",
                  "actual_off": "2026-12-07T19:55:00Z",
                  "scheduled_on": "2026-12-08T01:35:00Z", "estimated_on": "2026-12-08T01:20:00Z", "actual_on": null,
                  "scheduled_in": "2026-12-08T01:45:00Z", "estimated_in": "2026-12-08T01:30:00Z", "actual_in": null
                },
                {"ident": "N123AB", "fa_flight_id": "N123AB-1", "position_only": true,
                 "origin": null, "destination": null},
                {"ident": "UAL999", "fa_flight_id": "UAL999-1", "origin": null, "destination": null}
              ],
              "links": null, "num_pages": 1
            }
        """.trimIndent()

        val flight = AeroApiParser.parseFlights(body).single()

        assertEquals("UA123", flight.ident)
        assertEquals("EWR", flight.origin.code)
        assertEquals("KEWR", flight.origin.lookupCode)
        assertEquals("America/Los_Angeles", flight.destination.timezone)
        assertEquals("C92", flight.gateOrigin)
        assertNull("an empty gate is the same as no gate", flight.gateDestination)
        assertEquals(Instant.parse("2026-12-07T19:55:00Z").toEpochMilli(), flight.actualOff)
        assertNull(flight.actualOn)
        assertEquals(Progress.TOOK_OFF, flight.progress)
        assertEquals(Instant.parse("2026-12-08T01:20:00Z").toEpochMilli(), flight.plannedLanding)
    }

    @Test
    fun readsAirportPositionAndErrorDetail() {
        val airport = AeroApiParser.parseAirport("""{"airport_code":"KEWR","latitude":40.6925,"longitude":-74.168667}""")
        assertEquals(40.6925, airport!!.latitude, 1e-9)
        assertEquals(-74.168667, airport.longitude, 1e-9)
        assertNull(AeroApiParser.parseAirport("""{"airport_code":"XXXX"}"""))
        assertEquals(
            "Invalid ident",
            AeroApiParser.parseError("""{"title":"Bad Request","reason":"BadRequest","detail":"Invalid ident","status":400}"""),
        )
        assertNull(AeroApiParser.parseError("<html>gateway timeout</html>"))
    }
}
