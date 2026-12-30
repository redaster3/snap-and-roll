package com.mobilecourse.snaproll.presentation.screens.explore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mobilecourse.snaproll.di.AppContainer
import com.mobilecourse.snaproll.domain.model.GpsLocation
import com.mobilecourse.snaproll.domain.model.Maze
import com.mobilecourse.snaproll.domain.model.WeatherModifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ExploreUiState(
    val mazes: List<Maze> = emptyList(),
    val location: GpsLocation = GpsLocation(45.4781, 9.2275, isMockFallback = true),
    val weather: WeatherModifier = WeatherModifier(),
    val headingDeg: Float = 0f,
    val isRefreshing: Boolean = false,
    val statusMessage: String? = null
)

class ExploreViewModel(private val container: AppContainer) : ViewModel() {
    private val _uiState = MutableStateFlow(ExploreUiState())
    val uiState: StateFlow<ExploreUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            container.manageMazeCrudUseCase.observeAll().collect { list ->
                _uiState.update { it.copy(mazes = list) }
            }
        }
        viewModelScope.launch {
            container.sensorRepository.observeOrientation().collect { reading ->
                _uiState.update { it.copy(headingDeg = reading.azimuthDeg) }
            }
        }
        refreshEnvironmentAndMazes()
    }

    fun refreshEnvironmentAndMazes() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, statusMessage = null) }
            val loc = container.locationWeatherRepository.getCurrentLocation()
            val weather = container.locationWeatherRepository.getWeather(loc.latitude, loc.longitude)
            val syncResult = container.manageMazeCrudUseCase.refresh(loc.latitude, loc.longitude)
            _uiState.update {
                it.copy(
                    location = loc,
                    weather = weather,
                    isRefreshing = false,
                    statusMessage = if (syncResult.isSuccess) {
                        "Synced ${syncResult.getOrNull()?.size ?: 0} nearby mazes"
                    } else {
                        "Offline mode — showing cached Room DB mazes"
                    }
                )
            }
        }
    }

    fun updateMaze(mazeId: String, title: String, difficulty: String) {
        viewModelScope.launch {
            val res = container.manageMazeCrudUseCase.update(mazeId, title, difficulty)
            _uiState.update {
                it.copy(statusMessage = if (res.isSuccess) "Maze updated" else "Update failed: ${res.exceptionOrNull()?.message}")
            }
        }
    }

    fun deleteMaze(mazeId: String) {
        viewModelScope.launch {
            val res = container.manageMazeCrudUseCase.delete(mazeId)
            _uiState.update {
                it.copy(statusMessage = if (res.isSuccess) "Maze deleted" else "Delete failed: ${res.exceptionOrNull()?.message}")
            }
        }
    }

    fun bearingInfoFor(maze: Maze) = if (maze.latitude != null && maze.longitude != null) {
        val state = _uiState.value
        container.computeBearingToMazeUseCase(
            userLat = state.location.latitude,
            userLon = state.location.longitude,
            userHeadingDeg = state.headingDeg,
            targetLat = maze.latitude,
            targetLon = maze.longitude
        )
    } else null
}
