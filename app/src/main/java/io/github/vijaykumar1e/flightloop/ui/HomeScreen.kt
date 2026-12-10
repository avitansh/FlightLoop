package io.github.vijaykumar1e.flightloop.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.vijaykumar1e.flightloop.R
import io.github.vijaykumar1e.flightloop.api.FlightSource
import io.github.vijaykumar1e.flightloop.logic.AirportExit
import io.github.vijaykumar1e.flightloop.logic.FlightMatcher
import io.github.vijaykumar1e.flightloop.logic.FlightStep
import io.github.vijaykumar1e.flightloop.logic.FlightSteps
import io.github.vijaykumar1e.flightloop.logic.Messages
import io.github.vijaykumar1e.flightloop.logic.OutboxPlanner
import io.github.vijaykumar1e.flightloop.logic.SentText
import io.github.vijaykumar1e.flightloop.logic.StepState
import io.github.vijaykumar1e.flightloop.model.AppState
import io.github.vijaykumar1e.flightloop.model.EventKind
import io.github.vijaykumar1e.flightloop.model.FlightPhase
import io.github.vijaykumar1e.flightloop.model.FlightSnapshot
import io.github.vijaykumar1e.flightloop.model.Progress
import io.github.vijaykumar1e.flightloop.model.SmsEntry
import io.github.vijaykumar1e.flightloop.model.SmsStatus
import io.github.vijaykumar1e.flightloop.model.TrackedFlight
import io.github.vijaykumar1e.flightloop.tracking.FlightLookup
import io.github.vijaykumar1e.flightloop.tracking.LookupResult
import io.github.vijaykumar1e.flightloop.tracking.Tracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CARD_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.US)
private val LOG_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.US)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(state: AppState, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val messages = remember { Tracker.messages(context) }
    var showAdd by rememberSaveable { mutableStateOf(false) }

    val upcoming = state.flights.filter { it.phase != FlightPhase.DONE }
        .sortedBy { it.snapshot?.plannedDeparture ?: Long.MAX_VALUE }
    val finished = state.flights.filter { it.phase == FlightPhase.DONE }.takeLast(5).reversed()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("FlightLoop") },
                colors = appBarColors(),
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAdd = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Add flight") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
        bottomBar = {
            Text(
                stringResource(R.string.dedication),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
                textAlign = TextAlign.Center,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SetupCard(state, onOpenSettings) }
            if (state.flights.isEmpty()) {
                item {
                    Text(
                        "No flights yet. Add one and FlightLoop will text your family as it departs and lands.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            items(upcoming + finished, key = { it.id }) {
                val texts = OutboxPlanner.flightLog(state.outbox, it.id)
                val steps = FlightSteps.of(it, state.settings, texts, AirportExit.hasConnection(it, state.flights))
                FlightCard(it, messages, steps, texts)
            }
            // Each flight lists its own texts, so only the ones sent from "Send a test text" are left for here.
            val tests = state.outbox.filter { it.flightId == null }
            if (tests.isNotEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Test texts",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        TextButton(onClick = { Tracker.clearTestTexts() }) { Text("Clear") }
                    }
                }
                items(tests.takeLast(20).reversed(), key = { it.id }) { SmsRow(it) }
            }
            item { Spacer(Modifier.height(72.dp)) }
        }
    }

    if (showAdd) AddFlightDialog(state, messages, onDismiss = { showAdd = false })
}

@Composable
private fun SetupCard(state: AppState, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var smsRefused by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        tick++
        onPauseOrDispose { }
    }
    val status = remember(tick) { PermissionStatus.read(context) }

    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        smsRefused = !granted
        tick++
    }
    val plainLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val locationLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }

    val steps = buildList {
        if (FlightSource.key.isBlank()) {
            add(
                SetupStep(
                    "This build has no AirLabs API key, so flights cannot be looked up. " +
                        "Add AIRLABS_API_KEY to local.properties and rebuild.",
                ),
            )
        }
        if (state.settings.recipients.isEmpty()) {
            add(SetupStep("Add the people who should get the texts.", "Settings", onOpenSettings))
        } else if (state.settings.activeRecipients.isEmpty()) {
            add(SetupStep("Everyone on the list is switched off, so nothing will be texted.", "Settings", onOpenSettings))
        }
        if (!status.sms) {
            add(SetupStep("Allow FlightLoop to send texts.", "Allow") { smsLauncher.launch(Manifest.permission.SEND_SMS) })
            if (smsRefused) {
                add(
                    SetupStep(
                        "If Android blocked that: open App info, tap the three-dot menu, choose " +
                            "\"Allow restricted settings\", then tap Allow again.",
                        "App info",
                    ) { SystemScreens.appInfo(context) },
                )
            }
        }
        if (!status.notifications && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(
                SetupStep("Allow notifications to get the At gate and Boarded buttons.", "Allow") {
                    plainLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                },
            )
        }
        if (!status.batteryExempt) {
            add(
                SetupStep("Let FlightLoop run in the background so updates are not held back.", "Allow") {
                    SystemScreens.requestBatteryExemption(context)
                },
            )
        }
        if (state.settings.sendAirportArrival || state.settings.sendLeftAirport) {
            if (!status.location) {
                add(
                    SetupStep("Allow location to text when you reach or leave the airport.", "Allow") {
                        locationLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                            ),
                        )
                    },
                )
            } else if (!status.backgroundLocation && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(
                    SetupStep(
                        "Set location to \"Allow all the time\" so the airport texts work with the app closed.",
                        "Allow",
                    ) { plainLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) },
                )
            }
        }
    }
    if (steps.isEmpty()) return

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Finish setup", style = MaterialTheme.typography.titleMedium)
            for (step in steps) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(step.text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    step.action?.let { TextButton(onClick = step.onClick) { Text(it) } }
                }
            }
        }
    }
}

private class SetupStep(val text: String, val action: String? = null, val onClick: () -> Unit = {})

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlightCard(flight: TrackedFlight, messages: Messages, steps: List<FlightStep>, texts: List<SentText>) {
    val context = LocalContext.current
    val s = flight.snapshot
    val done = flight.phase == FlightPhase.DONE
    // Greyed out once it has landed: nothing more is expected of it.
    val over = done || (s != null && s.progress >= Progress.LANDED)
    val date = runCatching { LocalDate.parse(flight.date).format(CARD_DATE) }.getOrDefault(flight.date)
    val status = when {
        s == null && done -> "Not tracked"
        s == null -> "Saved. FlightLoop will pick it up about ${FlightSource.provider.aheadText} before departure."
        done -> "Finished. ${messages.statusLine(s)}"
        else -> messages.statusLine(s)
    }

    // A flight still in progress gets a blue tint; once over it drops back to grey.
    val scheme = MaterialTheme.colorScheme
    val container = if (over) scheme.surfaceContainerHighest else scheme.primaryContainer.copy(alpha = 0.55f).compositeOver(scheme.surface)
    Card(
        modifier = Modifier.fillMaxWidth().alpha(if (over) 0.5f else 1f),
        colors = CardDefaults.cardColors(containerColor = container),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (s != null) "${s.ident}  ${s.origin.code} to ${s.destination.code}" else flight.ident,
                style = MaterialTheme.typography.titleMedium,
                color = if (over) scheme.onSurface else scheme.primary,
            )
            Text(date, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(status, style = MaterialTheme.typography.bodyLarge)
            flight.lastError?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (steps.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (step in steps) {
                        StepChip(step, Modifier.align(Alignment.CenterVertically)) { kind ->
                            Tracker.manual(context, flight.id, kind)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!done) TextButton(onClick = { Tracker.kick(context, force = true) }) { Text("Refresh") }
                TextButton(
                    onClick = {
                        Tracker.remove(flight.id)
                        Tracker.scheduleNext(context)
                    },
                ) { Text("Remove") }
            }
            if (texts.isNotEmpty()) {
                HorizontalDivider()
                for (line in texts) SentTextRow(line)
            }
        }
    }
}

/**
 * One stage of the journey. Grey with a tick once its text has gone out; solid blue when it is
 * waiting for a tap; outlined in blue when it will happen by itself.
 */
@Composable
private fun StepChip(step: FlightStep, modifier: Modifier, onTap: (EventKind) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(50)
    val sent = step.state == StepState.SENT
    val tap = step.tap.takeIf { step.state == StepState.CAN_TAP }
    val textColor = when {
        sent -> scheme.onSurface.copy(alpha = 0.45f)
        tap != null -> scheme.onPrimary
        else -> scheme.primary
    }
    val fill = when {
        sent -> scheme.onSurface.copy(alpha = 0.10f)
        tap != null -> scheme.primary
        else -> Color.Transparent
    }
    val border = if (sent || tap != null) null else BorderStroke(1.5.dp, scheme.primary)
    val label: @Composable () -> Unit = {
        Text(
            if (sent) "\u2713 ${step.label}" else step.label,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            color = textColor,
        )
    }
    if (tap != null) {
        Surface(onClick = { onTap(tap) }, modifier = modifier, shape = shape, color = fill, border = border, content = label)
    } else {
        Surface(modifier = modifier, shape = shape, color = fill, border = border, content = label)
    }
}

/** A text for this flight; grey once everyone has it, so what is still owed stands out. */
@Composable
private fun SentTextRow(line: SentText) {
    val time = Instant.ofEpochMilli(line.at).atZone(ZoneId.systemDefault()).format(LOG_TIME)
    val grey = MaterialTheme.colorScheme.outline
    val (label, color) = when (line.status) {
        SmsStatus.SENT -> "Sent" to grey
        SmsStatus.SKIPPED -> "Skipped" to grey
        SmsStatus.FAILED -> "Not sent to ${line.notSentTo.joinToString(", ")}" to MaterialTheme.colorScheme.error
        else -> "Waiting to send" to MaterialTheme.colorScheme.onSurface
    }
    Column(Modifier.fillMaxWidth()) {
        Text("$time  $label", style = MaterialTheme.typography.labelMedium, color = color)
        Text(
            line.text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (color == grey) grey else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun SmsRow(entry: SmsEntry) {
    val time = Instant.ofEpochMilli(entry.createdAt).atZone(ZoneId.systemDefault()).format(LOG_TIME)
    val status = when (entry.status) {
        SmsStatus.PENDING -> "Waiting"
        SmsStatus.SENDING -> "Sending"
        SmsStatus.SENT -> "Sent"
        SmsStatus.FAILED -> "Not sent" + entry.error?.let { ": $it" }.orEmpty()
        SmsStatus.SKIPPED -> "Skipped" + entry.error?.let { ": $it" }.orEmpty()
    }
    Column(Modifier.fillMaxWidth()) {
        Text(
            "$time  ${entry.toName}  $status",
            style = MaterialTheme.typography.labelMedium,
            color = if (entry.status == SmsStatus.FAILED) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Text(entry.text, style = MaterialTheme.typography.bodyMedium)
    }
}

private sealed interface Lookup {
    data object Idle : Lookup
    data object Loading : Lookup
    data class Done(val result: LookupResult) : Lookup
    data class Failed(val message: String) : Lookup
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddFlightDialog(state: AppState, messages: Messages, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ident by rememberSaveable { mutableStateOf("") }
    var origin by rememberSaveable { mutableStateOf("") }
    var dateText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var lookup by remember { mutableStateOf<Lookup>(Lookup.Idle) }
    var showPicker by remember { mutableStateOf(false) }

    val date = LocalDate.parse(dateText)
    val cleanIdent = FlightMatcher.normaliseIdent(ident)
    val cleanOrigin = origin.trim().uppercase().ifEmpty { null }
    val provider = FlightSource.provider
    val hasKey = FlightSource.key.isNotBlank()
    val recipientCount = state.settings.activeRecipients.size

    fun save(snapshot: FlightSnapshot?, from: String? = cleanOrigin) {
        if (snapshot != null) {
            Tracker.addResolved(cleanIdent, date, from, snapshot)
        } else {
            Tracker.addPending(cleanIdent, date, from)
        }
        Tracker.kick(context, force = true)
        onDismiss()
    }

    @Composable
    fun Candidates(flights: List<FlightSnapshot>, onPick: (FlightSnapshot) -> Unit) {
        for (candidate in flights) {
            OutlinedCard(onClick = { onPick(candidate) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        "${candidate.ident}  ${candidate.origin.code} to ${candidate.destination.code}",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(messages.statusLine(candidate), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Text(
            when (recipientCount) {
                0 -> "Nobody is set to get texts, so nothing will be sent."
                1 -> "Adding it texts the flight details to 1 person."
                else -> "Adding it texts the flight details to $recipientCount people."
            },
            style = MaterialTheme.typography.bodySmall,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add flight") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = ident,
                    onValueChange = {
                        ident = it
                        lookup = Lookup.Idle
                    },
                    label = { Text("Flight number") },
                    placeholder = { Text("UA123") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Departs ${date.format(CARD_DATE)}")
                }
                OutlinedTextField(
                    value = origin,
                    onValueChange = {
                        origin = it
                        lookup = Lookup.Idle
                    },
                    label = { Text("From airport code (optional)") },
                    placeholder = { Text("EWR") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier.fillMaxWidth(),
                )

                when (val current = lookup) {
                    Lookup.Idle -> if (!hasKey) {
                        Text(
                            "This build has no AirLabs API key. Add AIRLABS_API_KEY to local.properties and rebuild.",
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Lookup.Loading -> CircularProgressIndicator()
                    is Lookup.Failed -> Text(current.message, color = MaterialTheme.colorScheme.error)
                    is Lookup.Done -> when (val result = current.result) {
                        LookupResult.TooOld -> Text("That date is too far back to look up.")
                        LookupResult.TooEarly -> {
                            Text(
                                "${provider.name} lists flights about ${provider.aheadText} ahead. Save it now and FlightLoop " +
                                    "will pick it up automatically." +
                                    if (cleanOrigin == null) " Adding the departure airport helps it pick the right flight." else "",
                            )
                            OutlinedButton(onClick = { save(null) }) { Text("Save for later") }
                        }
                        is LookupResult.Found -> if (result.flights.isNotEmpty()) {
                            Text("Tap your flight:")
                            Candidates(result.flights) { save(it) }
                        } else if (result.elsewhere.isNotEmpty()) {
                            val codes = result.elsewhere.map { it.origin.code }.distinct()
                            Text(
                                "$cleanIdent does not leave from $cleanOrigin on that date; it leaves from " +
                                    "${codes.joinToString(" and ")}. Tap it if it is yours. " +
                                    "The airport box takes a code such as ${codes.first()}, not a city name.",
                            )
                            Candidates(result.elsewhere) { save(it, from = it.origin.code) }
                        } else {
                            Text(
                                "No flight with that number was found for that date." +
                                    if (!result.complete) " That day may not be fully listed yet." else "",
                            )
                            OutlinedButton(onClick = { save(null) }) { Text("Save for later") }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = cleanIdent.length >= 3 && hasKey && lookup != Lookup.Loading,
                onClick = {
                    lookup = Lookup.Loading
                    scope.launch {
                        lookup = try {
                            Lookup.Done(
                                withContext(Dispatchers.IO) {
                                    FlightLookup.find(cleanIdent, date, cleanOrigin, Instant.now())
                                },
                            )
                        } catch (e: Exception) {
                            Lookup.Failed(e.message?.takeIf { it.isNotBlank() } ?: "Could not reach ${provider.name}.")
                        }
                    }
                },
            ) { Text("Find flight") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    if (showPicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let {
                            dateText = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()
                            lookup = Lookup.Idle
                        }
                        showPicker = false
                    },
                ) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("Cancel") } },
        ) { DatePicker(state = pickerState) }
    }
}
