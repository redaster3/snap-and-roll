package com.mobilecourse.snaproll.presentation.screens.explore

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobilecourse.snaproll.domain.model.Maze
import com.mobilecourse.snaproll.domain.model.WeatherModifier
import com.mobilecourse.snaproll.presentation.components.MazeCanvas
import com.mobilecourse.snaproll.presentation.theme.AmberAccent
import com.mobilecourse.snaproll.presentation.theme.EmeraldAccent
import com.mobilecourse.snaproll.presentation.theme.SkyAccent
import java.util.Locale

@Composable
fun ExploreScreen(
    viewModel: ExploreViewModel,
    onPlayMaze: (Maze, WeatherModifier) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    var editingMaze by remember { mutableStateOf<Maze?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Nearby Mazes", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "GPS • Live Weather • Compass Bearing",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { viewModel.refreshEnvironmentAndMazes() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh nearby mazes")
            }
        }

        Spacer(Modifier.height(10.dp))

        // Live GPS + OpenWeather Physics Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.LocationOn, contentDescription = null, tint = SkyAccent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        String.format(
                            Locale.US,
                            "%.4f, %.4f  •  Heading %.0f°%s",
                            state.location.latitude,
                            state.location.longitude,
                            state.headingDeg,
                            if (state.location.isMockFallback) " (Campus default)" else ""
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.WbSunny, contentDescription = null, tint = AmberAccent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "${state.weather.condition} ${state.weather.temperatureC}°C • ${state.weather.description} (${state.weather.source})",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
                state.statusMessage?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = EmeraldAccent)
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(state.mazes, key = { it.id }) { maze ->
                val bearing = viewModel.bearingInfoFor(maze)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MazeCanvas(
                            grid = maze.grid,
                            modifier = Modifier.size(78.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    maze.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!maze.isSynced) {
                                    Icon(
                                        Icons.Default.CloudOff,
                                        contentDescription = "Offline only",
                                        tint = AmberAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Text(
                                "${maze.difficulty} • ${maze.sourceMode} • by ${maze.creatorName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (bearing != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(top = 4.dp)
                                ) {
                                    BearingArrow(angleDeg = bearing.relativeArrowDeg, color = EmeraldAccent)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        String.format(
                                            Locale.US,
                                            "%.2f km • β=%.0f°",
                                            bearing.distanceKm,
                                            bearing.bearingDeg
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SkyAccent
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.padding(top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(onClick = { onPlayMaze(maze, state.weather) }) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Play")
                                }
                                IconButton(onClick = { editingMaze = maze }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit maze")
                                }
                                IconButton(onClick = { viewModel.deleteMaze(maze.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete maze")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingMaze?.let { target ->
        EditMazeDialog(
            maze = target,
            onDismiss = { editingMaze = null },
            onSave = { newTitle, newDiff ->
                viewModel.updateMaze(target.id, newTitle, newDiff)
                editingMaze = null
            }
        )
    }
}

@Composable
private fun BearingArrow(angleDeg: Float, color: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        rotate(degrees = angleDeg, pivot = Offset(cx, cy)) {
            val path = Path().apply {
                moveTo(cx, 1f)
                lineTo(size.width - 3f, size.height - 2f)
                lineTo(cx, size.height - 6f)
                lineTo(3f, size.height - 2f)
                close()
            }
            drawPath(path, color = color)
        }
    }
}

@Composable
private fun EditMazeDialog(
    maze: Maze,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var title by remember { mutableStateOf(maze.title) }
    var difficulty by remember { mutableStateOf(maze.difficulty) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Maze (CRUD Update)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("EASY", "MEDIUM", "HARD").forEach { diff ->
                        AssistChip(
                            onClick = { difficulty = diff },
                            label = { Text(if (difficulty == diff) "✓ $diff" else diff) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title.ifBlank { maze.title }, difficulty) }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
