package com.mobilecourse.snaproll.domain.usecase

/**
 * Stateless Use Case implementing the Continuum Deadline Offloading condition:
 *   T_remote = (D_vol / BW_network) + RTT + T_compute
 * Routes to the Tier 2 Edge Node when reachable and Cloud latency exceeds T_deadline.
 */
class SelectOffloadTierUseCase {
    enum class TargetTier { EDGE, CLOUD }

    data class Decision(
        val target: TargetTier,
        val predictedEdgeMs: Float,
        val predictedCloudMs: Float,
        val reason: String
    )

    operator fun invoke(
        payloadBytes: Int,
        edgeReachable: Boolean,
        cloudReachable: Boolean,
        edgeRttMs: Float = 8f,
        cloudRttMs: Float = 65f,
        edgeBandwidthBps: Float = 15_000_000f,   // ~15 MB/s over local Wi-Fi LAN
        cloudBandwidthBps: Float = 1_500_000f,   // ~1.5 MB/s WAN uplink
        edgeComputeMs: Float = 12f,
        cloudComputeMs: Float = 45f,
        deadlineMs: Float = 120f
    ): Decision {
        val tEdge = ((payloadBytes / edgeBandwidthBps) * 1000f) + edgeRttMs + edgeComputeMs
        val tCloud = ((payloadBytes / cloudBandwidthBps) * 1000f) + cloudRttMs + cloudComputeMs

        return when {
            !edgeReachable && cloudReachable -> Decision(
                target = TargetTier.CLOUD,
                predictedEdgeMs = tEdge,
                predictedCloudMs = tCloud,
                reason = "Edge LAN unreachable -> Cloud fallback"
            )
            edgeReachable && tCloud > deadlineMs -> Decision(
                target = TargetTier.EDGE,
                predictedEdgeMs = tEdge,
                predictedCloudMs = tCloud,
                reason = "Cloud ETA ${tCloud.toInt()}ms > deadline ${deadlineMs.toInt()}ms -> Edge"
            )
            edgeReachable && tEdge <= tCloud -> Decision(
                target = TargetTier.EDGE,
                predictedEdgeMs = tEdge,
                predictedCloudMs = tCloud,
                reason = "Edge faster (${tEdge.toInt()}ms vs ${tCloud.toInt()}ms)"
            )
            else -> Decision(
                target = TargetTier.CLOUD,
                predictedEdgeMs = tEdge,
                predictedCloudMs = tCloud,
                reason = "Cloud within deadline (${tCloud.toInt()}ms)"
            )
        }
    }
}
