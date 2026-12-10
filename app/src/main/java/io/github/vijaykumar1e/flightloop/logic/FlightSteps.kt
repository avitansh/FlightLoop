package io.github.vijaykumar1e.flightloop.logic

import io.github.vijaykumar1e.flightloop.model.EventKind
import io.github.vijaykumar1e.flightloop.model.FlightPhase
import io.github.vijaykumar1e.flightloop.model.Progress
import io.github.vijaykumar1e.flightloop.model.Settings
import io.github.vijaykumar1e.flightloop.model.SmsStatus
import io.github.vijaykumar1e.flightloop.model.TrackedFlight

enum class StepState { UPCOMING, CAN_TAP, SENT }

/** One stage of the journey as shown under a flight. [tap] is the text a tap sends, for the two manual stages. */
data class FlightStep(val label: String, val state: StepState, val tap: EventKind? = null)

/** The row of stages under a flight: what has been texted, what is still to come, and what can be tapped. */
object FlightSteps {
    fun of(flight: TrackedFlight, settings: Settings, texts: List<SentText>, connecting: Boolean = false): List<FlightStep> {
        val s = flight.snapshot ?: return emptyList()
        val sent = texts.filter { it.status == SmsStatus.SENT }.map { it.kind }.toSet()
        val queued = texts.map { it.kind }.toSet() - sent
        val told = flight.announced
        val over = flight.phase == FlightPhase.DONE || s.cancelled
        val canTap = !over && s.progress == Progress.NONE

        fun step(
            label: String,
            kinds: Set<EventKind>,
            switchedOn: Boolean,
            stillToCome: Boolean,
            byTap: Boolean = false,
        ): FlightStep? = when {
            kinds.any { it in sent } -> FlightStep(label, StepState.SENT)
            kinds.any { it in queued } -> FlightStep(label, StepState.UPCOMING)
            // A stage that will not be texted now is left out rather than shown as still to come.
            !switchedOn || over || !stillToCome -> null
            byTap -> FlightStep(label, StepState.CAN_TAP, kinds.first())
            else -> FlightStep(label, StepState.UPCOMING)
        }

        return listOfNotNull(
            step("Flight", setOf(EventKind.SHARED), settings.sendShared, !told.shared),
            step("At gate", setOf(EventKind.AT_GATE), settings.sendAtGate, canTap && !told.atGate && !told.boarded, byTap = true),
            step("Boarded", setOf(EventKind.BOARDED), settings.sendBoarded, canTap && !told.boarded, byTap = true),
            step(
                "Departed",
                setOf(EventKind.DEPARTED, EventKind.LEFT_GATE, EventKind.TOOK_OFF),
                settings.sendDeparted,
                s.progress == Progress.NONE,
            ),
            step("Landed", setOf(EventKind.LANDED, EventKind.ARRIVED), settings.sendLanded, s.progress < Progress.LANDED),
            // With a connection the traveller is not leaving this airport, so that text will not come.
            step("Left airport", setOf(EventKind.LEFT_AIRPORT), settings.sendLeftAirport, !told.leftAirport && !connecting),
        )
    }
}
