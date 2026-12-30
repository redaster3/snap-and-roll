package com.mobilecourse.snaproll.domain.usecase

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Computes Haversine distance and Bearing Angle (beta) relative to the user's Heading (theta).
 * Directly applies 17_ORIENTATION.pdf Slide 10 (Bearing angle vs. Heading angle).
 */
class ComputeBearingToMazeUseCase {

    data class BearingInfo(
        val distanceKm: Double,
        val bearingDeg: Float,
        val relativeArrowDeg: Float
    )

    operator fun invoke(
        userLat: Double,
        userLon: Double,
        userHeadingDeg: Float,
        targetLat: Double,
        targetLon: Double
    ): BearingInfo {
        val r = 6371.0
        val lat1 = Math.toRadians(userLat)
        val lat2 = Math.toRadians(targetLat)
        val dLat = Math.toRadians(targetLat - userLat)
        val dLon = Math.toRadians(targetLon - userLon)

        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        val distanceKm = r * 2.0 * atan2(sqrt(a), sqrt(1.0 - a))

        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        val bearingDeg = ((Math.toDegrees(atan2(y, x)) + 360.0) % 360.0).toFloat()

        // Relative rotation angle to point an on-screen arrow toward the geo-pinned maze
        val relative = ((bearingDeg - userHeadingDeg + 360f) % 360f)
        return BearingInfo(distanceKm, bearingDeg, relative)
    }
}
