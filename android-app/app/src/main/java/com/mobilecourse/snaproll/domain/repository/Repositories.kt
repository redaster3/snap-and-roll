package com.mobilecourse.snaproll.domain.repository

import com.mobilecourse.snaproll.domain.model.ExtractionResult
import com.mobilecourse.snaproll.domain.model.GhostFrame
import com.mobilecourse.snaproll.domain.model.GpsLocation
import com.mobilecourse.snaproll.domain.model.Maze
import com.mobilecourse.snaproll.domain.model.MazeGrid
import com.mobilecourse.snaproll.domain.model.MazeRunRecord
import com.mobilecourse.snaproll.domain.model.OpponentState
import com.mobilecourse.snaproll.domain.model.OrientationReading
import com.mobilecourse.snaproll.domain.model.TierHealth
import com.mobilecourse.snaproll.domain.model.UserProfile
import com.mobilecourse.snaproll.domain.model.WeatherModifier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface AuthRepository {
    val currentUser: StateFlow<UserProfile?>
    suspend fun register(email: String, displayName: String, password: String): Result<UserProfile>
    suspend fun login(email: String, password: String): Result<UserProfile>
    suspend fun signInAsGuest(displayName: String = "Guest Racer"): Result<UserProfile>
    fun logout()
}

interface MazeRepository {
    fun observeLocalMazes(): Flow<List<Maze>>
    suspend fun refreshNearby(lat: Double?, lon: Double?): Result<List<Maze>>
    suspend fun createMaze(
        title: String,
        difficulty: String,
        grid: MazeGrid,
        lat: Double?,
        lon: Double?,
        weatherCondition: String,
        sourceMode: String,
        rawBytes: Int,
        forwardedBytes: Int
    ): Result<Maze>
    suspend fun updateMaze(mazeId: String, title: String, difficulty: String): Result<Maze>
    suspend fun deleteMaze(mazeId: String): Result<Unit>
    suspend fun extractMazeOnEdge(
        imageBytes: ByteArray,
        title: String,
        lat: Double?,
        lon: Double?
    ): Result<ExtractionResult>
    suspend fun extractMazeOnCloud(imageBytes: ByteArray): Result<ExtractionResult>
    suspend fun submitRun(
        mazeId: String,
        durationMs: Int,
        collisions: Int,
        weatherCondition: String,
        ghostFrames: List<GhostFrame>
    ): Result<Unit>
    suspend fun getLeaderboard(mazeId: String): Result<List<MazeRunRecord>>
    suspend fun checkEdgeHealth(): TierHealth
    suspend fun checkCloudHealth(): TierHealth
}

interface SensorRepository {
    fun observeOrientation(): Flow<OrientationReading>
}

interface LocationWeatherRepository {
    suspend fun getCurrentLocation(): GpsLocation
    suspend fun getWeather(lat: Double, lon: Double): WeatherModifier
}

interface MultiplayerRepository {
    fun joinRoom(mazeId: String, playerId: String, displayName: String): Flow<Map<String, OpponentState>>
    fun sendPosition(x: Float, y: Float, finishedMs: Int? = null)
    fun leaveRoom()
}
