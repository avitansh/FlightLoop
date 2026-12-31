package io.github.vijaykumar1e.flightloop.sms

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import io.github.vijaykumar1e.flightloop.data.Store
import io.github.vijaykumar1e.flightloop.logic.OutboxPlanner
import io.github.vijaykumar1e.flightloop.logic.TimeFmt
import io.github.vijaykumar1e.flightloop.model.SmsEntry
import io.github.vijaykumar1e.flightloop.model.SmsStatus
import java.io.File

object SmsSender {
    private const val EXTRA_ID = "id"
    private const val EXTRA_LAST_PART = "lastPart"
    private const val EXTRA_GROUP = "group"
    private const val MMS_FOLDER = "mms"
    private const val TAG = "FlightLoop"

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    /** Sends everything the planner says is due. Safe to call often; texts already in flight are left alone. */
    fun flush(context: Context) {
        if (!hasPermission(context)) return
        val now = System.currentTimeMillis()
        var due = emptyList<SmsEntry>()
        Store.update { state ->
            val outbox = OutboxPlanner.replaceStuckGroups(state.outbox, state.settings.recipients, now)
            val plan = OutboxPlanner.plan(outbox, now)
            due = outbox.filter { it.id in plan.send }
            state.copy(
                outbox = outbox.map { e ->
                    when (e.id) {
                        in plan.skip -> e.copy(status = SmsStatus.SKIPPED, error = plan.skip[e.id], updatedAt = now)
                        in plan.send -> e.copy(status = SmsStatus.SENDING, error = null, updatedAt = now)
                        else -> e
                    }
                },
            )
        }
        due.forEach { send(context.applicationContext, it) }
    }

    private fun send(context: Context, entry: SmsEntry) {
        try {
            val manager = smsManager(context)
            if (entry.group) {
                sendGroup(context, manager, entry)
                return
            }
            val parts = manager.divideMessage(TimeFmt.stamped(entry.text, entry.createdAt))
            val sentIntents = ArrayList<PendingIntent>(parts.size)
            for (index in parts.indices) {
                val intent = Intent(context, SmsResultReceiver::class.java)
                    .setData(Uri.parse("flightloop://sms/${entry.id}/$index"))
                    .putExtra(EXTRA_ID, entry.id)
                    .putExtra(EXTRA_LAST_PART, index == parts.lastIndex)
                sentIntents += PendingIntent.getBroadcast(
                    context,
                    0,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }
            manager.sendMultipartTextMessage(normalisePhone(entry.to), null, parts, sentIntents, null)
        } catch (e: Exception) {
            pduFile(context, entry.id).delete()
            val fellBack =
                recordResult(entry.id, sent = false, lastPart = true, error = e.message ?: "Could not send", countAttempt = true)
            if (fellBack) flush(context)
        }
    }

    /** One MMS addressed to everyone, which phones show as a group conversation. */
    private fun sendGroup(context: Context, manager: SmsManager, entry: SmsEntry) {
        val numbers = entry.to.split(',').map(::normalisePhone).filter { it.isNotEmpty() }
        val file = pduFile(context, entry.id)
        file.parentFile?.mkdirs()
        file.writeBytes(
            MmsPdu.sendRequest(
                numbers,
                TimeFmt.stamped(entry.text, entry.createdAt),
                "T" + entry.id.filter { it.isLetterOrDigit() }.take(16),
                System.currentTimeMillis() / 1000,
            ),
        )
        // Android's messaging service reads the message from this address; it is not shared with anything else.
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.mms", file)
        val intent = Intent(context, SmsResultReceiver::class.java)
            .setData(Uri.parse("flightloop://mms/${entry.id}"))
            .putExtra(EXTRA_ID, entry.id)
            .putExtra(EXTRA_GROUP, true)
        // Mutable, unlike the others, so Android can attach the carrier's reply to the result.
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val sentIntent = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutable)
        manager.sendMultimediaMessage(context, uri, null, null, sentIntent)
    }

    private fun pduFile(context: Context, entryId: String): File = File(File(context.cacheDir, MMS_FOLDER), "$entryId.pdu")

    fun normalisePhone(phone: String): String = phone.filter { it.isDigit() || it == '+' }

    @Suppress("DEPRECATION")
    private fun smsManager(context: Context): SmsManager {
        val subscription = SubscriptionManager.getDefaultSmsSubscriptionId()
        val valid = subscription != SubscriptionManager.INVALID_SUBSCRIPTION_ID
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(SmsManager::class.java)
            if (valid) manager.createForSubscriptionId(subscription) else manager
        } else {
            if (valid) SmsManager.getSmsManagerForSubscriptionId(subscription) else SmsManager.getDefault()
        }
    }

    internal fun handleResult(context: Context, intent: Intent, resultCode: Int) {
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        val sent = resultCode == Activity.RESULT_OK
        if (intent.getBooleanExtra(EXTRA_GROUP, false)) {
            pduFile(context, id).delete()
            // Android reports success as soon as the carrier answers at all, so the answer itself is read too.
            val carrier = intent.getByteArrayExtra(SmsManager.EXTRA_MMS_DATA)?.let(MmsPdu::accepted)
            Log.i(TAG, "Group text result=$resultCode carrierAccepted=$carrier")
            if (recordResult(id, sent && carrier != false, lastPart = true, error = null, countAttempt = true)) flush(context)
            return
        }
        val lastPart = intent.getBooleanExtra(EXTRA_LAST_PART, true)
        // With the radio off the text was never attempted, so it should not use up a retry.
        val radioOff = resultCode == SmsManager.RESULT_ERROR_RADIO_OFF || resultCode == SmsManager.RESULT_ERROR_NO_SERVICE
        recordResult(id, sent, lastPart, if (sent) null else describe(resultCode), countAttempt = !radioOff)
    }

    /** Returns true when a failed group text was replaced by separate plain texts that now need sending. */
    private fun recordResult(id: String, sent: Boolean, lastPart: Boolean, error: String?, countAttempt: Boolean): Boolean {
        val now = System.currentTimeMillis()
        var fellBack = false
        Store.update { state ->
            state.copy(
                outbox = state.outbox.flatMap { e ->
                    when {
                        e.id != id || e.status != SmsStatus.SENDING -> listOf(e)
                        // A group text that fails is not retried: separate plain texts go out at once instead.
                        !sent && e.group -> {
                            fellBack = true
                            OutboxPlanner.ungroup(e, state.settings.recipients)
                        }
                        !sent -> listOf(
                            e.copy(
                                status = SmsStatus.FAILED,
                                error = error,
                                attempts = if (countAttempt) e.attempts + 1 else e.attempts,
                                updatedAt = now,
                            ),
                        )
                        lastPart -> listOf(e.copy(status = SmsStatus.SENT, error = null, updatedAt = now))
                        else -> listOf(e)
                    }
                },
            )
        }
        return fellBack
    }

    private fun describe(resultCode: Int): String = when (resultCode) {
        SmsManager.RESULT_ERROR_RADIO_OFF -> "Phone is in airplane mode"
        SmsManager.RESULT_ERROR_NO_SERVICE -> "No mobile signal"
        SmsManager.RESULT_ERROR_NULL_PDU, SmsManager.RESULT_ERROR_GENERIC_FAILURE -> "The network refused the text"
        else -> "Sending failed (code $resultCode)"
    }
}

class SmsResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.init(context)
        SmsSender.handleResult(context.applicationContext, intent, resultCode)
    }
}
