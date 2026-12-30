package com.mobilecourse.snaproll.domain

import com.mobilecourse.snaproll.domain.model.MazeGrid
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
}
