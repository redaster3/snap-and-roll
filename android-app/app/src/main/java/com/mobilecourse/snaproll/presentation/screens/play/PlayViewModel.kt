package com.mobilecourse.snaproll.presentation.screens.play

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mobilecourse.snaproll.di.AppContainer
import com.mobilecourse.snaproll.domain.model.BallState
import com.mobilecourse.snaproll.domain.model.GhostFrame
import com.mobilecourse.snaproll.domain.model.Maze
import com.mobilecourse.snaproll.domain.model.MazeRunRecord
import com.mobilecourse.snaproll.domain.model.OpponentState
import com.mobilecourse.snaproll.domain.model.WeatherModifier
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlayUiState(
    val maze: Maze? = null,
    val ball: BallState = BallState(),
    val weather: WeatherModifier = WeatherModifier(),
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val useVirtualTilt: Boolean = false,
    val elapsedMs: Long = 0L,
    val isRunning: Boolean = false,
    val multiplayerEnabled: Boolean = false,
    val opponents: Map<String, OpponentState> = emptyMap(),
    val leaderboard: List<MazeRunRecord> = emptyList(),
    val ghostPos: GhostFrame? = null,
    val hitPulseCounter: Int = 0,
    val statusText: String = "Select a maze or start rolling!"
)

class PlayViewModel(private val container: AppContainer) : ViewModel() {
    private val _uiState = MutableStateFlow(PlayUiState())
    val uiState: StateFlow<PlayUiState> = _uiState.asStateFlow()

    private var physicsJob: Job? = null
    private var sensorJob: Job? = null
    private var multiplayerJob: Job? = null
    private var recordedGhost = mutableListOf<GhostFrame>()
    private var bestGhostReplay: List<GhostFrame> = emptyList()
    private var lastGhostSampleMs = 0L
    private var lastWsSendMs = 0L

    init {
        sensorJob = viewModelScope.launch {
            container.sensorRepository.observeOrientation().collect { reading ->
                if (!_uiState.value.useVirtualTilt) {
                    _uiState.update { it.copy(pitchDeg = reading.pitchDeg, rollDeg = reading.rollDeg) }
                }
            }
        }
        // Automatically load first available maze so the Play tab is immediately interactive
        viewModelScope.launch {
            container.manageMazeCrudUseCase.observeAll().collect { mazes ->
                if (_uiState.value.maze == null && mazes.isNotEmpty()) {
                    loadMaze(mazes.first(), _uiState.value.weather)
                }
            }
        }
    }

    fun loadMaze(maze: Maze, weather: WeatherModifier) {
        val startBall = container.stepBallPhysicsUseCase.initialBall(maze.grid)
        _uiState.update {
            it.copy(
                maze = maze,
                weather = weather,
                ball = startBall,
                elapsedMs = 0L,
                isRunning = true,
                ghostPos = null,
                statusText = "Tilt phone (or enable Slider) to reach the green goal!"
            )
        }
        recordedGhost.clear()
        lastGhostSampleMs = 0L
        fetchLeaderboard(maze.id)
        startPhysicsLoop()
        if (_uiState.value.multiplayerEnabled) {
            connectMultiplayer(maze.id)
        }
    }

    fun restart() {
        val maze = _uiState.value.maze ?: return
        loadMaze(maze, _uiState.value.weather)
    }

    fun toggleVirtualTilt(enabled: Boolean) {
        _uiState.update { it.copy(useVirtualTilt = enabled, pitchDeg = 0f, rollDeg = 0f) }
    }

    fun setVirtualTilt(pitchDeg: Float, rollDeg: Float) {
        _uiState.update { it.copy(pitchDeg = pitchDeg, rollDeg = rollDeg) }
    }

    fun setWeatherPreset(condition: String) {
        val preset = when (condition) {
            "RAIN" -> WeatherModifier("RAIN", "Wet slippery surface", 14f, 4f, friction = 0.992f)
            "WIND" -> WeatherModifier("WIND", "Cross-breeze pushing right", 18f, 9f, friction = 0.975f, windAx = 0.22f, windAy = 0.04f)
            "NIGHT" -> WeatherModifier("NIGHT", "Flashlight radius mode", 11f, 2f, friction = 0.975f, spotlightRadius = 0.44f)
            else -> WeatherModifier("CLEAR", "Standard friction", 21f, 2f, friction = 0.972f)
        }
        _uiState.update { it.copy(weather = preset) }
    }

    fun toggleMultiplayer() {
        val next = !_uiState.value.multiplayerEnabled
        _uiState.update { it.copy(multiplayerEnabled = next) }
        val maze = _uiState.value.maze
        if (next && maze != null) {
            connectMultiplayer(maze.id)
        } else {
            multiplayerJob?.cancel()
            container.multiplayerRepository.leaveRoom()
            _uiState.update { it.copy(opponents = emptyMap()) }
        }
    }

    private fun connectMultiplayer(mazeId: String) {
        multiplayerJob?.cancel()
        val user = container.authRepository.currentUser.value
        val pid = user?.id ?: "anon-${(1000..9999).random()}"
        val name = user?.displayName ?: "Racer"
        multiplayerJob = viewModelScope.launch {
            container.multiplayerRepository.joinRoom(mazeId, pid, name).collect { ops ->
                _uiState.update { it.copy(opponents = ops) }
            }
        }
    }

    private fun fetchLeaderboard(mazeId: String) {
        viewModelScope.launch {
            val res = container.mazeRepository.getLeaderboard(mazeId)
            val list = res.getOrDefault(emptyList())
            bestGhostReplay = list.firstOrNull()?.ghostFrames.orEmpty()
            _uiState.update { it.copy(leaderboard = list) }
        }
    }

    private fun startPhysicsLoop() {
        physicsJob?.cancel()
        physicsJob = viewModelScope.launch {
            var lastNs = System.nanoTime()
            while (isActive && _uiState.value.isRunning) {
                delay(16L) // ~60 FPS fixed-step update
                val nowNs = System.nanoTime()
                val dtSec = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0.008f, 0.035f)
                lastNs = nowNs

                val state = _uiState.value
                val maze = state.maze ?: continue
                val step = container.stepBallPhysicsUseCase(
                    current = state.ball,
                    grid = maze.grid,
                    pitchDeg = state.pitchDeg,
                    rollDeg = state.rollDeg,
                    weather = state.weather,
                    dtSec = dtSec
                )
                val newElapsed = state.elapsedMs + (dtSec * 1000f).toLong()

                // Record ghost frame every 120ms
                if (newElapsed - lastGhostSampleMs >= 120L) {
                    lastGhostSampleMs = newElapsed
                    if (recordedGhost.size < 240) {
                        recordedGhost.add(GhostFrame(newElapsed, step.ball.x, step.ball.y))
                    }
                }

                // Sample ghost replay frame from #1 leaderboard run
                val ghostNow = bestGhostReplay.lastOrNull { it.tMs <= newElapsed }

                // Broadcast live position via WebSocket at ~15 Hz
                if (state.multiplayerEnabled && newElapsed - lastWsSendMs >= 65L) {
                    lastWsSendMs = newElapsed
                    container.multiplayerRepository.sendPosition(
                        step.ball.x,
                        step.ball.y,
                        if (step.reachedGoal) newElapsed.toInt() else null
                    )
                }

                _uiState.update {
                    it.copy(
                        ball = step.ball,
                        elapsedMs = newElapsed,
                        ghostPos = ghostNow,
                        hitPulseCounter = it.hitPulseCounter + if (step.hitWall) 1 else 0,
                        isRunning = !step.reachedGoal,
                        statusText = if (step.reachedGoal) {
                            "GOAL! Finished in %.2f s (${step.ball.collisions} bumps)".format(newElapsed / 1000f)
                        } else it.statusText
                    )
                }

                if (step.reachedGoal) {
                    container.mazeRepository.submitRun(
                        mazeId = maze.id,
                        durationMs = newElapsed.toInt(),
                        collisions = step.ball.collisions,
                        weatherCondition = state.weather.condition,
                        ghostFrames = recordedGhost.toList()
                    )
                    fetchLeaderboard(maze.id)
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        physicsJob?.cancel()
        sensorJob?.cancel()
        multiplayerJob?.cancel()
        container.multiplayerRepository.leaveRoom()
    }
}
