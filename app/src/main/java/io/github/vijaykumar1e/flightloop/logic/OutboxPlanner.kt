package io.github.vijaykumar1e.flightloop.logic

import io.github.vijaykumar1e.flightloop.model.EventKind
import io.github.vijaykumar1e.flightloop.model.Recipient
import io.github.vijaykumar1e.flightloop.model.SmsEntry
import io.github.vijaykumar1e.flightloop.model.SmsStatus
import java.util.UUID

/** One text as the traveller reads it: the same message to several people is a single line. */
data class SentText(
    val text: String,
    val at: Long,
    val status: SmsStatus,
    val notSentTo: List<String>,
    val kind: EventKind,
)

/** Decides which queued texts to send, retry or drop. Sending itself lives in SmsSender. */
object OutboxPlanner {
    private const val MINUTE = 60_000L
    const val EXPIRY_MS = 24 * 60 * MINUTE
    const val SENDING_TIMEOUT_MS = 2 * MINUTE

    /**
     * A group text goes over mobile data, and Android retries for a while before it reports a
     * failure. Past this long in flight, it is given up on. Kept short, as a landing text stuck here
     * is a late landing text.
     */
    const val GROUP_SENDING_TIMEOUT_MS = 3 * MINUTE
    const val RETRY_GAP_MS = MINUTE
    const val STALE_MS = 15 * MINUTE
    const val RECENT_MS = 30 * MINUTE
    const val MAX_ATTEMPTS = 5
    const val MAX_ENTRIES = 200

    data class Plan(val send: Set<String>, val skip: Map<String, String>)

    /** With [asGroup] and two or more people, each event becomes one group text instead of one text each. */
    fun append(
        outbox: List<SmsEntry>,
        flightId: String?,
        events: List<Event>,
        recipients: List<Recipient>,
        now: Long,
        asGroup: Boolean = false,
    ): List<SmsEntry> {
        if (events.isEmpty() || recipients.isEmpty()) return outbox
        val added = events.flatMap { event ->
            if (asGroup && recipients.size > 1) {
                listOf(
                    SmsEntry(
                        id = UUID.randomUUID().toString(),
                        flightId = flightId,
                        kind = event.kind,
                        to = recipients.joinToString(",") { it.phone },
                        toName = "Group (${recipients.joinToString(", ") { it.name }})",
                        text = event.text,
                        createdAt = now,
                        group = true,
                    ),
                )
            } else {
                recipients.map { r ->
                    SmsEntry(
                        id = UUID.randomUUID().toString(),
                        flightId = flightId,
                        kind = event.kind,
                        to = r.phone,
                        toName = r.name,
                        text = event.text,
                        createdAt = now,
                    )
                }
            }
        }
        return (outbox + added).takeLast(MAX_ENTRIES)
    }

    /** The separate plain texts that replace a group text which could not be sent. */
    fun ungroup(entry: SmsEntry, recipients: List<Recipient>): List<SmsEntry> =
        entry.to.split(',').filter { it.isNotBlank() }.map { phone ->
            SmsEntry(
                id = UUID.randomUUID().toString(),
                flightId = entry.flightId,
                kind = entry.kind,
                to = phone,
                toName = recipients.firstOrNull { it.phone == phone }?.name ?: phone,
                text = entry.text,
                createdAt = entry.createdAt,
            )
        }

    /** Group texts that have been in flight too long are replaced by plain texts, so the update still arrives. */
    fun replaceStuckGroups(entries: List<SmsEntry>, recipients: List<Recipient>, now: Long): List<SmsEntry> =
        entries.flatMap { e ->
            val stuck = e.group && e.status == SmsStatus.SENDING && now - e.updatedAt >= GROUP_SENDING_TIMEOUT_MS
            if (stuck) ungroup(e, recipients) else listOf(e)
        }

    fun plan(entries: List<SmsEntry>, now: Long): Plan {
        val live = entries.filter { isLive(it, now) }
        val skip = mutableMapOf<String, String>()
        for (e in live) {
            if (now - e.createdAt > EXPIRY_MS) {
                skip[e.id] = "Could not be sent within a day"
            } else if (isSuperseded(e, live, now)) {
                skip[e.id] = "Replaced by a newer update"
            }
        }
        val send = live
            .filter { it.id !in skip }
            .filter { it.status != SmsStatus.FAILED || now - it.updatedAt >= RETRY_GAP_MS }
            .map { it.id }
            .toSet()
        return Plan(send, skip)
    }

    /** The texts for one flight, oldest first. A text counts as sent only when everyone has it. */
    fun flightLog(entries: List<SmsEntry>, flightId: String): List<SentText> =
        entries.filter { it.flightId == flightId }
            .groupBy { Triple(it.createdAt, it.kind, it.text) }
            .map { (key, group) ->
                val statuses = group.map { it.status }.toSet()
                val status = when {
                    SmsStatus.FAILED in statuses -> SmsStatus.FAILED
                    SmsStatus.PENDING in statuses || SmsStatus.SENDING in statuses -> SmsStatus.PENDING
                    SmsStatus.SENT in statuses -> SmsStatus.SENT
                    else -> SmsStatus.SKIPPED
                }
                SentText(
                    key.third, key.first, status, group.filter { it.status != SmsStatus.SENT }.map { it.toName }, key.second,
                )
            }
            .sortedBy { it.at }

    /** Creation time of the newest text still owed to someone, or null when nothing is waiting. */
    fun newestWaiting(entries: List<SmsEntry>, now: Long): Long? =
        entries.filter { isLive(it, now) && now - it.createdAt <= EXPIRY_MS }.maxOfOrNull { it.createdAt }

    /** Milliseconds until queued texts deserve another attempt, or null when nothing is waiting. */
    fun retryDelay(entries: List<SmsEntry>, now: Long): Long? {
        val newest = newestWaiting(entries, now) ?: return null
        return if (now - newest <= RECENT_MS) 2 * MINUTE else 15 * MINUTE
    }

    /** Still owed to the recipient: never tried, failed with attempts left, or stuck mid-send. */
    private fun isLive(e: SmsEntry, now: Long): Boolean = when (e.status) {
        SmsStatus.PENDING -> true
        SmsStatus.FAILED -> e.attempts < MAX_ATTEMPTS
        SmsStatus.SENDING -> now - e.updatedAt >= if (e.group) GROUP_SENDING_TIMEOUT_MS else SENDING_TIMEOUT_MS
        else -> false
    }

    /** A late "took off" is noise once "landed" is waiting for the same person. */
    private fun isSuperseded(e: SmsEntry, live: List<SmsEntry>, now: Long): Boolean {
        if (!e.kind.isStatus || e.flightId == null || now - e.createdAt < STALE_MS) return false
        return live.any {
            it.flightId == e.flightId && it.to == e.to && it.kind.isStatus && it.createdAt > e.createdAt
        }
    }
}
