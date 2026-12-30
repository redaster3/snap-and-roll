package com.mobilecourse.snaproll.domain

import com.mobilecourse.snaproll.domain.model.BenchmarkSummary
import com.mobilecourse.snaproll.domain.model.ExtractionResult
import com.mobilecourse.snaproll.domain.model.MazeGrid
import com.mobilecourse.snaproll.domain.model.MobileResourceMetrics
import com.mobilecourse.snaproll.domain.model.WeatherModifier
import com.mobilecourse.snaproll.domain.usecase.ComputeBearingToMazeUseCase
import com.mobilecourse.snaproll.domain.usecase.SelectOffloadTierUseCase
import com.mobilecourse.snaproll.domain.usecase.StepBallPhysicsUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainUseCasesTest {

    @Test
    fun selectOffloadTier_prefersEdgeWhenCloudExceedsDeadline() {
        val useCase = SelectOffloadTierUseCase()
        val decision = useCase(
            payloadBytes = 400_000,
            edgeReachable = true,
            cloudReachable = true,
            edgeRttMs = 8f,
            cloudRttMs = 70f,
            deadlineMs = 120f
        )
        assertEquals(SelectOffloadTierUseCase.TargetTier.EDGE, decision.target)
    }

    @Test
    fun selectOffloadTier_fallsBackToCloudWhenEdgeUnreachable() {
        val useCase = SelectOffloadTierUseCase()
        val decision = useCase(
            payloadBytes = 200_000,
            edgeReachable = false,
            cloudReachable = true
        )
        assertEquals(SelectOffloadTierUseCase.TargetTier.CLOUD, decision.target)
    }

    @Test
    fun stepBallPhysics_movesRightOnPositiveRoll() {
        val rows = 8
        val cols = 8
        val cells = List(rows) { r ->
            List(cols) { c -> if (r == 0 || r == rows - 1 || c == 0 || c == cols - 1) 1 else 0 }
        }
        val grid = MazeGrid(rows, cols, cells, startR = 1, startC = 1, goalR = 6, goalC = 6)
        val physics = StepBallPhysicsUseCase()
        val initial = physics.initialBall(grid)
        val next = physics(initial, grid, pitchDeg = 0f, rollDeg = 20f, weather = WeatherModifier(), dtSec = 0.03f)
        assertTrue(next.ball.x > initial.x)
    }

    @Test
    fun computeBearing_northTargetReturnsZeroBearing() {
        val useCase = ComputeBearingToMazeUseCase()
        val info = useCase(
            userLat = 45.0,
            userLon = 9.0,
            userHeadingDeg = 0f,
            targetLat = 46.0,
            targetLon = 9.0
        )
        assertTrue(info.bearingDeg < 1f || info.bearingDeg > 359f)
        assertTrue(info.distanceKm > 100.0 && info.distanceKm < 120.0)
    }

    @Test
    fun extractionResult_andBenchmarkSummary_trackBandwidthAndResources() {
        val grid = MazeGrid(2, 2, listOf(listOf(0, 0), listOf(0, 0)), 0, 0, 1, 1)
        val ext = ExtractionResult(
            grid = grid,
            solvable = true,
            carvedPath = false,
            deskewed = false,
            executedTier = "EDGE",
            preprocessingMs = 2f,
            inferenceMs = 0.5f,
            totalServerMs = 2.5f,
            totalRttMs = 10f,
            rawBytes = 100_000,
            cloudForwardedBytes = 1_500,
            wallRatio = 0.4f
        )
        assertEquals(98.5f, ext.bandwidthSavingsPct, 0.01f)

        val edgeRes = MobileResourceMetrics(12L, 0.4f, 18.2f, 25.5f, "Radio/CPU model", 88)
        val cloudRes = MobileResourceMetrics(18L, 0.9f, 21.6f, 140.0f, "Radio/CPU model", 88)
        val summary = BenchmarkSummary(
            edgeAvgRttMs = 30f,
            cloudAvgRttMs = 150f,
            edgeAvgCloudKb = 1.4f,
            cloudAvgCloudKb = 100f,
            savingsPct = 98.6f,
            points = emptyList(),
            edgeResources = edgeRes,
            cloudResources = cloudRes
        )
        assertEquals(edgeRes, summary.edgeResources)
        assertEquals(cloudRes, summary.cloudResources)
        assertTrue(summary.cloudResources!!.energyMj > summary.edgeResources!!.energyMj)
    }
}
