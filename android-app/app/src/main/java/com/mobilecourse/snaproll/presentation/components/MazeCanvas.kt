package com.mobilecourse.snaproll.presentation.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.mobilecourse.snaproll.domain.model.BallState
import com.mobilecourse.snaproll.domain.model.GhostFrame
import com.mobilecourse.snaproll.domain.model.MazeGrid
import com.mobilecourse.snaproll.domain.model.OpponentState
import com.mobilecourse.snaproll.domain.model.WeatherModifier
import com.mobilecourse.snaproll.domain.usecase.StepBallPhysicsUseCase
import kotlin.math.min

/**
 * Custom 2D Graphics Maze Renderer implementing the explicit Change-of-Basis Matrix
 * from normalized Device Reference Frame (DRF: [-1, 1] x [-1, 1], RHS)
 * to Screen Reference Frame (SRF: [0, X_MAX] x [0, Y_MAX], LHS)
 * as taught in Lecture 16_2DGRAPHICS.pdf (Slides 10-11):
 *
 *   [ x' ]   [ X_MAX/2     0      X_MAX/2 ] [ x ]
 *   [ y' ] = [    0    -Y_MAX/2   Y_MAX/2 ] [ y ]
 *   [ 1  ]   [    0        0         1    ] [ 1 ]
 */
fun drfToSrf(xDrf: Float, yDrf: Float, widthPx: Float, heightPx: Float): Offset {
    val xPrime = (widthPx / 2f) * xDrf + (widthPx / 2f)
    val yPrime = (-heightPx / 2f) * yDrf + (heightPx / 2f)
    return Offset(xPrime, yPrime)
}

@Composable
fun MazeCanvas(
    grid: MazeGrid,
    ball: BallState? = null,
    weather: WeatherModifier? = null,
    ghostPos: GhostFrame? = null,
    opponents: Map<String, OpponentState> = emptyMap(),
    modifier: Modifier = Modifier,
    pitchDeg: Float = 0f,
    rollDeg: Float = 0f,
    showInclinometer: Boolean = false
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(16.dp))
            .background(
                when (weather?.condition) {
                    "RAIN" -> Color(0xFF0C2233)
                    "SNOW" -> Color(0xFF172538)
                    "NIGHT" -> Color(0xFF050814)
                    "WIND" -> Color(0xFF152230)
                    else -> Color(0xFF132032)
                }
            )
    ) {
        val w = size.width
        val h = size.height
        val cellW = w / grid.cols
        val cellH = h / grid.rows

        // Subtle grid floor lines
        val floorLineColor = Color.White.copy(alpha = 0.04f)
        for (r in 0..grid.rows) {
            drawLine(floorLineColor, Offset(0f, r * cellH), Offset(w, r * cellH), strokeWidth = 1f)
        }
        for (c in 0..grid.cols) {
            drawLine(floorLineColor, Offset(c * cellW, 0f), Offset(c * cellW, h), strokeWidth = 1f)
        }

        // Draw walls
        val wallColor = when (weather?.condition) {
            "SNOW" -> Color(0xFF93C5FD)
            "RAIN" -> Color(0xFF38BDF8)
            else -> Color(0xFF475569)
        }
        val wallHighlight = Color.White.copy(alpha = 0.14f)
        for (r in 0 until grid.rows) {
            val row = grid.cells.getOrNull(r) ?: continue
            for (c in 0 until grid.cols) {
                if (row.getOrElse(c) { 0 } == 1) {
                    val left = c * cellW
                    val top = r * cellH
                    drawRoundRect(
                        color = wallColor,
                        topLeft = Offset(left + 0.5f, top + 0.5f),
                        size = Size(cellW - 1f, cellH - 1f),
                        cornerRadius = CornerRadius(3f, 3f)
                    )
                    drawLine(
                        color = wallHighlight,
                        start = Offset(left + 1f, top + 1.5f),
                        end = Offset(left + cellW - 1f, top + 1.5f),
                        strokeWidth = 1.5f
                    )
                }
            }
        }

        // Start pad
        val (sDrfX, sDrfY) = StepBallPhysicsUseCase.cellCenterDrf(grid.startR, grid.startC, grid.rows, grid.cols)
        val startCenter = drfToSrf(sDrfX, sDrfY, w, h)
        drawCircle(color = Color(0xFF38BDF8).copy(alpha = 0.35f), radius = min(cellW, cellH) * 0.45f, center = startCenter)

        // Goal portal
        val (gDrfX, gDrfY) = StepBallPhysicsUseCase.cellCenterDrf(grid.goalR, grid.goalC, grid.rows, grid.cols)
        val goalCenter = drfToSrf(gDrfX, gDrfY, w, h)
        val goalRadius = min(cellW, cellH) * 0.46f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF34D399), Color(0xFF059669).copy(alpha = 0.25f)),
                center = goalCenter,
                radius = goalRadius * 1.4f
            ),
            radius = goalRadius * 1.3f,
            center = goalCenter
        )
        drawCircle(
            color = Color(0xFFA7F3D0),
            radius = goalRadius * 0.6f,
            center = goalCenter,
            style = Stroke(width = 3f)
        )

        // Ghost replay ball (leaderboard best run)
        if (ghostPos != null) {
            val gPos = drfToSrf(ghostPos.x, ghostPos.y, w, h)
            drawCircle(
                color = Color(0xFFF59E0B).copy(alpha = 0.45f),
                radius = (ball?.radius ?: 0.032f) * (w / 2f),
                center = gPos
            )
            drawCircle(
                color = Color(0xFFFDE68A).copy(alpha = 0.7f),
                radius = (ball?.radius ?: 0.032f) * (w / 2f),
                center = gPos,
                style = Stroke(width = 2f)
            )
        }

        // Live Multiplayer Opponents (WebSocket)
        val opponentColors = listOf(Color(0xFFFB7185), Color(0xFF818CF8), Color(0xFFFBBF24))
        opponents.values.forEachIndexed { idx, op ->
            val opPos = drfToSrf(op.x, op.y, w, h)
            val radiusPx = (ball?.radius ?: 0.032f) * (w / 2f)
            val color = opponentColors[idx % opponentColors.size]
            drawCircle(color = color.copy(alpha = 0.85f), radius = radiusPx, center = opPos)
            drawCircle(color = Color.White, radius = radiusPx * 0.35f, center = Offset(opPos.x - radiusPx * 0.25f, opPos.y - radiusPx * 0.25f))
        }

        // Active player ball + velocity trail
        if (ball != null) {
            val radiusPx = ball.radius * (w / 2f)
            if (ball.trail.size >= 2) {
                val path = Path()
                ball.trail.forEachIndexed { idx, pt ->
                    val srf = drfToSrf(pt.x, pt.y, w, h)
                    if (idx == 0) path.moveTo(srf.x, srf.y) else path.lineTo(srf.x, srf.y)
                }
                drawPath(
                    path = path,
                    color = Color(0xFF10B981).copy(alpha = 0.45f),
                    style = Stroke(width = radiusPx * 0.75f, cap = StrokeCap.Round)
                )
            }

            val ballCenter = drfToSrf(ball.x, ball.y, w, h)
            // Soft shadow
            drawCircle(
                color = Color.Black.copy(alpha = 0.45f),
                radius = radiusPx * 1.05f,
                center = Offset(ballCenter.x + 2f, ballCenter.y + 3f)
            )
            // Metallic ball gradient
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFA7F3D0), Color(0xFF10B981), Color(0xFF047857)),
                    center = Offset(ballCenter.x - radiusPx * 0.3f, ballCenter.y - radiusPx * 0.3f),
                    radius = radiusPx * 1.4f
                ),
                radius = radiusPx,
                center = ballCenter
            )

            // Night flashlight overlay
            if (weather != null && weather.spotlightRadius > 0f) {
                val spotPx = weather.spotlightRadius * (w / 2f)
                drawRect(
                    brush = Brush.radialGradient(
                        0.0f to Color.Transparent,
                        0.58f to Color.Black.copy(alpha = 0.15f),
                        1.0f to Color.Black.copy(alpha = 0.92f),
                        center = ballCenter,
                        radius = spotPx
                    ),
                    size = size
                )
            }
        }

        // Weather overlays (Rain streaks / Wind arrow)
        if (weather?.condition == "RAIN") {
            drawRainOverlay(w, h)
        } else if (weather?.condition == "WIND") {
            drawWindArrow(w, h, weather.windAx, weather.windAy)
        }

        // Optional corner Inclinometer HUD (pitch & roll vector)
        if (showInclinometer) {
            val hudR = 40f
            val cx = w - hudR - 18f
            val cy = hudR + 18f
            drawCircle(Color.Black.copy(alpha = 0.52f), radius = hudR, center = Offset(cx, cy))
            drawCircle(Color.White.copy(alpha = 0.35f), radius = hudR, center = Offset(cx, cy), style = Stroke(2f))
            val vx = (rollDeg / 35f).coerceIn(-1f, 1f) * (hudR - 8f)
            val vy = (pitchDeg / 35f).coerceIn(-1f, 1f) * (hudR - 8f)
            drawLine(Color(0xFF38BDF8), Offset(cx, cy), Offset(cx + vx, cy + vy), strokeWidth = 4f, cap = StrokeCap.Round)
            drawCircle(Color(0xFF10B981), radius = 6f, center = Offset(cx + vx, cy + vy))
        }
    }
}

private fun DrawScope.drawRainOverlay(w: Float, h: Float) {
    val dropColor = Color(0xFF7DD3FC).copy(alpha = 0.25f)
    for (i in 0 until 18) {
        val x = ((i * 73) % w.toInt()).toFloat()
        val y = ((i * 131) % h.toInt()).toFloat()
        drawLine(dropColor, Offset(x, y), Offset(x - 10f, y + 26f), strokeWidth = 2f)
    }
}

private fun DrawScope.drawWindArrow(w: Float, h: Float, ax: Float, ay: Float) {
    val start = Offset(w * 0.14f, h * 0.14f)
    val end = Offset(start.x + ax * 220f, start.y - ay * 220f)
    drawLine(Color(0xFFFDE68A).copy(alpha = 0.85f), start, end, strokeWidth = 5f, cap = StrokeCap.Round)
    drawCircle(Color(0xFFF59E0B), radius = 6f, center = end)
}
