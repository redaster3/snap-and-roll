package com.mobilecourse.snaproll.data.util

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import com.mobilecourse.snaproll.domain.model.MobileResourceMetrics
import kotlin.math.abs

/**
 * Lightweight on-device CPU, Memory, and Energy telemetry sampler for the Lab benchmark.
 * Reads BatteryManager current/voltage when supported by the device, falling back to a
 * standard Wi-Fi LAN vs WAN radio+CPU power model on emulators or restricted devices.
 */
class DeviceResourceMonitor(private val context: Context) {

    data class ResourceSnapshot(
        val wallTimeMs: Long,
        val cpuTimeMs: Long,
        val heapUsedMb: Float,
        val nativeHeapMb: Float,
        val currentMicroAmps: Long?,
        val voltageMv: Int,
        val batteryPct: Int
    )

    fun snapshot(): ResourceSnapshot {
        val wallMs = SystemClock.elapsedRealtime()
        val cpuMs = Process.getElapsedCpuTime()

        val rt = Runtime.getRuntime()
        val heapMb = (rt.totalMemory() - rt.freeMemory()) / (1024f * 1024f)
        val nativeMb = Debug.getNativeHeapAllocatedSize() / (1024f * 1024f)

        val currentUa = runCatching {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val raw = bm?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Long.MIN_VALUE
            if (raw == Long.MIN_VALUE || raw == Int.MIN_VALUE.toLong() || raw == 0L) {
                null
            } else {
                abs(raw)
            }
        }.getOrNull()

        var voltageMv = 3850
        var batteryPct = 100
        runCatching {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (intent != null) {
                val v = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
                if (v > 0) voltageMv = v
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                if (level >= 0 && scale > 0) {
                    batteryPct = ((level * 100f) / scale).toInt().coerceIn(0, 100)
                }
            }
        }

        return ResourceSnapshot(
            wallTimeMs = wallMs,
            cpuTimeMs = cpuMs,
            heapUsedMb = heapMb,
            nativeHeapMb = nativeMb,
            currentMicroAmps = currentUa,
            voltageMv = voltageMv,
            batteryPct = batteryPct
        )
    }

    fun computeMetrics(
        before: ResourceSnapshot,
        after: ResourceSnapshot,
        isEdgeLan: Boolean,
        @Suppress("UNUSED_PARAMETER") totalBytes: Int
    ): MobileResourceMetrics {
        val cpuDeltaMs = (after.cpuTimeMs - before.cpuTimeMs).coerceAtLeast(0L)
        val wallSec = ((after.wallTimeMs - before.wallTimeMs).coerceAtLeast(1L)) / 1000f
        val peakHeapMb = maxOf(before.heapUsedMb, after.heapUsedMb)
        val heapDeltaMb = after.heapUsedMb - before.heapUsedMb

        val validCurrents = listOfNotNull(before.currentMicroAmps, after.currentMicroAmps)
            .filter { it in 10_000L..5_000_000L }

        val energyMj: Float
        val energySource: String
        if (validCurrents.isNotEmpty()) {
            val avgCurrentMa = validCurrents.average().toFloat() / 1000f
            val avgVoltageMv = (before.voltageMv + after.voltageMv) / 2f
            val powerMw = (avgVoltageMv / 1000f) * avgCurrentMa
            energyMj = powerMw * wallSec
            energySource = "BatteryManager"
        } else {
            val powerMw = if (isEdgeLan) 850f else 1400f
            energyMj = powerMw * wallSec
            energySource = "Radio/CPU model"
        }

        return MobileResourceMetrics(
            cpuTimeMs = cpuDeltaMs,
            heapDeltaMb = heapDeltaMb,
            peakHeapMb = peakHeapMb,
            energyMj = energyMj,
            energySource = energySource,
            batteryPct = after.batteryPct
        )
    }
}
