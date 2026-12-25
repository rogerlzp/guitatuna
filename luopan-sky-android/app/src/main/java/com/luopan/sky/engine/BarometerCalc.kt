package com.luopan.sky.engine

import kotlin.math.pow
import kotlin.math.round

data class FloorEstimate(val estimatedFloor: Int, val deltaHeightM: Double)

fun estimateHeightDeltaM(basePressureHpa: Double, currentPressureHpa: Double): Double {
    if (basePressureHpa <= 0.0 || currentPressureHpa <= 0.0) return 0.0
    return 44330.0 * (1.0 - (currentPressureHpa / basePressureHpa).pow(1.0 / 5.255))
}

fun estimateFloorFromPressure(
    basePressureHpa: Double,
    currentPressureHpa: Double,
    baseFloor: Int = 1,
    floorHeightM: Double = 3.0,
): FloorEstimate {
    val delta = estimateHeightDeltaM(basePressureHpa, currentPressureHpa)
    val estimatedFloor = (baseFloor + round(delta / floorHeightM).toInt()).coerceIn(1, 99)
    return FloorEstimate(estimatedFloor, delta)
}