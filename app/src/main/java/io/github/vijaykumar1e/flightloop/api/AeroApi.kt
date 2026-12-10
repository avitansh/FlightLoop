package io.github.vijaykumar1e.flightloop.api

import io.github.vijaykumar1e.flightloop.logic.FlightMatcher
import io.github.vijaykumar1e.flightloop.model.AirportRef
import io.github.vijaykumar1e.flightloop.model.FlightSnapshot
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Turns AeroAPI JSON into the app's own model. Kept free of networking so it can be unit tested. */
object AeroApiParser {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @Serializable
    private data class FlightsResponse(val flights: List<FlightDto> = emptyList())

    @Serializable
    private data class AirportDto(
        val code: String? = null,
        @SerialName("code_icao") val codeIcao: String? = null,
        @SerialName("code_iata") val codeIata: String? = null,
        val timezone: String? = null,
        val city: String? = null,
    )

    @Serializable
    private data class FlightDto(
        val ident: String = "",
        @SerialName("ident_iata") val identIata: String? = null,
        @SerialName("fa_flight_id") val faFlightId: String = "",
        val cancelled: Boolean = false,
        val diverted: Boolean = false,
        @SerialName("position_only") val positionOnly: Boolean = false,
        val origin: AirportDto? = null,
        val destination: AirportDto? = null,
        @SerialName("baggage_claim") val baggageClaim: String? = null,
        @SerialName("gate_origin") val gateOrigin: String? = null,
        @SerialName("gate_destination") val gateDestination: String? = null,
        @SerialName("scheduled_out") val scheduledOut: String? = null,
        @SerialName("estimated_out") val estimatedOut: String? = null,
        @SerialName("actual_out") val actualOut: String? = null,
        @SerialName("scheduled_off") val scheduledOff: String? = null,
        @SerialName("estimated_off") val estimatedOff: String? = null,
        @SerialName("actual_off") val actualOff: String? = null,
        @SerialName("scheduled_on") val scheduledOn: String? = null,
        @SerialName("estimated_on") val estimatedOn: String? = null,
        @SerialName("actual_on") val actualOn: String? = null,
        @SerialName("scheduled_in") val scheduledIn: String? = null,
        @SerialName("estimated_in") val estimatedIn: String? = null,
        @SerialName("actual_in") val actualIn: String? = null,
    )

    @Serializable
    private data class AirportResponse(val latitude: Double? = null, val longitude: Double? = null)

    @Serializable
    private data class ErrorResponse(val title: String? = null, val detail: String? = null)

    fun parseFlights(body: String): List<FlightSnapshot> =
        json.decodeFromString<FlightsResponse>(body).flights.mapNotNull { it.toSnapshot() }

    fun parseAirport(body: String): AirportLocation? {
        val a = json.decodeFromString<AirportResponse>(body)
        return if (a.latitude != null && a.longitude != null) AirportLocation(a.latitude, a.longitude) else null
    }

    fun parseError(body: String): String? = runCatching {
        val e = json.decodeFromString<ErrorResponse>(body)
        e.detail ?: e.title
    }.getOrNull()

    private fun FlightDto.toSnapshot(): FlightSnapshot? {
        if (positionOnly || faFlightId.isEmpty()) return null
        val from = origin?.toRef() ?: return null
        val to = destination?.toRef() ?: return null
        return FlightSnapshot(
            faFlightId = faFlightId,
            ident = identIata?.takeIf { it.isNotBlank() } ?: ident,
            origin = from,
            destination = to,
            scheduledOut = millis(scheduledOut),
            estimatedOut = millis(estimatedOut),
            actualOut = millis(actualOut),
            scheduledOff = millis(scheduledOff),
            estimatedOff = millis(estimatedOff),
            actualOff = millis(actualOff),
            scheduledOn = millis(scheduledOn),
            estimatedOn = millis(estimatedOn),
            actualOn = millis(actualOn),
            scheduledIn = millis(scheduledIn),
            estimatedIn = millis(estimatedIn),
            actualIn = millis(actualIn),
            gateOrigin = gateOrigin?.takeIf { it.isNotBlank() },
            gateDestination = gateDestination?.takeIf { it.isNotBlank() },
            baggageClaim = baggageClaim?.takeIf { it.isNotBlank() },
            cancelled = cancelled,
            diverted = diverted,
        )
    }

    private fun AirportDto.toRef(): AirportRef? {
        val display = listOf(codeIata, code, codeIcao).firstOrNull { !it.isNullOrBlank() } ?: return null
        val lookup = listOf(codeIcao, code, codeIata).firstOrNull { !it.isNullOrBlank() } ?: display
        return AirportRef(code = display, lookupCode = lookup, city = city, timezone = timezone)
    }

    private fun millis(iso: String?): Long? =
        iso?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
}

/** Blocking AeroAPI calls; run them off the main thread. */
object AeroApi : FlightProvider {
    private const val BASE = "https://aeroapi.flightaware.com/aeroapi"

    override val name = "FlightAware"
    override val aheadText = "two days"
    override val limits = FlightMatcher.AERO_LIMITS

    override fun flightsByIdent(apiKey: String, ident: String, start: Instant, end: Instant): List<FlightSnapshot> {
        val query = "ident_type=designator&max_pages=1" +
            "&start=${encode(start.truncatedTo(ChronoUnit.SECONDS).toString())}" +
            "&end=${encode(end.truncatedTo(ChronoUnit.SECONDS).toString())}"
        return AeroApiParser.parseFlights(get(apiKey, "/flights/${encode(ident)}?$query"))
    }

    /** A diverted flight comes back as several legs sharing one id; the furthest-along leg is the live one. */
    override fun flightById(apiKey: String, faFlightId: String): FlightSnapshot? {
        val legs = AeroApiParser.parseFlights(get(apiKey, "/flights/${encode(faFlightId)}?ident_type=fa_flight_id"))
            .filter { it.faFlightId == faFlightId }
        val live = legs.maxByOrNull { it.progress } ?: return null
        return live.copy(diverted = legs.any { it.diverted })
    }

    override fun airport(apiKey: String, code: String): AirportLocation? =
        AeroApiParser.parseAirport(get(apiKey, "/airports/${encode(code)}"))

    private fun get(apiKey: String, pathAndQuery: String): String {
        val connection = URL(BASE + pathAndQuery).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("x-apikey", apiKey)
            connection.setRequestProperty("Accept", "application/json")
            val code = connection.responseCode
            if (code in 200..299) return connection.inputStream.bufferedReader().use { it.readText() }
            val body = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            throw FlightApiException(code, describe(code, AeroApiParser.parseError(body)))
        } finally {
            connection.disconnect()
        }
    }

    private fun describe(code: Int, detail: String?): String = when (code) {
        401, 403 -> "FlightAware rejected the API key. Check it in Settings."
        429 -> "FlightAware rate limit reached. Will retry shortly."
        else -> detail ?: "FlightAware returned error $code."
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
