package io.github.vijaykumar1e.flightloop.api

import io.github.vijaykumar1e.flightloop.BuildConfig
import io.github.vijaykumar1e.flightloop.logic.FlightMatcher
import io.github.vijaykumar1e.flightloop.model.FlightSnapshot
import java.time.Instant

class FlightApiException(val httpCode: Int, message: String) : Exception(message)

data class AirportLocation(val latitude: Double, val longitude: Double, val name: String? = null)

/** A source of flight status. Calls block, so run them off the main thread. */
interface FlightProvider {
    val name: String
    val limits: FlightMatcher.Limits

    /** How far ahead flights are listed, worded for the user. */
    val aheadText: String

    fun flightsByIdent(apiKey: String, ident: String, start: Instant, end: Instant): List<FlightSnapshot>
    fun flightById(apiKey: String, faFlightId: String): FlightSnapshot?
    fun airport(apiKey: String, code: String): AirportLocation?
}

/** The flight data source in use: AirLabs, with the key built in from local.properties. */
object FlightSource {
    val provider: FlightProvider = AirLabsApi
    val key: String get() = BuildConfig.AIRLABS_API_KEY
}
