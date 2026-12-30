package com.mobilecourse.snaproll.domain.usecase

import com.mobilecourse.snaproll.domain.model.BallState
import com.mobilecourse.snaproll.domain.model.MazeGrid
import com.mobilecourse.snaproll.domain.model.Vec2
import com.mobilecourse.snaproll.domain.model.WeatherModifier
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Pure, testable 2D physics integrator operating in normalized DRF coordinates [-1, 1] x [-1, 1].
 * Positive roll tilts right (+X); positive pitch tilts down (-Y in RHS DRF).
 */
class StepBallPhysicsUseCase {

    data class StepOutput(
        val ball: BallState,
        val hitWall: Boolean,
        val reachedGoal: Boolean
    )

    fun initialBall(grid: MazeGrid): BallState {
        val (sx, sy) = cellCenterDrf(grid.startR, grid.startC, grid.rows, grid.cols)
        val cellSize = 2f / max(grid.rows, grid.cols)
        return BallState(
            x = sx,
            y = sy,
            vx = 0f,
            vy = 0f,
            radius = (cellSize * 0.34f).coerceIn(0.018f, 0.045f),
            collisions = 0,
            reachedGoal = false,
            trail = listOf(Vec2(sx, sy))
        )
    }

    operator fun invoke(
        current: BallState,
        grid: MazeGrid,
        pitchDeg: Float,
        rollDeg: Float,
        weather: WeatherModifier,
        dtSec: Float
    ): StepOutput {
        if (current.reachedGoal) return StepOutput(current, hitWall = false, reachedGoal = true)

        val clampedDt = dtSec.coerceIn(0.004f, 0.04f)
        val accelScale = 2.65f
        val normRoll = (rollDeg / 35f).coerceIn(-1f, 1f)
        val normPitch = (pitchDeg / 35f).coerceIn(-1f, 1f)

        val ax = normRoll * accelScale + weather.windAx
        val ay = -normPitch * accelScale + weather.windAy

        var vx = (current.vx + ax * clampedDt) * weather.friction
        var vy = (current.vy + ay * clampedDt) * weather.friction

        // Speed clamp to avoid tunneling through thin walls
        val maxSpeed = 1.65f
        val speed = hypot(vx, vy)
        if (speed > maxSpeed) {
            vx = (vx / speed) * maxSpeed
            vy = (vy / speed) * maxSpeed
        }

        var x = current.x + vx * clampedDt
        var y = current.y + vy * clampedDt
        val r = current.radius
        var hitWall = false
        val restitution = 0.38f

        // Arena outer bounds
        if (x - r < -1f) {
            x = -1f + r; vx = abs(vx) * restitution; hitWall = true
        } else if (x + r > 1f) {
            x = 1f - r; vx = -abs(vx) * restitution; hitWall = true
        }
        if (y - r < -1f) {
            y = -1f + r; vy = abs(vy) * restitution; hitWall = true
        } else if (y + r > 1f) {
            y = 1f - r; vy = -abs(vy) * restitution; hitWall = true
        }

        // Circle vs. Grid Wall AABB collision resolution
        val cellW = 2f / grid.cols
        val cellH = 2f / grid.rows

        val minC = floor((x - r + 1f) / cellW).toInt().coerceIn(0, grid.cols - 1)
        val maxC = ceil((x + r + 1f) / cellW).toInt().coerceIn(0, grid.cols - 1)
        val minR = floor((1f - (y + r)) / cellH).toInt().coerceIn(0, grid.rows - 1)
        val maxR = ceil((1f - (y - r)) / cellH).toInt().coerceIn(0, grid.rows - 1)

        for (row in minR..maxR) {
            val rowData = grid.cells.getOrNull(row) ?: continue
            for (col in minC..maxC) {
                if (rowData.getOrElse(col) { 0 } != 1) continue

                val left = -1f + col * cellW
                val right = left + cellW
                val top = 1f - row * cellH
                val bottom = top - cellH

                val closestX = x.coerceIn(left, right)
                val closestY = y.coerceIn(bottom, top)
                val dx = x - closestX
                val dy = y - closestY
                val distSq = dx * dx + dy * dy

                if (distSq < r * r) {
                    val dist = kotlin.math.sqrt(distSq)
                    if (dist > 0.0001f) {
                        val nx = dx / dist
                        val ny = dy / dist
                        val overlap = r - dist
                        x += nx * overlap
                        y += ny * overlap
                        val vn = vx * nx + vy * ny
                        if (vn < 0f) {
                            vx -= (1f + restitution) * vn * nx
                            vy -= (1f + restitution) * vn * ny
                            if (abs(vn) > 0.14f) hitWall = true
                        }
                    } else {
                        // Ball center embedded inside wall; push along minimal penetration axis
                        val penLeft = abs(x - left)
                        val penRight = abs(right - x)
                        val penTop = abs(top - y)
                        val penBottom = abs(y - bottom)
                        val minPen = min(min(penLeft, penRight), min(penTop, penBottom))
                        when (minPen) {
                            penLeft -> { x = left - r; vx = -abs(vx) * restitution }
                            penRight -> { x = right + r; vx = abs(vx) * restitution }
                            penTop -> { y = top + r; vy = abs(vy) * restitution }
                            else -> { y = bottom - r; vy = -abs(vy) * restitution }
                        }
                        hitWall = true
                    }
                }
            }
        }

        // Goal check
        val (gx, gy) = cellCenterDrf(grid.goalR, grid.goalC, grid.rows, grid.cols)
        val goalDist = hypot(x - gx, y - gy)
        val reachedGoal = goalDist <= max(cellW, cellH) * 0.55f

        val newTrail = if (current.trail.isEmpty() ||
            hypot(x - current.trail.last().x, y - current.trail.last().y) > 0.025f
        ) {
            (current.trail + Vec2(x, y)).takeLast(28)
        } else {
            current.trail
        }

        val updated = current.copy(
            x = x,
            y = y,
            vx = vx,
            vy = vy,
            collisions = current.collisions + if (hitWall) 1 else 0,
            reachedGoal = reachedGoal,
            trail = newTrail
        )
        return StepOutput(updated, hitWall, reachedGoal)
    }

    companion object {
        fun cellCenterDrf(row: Int, col: Int, rows: Int, cols: Int): Pair<Float, Float> {
            val cellW = 2f / cols
            val cellH = 2f / rows
            val x = -1f + (col + 0.5f) * cellW
            val y = 1f - (row + 0.5f) * cellH
            return x to y
        }
    }
}
