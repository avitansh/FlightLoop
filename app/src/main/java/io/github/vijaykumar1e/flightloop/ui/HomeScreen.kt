package io.github.vijaykumar1e.flightloop.ui

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.vijaykumar1e.flightloop.R
import io.github.vijaykumar1e.flightloop.api.FlightSource
import io.github.vijaykumar1e.flightloop.data.Store
import io.github.vijaykumar1e.flightloop.logic.Airline
import io.github.vijaykumar1e.flightloop.logic.AirportExit
import io.github.vijaykumar1e.flightloop.logic.Airlines
import io.github.vijaykumar1e.flightloop.logic.CalendarFlight
import io.github.vijaykumar1e.flightloop.logic.CalendarFlights
import io.github.vijaykumar1e.flightloop.logic.BadgeTone
import io.github.vijaykumar1e.flightloop.logic.FlightBadge
import io.github.vijaykumar1e.flightloop.logic.FlightMatcher
import io.github.vijaykumar1e.flightloop.logic.FlightStep
import io.github.vijaykumar1e.flightloop.logic.FlightSteps
import io.github.vijaykumar1e.flightloop.logic.FlightSummary
import io.github.vijaykumar1e.flightloop.logic.Messages
import io.github.vijaykumar1e.flightloop.logic.OutboxPlanner
import io.github.vijaykumar1e.flightloop.logic.SentText
import io.github.vijaykumar1e.flightloop.logic.StepState
import io.github.vijaykumar1e.flightloop.logic.TimeFmt
import io.github.vijaykumar1e.flightloop.model.AppState
import io.github.vijaykumar1e.flightloop.model.FlightPhase
import io.github.vijaykumar1e.flightloop.model.FlightSnapshot
import io.github.vijaykumar1e.flightloop.model.Progress
import io.github.vijaykumar1e.flightloop.model.SmsEntry
import io.github.vijaykumar1e.flightloop.model.SmsStatus
import io.github.vijaykumar1e.flightloop.model.TrackedFlight
import io.github.vijaykumar1e.flightloop.tracking.FlightLookup
import io.github.vijaykumar1e.flightloop.tracking.LookupResult
import io.github.vijaykumar1e.flightloop.tracking.CalendarReader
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
private val LOG_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM, HH:mm:ss", Locale.US)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(state: AppState, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val messages = remember { Tracker.messages(context) }
    var showAdd by rememberSaveable { mutableStateOf(false) }
    // True when Add flight was opened from the "From calendar" button, so it starts on the calendar list.
    var addFromCalendar by rememberSaveable { mutableStateOf(false) }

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
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ExtendedFloatingActionButton(
                    onClick = {
                        addFromCalendar = true
                        showAdd = true
                    },
                    icon = { Icon(Icons.Filled.DateRange, contentDescription = null) },
                    text = { Text("From calendar") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
                ExtendedFloatingActionButton(
                    onClick = {
                        addFromCalendar = false
                        showAdd = true
                    },
                    icon = { Icon(Icons.Filled.Add, contentDescription = "Add flight") },
                    text = { Text("Add flight") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }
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
                        "No flights yet. A flight in your calendar is added when you open the app on the day, or add one " +
                            "yourself. FlightLoop will text your family as it departs and lands.",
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

    if (showAdd) AddFlightDialog(state, messages, fromCalendar = addFromCalendar, onDismiss = { showAdd = false })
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
        if (!status.calendar) {
            add(
                SetupStep("Allow the calendar so today's flight is added when you open the app.", "Allow") {
                    plainLauncher.launch(Manifest.permission.READ_CALENDAR)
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
    val badge = when {
        s != null -> FlightSummary.badge(s)
        done -> FlightBadge("Not tracked", BadgeTone.QUIET)
        else -> FlightBadge("Saved", BadgeTone.QUIET)
    }

    // A flight still in progress is the page colour with a thin outline; once over it drops back to grey.
    val scheme = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val container = when {
        over -> scheme.surfaceContainerHighest
        dark -> scheme.primaryContainer.copy(alpha = 0.55f).compositeOver(scheme.surface)
        else -> scheme.background
    }
    Card(
        modifier = Modifier.fillMaxWidth().alpha(if (over) 0.5f else 1f),
        colors = CardDefaults.cardColors(containerColor = container),
        border = if (!over && !dark) BorderStroke(1.dp, scheme.outlineVariant) else null,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        s?.ident ?: flight.ident,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (over) scheme.onSurface else scheme.primary,
                    )
                    Text(date, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
                BadgePill(badge)
            }
            if (s != null) {
                RouteRow(s, messages.fmt)
            } else if (!done) {
                Text(
                    "FlightLoop will pick it up about ${FlightSource.provider.aheadText} before departure.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            flight.lastError?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            FlightSummary.greeting(flight)?.let {
                Text(it, style = MaterialTheme.typography.titleSmall, color = scheme.primary)
            }
            if (steps.isNotEmpty()) ProgressLine(steps, container)
            val tappable = steps.filter { it.state == StepState.CAN_TAP && it.tap != null }
            if (tappable.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        "Tap to text:",
                        modifier = Modifier.align(Alignment.CenterVertically),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    for (step in tappable) {
                        Button(
                            onClick = { step.tap?.let { Tracker.manual(context, flight.id, it) } },
                            modifier = Modifier.align(Alignment.CenterVertically),
                        ) { Text(step.label) }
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
                TextsSection(flight.id, texts)
            }
        }
    }
}

/** The flight's state in a small coloured pill: green when all is well, amber for a change, red for bad news. */
@Composable
private fun BadgePill(badge: FlightBadge) {
    val scheme = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val (fill, text) = when (badge.tone) {
        BadgeTone.GOOD -> if (dark) Color(0xFF1F4D2E) to Color(0xFFB7E4C1) else Color(0xFFD3EEDA) to Color(0xFF14532D)
        BadgeTone.WARN -> if (dark) Color(0xFF5C3D00) to Color(0xFFFFDDA8) else Color(0xFFFFE0A8) to Color(0xFF6B3F00)
        BadgeTone.BAD -> scheme.errorContainer to scheme.onErrorContainer
        BadgeTone.QUIET -> scheme.surfaceVariant to scheme.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(50), color = fill) {
        Text(
            badge.label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelLarge,
            color = text,
        )
    }
}

/** The two airports side by side, like a boarding pass: code, time, then gate. */
@Composable
private fun RouteRow(s: FlightSnapshot, fmt: TimeFmt) {
    val scheme = MaterialTheme.colorScheme
    val departed = s.progress != Progress.NONE
    val line = scheme.outline.copy(alpha = 0.6f)
    Row(verticalAlignment = Alignment.Top) {
        RouteEnd(
            code = s.origin.code,
            time = FlightSummary.departureTime(s)?.let { fmt.time(it, s.origin.timezone) },
            note = listOfNotNull(if (departed) "Departed" else "Departs", s.gateOrigin?.let { "gate $it" }).joinToString(", "),
            extra = s.scheduledDeparture?.takeIf { FlightSummary.departureMoved(s) }?.let { "was ${fmt.time(it, s.origin.timezone)}" },
            alignment = Alignment.Start,
        )
        Row(
            modifier = Modifier.weight(1f).padding(start = 12.dp, end = 12.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HorizontalDivider(Modifier.weight(1f), color = line)
            Icon(
                painterResource(R.drawable.ic_stat_flight),
                contentDescription = "to",
                // The drawing points up; turned a quarter it flies towards the arrival airport.
                modifier = Modifier.padding(horizontal = 6.dp).size(22.dp).rotate(90f),
                tint = scheme.primary,
            )
            HorizontalDivider(Modifier.weight(1f), color = line)
        }
        RouteEnd(
            code = s.destination.code,
            time = FlightSummary.arrivalTime(s)?.let { fmt.time(it, s.destination.timezone) },
            note = listOfNotNull(
                when {
                    s.progress == Progress.ARRIVED -> "Arrived"
                    s.progress == Progress.LANDED -> "Landed"
                    else -> "Arrives"
                },
                s.gateDestination?.let { "gate $it" },
            ).joinToString(", "),
            extra = s.baggageClaim?.takeIf { s.progress >= Progress.LANDED }?.let { "Baggage claim $it" },
            alignment = Alignment.End,
        )
    }
}

@Composable
private fun RouteEnd(code: String, time: String?, note: String, extra: String?, alignment: Alignment.Horizontal) {
    val scheme = MaterialTheme.colorScheme
    Column(horizontalAlignment = alignment) {
        Text(code, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(time ?: "Time not published", style = MaterialTheme.typography.titleMedium)
        Text(note, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        extra?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant) }
    }
}

/**
 * The journey as a line of dots. A dot is filled with a tick once its text has gone out, and the line
 * is coloured up to the furthest one. [behind] is the card's colour, so an empty dot hides the line under it.
 */
@Composable
private fun ProgressLine(steps: List<FlightStep>, behind: Color) {
    val scheme = MaterialTheme.colorScheme
    val on = scheme.primary
    val off = scheme.outline.copy(alpha = 0.55f)
    val reached = steps.indexOfLast { it.state == StepState.SENT }
    Row(Modifier.fillMaxWidth()) {
        steps.forEachIndexed { i, step ->
            val sent = step.state == StepState.SENT
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(24.dp).drawBehind {
                        val y = size.height / 2
                        val width = 2.dp.toPx()
                        if (i > 0) drawLine(if (i <= reached) on else off, Offset(0f, y), Offset(size.width / 2, y), width)
                        if (i < steps.lastIndex) {
                            drawLine(if (i < reached) on else off, Offset(size.width / 2, y), Offset(size.width, y), width)
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(if (sent) on else behind)
                            .border(2.dp, if (sent) on else off, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (sent) {
                            Icon(Icons.Filled.Check, contentDescription = "sent", modifier = Modifier.size(14.dp), tint = scheme.onPrimary)
                        }
                    }
                }
                Text(
                    step.label,
                    // Small enough that "Departed" stays on one line across six stages on a narrow phone.
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = if (sent) scheme.onSurface else scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
            }
        }
    }
}

/**
 * A flight's texts, folded to one line until tapped. While folded, the latest text is shown in brief
 * and any that failed stay in view, so a problem is never hidden.
 */
@Composable
private fun TextsSection(flightId: String, texts: List<SentText>) {
    var open by rememberSaveable(flightId) { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable { open = !open },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(FlightSummary.textsLine(texts), modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Icon(
            if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = if (open) "Hide texts" else "Show texts",
            tint = scheme.onSurfaceVariant,
        )
    }
    if (open) {
        for (line in texts) SentTextRow(line)
    } else {
        val failed = texts.filter { it.status == SmsStatus.FAILED }
        for (line in failed) SentTextRow(line)
        if (failed.isEmpty()) {
            Text(
                "Latest: ${TimeFmt.stamped(texts.last().text, texts.last().at)}",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.outline,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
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

/**
 * A drop-down of airlines in two steps: "Other airline" and the country headings come first, and choosing a
 * heading opens that country's airlines, with a Back item. "Other airline" is for any airline not listed,
 * where the full number is typed.
 */
@Composable
private fun AirlineField(airline: Airline?, onPick: (Airline?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    // The country whose airlines are showing, or null for the first step.
    var group by remember { mutableStateOf<String?>(null) }
    fun close() {
        open = false
        group = null
    }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(
                airline?.label ?: "Other airline (type the full number)",
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Choose airline")
        }
        DropdownMenu(expanded = open, onDismissRequest = { close() }) {
            val airlines = Airlines.GROUPS.firstOrNull { it.first == group }?.second
            if (airlines == null) {
                DropdownMenuItem(
                    text = { Text("Other airline (type the full number)") },
                    onClick = {
                        onPick(null)
                        close()
                    },
                )
                for (option in Airlines.POPULAR) {
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            onPick(option)
                            close()
                        },
                    )
                }
                HorizontalDivider()
                for ((name, list) in Airlines.GROUPS) {
                    DropdownMenuItem(
                        text = { Text(name) },
                        trailingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "${list.size} airlines") },
                        onClick = { group = name },
                    )
                }
            } else {
                DropdownMenuItem(
                    text = { Text(group.orEmpty(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") },
                    onClick = { group = null },
                )
                for (option in airlines) {
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            onPick(option)
                            close()
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddFlightDialog(state: AppState, messages: Messages, fromCalendar: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ident by rememberSaveable { mutableStateOf("") }
    // The airline starts as the one used last time; null is "Other airline", where the full number is typed.
    var airlineCode by rememberSaveable { mutableStateOf(state.settings.lastAirline) }
    var origin by rememberSaveable { mutableStateOf("") }
    var dateText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var lookup by remember { mutableStateOf<Lookup>(Lookup.Idle) }
    var showPicker by remember { mutableStateOf(false) }
    var calendarFlights by remember { mutableStateOf<List<CalendarFlight>?>(null) }

    val date = LocalDate.parse(dateText)
    val airline = Airlines.byCode(airlineCode)
    val cleanIdent = FlightMatcher.normaliseIdent(Airlines.flightNumber(airline, ident))
    val cleanOrigin = origin.trim().uppercase().ifEmpty { null }
    val provider = FlightSource.provider
    val hasKey = FlightSource.key.isNotBlank()
    val recipientCount = state.settings.activeRecipients.size

    fun startLookup(flightNumber: String, on: LocalDate, from: String?) {
        lookup = Lookup.Loading
        scope.launch {
            lookup = try {
                Lookup.Done(
                    withContext(Dispatchers.IO) { FlightLookup.find(flightNumber, on, from, Instant.now()) },
                )
            } catch (e: Exception) {
                Lookup.Failed(e.message?.takeIf { it.isNotBlank() } ?: "Could not reach ${provider.name}.")
            }
        }
    }

    fun loadCalendar() {
        scope.launch {
            val found = withContext(Dispatchers.IO) { CalendarReader.read(context) }
            calendarFlights = CalendarFlights.untracked(found, state.flights)
        }
    }

    val calendarPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) loadCalendar() else Toast.makeText(context, "Calendar access was not allowed.", Toast.LENGTH_SHORT).show()
    }

    fun openCalendar() {
        if (CalendarReader.hasPermission(context)) loadCalendar() else calendarPermission.launch(Manifest.permission.READ_CALENDAR)
    }

    LaunchedEffect(Unit) { if (fromCalendar) openCalendar() }

    // Fills the form from a calendar flight and looks it up straight away.
    fun useCalendarFlight(flight: CalendarFlight) {
        val known = Airlines.byCode(flight.airline)
        airlineCode = known?.code
        ident = if (known != null) flight.number else flight.airline + flight.number
        origin = flight.origin.orEmpty()
        dateText = flight.date().toString()
        calendarFlights = null
        startLookup(flight.ident, flight.date(), flight.origin)
    }

    fun save(snapshot: FlightSnapshot?, from: String? = cleanOrigin) {
        if (snapshot != null) {
            Tracker.addResolved(cleanIdent, date, from, snapshot)
        } else {
            Tracker.addPending(cleanIdent, date, from)
        }
        Store.update { it.copy(settings = it.settings.copy(lastAirline = airlineCode)) }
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
                1 -> "The flight details are texted to 1 person about 2 hours before departure."
                else -> "The flight details are texted to $recipientCount people about 2 hours before departure."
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
                OutlinedButton(onClick = ::openCalendar, modifier = Modifier.fillMaxWidth()) { Text("Find in my calendar") }
                AirlineField(
                    airline = airline,
                    onPick = {
                        airlineCode = it?.code
                        lookup = Lookup.Idle
                    },
                )
                OutlinedTextField(
                    value = ident,
                    onValueChange = {
                        ident = it
                        lookup = Lookup.Idle
                    },
                    label = { Text(if (airline != null) "Flight number" else "Full flight number") },
                    placeholder = { Text(if (airline != null) "1006" else "UA123") },
                    supportingText = airline?.let { { Text(if (cleanIdent.length > it.code.length) "Looks up $cleanIdent" else "Just the number, such as 1006") } },
                    singleLine = true,
                    keyboardOptions = if (airline != null) {
                        KeyboardOptions(keyboardType = KeyboardType.Number)
                    } else {
                        KeyboardOptions(capitalization = KeyboardCapitalization.Characters)
                    },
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
                onClick = { startLookup(cleanIdent, date, cleanOrigin) },
            ) { Text("Find flight") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    calendarFlights?.let { list ->
        AlertDialog(
            onDismissRequest = { calendarFlights = null },
            title = { Text("Flights in your calendar") },
            text = {
                if (list.isEmpty()) {
                    Text("No flights that are not already added were found in the next four months. Gmail adds flights to the calendar from booking emails.")
                } else {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (flight in list) {
                            OutlinedCard(onClick = { useCalendarFlight(flight) }, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp)) {
                                    Text("${flight.airline} ${flight.number}", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${flight.originCity ?: flight.origin ?: "From ?"} to ${flight.destination}",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        flight.date().format(CARD_DATE),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { calendarFlights = null }) { Text("Close") } },
        )
    }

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
