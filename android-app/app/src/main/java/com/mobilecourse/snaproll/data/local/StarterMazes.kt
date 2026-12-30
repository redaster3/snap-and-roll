package com.mobilecourse.snaproll.data.local

import com.google.gson.Gson

/** Bundled starter mazes so the app is immediately playable offline on first launch. */
object StarterMazes {
    private val gson = Gson()

    private fun buildGrid(pattern: String): List<List<Int>> {
        val n = 24
        val g = MutableList(n) { MutableList(n) { 0 } }
        for (i in 0 until n) {
            g[0][i] = 1; g[n - 1][i] = 1; g[i][0] = 1; g[i][n - 1] = 1
        }
        when (pattern) {
            "classic" -> {
                for (c in 1..18) g[4][c] = 1
                for (c in 5..22) g[8][c] = 1
                for (c in 1..17) g[12][c] = 1
                for (c in 6..22) g[16][c] = 1
                for (c in 1..18) g[20][c] = 1
            }
            "spiral" -> {
                for (r in 3..20) g[r][4] = 1
                g[18][4] = 0
                for (c in 4..19) g[3][c] = 1
                g[3][6] = 0
                for (r in 6..19) g[r][19] = 1
                g[18][19] = 0
                for (c in 8..18) g[19][c] = 1
                g[19][14] = 0
                for (r in 8..15) g[r][10] = 1
                for (c in 10..15) g[8][c] = 1
            }
            else -> {
                val coords = listOf(4, 8, 12, 16, 20)
                for (r in coords) {
                    for (c in coords) {
                        g[r][c] = 1
                        if (c + 1 < n - 1) g[r][c + 1] = 1
                        if (r + 1 < n - 1 && (r + c) % 8 == 0) g[r + 1][c] = 1
                    }
                }
            }
        }
        g[1][1] = 0
        g[n - 2][n - 2] = 0
        return g
    }

    fun entities(): List<MazeEntity> {
        val now = System.currentTimeMillis()
        return listOf(
            MazeEntity(
                id = "seed-maze-classic",
                creatorId = "seed-system",
                creatorName = "Snap & Roll Lab",
                title = "Campus Quad Run",
                difficulty = "EASY",
                gridRows = 24,
                gridCols = 24,
                gridJson = gson.toJson(buildGrid("classic")),
                startR = 1,
                startC = 1,
                goalR = 22,
                goalC = 22,
                latitude = 45.4781,
                longitude = 9.2275,
                weatherCondition = "CLEAR",
                sourceMode = "SEED",
                rawBytes = 0,
                forwardedBytes = 0,
                isSynced = true,
                updatedAtMs = now
            ),
            MazeEntity(
                id = "seed-maze-spiral",
                creatorId = "seed-system",
                creatorName = "Snap & Roll Lab",
                title = "Engineering Spiral",
                difficulty = "MEDIUM",
                gridRows = 24,
                gridCols = 24,
                gridJson = gson.toJson(buildGrid("spiral")),
                startR = 1,
                startC = 1,
                goalR = 22,
                goalC = 22,
                latitude = 45.4795,
                longitude = 9.2312,
                weatherCondition = "RAIN",
                sourceMode = "SEED",
                rawBytes = 0,
                forwardedBytes = 0,
                isSynced = true,
                updatedAtMs = now - 1000
            ),
            MazeEntity(
                id = "seed-maze-pillars",
                creatorId = "seed-system",
                creatorName = "Snap & Roll Lab",
                title = "Clocktower Pillars",
                difficulty = "HARD",
                gridRows = 24,
                gridCols = 24,
                gridJson = gson.toJson(buildGrid("pillars")),
                startR = 1,
                startC = 1,
                goalR = 22,
                goalC = 22,
                latitude = 45.4760,
                longitude = 9.2248,
                weatherCondition = "WIND",
                sourceMode = "SEED",
                rawBytes = 0,
                forwardedBytes = 0,
                isSynced = true,
                updatedAtMs = now - 2000
            )
        )
    }
}
