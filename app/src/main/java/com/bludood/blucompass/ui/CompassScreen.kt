package com.bludood.blucompass.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bludood.blucompass.CompassUiState
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun CompassScreen(
    state: CompassUiState,
    onToggleTrueNorth: (Boolean) -> Unit,
    onRequestLocation: () -> Unit,
) {
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CalibrationBanner(visible = state.needsCalibration && state.hasCompass)

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (state.hasCompass) {
                    CompassDial(
                        headingDegrees = state.headingContinuous ?: 0f,
                        modifier = Modifier.fillMaxSize(0.95f),
                    )
                    HeadingReadout(state)
                } else {
                    Text(
                        text = "This device has no compass sensor.",
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            TrueNorthCard(state, onToggleTrueNorth, onRequestLocation)
        }
    }
}

@Composable
private fun HeadingReadout(state: CompassUiState) {
    val heading = state.headingDegrees
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = heading?.let { "${(it.roundToInt() % 360)}°" } ?: "--",
            fontSize = 56.sp,
            fontWeight = FontWeight.Light,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = heading?.let { cardinalFor(it) } ?: "",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (state.usingTrueNorth) "TRUE NORTH" else "MAGNETIC NORTH",
            style = MaterialTheme.typography.labelSmall,
            letterSpacing = 1.5.sp,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = "ACCURACY: ${state.accuracyLabel.uppercase()}",
            style = MaterialTheme.typography.labelSmall,
            letterSpacing = 1.5.sp,
            color = if (state.needsCalibration) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun CalibrationBanner(visible: Boolean) {
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
            ),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = "Compass needs calibration",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = "Move your phone in a figure-8 motion, away from magnets and metal.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

@Composable
private fun TrueNorthCard(
    state: CompassUiState,
    onToggleTrueNorth: (Boolean) -> Unit,
    onRequestLocation: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "True north",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = trueNorthSubtitle(state),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(16.dp))
                Switch(
                    checked = state.trueNorthEnabled,
                    onCheckedChange = onToggleTrueNorth,
                )
            }
            if (state.trueNorthEnabled && !state.locationGranted) {
                TextButton(onClick = onRequestLocation) {
                    Text("Allow approximate location")
                }
            }
        }
    }
}

private fun trueNorthSubtitle(state: CompassUiState): String = when {
    !state.trueNorthEnabled -> "Showing magnetic north"
    !state.locationGranted -> "Needs your approximate location to compute the offset"
    state.declination == null -> "Finding your location…"
    else -> {
        val direction = if (state.declination >= 0f) "E" else "W"
        "Declination %.1f° %s applied".format(abs(state.declination), direction)
    }
}

private fun cardinalFor(degrees: Float): String {
    val directions = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    return directions[(((degrees + 22.5f) % 360f) / 45f).toInt().coerceIn(0, 7)]
}
