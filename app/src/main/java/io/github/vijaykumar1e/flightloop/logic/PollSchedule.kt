package io.github.vijaykumar1e.flightloop.logic

import io.github.vijaykumar1e.flightloop.model.FlightPhase
import io.github.vijaykumar1e.flightloop.model.FlightSnapshot
import io.github.vijaykumar1e.flightloop.model.Progress
import io.github.vijaykumar1e.flightloop.model.TrackedFlight

/** How often each flight is checked. Every check costs a provider query, so it is sparse until departure nears. */
object PollSchedule {
    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE

    /** The persistent notification and its one-tap buttons appear this long before departure. */
    const val FOREGROUND_LEAD_MS = 6 * HOUR

    /** How long after its planned landing a flight in the air is still checked every minute. */
    private const val LANDING_LOOKOUT_MS = 30 * MINUTE

    /**
     * Milliseconds until the next check, or null when the flight no longer needs checking.
     * [watchingExit] keeps a landed flight alive until the traveller is seen leaving the airport.
     */
    fun nextDelay(flight: TrackedFlight, now: Long, watchingExit: Boolean = false): Long? {
        if (flight.phase == FlightPhase.DONE) return null
        val s = flight.snapshot ?: return 3 * HOUR
        return when (s.progress) {
            Progress.NONE -> {
                val until = (s.plannedDeparture ?: return HOUR) - now
                val arrival = s.plannedArrival
                when {
                    until > 24 * HOUR -> minOf(6 * HOUR, until - 24 * HOUR).coerceAtLeast(15 * MINUTE)
                    until > 3 * HOUR -> minOf(HOUR, until - 3 * HOUR).coerceAtLeast(10 * MINUTE)
                    until > HOUR -> 10 * MINUTE
                    until > -6 * HOUR -> 5 * MINUTE
                    // Phone went offline before pushback on a long flight: keep checking so the
                    // landing text goes out soon after it reconnects. Offline checks cost nothing.
                    arrival != null && now < arrival + 3 * HOUR -> 5 * MINUTE
                    else -> 30 * MINUTE
                }
            }
            Progress.LEFT_GATE -> 5 * MINUTE
            Progress.TOOK_OFF -> {
                val untilLanding = s.plannedLanding?.let { it - now }
                when {
                    untilLanding != null && untilLanding > 30 * MINUTE ->
                        minOf(15 * MINUTE, untilLanding - 30 * MINUTE).coerceAtLeast(3 * MINUTE)
                    // The feed can be late to report a landing, and the phone is only online again once on the ground.
                    untilLanding != null && untilLanding > -LANDING_LOOKOUT_MS && untilLanding <= 5 * MINUTE -> MINUTE
                    else -> 3 * MINUTE
                }
            }
            Progress.LANDED -> 3 * MINUTE
            Progress.ARRIVED -> if (watchingExit) 3 * MINUTE else null
        }
    }

    /** True once there is nothing more to report, judged from a fresh reading. */
    fun isFinished(s: FlightSnapshot, now: Long): Boolean {
        if (isExpired(s, now)) return true
        val landing = s.plannedLanding
        return s.progress == Progress.TOOK_OFF && landing != null && now > landing + 6 * HOUR
    }

    /**
     * True when even an old reading shows the flight is over. An old "took off" does not count:
     * the phone may simply have been offline, and the landing text is still owed.
     */
    fun isExpired(s: FlightSnapshot, now: Long): Boolean {
        if (s.cancelled || s.progress == Progress.ARRIVED) return true
        if (s.progress == Progress.LANDED && s.actualOn != null && now >= s.actualOn + 45 * MINUTE) return true
        val scheduled = s.scheduledDeparture
        return scheduled != null && now > scheduled + 48 * HOUR
    }

    fun inForegroundWindow(flight: TrackedFlight, now: Long, watchingExit: Boolean = false): Boolean {
        if (flight.phase != FlightPhase.ACTIVE) return false
        val s = flight.snapshot ?: return false
        if (isFinished(s, now)) return watchingExit
        if (s.progress != Progress.NONE) return true
        val dep = s.plannedDeparture ?: return false
        return dep - now <= FOREGROUND_LEAD_MS
    }
}
