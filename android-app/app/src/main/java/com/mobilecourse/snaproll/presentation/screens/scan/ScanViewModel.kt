package com.mobilecourse.snaproll.presentation.screens.scan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mobilecourse.snaproll.data.util.SampleMazeImageGenerator
import com.mobilecourse.snaproll.di.AppContainer
import com.mobilecourse.snaproll.domain.model.ExtractionResult
import com.mobilecourse.snaproll.domain.model.Maze
import com.mobilecourse.snaproll.domain.model.OffloadMode
import com.mobilecourse.snaproll.domain.model.OrientationReading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ScanUiState(
    val title: String = "My Scanned Maze",
    val difficulty: String = "MEDIUM",
    val resolution: String = "720p",
    val offloadMode: OffloadMode = OffloadMode.SMART_AUTO,
    val orientation: OrientationReading = OrientationReading(),
    val isProcessing: Boolean = false,
    val extraction: ExtractionResult? = null,
    val error: String? = null,
    val savedMessage: String? = null
)

class ScanViewModel(private val container: AppContainer) : ViewModel() {
    private val _uiState = MutableStateFlow(ScanUiState())
    val uiState: StateFlow<ScanUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            container.sensorRepository.observeOrientation().collect { reading ->
                _uiState.update { it.copy(orientation = reading) }
            }
        }
    }

    fun setTitle(value: String) = _uiState.update { it.copy(title = value) }
    fun setDifficulty(value: String) = _uiState.update { it.copy(difficulty = value) }
    fun setResolution(value: String) = _uiState.update { it.copy(resolution = value) }
    fun setOffloadMode(mode: OffloadMode) = _uiState.update { it.copy(offloadMode = mode) }

    fun processImageBytes(bytes: ByteArray) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, error = null, savedMessage = null) }
            val loc = container.locationWeatherRepository.getCurrentLocation()
            val current = _uiState.value
            val result = container.extractMazeFromPhotoUseCase(
                imageBytes = bytes,
                mode = current.offloadMode,
                title = current.title.ifBlank { "Scanned Maze" },
                lat = loc.latitude,
                lon = loc.longitude
            )
            _uiState.update {
                if (result.isSuccess) {
                    it.copy(isProcessing = false, extraction = result.getOrNull(), error = null)
                } else {
                    it.copy(
                        isProcessing = false,
                        error = "Extraction failed: ${result.exceptionOrNull()?.message}. Check Edge/Cloud URLs in Lab tab."
                    )
                }
            }
        }
    }

    fun generateAndProcessSamplePhoto() {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, error = null, savedMessage = null) }
            val res = _uiState.value.resolution
            val jpegBytes = withContext(Dispatchers.Default) {
                SampleMazeImageGenerator.generateJpeg(res)
            }
            processImageBytes(jpegBytes)
        }
    }

    fun saveAndPlay(onSaved: (Maze) -> Unit) {
        val ext = _uiState.value.extraction ?: return
        viewModelScope.launch {
            val loc = container.locationWeatherRepository.getCurrentLocation()
            val weather = container.locationWeatherRepository.getWeather(loc.latitude, loc.longitude)
            val saved = container.manageMazeCrudUseCase.create(
                title = _uiState.value.title.ifBlank { "Scanned Maze" },
                difficulty = _uiState.value.difficulty,
                grid = ext.grid,
                lat = loc.latitude,
                lon = loc.longitude,
                weatherCondition = weather.condition,
                sourceMode = ext.executedTier,
                rawBytes = ext.rawBytes,
                forwardedBytes = ext.cloudForwardedBytes
            )
            if (saved.isSuccess) {
                val maze = saved.getOrThrow()
                _uiState.update { it.copy(savedMessage = "Saved '${maze.title}'!") }
                onSaved(maze)
            } else {
                _uiState.update { it.copy(error = "Save failed: ${saved.exceptionOrNull()?.message}") }
            }
        }
    }
}
