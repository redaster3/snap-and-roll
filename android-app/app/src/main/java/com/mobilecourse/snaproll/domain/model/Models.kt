package com.mobilecourse.snaproll.domain.model

data class UserProfile(
    val id: String,
    val email: String,
    val displayName: String,
    val token: String
)

data class MazeGrid(
    val rows: Int,
    val cols: Int,
    val cells: List<List<Int>>,
    val startR: Int,
    val startC: Int,
    val goalR: Int,
    val goalC: Int
)

data class Maze(
    val id: String,
    val creatorId: String,
    val creatorName: String,
    val title: String,
    val difficulty: String,
    val grid: MazeGrid,
    val latitude: Double?,
    val longitude: Double?,
    val distanceKm: Double? = null,
    val weatherCondition: String = "CLEAR",
    val sourceMode: String = "SEED",
    val rawBytes: Int = 0,
    val forwardedBytes: Int = 0,
    val isSynced: Boolean = true
)

data class Vec2(val x: Float, val y: Float)

data class BallState(
    /** Normalized Device Reference Frame (DRF) position in [-1, 1] x [-1, 1]. */
    val x: Float = -0.84f,
    val y: Float = 0.84f,
    val vx: Float = 0f,
    val vy: Float = 0f,
    val radius: Float = 0.032f,
    val collisions: Int = 0,
    val reachedGoal: Boolean = false,
    val trail: List<Vec2> = emptyList()
)

data class OrientationReading(
    val azimuthDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val rotationMatrix: FloatArray = FloatArray(9).apply {
        this[0] = 1f; this[4] = 1f; this[8] = 1f
    }
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OrientationReading) return false
        return azimuthDeg == other.azimuthDeg &&
            pitchDeg == other.pitchDeg &&
            rollDeg == other.rollDeg &&
            rotationMatrix.contentEquals(other.rotationMatrix)
    }

    override fun hashCode(): Int {
        var result = azimuthDeg.hashCode()
        result = 31 * result + pitchDeg.hashCode()
        result = 31 * result + rollDeg.hashCode()
        result = 31 * result + rotationMatrix.contentHashCode()
        return result
    }
}

data class GpsLocation(
    val latitude: Double,
    val longitude: Double,
    val isMockFallback: Boolean = false
)

data class WeatherModifier(
    val condition: String = "CLEAR",
    val description: String = "Clear skies (standard physics)",
    val temperatureC: Float = 21f,
    val windSpeedMs: Float = 2.5f,
    val friction: Float = 0.972f,
    val windAx: Float = 0f,
    val windAy: Float = 0f,
    val spotlightRadius: Float = -1f,
    val source: String = "simulated"
)

enum class OffloadMode(val label: String) {
    EDGE_3_TIER("Edge 3-Tier"),
    CLOUD_2_TIER("Cloud 2-Tier"),
    SMART_AUTO("Smart Auto")
}

data class ExtractionResult(
    val grid: MazeGrid,
    val solvable: Boolean,
    val carvedPath: Boolean,
    val deskewed: Boolean,
    val executedTier: String,
    val preprocessingMs: Float,
    val inferenceMs: Float,
    val totalServerMs: Float,
    val totalRttMs: Float,
    val rawBytes: Int,
    val cloudForwardedBytes: Int,
    val wallRatio: Float
) {
    val bandwidthSavingsPct: Float
        get() = if (rawBytes > 0) ((1f - cloudForwardedBytes.toFloat() / rawBytes.toFloat()) * 100f).coerceAtLeast(0f) else 0f
}

data class GhostFrame(
    val tMs: Long,
    val x: Float,
    val y: Float
)

data class MazeRunRecord(
    val id: String,
    val mazeId: String,
    val playerName: String,
    val durationMs: Int,
    val collisions: Int,
    val weatherModifier: String,
    val ghostFrames: List<GhostFrame> = emptyList()
)

data class OpponentState(
    val playerId: String,
    val displayName: String,
    val x: Float,
    val y: Float,
    val finishedMs: Int? = null
)

data class TierHealth(
    val reachable: Boolean,
    val rttMs: Float,
    val details: String
)

data class BenchmarkPoint(
    val tier: String,
    val resolution: String,
    val totalRttMs: Float,
    val inferenceMs: Float,
    val rawBytes: Int,
    val cloudBytes: Int
)

data class MobileResourceMetrics(
    val cpuTimeMs: Long,
    val heapDeltaMb: Float,
    val peakHeapMb: Float,
    val energyMj: Float,
    val energySource: String,
    val batteryPct: Int
)

data class BenchmarkSummary(
    val edgeAvgRttMs: Float,
    val cloudAvgRttMs: Float,
    val edgeAvgCloudKb: Float,
    val cloudAvgCloudKb: Float,
    val savingsPct: Float,
    val points: List<BenchmarkPoint>,
    val edgeResources: MobileResourceMetrics? = null,
    val cloudResources: MobileResourceMetrics? = null
)
