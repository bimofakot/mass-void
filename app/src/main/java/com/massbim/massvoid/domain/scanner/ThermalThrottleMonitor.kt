package com.massbim.massvoid.domain.scanner

import android.content.Context
import android.os.Build
import android.os.PowerManager
import java.util.concurrent.atomic.AtomicReference

enum class ThermalLevel {
    NORMAL,
    MODERATE,
    SEVERE,
    CRITICAL,
}

data class ThrottlePolicySnapshot(
    val thermalLevel: ThermalLevel,
    val isPowerSaveMode: Boolean,
    val recommendedBatchDelayMs: Long,
) {
    val isThrottlingActive: Boolean
        get() = recommendedBatchDelayMs > 0L
}

object ThermalThrottleMonitor {

    const val DEFAULT_BATCH_SIZE: Int = 64
    private const val MAX_BATCH_DELAY_MS: Long = 120L

    fun mapPlatformThermalStatus(status: Int): ThermalLevel {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return ThermalLevel.NORMAL
        }
        return when (status) {
            PowerManager.THERMAL_STATUS_NONE,
            PowerManager.THERMAL_STATUS_LIGHT -> ThermalLevel.NORMAL
            PowerManager.THERMAL_STATUS_MODERATE -> ThermalLevel.MODERATE
            PowerManager.THERMAL_STATUS_SEVERE -> ThermalLevel.SEVERE
            PowerManager.THERMAL_STATUS_CRITICAL,
            PowerManager.THERMAL_STATUS_EMERGENCY,
            PowerManager.THERMAL_STATUS_SHUTDOWN -> ThermalLevel.CRITICAL
            else -> ThermalLevel.NORMAL
        }
    }

    fun computeAdaptiveDelayMs(
        thermalLevel: ThermalLevel,
        isPowerSaveMode: Boolean,
        filesInBatch: Int = DEFAULT_BATCH_SIZE,
    ): Long {
        if (filesInBatch <= 0) return 0L

        val baseDelayMs = when (thermalLevel) {
            ThermalLevel.NORMAL -> 0L
            ThermalLevel.MODERATE -> 18L
            ThermalLevel.SEVERE -> 45L
            ThermalLevel.CRITICAL -> 90L
        }

        val powerSavePenaltyMs = if (isPowerSaveMode) 12L else 0L
        return (baseDelayMs + powerSavePenaltyMs).coerceIn(0L, MAX_BATCH_DELAY_MS)
    }
}

class AndroidThermalMonitor(context: Context) {

    private val powerManager: PowerManager? =
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private val latestThermalLevel = AtomicReference(ThermalLevel.NORMAL)
    private var thermalListener: Any? = null

    fun start() {
        val pm = powerManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                latestThermalLevel.set(ThermalThrottleMonitor.mapPlatformThermalStatus(pm.currentThermalStatus))
                val listener = PowerManager.OnThermalStatusChangedListener { status ->
                    latestThermalLevel.set(ThermalThrottleMonitor.mapPlatformThermalStatus(status))
                }
                pm.addThermalStatusListener(listener)
                thermalListener = listener
            }.getOrNull()
        }
    }

    fun stop() {
        val pm = powerManager ?: return
        val listener = thermalListener ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            listener is PowerManager.OnThermalStatusChangedListener
        ) {
            runCatching {
                pm.removeThermalStatusListener(listener)
            }.getOrNull()
        }
        thermalListener = null
    }

    fun currentPolicy(filesInBatch: Int = ThermalThrottleMonitor.DEFAULT_BATCH_SIZE): ThrottlePolicySnapshot {
        val pm = powerManager
        val isPowerSave = runCatching { pm?.isPowerSaveMode == true }.getOrDefault(false)
        val level = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val polled = runCatching {
                pm?.currentThermalStatus?.let { ThermalThrottleMonitor.mapPlatformThermalStatus(it) }
            }.getOrNull()
            polled ?: latestThermalLevel.get()
        } else {
            ThermalLevel.NORMAL
        }
        val delayMs = ThermalThrottleMonitor.computeAdaptiveDelayMs(
            thermalLevel = level,
            isPowerSaveMode = isPowerSave,
            filesInBatch = filesInBatch,
        )
        return ThrottlePolicySnapshot(
            thermalLevel = level,
            isPowerSaveMode = isPowerSave,
            recommendedBatchDelayMs = delayMs,
        )
    }
}
