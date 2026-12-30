package com.mobilecourse.snaproll.domain.usecase

import com.mobilecourse.snaproll.domain.model.ExtractionResult
import com.mobilecourse.snaproll.domain.model.OffloadMode
import com.mobilecourse.snaproll.domain.repository.MazeRepository

class ExtractMazeFromPhotoUseCase(
    private val mazeRepository: MazeRepository,
    private val selectOffloadTier: SelectOffloadTierUseCase
) {
    suspend operator fun invoke(
        imageBytes: ByteArray,
        mode: OffloadMode,
        title: String,
        lat: Double?,
        lon: Double?
    ): Result<ExtractionResult> {
        return when (mode) {
            OffloadMode.EDGE_3_TIER -> {
                mazeRepository.extractMazeOnEdge(imageBytes, title, lat, lon)
            }
            OffloadMode.CLOUD_2_TIER -> {
                mazeRepository.extractMazeOnCloud(imageBytes)
            }
            OffloadMode.SMART_AUTO -> {
                val edgeHealth = mazeRepository.checkEdgeHealth()
                val cloudHealth = mazeRepository.checkCloudHealth()
                val decision = selectOffloadTier(
                    payloadBytes = imageBytes.size,
                    edgeReachable = edgeHealth.reachable,
                    cloudReachable = cloudHealth.reachable,
                    edgeRttMs = edgeHealth.rttMs.coerceAtLeast(2f),
                    cloudRttMs = cloudHealth.rttMs.coerceAtLeast(20f)
                )
                if (decision.target == SelectOffloadTierUseCase.TargetTier.EDGE) {
                    mazeRepository.extractMazeOnEdge(imageBytes, title, lat, lon)
                        .recoverCatching {
                            mazeRepository.extractMazeOnCloud(imageBytes).getOrThrow()
                        }
                } else {
                    mazeRepository.extractMazeOnCloud(imageBytes)
                        .recoverCatching {
                            mazeRepository.extractMazeOnEdge(imageBytes, title, lat, lon).getOrThrow()
                        }
                }
            }
        }
    }
}
