package com.mobilecourse.snaproll.presentation.screens.scan

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mobilecourse.snaproll.domain.model.Maze
import com.mobilecourse.snaproll.domain.model.OffloadMode
import com.mobilecourse.snaproll.presentation.components.MazeCanvas
import com.mobilecourse.snaproll.presentation.theme.AmberAccent
import com.mobilecourse.snaproll.presentation.theme.CoralAccent
import com.mobilecourse.snaproll.presentation.theme.EmeraldAccent
import com.mobilecourse.snaproll.presentation.theme.SkyAccent
import java.io.File
import java.util.Locale
import kotlin.math.abs

@Composable
fun ScanScreen(
    viewModel: ScanViewModel,
    onMazeSavedAndPlay: (Maze) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPermission = granted }

    val imageCapture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build() }
    val isLevel = abs(state.orientation.pitchDeg) < 6f && abs(state.orientation.rollDeg) < 6f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Scan Paper Maze", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "CameraX + Bubble Level Reticle • Choose Edge 3-Tier, Cloud 2-Tier, or Deadline-Aware Auto",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Offload Mode Selector
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OffloadMode.entries.forEach { mode ->
                FilterChip(
                    selected = state.offloadMode == mode,
                    onClick = { viewModel.setOffloadMode(mode) },
                    label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        // Resolution Selector (for Bandwidth Experiments)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Sample Res:", style = MaterialTheme.typography.labelMedium)
            listOf("480p", "720p", "1080p").forEach { res ->
                FilterChip(
                    selected = state.resolution == res,
                    onClick = { viewModel.setResolution(res) },
                    label = { Text(res) }
                )
            }
        }

        // CameraX Preview with Overhead Leveling Reticle
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (hasCameraPermission) {
                AndroidView(
                    factory = { ctx ->
                        val previewView = PreviewView(ctx)
                        val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                        cameraProviderFuture.addListener({
                            val provider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            runCatching {
                                provider.unbindAll()
                                provider.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    imageCapture
                                )
                            }
                        }, ContextCompat.getMainExecutor(ctx))
                        previewView
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Card(
                    modifier = Modifier.fillMaxSize(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Grant Camera permission to scan a real paper maze,", style = MaterialTheme.typography.bodySmall)
                        Text("or use 'Synthetic Photo' below on an emulator.", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                            Text("Enable Camera")
                        }
                    }
                }
            }

            // Overhead Leveling Bubble Reticle (uses Orientation sensors)
            Canvas(modifier = Modifier.size(90.dp)) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val ringColor = if (isLevel) EmeraldAccent else AmberAccent
                drawCircle(color = ringColor.copy(alpha = 0.85f), radius = 36f, center = Offset(cx, cy), style = Stroke(3f))
                val dx = (state.orientation.rollDeg / 25f).coerceIn(-1f, 1f) * 26f
                val dy = (state.orientation.pitchDeg / 25f).coerceIn(-1f, 1f) * 26f
                drawCircle(color = ringColor, radius = 9f, center = Offset(cx + dx, cy + dy))
            }
        }

        // Action Buttons
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val tempFile = File.createTempFile("snap_maze_", ".jpg", context.cacheDir)
                    val output = ImageCapture.OutputFileOptions.Builder(tempFile).build()
                    imageCapture.takePicture(
                        output,
                        ContextCompat.getMainExecutor(context),
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(res: ImageCapture.OutputFileResults) {
                                viewModel.processImageBytes(tempFile.readBytes())
                                tempFile.delete()
                            }
                            override fun onError(exc: ImageCaptureException) {
                                viewModel.generateAndProcessSamplePhoto()
                            }
                        }
                    )
                },
                enabled = hasCameraPermission && !state.isProcessing,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Capture")
            }

            OutlinedButton(
                onClick = { viewModel.generateAndProcessSamplePhoto() },
                enabled = !state.isProcessing,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Synthetic Photo")
            }
        }

        if (state.isProcessing) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Text("Extracting maze via ${state.offloadMode.label}…", style = MaterialTheme.typography.bodySmall)
            }
        }

        state.error?.let {
            Text(it, color = CoralAccent, style = MaterialTheme.typography.bodySmall)
        }

        // Extracted Preview + Continuum Telemetry Card
        state.extraction?.let { ext ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MazeCanvas(grid = ext.grid, modifier = Modifier.size(110.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "Tier: ${ext.executedTier}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (ext.executedTier.startsWith("EDGE")) EmeraldAccent else SkyAccent
                            )
                            Text(
                                String.format(Locale.US, "Total RTT: %.1f ms (Infer: %.1f ms)", ext.totalRttMs, ext.inferenceMs),
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                String.format(
                                    Locale.US,
                                    "Raw: %.1f KB → Cloud: %.1f KB",
                                    ext.rawBytes / 1024f,
                                    ext.cloudForwardedBytes / 1024f
                                ),
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                String.format(Locale.US, "WAN Saved: %.1f%% • Solvable: %s", ext.bandwidthSavingsPct, if (ext.solvable) "YES" else "NO"),
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberAccent
                            )
                        }
                    }

                    OutlinedTextField(
                        value = state.title,
                        onValueChange = viewModel::setTitle,
                        label = { Text("Maze Title (Geo-Pinned at current GPS)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("EASY", "MEDIUM", "HARD").forEach { diff ->
                            FilterChip(
                                selected = state.difficulty == diff,
                                onClick = { viewModel.setDifficulty(diff) },
                                label = { Text(diff) }
                            )
                        }
                    }

                    Button(
                        onClick = { viewModel.saveAndPlay(onMazeSavedAndPlay) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save & Play Maze")
                    }
                }
            }
        }
    }
}
