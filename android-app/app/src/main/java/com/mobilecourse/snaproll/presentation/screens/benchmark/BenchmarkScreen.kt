package com.mobilecourse.snaproll.presentation.screens.benchmark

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mobilecourse.snaproll.presentation.theme.CoralAccent
import com.mobilecourse.snaproll.presentation.theme.EmeraldAccent
import com.mobilecourse.snaproll.presentation.theme.SkyAccent
import java.util.Locale
import kotlin.math.max

@Composable
fun BenchmarkScreen(viewModel: BenchmarkViewModel) {
    val state by viewModel.uiState.collectAsState()
    var email by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Continuum Lab & Profile", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Authentication • Tier 2/3 Endpoint Health • Live Edge vs. Cloud Benchmark",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Auth Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Authentication", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (state.user != null) {
                    Text(
                        "Signed in as ${state.user!!.displayName} (${state.user!!.email})",
                        style = MaterialTheme.typography.bodySmall,
                        color = EmeraldAccent
                    )
                    OutlinedButton(onClick = { viewModel.logout() }) { Text("Sign Out") }
                } else {
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        label = { Text("Display Name (for Register)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { viewModel.login(email, password) }, modifier = Modifier.weight(1f)) {
                            Text("Login")
                        }
                        OutlinedButton(onClick = { viewModel.register(email, displayName, password) }, modifier = Modifier.weight(1f)) {
                            Text("Register")
                        }
                    }
                    OutlinedButton(onClick = { viewModel.signInGuest() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Continue as Guest (Works Offline)")
                    }
                }
            }
        }

        // Endpoint Config & Health Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("3-Tier Endpoints", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = state.edgeUrl,
                    onValueChange = viewModel::updateEdgeUrl,
                    label = { Text("Tier 2 Edge Node URL (e.g. http://10.0.2.2:8001/)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = state.cloudUrl,
                    onValueChange = viewModel::updateCloudUrl,
                    label = { Text("Tier 3 Cloud Service URL (e.g. http://10.0.2.2:8000/)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = { viewModel.saveEndpointsAndProbe() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Save & Probe Health")
                }

                state.edgeHealth?.let { h ->
                    Text(
                        String.format(Locale.US, "Edge Node: %s (%.1f ms) — %s", if (h.reachable) "ONLINE" else "OFFLINE", h.rttMs, h.details),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (h.reachable) EmeraldAccent else CoralAccent
                    )
                }
                state.cloudHealth?.let { h ->
                    Text(
                        String.format(Locale.US, "Cloud Service: %s (%.1f ms) — %s", if (h.reachable) "ONLINE" else "OFFLINE", h.rttMs, h.details),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (h.reachable) SkyAccent else CoralAccent
                    )
                }
            }
        }

        // Benchmark Card with Custom 2D Bar Chart
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Edge vs. Cloud Benchmark", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Sends synthetic 480p / 720p / 1080p maze frames to both tiers and compares RTT latency & Cloud WAN payload.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = { viewModel.runComparisonBenchmark() },
                    enabled = !state.isBenchmarking,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (state.isBenchmarking) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (state.isBenchmarking) "Benchmarking…" else "Run Live Comparison")
                }

                state.statusMessage?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = SkyAccent)
                }

                state.summary?.let { sum ->
                    Text(
                        String.format(
                            Locale.US,
                            "Avg RTT — Edge: %.1f ms | Cloud: %.1f ms",
                            sum.edgeAvgRttMs,
                            sum.cloudAvgRttMs
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    ComparisonBarChart(
                        labelA = "Edge RTT (ms)",
                        valueA = sum.edgeAvgRttMs,
                        colorA = EmeraldAccent,
                        labelB = "Cloud RTT (ms)",
                        valueB = sum.cloudAvgRttMs,
                        colorB = SkyAccent
                    )
                    Text(
                        String.format(
                            Locale.US,
                            "Cloud WAN Payload — Edge JSON: %.1f KB | Cloud Raw: %.1f KB (%.1f%% saved!)",
                            sum.edgeAvgCloudKb,
                            sum.cloudAvgCloudKb,
                            sum.savingsPct
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = EmeraldAccent
                    )
                    ComparisonBarChart(
                        labelA = "Edge JSON (KB)",
                        valueA = sum.edgeAvgCloudKb,
                        colorA = EmeraldAccent,
                        labelB = "Cloud Raw (KB)",
                        valueB = sum.cloudAvgCloudKb,
                        colorB = CoralAccent
                    )
                    if (sum.edgeResources != null || sum.cloudResources != null) {
                        val edgeE = sum.edgeResources?.energyMj ?: 0f
                        val cloudE = sum.cloudResources?.energyMj ?: 0f
                        val src = sum.edgeResources?.energySource ?: sum.cloudResources?.energySource ?: "Radio/CPU model"
                        val batt = sum.cloudResources?.batteryPct ?: sum.edgeResources?.batteryPct ?: 100
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Mobile Energy & Resource Usage ($src)",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        ComparisonBarChart(
                            labelA = "Edge Energy (mJ)",
                            valueA = edgeE,
                            colorA = EmeraldAccent,
                            labelB = "Cloud Energy (mJ)",
                            valueB = cloudE,
                            colorB = CoralAccent
                        )
                        Text(
                            String.format(
                                Locale.US,
                                "App CPU — Edge: %d ms | Cloud: %d ms  •  Peak Heap — Edge: %.1f MB | Cloud: %.1f MB  •  Battery: %d%%",
                                sum.edgeResources?.cpuTimeMs ?: 0L,
                                sum.cloudResources?.cpuTimeMs ?: 0L,
                                sum.edgeResources?.peakHeapMb ?: 0f,
                                sum.cloudResources?.peakHeapMb ?: 0f,
                                batt
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ComparisonBarChart(
    labelA: String,
    valueA: Float,
    colorA: Color,
    labelB: String,
    valueB: Float,
    colorB: Color
) {
    val maxVal = max(max(valueA, valueB), 1f)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(modifier = Modifier.fillMaxWidth().height(54.dp)) {
            val barH = 18f
            val wA = (valueA / maxVal) * size.width
            val wB = (valueB / maxVal) * size.width
            drawRoundRect(
                color = colorA.copy(alpha = 0.2f),
                topLeft = Offset(0f, 4f),
                size = Size(size.width, barH),
                cornerRadius = CornerRadius(6f, 6f)
            )
            drawRoundRect(
                color = colorA,
                topLeft = Offset(0f, 4f),
                size = Size(wA.coerceAtLeast(8f), barH),
                cornerRadius = CornerRadius(6f, 6f)
            )
            drawRoundRect(
                color = colorB.copy(alpha = 0.2f),
                topLeft = Offset(0f, 30f),
                size = Size(size.width, barH),
                cornerRadius = CornerRadius(6f, 6f)
            )
            drawRoundRect(
                color = colorB,
                topLeft = Offset(0f, 30f),
                size = Size(wB.coerceAtLeast(8f), barH),
                cornerRadius = CornerRadius(6f, 6f)
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("$labelA: ${String.format(Locale.US, "%.1f", valueA)}", style = MaterialTheme.typography.labelSmall, color = colorA)
            Text("$labelB: ${String.format(Locale.US, "%.1f", valueB)}", style = MaterialTheme.typography.labelSmall, color = colorB)
        }
    }
}
