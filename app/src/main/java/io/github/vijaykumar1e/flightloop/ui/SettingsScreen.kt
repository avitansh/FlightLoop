package io.github.vijaykumar1e.flightloop.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.vijaykumar1e.flightloop.BuildConfig
import io.github.vijaykumar1e.flightloop.R
import io.github.vijaykumar1e.flightloop.data.Store
import io.github.vijaykumar1e.flightloop.model.AppState
import io.github.vijaykumar1e.flightloop.model.Recipient
import io.github.vijaykumar1e.flightloop.model.Settings
import io.github.vijaykumar1e.flightloop.sms.SmsSender
import io.github.vijaykumar1e.flightloop.tracking.Tracker
import java.util.UUID

private fun updateSettings(change: (Settings) -> Settings) {
    Store.update { it.copy(settings = change(it.settings)) }
}

/** Reads the name and number behind the address the contact picker returned. */
private fun readContact(context: Context, uri: Uri): Recipient? = runCatching {
    val columns = arrayOf(
        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
        ContactsContract.CommonDataKinds.Phone.NUMBER,
    )
    context.contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        val phone = SmsSender.normalisePhone(cursor.getString(1).orEmpty())
        if (phone.count { it.isDigit() } < 5) return@use null
        val name = cursor.getString(0)?.trim().orEmpty().ifEmpty { phone }
        Recipient(UUID.randomUUID().toString(), name, phone)
    }
}.getOrNull()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(state: AppState, onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = state.settings
    var newName by rememberSaveable { mutableStateOf("") }
    var newPhone by rememberSaveable { mutableStateOf("") }
    var testNote by remember { mutableStateOf<String?>(null) }

    fun sendTest() {
        Tracker.sendTest(context)
        testNote = "Test queued. Its result appears under Test texts on the home screen."
    }
    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) sendTest() else testNote = "FlightLoop is not allowed to send texts yet. See Finish setup on the home screen."
    }
    var contactNote by remember { mutableStateOf<String?>(null) }
    val contactLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            val picked = readContact(context, uri)
            contactNote = when {
                picked == null -> "That contact has no usable phone number."
                Store.state.value.settings.recipients.any { it.phone == picked.phone } -> "${picked.name} is already on the list."
                else -> {
                    updateSettings { s -> s.copy(recipients = s.recipients + picked) }
                    null
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                colors = appBarColors(),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Who gets the texts", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            if (settings.recipients.isEmpty()) {
                Text("Nobody yet.", style = MaterialTheme.typography.bodyMedium)
            }
            for (recipient in settings.recipients) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Greyed while switched off, so it is plain who will not get texts.
                    Column(Modifier.weight(1f).alpha(if (recipient.enabled) 1f else 0.45f)) {
                        Text(recipient.name, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (recipient.enabled) recipient.phone else "${recipient.phone}  (off)",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Switch(
                        checked = recipient.enabled,
                        onCheckedChange = { on ->
                            updateSettings { s ->
                                s.copy(recipients = s.recipients.map { if (it.id == recipient.id) it.copy(enabled = on) else it })
                            }
                        },
                    )
                    IconButton(
                        onClick = { updateSettings { s -> s.copy(recipients = s.recipients - recipient) } },
                    ) { Icon(Icons.Filled.Delete, contentDescription = "Remove ${recipient.name}") }
                }
            }
            OutlinedButton(
                onClick = {
                    contactNote = null
                    try {
                        // Android's own picker hands back just the number chosen, so no contacts permission is needed.
                        contactLauncher.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
                    } catch (e: ActivityNotFoundException) {
                        contactNote = "No contacts app was found on this phone. Type the number below instead."
                    }
                },
            ) { Text("Choose from contacts") }
            contactNote?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text("Or type the details:", style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                label = { Text("Name") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = newPhone,
                onValueChange = { newPhone = it },
                label = { Text("Mobile number") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
            )
            val phone = SmsSender.normalisePhone(newPhone)
            Button(
                enabled = phone.count { it.isDigit() } >= 5,
                onClick = {
                    val recipient = Recipient(UUID.randomUUID().toString(), newName.trim().ifEmpty { phone }, phone)
                    updateSettings { s -> s.copy(recipients = s.recipients + recipient) }
                    newName = ""
                    newPhone = ""
                },
            ) { Text("Add person") }

            ToggleRow("Send as one group text (MMS)", settings.groupText) { on ->
                updateSettings { it.copy(groupText = on) }
            }
            Text(
                "With two or more people, everyone is put in one conversation and can reply to all. " +
                    "It needs mobile data. If a group text fails, separate texts go out instead.",
                style = MaterialTheme.typography.bodySmall,
            )

            OutlinedButton(
                enabled = settings.activeRecipients.isNotEmpty(),
                onClick = {
                    if (SmsSender.hasPermission(context)) sendTest() else smsLauncher.launch(Manifest.permission.SEND_SMS)
                },
            ) { Text("Send a test text") }
            testNote?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

            HorizontalDivider()
            Text("What to text", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                "Each kind of text can be switched off. They are listed in the order they happen.",
                style = MaterialTheme.typography.bodyMedium,
            )
            ToggleRow("Flight details, 2 hours before departure", settings.sendShared) { on ->
                updateSettings { it.copy(sendShared = on) }
            }
            ToggleRow("Delays of 15 minutes or more", settings.sendDelays) { on ->
                updateSettings { it.copy(sendDelays = on) }
            }
            ToggleRow("Gate assignments and changes", settings.sendGateChanges) { on ->
                updateSettings { it.copy(sendGateChanges = on) }
            }
            ToggleRow("Cancellations and diversions", settings.sendCancellations) { on ->
                updateSettings { it.copy(sendCancellations = on) }
            }
            ToggleRow("When I reach the airport (uses location)", settings.sendAirportArrival) { on ->
                updateSettings { it.copy(sendAirportArrival = on) }
            }
            ToggleRow("At the gate (one tap)", settings.sendAtGate) { on ->
                updateSettings { it.copy(sendAtGate = on) }
            }
            ToggleRow("Boarded (one tap)", settings.sendBoarded) { on ->
                updateSettings { it.copy(sendBoarded = on) }
            }
            ToggleRow("Departed", settings.sendDeparted) { on ->
                updateSettings { it.copy(sendDeparted = on) }
            }
            ToggleRow("Landed", settings.sendLanded) { on ->
                updateSettings { it.copy(sendLanded = on) }
            }
            ToggleRow("When I leave the airport after landing (uses location)", settings.sendLeftAirport) { on ->
                updateSettings { it.copy(sendLeftAirport = on) }
            }

            HorizontalDivider()
            Text("About", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text("FlightLoop version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyLarge)
            Text(
                "Texts your family as your flight progresses. Flight data comes from AirLabs.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Image(
                painter = painterResource(R.drawable.aviamitech_logo),
                contentDescription = "Aviamitech logo",
                modifier = Modifier.size(112.dp).clip(RoundedCornerShape(16.dp)),
            )
            Text(stringResource(R.string.dedication), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
