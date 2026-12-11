package org.calmaphone.app.core.contracts

import kotlinx.coroutines.flow.Flow

/**
 * Contract for wake sensor calibrations and movement tolerances.
 */
interface ISensorSettings {
    val waveMinMs: Flow<Int>
    val waveMaxMs: Flow<Int>
    val liftYMin: Flow<Float>
    val liftMotionThreshold: Flow<Float>
    val screenOffCooldownMs: Flow<Int>

    val isWaveToWakeEnabled: Flow<Boolean>
    suspend fun setWaveToWakeEnabled(enabled: Boolean)

    val isPocketProtectionEnabled: Flow<Boolean>
    suspend fun setPocketProtectionEnabled(enabled: Boolean)

    suspend fun updateSensorTolerances(
        waveMin: Int,
        waveMax: Int,
        liftY: Float,
        liftMotion: Float,
        cooldownMs: Int
    )
}
