package io.github.vijaykumar1e.flightloop.model

import kotlinx.serialization.Serializable

/** [enabled] lets someone be skipped for a while, such as when they are abroad, without deleting them. */
@Serializable
data class Recipient(val id: String, val name: String, val phone: String, val enabled: Boolean = true)

@Serializable
data class Settings(
    val recipients: List<Recipient> = emptyList(),
    /** One group conversation (MMS) to everyone, instead of a separate text to each person. */
    val groupText: Boolean = false,
    /** The airline code last chosen in the Add flight box, so the next flight starts on it. Null means "other". */
    val lastAirline: String? = null,
    val sendShared: Boolean = true,
    val sendDelays: Boolean = true,
    val sendGateChanges: Boolean = true,
    val sendCancellations: Boolean = true,
    val sendAirportArrival: Boolean = true,
    val sendAtGate: Boolean = true,
    val sendBoarded: Boolean = true,
    val sendDeparted: Boolean = true,
    val sendLanded: Boolean = true,
    val sendLeftAirport: Boolean = true,
) {
    /** The people who are switched on to get texts. */
    val activeRecipients: List<Recipient> get() = recipients.filter { it.enabled }
}

/** [code] is what people recognise (IATA when known); [lookupCode] is what airport lookups prefer (ICAO). */
@Serializable
data class AirportRef(
    val code: String,
    val lookupCode: String,
    val city: String? = null,
    val timezone: String? = null,
    val name: String? = null,
)

enum class Progress { NONE, LEFT_GATE, TOOK_OFF, LANDED, ARRIVED }

/** One reading of a flight's status. All times are epoch milliseconds. */
@Serializable
data class FlightSnapshot(
    val faFlightId: String,
    val ident: String,
    val origin: AirportRef,
    val destination: AirportRef,
    val scheduledOut: Long? = null,
    val estimatedOut: Long? = null,
    val actualOut: Long? = null,
    val scheduledOff: Long? = null,
    val estimatedOff: Long? = null,
    val actualOff: Long? = null,
    val scheduledOn: Long? = null,
    val estimatedOn: Long? = null,
    val actualOn: Long? = null,
    val scheduledIn: Long? = null,
    val estimatedIn: Long? = null,
    val actualIn: Long? = null,
    val gateOrigin: String? = null,
    val gateDestination: String? = null,
    val baggageClaim: String? = null,
    val cancelled: Boolean = false,
    val diverted: Boolean = false,
) {
    val progress: Progress
        get() = when {
            actualIn != null -> Progress.ARRIVED
            actualOn != null -> Progress.LANDED
            actualOff != null -> Progress.TOOK_OFF
            actualOut != null -> Progress.LEFT_GATE
            else -> Progress.NONE
        }

    val scheduledDeparture: Long? get() = scheduledOut ?: scheduledOff
    val plannedDeparture: Long? get() = estimatedOut ?: scheduledOut ?: estimatedOff ?: scheduledOff
    val plannedArrival: Long? get() = estimatedIn ?: scheduledIn ?: estimatedOn ?: scheduledOn
    val plannedLanding: Long? get() = estimatedOn ?: scheduledOn ?: estimatedIn ?: scheduledIn
}

/** What the family has already been told, so nothing is sent twice. */
@Serializable
data class Announced(
    val shared: Boolean = false,
    val departure: Long? = null,
    val gate: String? = null,
    val progress: Progress = Progress.NONE,
    val cancelled: Boolean = false,
    val diverted: Boolean = false,
    val atAirport: Boolean = false,
    val atGate: Boolean = false,
    val boarded: Boolean = false,
    val leftAirport: Boolean = false,
)

enum class FlightPhase { PENDING, ACTIVE, DONE }

@Serializable
data class TrackedFlight(
    val id: String,
    val ident: String,
    /** Departure date at the origin airport, ISO format. */
    val date: String,
    val originFilter: String? = null,
    val phase: FlightPhase = FlightPhase.PENDING,
    val snapshot: FlightSnapshot? = null,
    val announced: Announced = Announced(),
    val originLat: Double? = null,
    val originLon: Double? = null,
    /** True once the airport's position has been asked for, so a miss is not paid for again. */
    val airportChecked: Boolean = false,
    val destLat: Double? = null,
    val destLon: Double? = null,
    val destName: String? = null,
    val destChecked: Boolean = false,
    /** True once the phone has been seen at the arrival airport after landing. */
    val seenAtDestination: Boolean = false,
    val lastPollAt: Long? = null,
    val lastError: String? = null,
)

enum class EventKind(val isStatus: Boolean) {
    SHARED(false),
    DELAY(true),
    GATE(true),
    CANCELLED(false),
    DIVERTED(false),
    DEPARTED(true),
    LANDED(true),
    ARRIVED(true),
    AT_AIRPORT(true),
    AT_GATE(true),
    BOARDED(true),
    LEFT_AIRPORT(true),
    TEST(false),

    // No longer sent; kept so texts logged by earlier versions still load.
    LEFT_GATE(true),
    TOOK_OFF(true),
}

enum class SmsStatus { PENDING, SENDING, SENT, FAILED, SKIPPED }

@Serializable
data class SmsEntry(
    val id: String,
    val flightId: String? = null,
    val kind: EventKind,
    val to: String,
    val toName: String,
    val text: String,
    val createdAt: Long,
    val status: SmsStatus = SmsStatus.PENDING,
    val attempts: Int = 0,
    val updatedAt: Long = createdAt,
    val error: String? = null,
    /** A group text: [to] then holds every number, separated by commas. */
    val group: Boolean = false,
)

@Serializable
data class AppState(
    val settings: Settings = Settings(),
    val flights: List<TrackedFlight> = emptyList(),
    val outbox: List<SmsEntry> = emptyList(),
    /** Keys of flights the user removed, so the calendar does not add them again. */
    val removed: List<String> = emptyList(),
)
