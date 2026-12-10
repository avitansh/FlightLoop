package io.github.vijaykumar1e.flightloop.logic

import io.github.vijaykumar1e.flightloop.model.Announced
import io.github.vijaykumar1e.flightloop.model.EventKind
import io.github.vijaykumar1e.flightloop.model.FlightSnapshot
import io.github.vijaykumar1e.flightloop.model.Progress
import io.github.vijaykumar1e.flightloop.model.Settings
import kotlin.math.abs

data class Event(val kind: EventKind, val text: String)

data class Detection(val events: List<Event>, val announced: Announced)

/** Compares a fresh flight reading with what the family already knows and decides what to text. */
object EventDetector {
    const val DELAY_THRESHOLD_MS = 15 * 60_000L

    fun detect(prev: Announced, s: FlightSnapshot, settings: Settings, messages: Messages): Detection {
        if (!prev.shared) {
            val announced = prev.copy(
                shared = true,
                departure = s.plannedDeparture,
                gate = s.gateOrigin,
                progress = s.progress,
                cancelled = s.cancelled,
                diverted = s.diverted,
            )
            // With the text switched off, the reading still becomes the baseline for later changes.
            val events = if (settings.sendShared) listOf(Event(EventKind.SHARED, messages.shared(s))) else emptyList()
            return Detection(events, announced)
        }
        if (prev.cancelled) return Detection(emptyList(), prev)
        if (s.cancelled) {
            val events =
                if (settings.sendCancellations) listOf(Event(EventKind.CANCELLED, messages.cancelled(s))) else emptyList()
            return Detection(events, prev.copy(cancelled = true))
        }

        val events = mutableListOf<Event>()
        var announced = prev

        if (s.diverted && !announced.diverted) {
            if (settings.sendCancellations) events += Event(EventKind.DIVERTED, messages.diverted(s))
            announced = announced.copy(diverted = true)
        }

        val progress = s.progress
        if (progress > announced.progress) {
            // After hours offline several steps can appear at once; only the latest is worth a text.
            val kind = progressKind(progress)
            // Pushback and take-off share one "departed" text, so the second of the two is not news.
            val alreadyTold = kind == EventKind.DEPARTED && announced.progress != Progress.NONE
            val wanted = if (kind == EventKind.DEPARTED) settings.sendDeparted else settings.sendLanded
            if (wanted && !alreadyTold) events += Event(kind, messages.progress(s, progress))
            announced = announced.copy(progress = progress)
        } else if (progress == Progress.NONE) {
            val planned = s.plannedDeparture
            val told = announced.departure
            var delayMentionsGate = false
            if (planned != null && told != null && abs(planned - told) >= DELAY_THRESHOLD_MS) {
                if (settings.sendDelays) {
                    events += Event(EventKind.DELAY, messages.delay(s, told))
                    delayMentionsGate = true
                }
                announced = announced.copy(departure = planned)
            } else if (planned != null && told == null) {
                announced = announced.copy(departure = planned)
            }

            val gate = s.gateOrigin
            if (gate != null && gate != announced.gate) {
                if (settings.sendGateChanges && !delayMentionsGate) {
                    events += Event(EventKind.GATE, messages.gate(s, announced.gate))
                }
                announced = announced.copy(gate = gate)
            }
        }
        return Detection(events, announced)
    }

    private fun progressKind(progress: Progress): EventKind = when (progress) {
        Progress.LEFT_GATE, Progress.TOOK_OFF -> EventKind.DEPARTED
        Progress.LANDED -> EventKind.LANDED
        else -> EventKind.ARRIVED
    }
}
