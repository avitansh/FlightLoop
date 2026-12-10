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
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Turns AirLabs JSON into the app's own model. Kept free of networking so it can be unit tested. */
object AirLabsParser {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }
    private val localFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    @Serializable
    private data class ScheduleResponse(val response: List<ScheduleDto> = emptyList())

    @Serializable
    private data class ScheduleDto(
        @SerialName("flight_iata") val flightIata: String? = null,
        @SerialName("flight_icao") val flightIcao: String? = null,
        @SerialName("dep_iata") val depIata: String? = null,
        @SerialName("dep_icao") val depIcao: String? = null,
        @SerialName("dep_gate") val depGate: String? = null,
        @SerialName("dep_time") val depTime: String? = null,
        @SerialName("dep_time_utc") val depTimeUtc: String? = null,
        @SerialName("dep_time_ts") val depTimeTs: Long? = null,
        @SerialName("dep_estimated_ts") val depEstimatedTs: Long? = null,
        @SerialName("dep_actual_ts") val depActualTs: Long? = null,
        @SerialName("arr_iata") val arrIata: String? = null,
        @SerialName("arr_icao") val arrIcao: String? = null,
        @SerialName("arr_gate") val arrGate: String? = null,
        @SerialName("arr_baggage") val arrBaggage: String? = null,
        @SerialName("arr_time") val arrTime: String? = null,
        @SerialName("arr_time_utc") val arrTimeUtc: String? = null,
        @SerialName("arr_time_ts") val arrTimeTs: Long? = null,
        @SerialName("arr_estimated_ts") val arrEstimatedTs: Long? = null,
        @SerialName("arr_actual_ts") val arrActualTs: Long? = null,
        val status: String? = null,
    )

    @Serializable
    private data class AirportResponse(val response: List<AirportDto> = emptyList())

    @Serializable
    private data class AirportDto(val lat: Double? = null, val lng: Double? = null, val name: String? = null)

    @Serializable
    private data class ErrorResponse(val error: ErrorDto? = null)

    @Serializable
    private data class ErrorDto(val message: String? = null, val code: String? = null)

    class ApiError(val code: String?, val message: String?)

    fun parseFlights(body: String): List<FlightSnapshot> =
        json.decodeFromString<ScheduleResponse>(body).response.mapNotNull { it.toSnapshot() }

    fun parseAirport(body: String): AirportLocation? {
        val a = json.decodeFromString<AirportResponse>(body).response.firstOrNull() ?: return null
        return if (a.lat != null && a.lng != null) AirportLocation(a.lat, a.lng, a.name?.takeIf { it.isNotBlank() }) else null
    }

    /** AirLabs reports some failures, a bad key for one, inside an HTTP 200. */
    fun parseError(body: String): ApiError? = runCatching {
        json.decodeFromString<ErrorResponse>(body).error?.let { ApiError(it.code, it.message) }
    }.getOrNull()

    /** The id used to find the same flight again later; AirLabs has no id of its own. */
    fun flightId(ident: String, departureEpochSeconds: Long): String = "AL:$ident:$departureEpochSeconds"

    fun identOfFlightId(id: String): String? = id.split(':').takeIf { it.size == 3 && it[0] == "AL" }?.get(1)

    private fun ScheduleDto.toSnapshot(): FlightSnapshot? {
        val ident = flightIata?.takeIf { it.isNotBlank() } ?: flightIcao?.takeIf { it.isNotBlank() } ?: return null
        val scheduledDeparture = depTimeTs ?: return null
        val from = airport(depIata, depIcao, zone(depTime, depTimeUtc)) ?: return null
        val to = airport(arrIata, arrIcao, zone(arrTime, arrTimeUtc)) ?: return null
        // The feed gives one "actual" time per end, so treat it as wheels up and wheels down.
        val inAir = status == "active" || status == "landed"
        val departed = depActualTs ?: if (inAir) depEstimatedTs ?: depTimeTs else null
        val landed = arrActualTs ?: if (status == "landed") arrEstimatedTs ?: arrTimeTs else null
        return FlightSnapshot(
            faFlightId = flightId(ident, scheduledDeparture),
            ident = ident,
            origin = from,
            destination = to,
            scheduledOff = millis(scheduledDeparture),
            estimatedOff = millis(depEstimatedTs),
            actualOff = millis(departed),
            scheduledOn = millis(arrTimeTs),
            estimatedOn = millis(arrEstimatedTs),
            actualOn = millis(landed),
            gateOrigin = depGate?.takeIf { it.isNotBlank() },
            gateDestination = arrGate?.takeIf { it.isNotBlank() },
            baggageClaim = arrBaggage?.takeIf { it.isNotBlank() },
            cancelled = status == "cancelled",
        )
    }

    private fun airport(iata: String?, icao: String?, timezone: String?): AirportRef? {
        val display = listOf(iata, icao).firstOrNull { !it.isNullOrBlank() } ?: return null
        val lookup = listOf(icao, iata).firstOrNull { !it.isNullOrBlank() } ?: display
        return AirportRef(code = display, lookupCode = lookup, city = null, timezone = timezone)
    }

    /** AirLabs gives no time zone name, but local and UTC times side by side give the offset. */
    private fun zone(local: String?, utc: String?): String? = runCatching {
        val seconds = Duration.between(
            LocalDateTime.parse(utc ?: return null, localFormat),
            LocalDateTime.parse(local ?: return null, localFormat),
        ).seconds
        ZoneOffset.ofTotalSeconds(seconds.toInt()).id
    }.getOrNull()

    private fun millis(epochSeconds: Long?): Long? = epochSeconds?.let { it * 1000 }
}

/** Blocking AirLabs calls; run them off the main thread. */
object AirLabsApi : FlightProvider {
    private const val BASE = "https://airlabs.co/api/v9"
    private val ICAO_IDENT = Regex("^[A-Z]{3}\\d.*")

    override val name = "AirLabs"
    override val aheadText = "10 hours"

    // The schedules feed is a live departure board: about 10 hours ahead, and a short way back.
    override val limits = FlightMatcher.Limits(
        past = Duration.ofDays(1),
        future = Duration.ofHours(10).minusMinutes(10),
        partialIsFinal = true,
    )

    override fun flightsByIdent(apiKey: String, ident: String, start: Instant, end: Instant): List<FlightSnapshot> =
        schedule(apiKey, ident)

    override fun flightById(apiKey: String, faFlightId: String): FlightSnapshot? {
        val ident = AirLabsParser.identOfFlightId(faFlightId) ?: return null
        return schedule(apiKey, ident).firstOrNull { it.faFlightId == faFlightId }
    }

    override fun airport(apiKey: String, code: String): AirportLocation? {
        val param = if (code.length == 4) "icao_code" else "iata_code"
        return AirLabsParser.parseAirport(get(apiKey, "/airports", param, code))
    }

    private fun schedule(apiKey: String, ident: String): List<FlightSnapshot> {
        val param = if (ICAO_IDENT.matches(ident)) "flight_icao" else "flight_iata"
        return AirLabsParser.parseFlights(get(apiKey, "/schedules", param, ident))
    }

    private fun get(apiKey: String, path: String, param: String, value: String): String {
        val url = "$BASE$path?$param=${encode(value)}&api_key=${encode(apiKey)}"
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("Accept", "application/json")
            val code = connection.responseCode
            if (code in 200..299) {
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                AirLabsParser.parseError(body)?.let { throw FlightApiException(code, describe(code, it)) }
                return body
            }
            val body = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            throw FlightApiException(code, describe(code, AirLabsParser.parseError(body)))
        } finally {
            connection.disconnect()
        }
    }

    private fun describe(httpCode: Int, error: AirLabsParser.ApiError?): String {
        val code = error?.code.orEmpty()
        return when {
            httpCode == 401 || httpCode == 403 || code.contains("api_key") || code == "not_authorized" ->
                "AirLabs rejected the API key this app was built with."
            httpCode == 429 || code.contains("limit") -> "AirLabs request limit reached. Will retry shortly."
            else -> error?.message?.takeIf { it.isNotBlank() } ?: "AirLabs returned error $httpCode."
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
