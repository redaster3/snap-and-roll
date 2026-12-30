package com.mobilecourse.snaproll.presentation.screens.play

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobilecourse.snaproll.presentation.components.MazeCanvas
import com.mobilecourse.snaproll.presentation.theme.AmberAccent
import com.mobilecourse.snaproll.presentation.theme.EmeraldAccent
import com.mobilecourse.snaproll.presentation.theme.SkyAccent
import java.util.Locale

@Composable
fun PlayScreen(viewModel: PlayViewModel) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    // Haptic collision feedback on wall impact
    LaunchedEffect(state.hitPulseCounter) {
        if (state.hitPulseCounter > 0) {
            triggerShortHaptic(context)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    state.maze?.title ?: "Play Arena",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    String.format(
                        Locale.US,
                        "Time: %.2fs  •  Bumps: %d  •  Opponents: %d",
                        state.elapsedMs / 1000f,
                        state.ball.collisions,
                        state.opponents.size
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.ball.reachedGoal) EmeraldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(onClick = { viewModel.restart() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Restart")
            }
        }

        // Weather Physics Mode Switcher
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("CLEAR", "RAIN", "WIND", "NIGHT").forEach { cond ->
                FilterChip(
                    selected = state.weather.condition == cond,
                    onClick = { viewModel.setWeatherPreset(cond) },
                    label = { Text(cond, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        // Main 2D Graphics Maze Canvas (with DRF -> SRF transformation & Inclinometer HUD)
        state.maze?.let { maze ->
            MazeCanvas(
                grid = maze.grid,
                ball = state.ball,
                weather = state.weather,
                ghostPos = state.ghostPos,
                opponents = state.opponents,
                pitchDeg = state.pitchDeg,
                rollDeg = state.rollDeg,
                showInclinometer = true
            )
        }

        Text(
            state.statusText,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (state.ball.reachedGoal) EmeraldAccent else SkyAccent
        )

        // Controls Card: Hardware Tilt vs. Emulator Slider + Live Multiplayer Room
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Emulator Tilt Sliders", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = state.useVirtualTilt, onCheckedChange = { viewModel.toggleVirtualTilt(it) })
                }

                if (state.useVirtualTilt) {
                    Text(String.format(Locale.US, "Roll (Left/Right): %.1f°", state.rollDeg), style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = state.rollDeg,
                        onValueChange = { viewModel.setVirtualTilt(state.pitchDeg, it) },
                        valueRange = -30f..30f
                    )
                    Text(String.format(Locale.US, "Pitch (Up/Down): %.1f°", state.pitchDeg), style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = state.pitchDeg,
                        onValueChange = { viewModel.setVirtualTilt(it, state.rollDeg) },
                        valueRange = -30f..30f
                    )
                } else {
                    Text(
                        String.format(Locale.US, "Live Sensor Orientation — Pitch: %.1f°  Roll: %.1f°", state.pitchDeg, state.rollDeg),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Button(
                    onClick = { viewModel.toggleMultiplayer() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Groups, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (state.multiplayerEnabled) "Leave Live Race Room" else "Join Live Race Room (WebSocket)")
                }
            }
        }

        // Leaderboard & Ghost Replay Card
        if (state.leaderboard.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Top Runs (Gold Ghost = #1)", style = MaterialTheme.typography.titleSmall, color = AmberAccent)
                    state.leaderboard.take(5).forEachIndexed { idx, run ->
                        Text(
                            String.format(
                                Locale.US,
                                "#%d  %s — %.2fs (%d bumps, %s)",
                                idx + 1,
                                run.playerName,
                                run.durationMs / 1000f,
                                run.collisions,
                                run.weatherModifier
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

private fun triggerShortHaptic(context: Context) {
    runCatching {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrator.vibrate(VibrationEffect.createOneShot(18L, VibrationEffect.DEFAULT_AMPLITUDE))
    }
}
