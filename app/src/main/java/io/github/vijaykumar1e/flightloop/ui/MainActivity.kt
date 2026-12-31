package io.github.vijaykumar1e.flightloop.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.vijaykumar1e.flightloop.data.Store
import io.github.vijaykumar1e.flightloop.sms.SmsSender
import io.github.vijaykumar1e.flightloop.tracking.CalendarReader
import io.github.vijaykumar1e.flightloop.tracking.LocationCheck
import io.github.vijaykumar1e.flightloop.tracking.Tracker

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        // The top bar is coloured in both light and dark mode, so the status bar icons over it are always light.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            // No whitish strip behind the navigation buttons: the page colour runs to the bottom of the screen.
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
        setContent {
            FlightLoopTheme {
                var showSettings by rememberSaveable { mutableStateOf(false) }
                // Shown each time the app starts afresh, but not again when the phone is turned sideways.
                var showSplash by rememberSaveable { mutableStateOf(true) }
                val state by Store.state.collectAsStateWithLifecycle()
                BackHandler(enabled = showSettings) { showSettings = false }
                if (showSplash) {
                    SplashScreen(onDone = { showSplash = false })
                } else if (showSettings) {
                    SettingsScreen(state, onBack = { showSettings = false })
                } else {
                    HomeScreen(state, onOpenSettings = { showSettings = true })
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        Tracker.opened(this)
    }
}

// The page colour of the whole app in light mode: main page, Settings and the opening screen.
val AppBackground = Color(0xFFD7EAF6)

// One fixed accent, taken from the blue of the Aviamitech logo, so the app looks the same on every phone.
private val LightColors = lightColorScheme(
    primary = Color(0xFF00668A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC3E8FA),
    onPrimaryContainer = Color(0xFF001E2C),
    secondary = Color(0xFF4D616C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD0E6F2),
    onSecondaryContainer = Color(0xFF081E27),
    background = AppBackground,
    onBackground = Color(0xFF181C1E),
    surface = AppBackground,
    onSurface = Color(0xFF181C1E),
    surfaceVariant = Color(0xFFC9DCE8),
    onSurfaceVariant = Color(0xFF40484C),
    outline = Color(0xFF60737E),
    outlineVariant = Color(0xFFAFC4D1),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFEAF4FA),
    surfaceContainer = Color(0xFFE2EFF7),
    surfaceContainerHigh = Color(0xFFEAF4FA),
    surfaceContainerHighest = Color(0xFFC3D8E6),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7BD0F6),
    onPrimary = Color(0xFF003549),
    primaryContainer = Color(0xFF004D68),
    onPrimaryContainer = Color(0xFFC3E8FA),
    secondary = Color(0xFFB4CAD6),
    onSecondary = Color(0xFF1F333C),
    secondaryContainer = Color(0xFF354A54),
    onSecondaryContainer = Color(0xFFD0E6F2),
    background = Color(0xFF0F1417),
    onBackground = Color(0xFFDEE3E6),
    surface = Color(0xFF0F1417),
    onSurface = Color(0xFFDEE3E6),
    surfaceVariant = Color(0xFF40484C),
    onSurfaceVariant = Color(0xFFC0C8CD),
    outline = Color(0xFF8A9297),
    outlineVariant = Color(0xFF40484C),
    surfaceContainerLowest = Color(0xFF0A0F11),
    surfaceContainerLow = Color(0xFF171C1F),
    surfaceContainer = Color(0xFF1B2023),
    surfaceContainerHigh = Color(0xFF262B2E),
    surfaceContainerHighest = Color(0xFF303538),
)

@Composable
fun FlightLoopTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, content = content)
}

/** The coloured top bar. Its text is light in both modes, to match the status bar icons above it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun appBarColors(): TopAppBarColors {
    val scheme = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val content = if (dark) scheme.onPrimaryContainer else scheme.onPrimary
    return TopAppBarDefaults.topAppBarColors(
        containerColor = if (dark) scheme.primaryContainer else scheme.primary,
        titleContentColor = content,
        navigationIconContentColor = content,
        actionIconContentColor = content,
    )
}

data class PermissionStatus(
    val sms: Boolean,
    val notifications: Boolean,
    val batteryExempt: Boolean,
    val location: Boolean,
    val backgroundLocation: Boolean,
    val calendar: Boolean,
) {
    companion object {
        fun read(context: Context): PermissionStatus = PermissionStatus(
            sms = SmsSender.hasPermission(context),
            notifications = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED,
            batteryExempt = context.getSystemService(PowerManager::class.java)
                ?.isIgnoringBatteryOptimizations(context.packageName) ?: true,
            location = LocationCheck.hasPermission(context),
            backgroundLocation = LocationCheck.hasBackgroundPermission(context),
            calendar = CalendarReader.hasPermission(context),
        )
    }
}

object SystemScreens {
    fun requestBatteryExemption(context: Context) {
        val direct = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}"),
        )
        if (!open(context, direct)) open(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    fun appInfo(context: Context) {
        open(
            context,
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
        )
    }

    private fun open(context: Context, intent: Intent): Boolean =
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
}
