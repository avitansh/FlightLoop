package io.github.vijaykumar1e.flightloop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.vijaykumar1e.flightloop.BuildConfig
import io.github.vijaykumar1e.flightloop.R
import kotlinx.coroutines.delay

private const val SPLASH_MS = 3_000L

private val SplashText = Color(0xFF181C1E)
// Behind the clock and battery icons, which are light, so they stay readable; the same as the top bar.
private val SplashBar = Color(0xFF00668A)

/** The opening screen. It moves on by itself after a few seconds, or at once when tapped. */
@Composable
fun SplashScreen(onDone: () -> Unit) {
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(Unit) {
        delay(SPLASH_MS)
        done()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { done() },
    ) {
        Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(SplashBar))
        Column(
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.aviamitech_logo),
                contentDescription = "Aviamitech logo",
                modifier = Modifier.size(160.dp).clip(RoundedCornerShape(24.dp)),
            )
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = SplashText,
            )
            Text(
                stringResource(R.string.splash_credit),
                style = MaterialTheme.typography.titleMedium,
                color = SplashText,
                textAlign = TextAlign.Center,
            )
        }
        Text(
            "Version ${BuildConfig.VERSION_NAME}",
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = SplashText.copy(alpha = 0.7f),
        )
    }
}
