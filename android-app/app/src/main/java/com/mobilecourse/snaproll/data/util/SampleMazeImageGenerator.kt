package com.mobilecourse.snaproll.data.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import java.io.ByteArrayOutputStream
import kotlin.random.Random

/**
 * Generates a realistic synthetic "paper maze photo" JPEG at 480p / 720p / 1080p.
 * Lets users test both Tier 2 Edge & Tier 3 Cloud OpenCV endpoints directly from an emulator!
 */
object SampleMazeImageGenerator {
    fun generateJpeg(resolution: String = "720p", seed: Int = (System.currentTimeMillis() % 10000).toInt()): ByteArray {
        val (w, h) = when (resolution) {
            "480p" -> 640 to 480
            "1080p" -> 1920 to 1080
            else -> 1280 to 720
        }
        val n = 24
        val grid = generateGrid(n, seed)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(238, 240, 242))

        val side = minOf(w, h) - (minOf(w, h) * 0.12f).toInt()
        val cell = (side / n).coerceAtLeast(4)
        val boardPx = cell * n
        val ox = (w - boardPx) / 2f
        val oy = (h - boardPx) / 2f

        val wallPaint = Paint().apply {
            color = Color.rgb(24, 24, 28)
            style = Paint.Style.FILL
        }
        for (r in 0 until n) {
            for (c in 0 until n) {
                if (grid[r][c] == 1) {
                    canvas.drawRect(
                        ox + c * cell,
                        oy + r * cell,
                        ox + (c + 1) * cell,
                        oy + (r + 1) * cell,
                        wallPaint
                    )
                }
            }
        }

        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    private fun generateGrid(n: Int, seed: Int): Array<IntArray> {
        val rng = Random(seed)
        val g = Array(n) { IntArray(n) { 1 } }
        val stack = ArrayDeque<Pair<Int, Int>>()
        g[1][1] = 0
        stack.addLast(1 to 1)
        val dirs = listOf(-2 to 0, 2 to 0, 0 to -2, 0 to 2)
        while (stack.isNotEmpty()) {
            val (r, c) = stack.last()
            val neighbors = dirs.mapNotNull { (dr, dc) ->
                val nr = r + dr
                val nc = c + dc
                if (nr in 1 until n - 1 && nc in 1 until n - 1 && g[nr][nc] == 1) {
                    Triple(nr, nc, (r + dr / 2) to (c + dc / 2))
                } else null
            }
            if (neighbors.isNotEmpty()) {
                val (nr, nc, mid) = neighbors[rng.nextInt(neighbors.size)]
                g[mid.first][mid.second] = 0
                g[nr][nc] = 0
                stack.addLast(nr to nc)
            } else {
                stack.removeLast()
            }
        }
        g[1][1] = 0
        g[n - 2][n - 2] = 0
        g[n - 2][n - 3] = 0
        return g
    }
}
