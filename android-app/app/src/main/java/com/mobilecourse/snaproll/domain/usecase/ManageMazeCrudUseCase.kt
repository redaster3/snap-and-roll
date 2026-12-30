package com.mobilecourse.snaproll.domain.usecase

import com.mobilecourse.snaproll.domain.model.Maze
import com.mobilecourse.snaproll.domain.model.MazeGrid
import com.mobilecourse.snaproll.domain.repository.MazeRepository
import kotlinx.coroutines.flow.Flow

class ManageMazeCrudUseCase(private val repository: MazeRepository) {
    fun observeAll(): Flow<List<Maze>> = repository.observeLocalMazes()

    suspend fun refresh(lat: Double?, lon: Double?): Result<List<Maze>> =
        repository.refreshNearby(lat, lon)

    suspend fun create(
        title: String,
        difficulty: String,
        grid: MazeGrid,
        lat: Double?,
        lon: Double?,
        weatherCondition: String,
        sourceMode: String,
        rawBytes: Int,
        forwardedBytes: Int
    ): Result<Maze> = repository.createMaze(
        title, difficulty, grid, lat, lon, weatherCondition, sourceMode, rawBytes, forwardedBytes
    )

    suspend fun update(mazeId: String, title: String, difficulty: String): Result<Maze> =
        repository.updateMaze(mazeId, title, difficulty)

    suspend fun delete(mazeId: String): Result<Unit> =
        repository.deleteMaze(mazeId)
}
