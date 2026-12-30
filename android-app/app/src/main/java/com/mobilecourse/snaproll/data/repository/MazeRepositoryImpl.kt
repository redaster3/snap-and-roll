package com.mobilecourse.snaproll.data.repository

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mobilecourse.snaproll.data.local.MazeDao
import com.mobilecourse.snaproll.data.local.MazeEntity
import com.mobilecourse.snaproll.data.local.PendingRunEntity
import com.mobilecourse.snaproll.data.local.StarterMazes
import com.mobilecourse.snaproll.data.remote.EndpointConfig
import com.mobilecourse.snaproll.data.remote.ExtractionResponseDto
import com.mobilecourse.snaproll.data.remote.GhostFrameDto
import com.mobilecourse.snaproll.data.remote.MazeCreateDto
import com.mobilecourse.snaproll.data.remote.MazeDto
import com.mobilecourse.snaproll.data.remote.MazeUpdateDto
import com.mobilecourse.snaproll.data.remote.RunCreateDto
import com.mobilecourse.snaproll.domain.model.ExtractionResult
import com.mobilecourse.snaproll.domain.model.GhostFrame
import com.mobilecourse.snaproll.domain.model.Maze
import com.mobilecourse.snaproll.domain.model.MazeGrid
import com.mobilecourse.snaproll.domain.model.MazeRunRecord
import com.mobilecourse.snaproll.domain.model.TierHealth
import com.mobilecourse.snaproll.domain.repository.AuthRepository
import com.mobilecourse.snaproll.domain.repository.MazeRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID

class MazeRepositoryImpl(
    private val mazeDao: MazeDao,
    private val endpointConfig: EndpointConfig,
    private val authRepository: AuthRepository
) : MazeRepository {

    private val gson = Gson()
    private val gridType = object : TypeToken<List<List<Int>>>() {}.type
    private val ghostType = object : TypeToken<List<GhostFrameDto>>() {}.type

    init {
        // Seed offline starter mazes on first launch if DB is empty
        CoroutineScope(Dispatchers.IO).launch {
            val existing = mazeDao.observeAll().firstOrNull()
            if (existing.isNullOrEmpty()) {
                mazeDao.upsertAll(StarterMazes.entities())
            }
        }
    }

    override fun observeLocalMazes(): Flow<List<Maze>> =
        mazeDao.observeAll().map { entities -> entities.map(::entityToDomain) }

    override suspend fun refreshNearby(lat: Double?, lon: Double?): Result<List<Maze>> = runCatching {
        val dtos = if (lat != null && lon != null) {
            endpointConfig.cloudApi().nearbyMazes(lat, lon)
        } else {
            endpointConfig.cloudApi().listMazes()
        }
        val entities = dtos.map { dtoToEntity(it) }
        mazeDao.upsertAll(entities)
        flushPendingRuns()
        dtos.map(::dtoToDomain)
    }

    override suspend fun createMaze(
        title: String,
        difficulty: String,
        grid: MazeGrid,
        lat: Double?,
        lon: Double?,
        weatherCondition: String,
        sourceMode: String,
        rawBytes: Int,
        forwardedBytes: Int
    ): Result<Maze> {
        val user = authRepository.currentUser.value
        val bearer = user?.token?.takeIf { it != "offline-token" }?.let { "Bearer $it" }

        if (bearer != null) {
            val remote = runCatching {
                endpointConfig.cloudApi().createMaze(
                    bearer,
                    MazeCreateDto(
                        title = title,
                        difficulty = difficulty,
                        gridRows = grid.rows,
                        gridCols = grid.cols,
                        grid = grid.cells,
                        startR = grid.startR,
                        startC = grid.startC,
                        goalR = grid.goalR,
                        goalC = grid.goalC,
                        latitude = lat,
                        longitude = lon,
                        weatherCondition = weatherCondition,
                        sourceMode = sourceMode,
                        rawBytes = rawBytes,
                        forwardedBytes = forwardedBytes
                    )
                )
            }.getOrNull()

            if (remote != null) {
                mazeDao.upsert(dtoToEntity(remote))
                return Result.success(dtoToDomain(remote))
            }
        }

        // Offline-first fallback: save locally to Room so the user never loses their scanned maze
        val localEntity = MazeEntity(
            id = "local-${UUID.randomUUID().toString().take(10)}",
            creatorId = user?.id ?: "local-user",
            creatorName = user?.displayName ?: "You (Offline)",
            title = title,
            difficulty = difficulty,
            gridRows = grid.rows,
            gridCols = grid.cols,
            gridJson = gson.toJson(grid.cells),
            startR = grid.startR,
            startC = grid.startC,
            goalR = grid.goalR,
            goalC = grid.goalC,
            latitude = lat,
            longitude = lon,
            weatherCondition = weatherCondition,
            sourceMode = sourceMode,
            rawBytes = rawBytes,
            forwardedBytes = forwardedBytes,
            isSynced = false,
            updatedAtMs = System.currentTimeMillis()
        )
        mazeDao.upsert(localEntity)
        return Result.success(entityToDomain(localEntity))
    }

    override suspend fun updateMaze(mazeId: String, title: String, difficulty: String): Result<Maze> = runCatching {
        val bearer = authRepository.currentUser.value?.token
            ?.takeIf { it != "offline-token" }
            ?.let { "Bearer $it" }

        if (bearer != null && !mazeId.startsWith("local-")) {
            val dto = endpointConfig.cloudApi().updateMaze(bearer, mazeId, MazeUpdateDto(title, difficulty))
            mazeDao.upsert(dtoToEntity(dto))
            dtoToDomain(dto)
        } else {
            val existing = mazeDao.getById(mazeId) ?: error("Maze not found locally")
            val updated = existing.copy(title = title, difficulty = difficulty, updatedAtMs = System.currentTimeMillis())
            mazeDao.upsert(updated)
            entityToDomain(updated)
        }
    }

    override suspend fun deleteMaze(mazeId: String): Result<Unit> = runCatching {
        val bearer = authRepository.currentUser.value?.token
            ?.takeIf { it != "offline-token" }
            ?.let { "Bearer $it" }

        if (bearer != null && !mazeId.startsWith("local-")) {
            runCatching { endpointConfig.cloudApi().deleteMaze(bearer, mazeId) }
        }
        mazeDao.deleteById(mazeId)
    }

    override suspend fun extractMazeOnEdge(
        imageBytes: ByteArray,
        title: String,
        lat: Double?,
        lon: Double?
    ): Result<ExtractionResult> = runCatching {
        val filePart = MultipartBody.Part.createFormData(
            "file",
            "maze.jpg",
            imageBytes.toRequestBody("image/jpeg".toMediaType())
        )
        val textType = "text/plain".toMediaType()
        val t0 = System.nanoTime()
        val res = endpointConfig.edgeApi().extractMazeEdge(
            file = filePart,
            gridSize = "24".toRequestBody(textType),
            forwardToCloud = "true".toRequestBody(textType),
            title = title.toRequestBody(textType),
            latitude = lat?.toString()?.toRequestBody(textType),
            longitude = lon?.toString()?.toRequestBody(textType)
        )
        val rttMs = (System.nanoTime() - t0) / 1_000_000f
        res.toDomain(rttMs)
    }

    override suspend fun extractMazeOnCloud(imageBytes: ByteArray): Result<ExtractionResult> = runCatching {
        val filePart = MultipartBody.Part.createFormData(
            "file",
            "maze.jpg",
            imageBytes.toRequestBody("image/jpeg".toMediaType())
        )
        val textType = "text/plain".toMediaType()
        val t0 = System.nanoTime()
        val res = endpointConfig.cloudApi().extractMazeCloud(
            file = filePart,
            gridSize = "24".toRequestBody(textType)
        )
        val rttMs = (System.nanoTime() - t0) / 1_000_000f
        res.toDomain(rttMs)
    }

    override suspend fun submitRun(
        mazeId: String,
        durationMs: Int,
        collisions: Int,
        weatherCondition: String,
        ghostFrames: List<GhostFrame>
    ): Result<Unit> = runCatching {
        val bearer = authRepository.currentUser.value?.token
            ?.takeIf { it != "offline-token" }
            ?.let { "Bearer $it" }
        val dtoFrames = ghostFrames.take(240).map { GhostFrameDto(it.tMs, it.x, it.y) }
        val sent = runCatching {
            endpointConfig.cloudApi().submitRun(
                bearer = bearer,
                mazeId = mazeId,
                body = RunCreateDto(durationMs, collisions, weatherCondition, dtoFrames)
            )
        }.isSuccess
        if (!sent) {
            mazeDao.insertPendingRun(
                PendingRunEntity(
                    mazeId = mazeId,
                    durationMs = durationMs,
                    collisions = collisions,
                    weatherCondition = weatherCondition,
                    ghostFramesJson = gson.toJson(dtoFrames),
                    createdAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    private suspend fun flushPendingRuns() {
        val pending = mazeDao.getPendingRuns()
        val bearer = authRepository.currentUser.value?.token
            ?.takeIf { it != "offline-token" }
            ?.let { "Bearer $it" }
        for (item in pending) {
            val frames: List<GhostFrameDto> = runCatching {
                gson.fromJson<List<GhostFrameDto>>(item.ghostFramesJson, ghostType)
            }.getOrDefault(emptyList())
            val ok = runCatching {
                endpointConfig.cloudApi().submitRun(
                    bearer,
                    item.mazeId,
                    RunCreateDto(item.durationMs, item.collisions, item.weatherCondition, frames)
                )
            }.isSuccess
            if (ok) mazeDao.deletePendingRun(item.localId)
        }
    }

    override suspend fun getLeaderboard(mazeId: String): Result<List<MazeRunRecord>> = runCatching {
        endpointConfig.cloudApi().getLeaderboard(mazeId).map { dto ->
            MazeRunRecord(
                id = dto.id,
                mazeId = dto.mazeId,
                playerName = dto.playerName,
                durationMs = dto.durationMs,
                collisions = dto.collisions,
                weatherModifier = dto.weatherModifier,
                ghostFrames = dto.ghostFrames.map { GhostFrame(it.tMs, it.x, it.y) }
            )
        }
    }

    override suspend fun checkEdgeHealth(): TierHealth {
        val t0 = System.nanoTime()
        return runCatching {
            val dto = endpointConfig.edgeApi().health()
            val rtt = (System.nanoTime() - t0) / 1_000_000f
            val saved = dto.bandwidthReductionPct ?: 0f
            TierHealth(true, rtt, "OK • ${dto.totalFramesProcessed ?: 0} frames • ${saved.toInt()}% WAN saved")
        }.getOrElse {
            TierHealth(false, 999f, it.message ?: "Unreachable")
        }
    }

    override suspend fun checkCloudHealth(): TierHealth {
        val t0 = System.nanoTime()
        return runCatching {
            endpointConfig.cloudApi().health()
            val rtt = (System.nanoTime() - t0) / 1_000_000f
            TierHealth(true, rtt, "OK • Tier 3 Cloud API")
        }.getOrElse {
            TierHealth(false, 999f, it.message ?: "Unreachable")
        }
    }

    private fun ExtractionResponseDto.toDomain(rttMs: Float) = ExtractionResult(
        grid = MazeGrid(gridRows, gridCols, grid, startR, startC, goalR, goalC),
        solvable = solvable,
        carvedPath = carvedPath,
        deskewed = deskewed,
        executedTier = tier,
        preprocessingMs = preprocessingMs,
        inferenceMs = inferenceMs,
        totalServerMs = totalServerMs,
        totalRttMs = rttMs,
        rawBytes = rawBytes,
        cloudForwardedBytes = forwardedBytes,
        wallRatio = wallRatio
    )

    private fun dtoToEntity(dto: MazeDto) = MazeEntity(
        id = dto.id,
        creatorId = dto.creatorId,
        creatorName = dto.creatorName,
        title = dto.title,
        difficulty = dto.difficulty,
        gridRows = dto.gridRows,
        gridCols = dto.gridCols,
        gridJson = gson.toJson(dto.grid),
        startR = dto.startR,
        startC = dto.startC,
        goalR = dto.goalR,
        goalC = dto.goalC,
        latitude = dto.latitude,
        longitude = dto.longitude,
        weatherCondition = dto.weatherCondition,
        sourceMode = dto.sourceMode,
        rawBytes = dto.rawBytes,
        forwardedBytes = dto.forwardedBytes,
        isSynced = true,
        updatedAtMs = System.currentTimeMillis()
    )

    private fun dtoToDomain(dto: MazeDto) = Maze(
        id = dto.id,
        creatorId = dto.creatorId,
        creatorName = dto.creatorName,
        title = dto.title,
        difficulty = dto.difficulty,
        grid = MazeGrid(dto.gridRows, dto.gridCols, dto.grid, dto.startR, dto.startC, dto.goalR, dto.goalC),
        latitude = dto.latitude,
        longitude = dto.longitude,
        distanceKm = dto.distanceKm,
        weatherCondition = dto.weatherCondition,
        sourceMode = dto.sourceMode,
        rawBytes = dto.rawBytes,
        forwardedBytes = dto.forwardedBytes,
        isSynced = true
    )

    private fun entityToDomain(entity: MazeEntity): Maze {
        val cells: List<List<Int>> = runCatching {
            gson.fromJson<List<List<Int>>>(entity.gridJson, gridType)
        }.getOrDefault(emptyList())
        return Maze(
            id = entity.id,
            creatorId = entity.creatorId,
            creatorName = entity.creatorName,
            title = entity.title,
            difficulty = entity.difficulty,
            grid = MazeGrid(entity.gridRows, entity.gridCols, cells, entity.startR, entity.startC, entity.goalR, entity.goalC),
            latitude = entity.latitude,
            longitude = entity.longitude,
            weatherCondition = entity.weatherCondition,
            sourceMode = entity.sourceMode,
            rawBytes = entity.rawBytes,
            forwardedBytes = entity.forwardedBytes,
            isSynced = entity.isSynced
        )
    }
}
