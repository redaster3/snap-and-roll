package com.mobilecourse.snaproll.presentation.screens.benchmark

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mobilecourse.snaproll.data.util.SampleMazeImageGenerator
import com.mobilecourse.snaproll.di.AppContainer
import com.mobilecourse.snaproll.domain.model.BenchmarkPoint
import com.mobilecourse.snaproll.domain.model.BenchmarkSummary
import com.mobilecourse.snaproll.domain.model.TierHealth
import com.mobilecourse.snaproll.domain.model.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BenchmarkUiState(
    val user: UserProfile? = null,
    val edgeUrl: String = "",
    val cloudUrl: String = "",
    val edgeHealth: TierHealth? = null,
    val cloudHealth: TierHealth? = null,
    val isBenchmarking: Boolean = false,
    val summary: BenchmarkSummary? = null,
    val statusMessage: String? = null
)

class BenchmarkViewModel(private val container: AppContainer) : ViewModel() {
    private val _uiState = MutableStateFlow(
        BenchmarkUiState(
            edgeUrl = container.endpointConfig.edgeBaseUrl,
            cloudUrl = container.endpointConfig.cloudBaseUrl
        )
    )
    val uiState: StateFlow<BenchmarkUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            container.authRepository.currentUser.collect { profile ->
                _uiState.update { it.copy(user = profile) }
            }
        }
        checkHealth()
    }

    fun updateEdgeUrl(value: String) = _uiState.update { it.copy(edgeUrl = value) }
    fun updateCloudUrl(value: String) = _uiState.update { it.copy(cloudUrl = value) }

    fun saveEndpointsAndProbe() {
        container.updateEndpoints(_uiState.value.edgeUrl, _uiState.value.cloudUrl)
        _uiState.update {
            it.copy(
                edgeUrl = container.endpointConfig.edgeBaseUrl,
                cloudUrl = container.endpointConfig.cloudBaseUrl,
                statusMessage = "Endpoints saved. Probing health…"
            )
        }
        checkHealth()
    }

    fun checkHealth() {
        viewModelScope.launch {
            val edge = container.mazeRepository.checkEdgeHealth()
            val cloud = container.mazeRepository.checkCloudHealth()
            _uiState.update { it.copy(edgeHealth = edge, cloudHealth = cloud) }
        }
    }

    fun login(email: String, password: String) {
        viewModelScope.launch {
            val res = container.authRepository.login(email, password)
            _uiState.update {
                it.copy(statusMessage = if (res.isSuccess) "Signed in as ${res.getOrThrow().displayName}" else "Login failed: ${res.exceptionOrNull()?.message}")
            }
        }
    }

    fun register(email: String, displayName: String, password: String) {
        viewModelScope.launch {
            val res = container.authRepository.register(email, displayName, password)
            _uiState.update {
                it.copy(statusMessage = if (res.isSuccess) "Account created: ${res.getOrThrow().displayName}" else "Register failed: ${res.exceptionOrNull()?.message}")
            }
        }
    }

    fun signInGuest() {
        viewModelScope.launch {
            val res = container.authRepository.signInAsGuest("Mobile Racer")
            _uiState.update {
                it.copy(statusMessage = "Signed in as ${res.getOrNull()?.displayName ?: "Guest"}")
            }
        }
    }

    fun logout() {
        container.authRepository.logout()
        _uiState.update { it.copy(statusMessage = "Signed out") }
    }

    fun runComparisonBenchmark() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBenchmarking = true, statusMessage = "Running 480p / 720p / 1080p Edge vs Cloud benchmark…") }
            val points = mutableListOf<BenchmarkPoint>()
            val resolutions = listOf("480p", "720p", "1080p")

            for (res in resolutions) {
                val bytes = withContext(Dispatchers.Default) { SampleMazeImageGenerator.generateJpeg(res) }
                container.mazeRepository.extractMazeOnEdge(bytes, "Bench-$res", null, null).onSuccess { r ->
                    points.add(BenchmarkPoint("EDGE", res, r.totalRttMs, r.inferenceMs, r.rawBytes, r.cloudForwardedBytes))
                }
                container.mazeRepository.extractMazeOnCloud(bytes).onSuccess { r ->
                    points.add(BenchmarkPoint("CLOUD", res, r.totalRttMs, r.inferenceMs, r.rawBytes, r.cloudForwardedBytes))
                }
            }

            val edgePts = points.filter { it.tier == "EDGE" }
            val cloudPts = points.filter { it.tier == "CLOUD" }

            if (edgePts.isNotEmpty() || cloudPts.isNotEmpty()) {
                val edgeAvgRtt = if (edgePts.isNotEmpty()) edgePts.map { it.totalRttMs }.average().toFloat() else 0f
                val cloudAvgRtt = if (cloudPts.isNotEmpty()) cloudPts.map { it.totalRttMs }.average().toFloat() else 0f
                val edgeAvgKb = if (edgePts.isNotEmpty()) edgePts.map { it.cloudBytes }.average().toFloat() / 1024f else 0f
                val cloudAvgKb = if (cloudPts.isNotEmpty()) cloudPts.map { it.cloudBytes }.average().toFloat() / 1024f else 0f
                val savings = if (cloudAvgKb > 0f) ((1f - edgeAvgKb / cloudAvgKb) * 100f).coerceAtLeast(0f) else 0f

                _uiState.update {
                    it.copy(
                        isBenchmarking = false,
                        summary = BenchmarkSummary(edgeAvgRtt, cloudAvgRtt, edgeAvgKb, cloudAvgKb, savings, points),
                        statusMessage = "Benchmark complete (${points.size} requests)."
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isBenchmarking = false,
                        statusMessage = "No tiers reachable. Start Docker backend and check URLs above."
                    )
                }
            }
        }
    }
}
