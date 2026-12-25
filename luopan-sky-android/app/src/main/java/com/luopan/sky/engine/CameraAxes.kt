package com.luopan.sky.engine

import kotlin.math.PI
import kotlin.math.atan2

data class PinholeView(
    val hfovDeg: Double,
    val vfovDeg: Double,
    val width: Int,
    val height: Int,
    val forward: Vec3,
    val right: Vec3,
    val up: Vec3,
)

data class PixelPoint(val u: Double, val v: Double)

data class CameraFrame(val forward: Vec3, val right: Vec3, val up: Vec3)

fun pixelToDir(view: PinholeView, u: Double, v: Double): Vec3 {
    val tx = kotlin.math.tan((view.hfovDeg * PI / 180.0) / 2.0)
    val ty = kotlin.math.tan((view.vfovDeg * PI / 180.0) / 2.0)
    val nx = ((2.0 * u) / view.width - 1.0) * tx
    val ny = (1.0 - (2.0 * v) / view.height) * ty
    return normalize(
        Vec3(
            view.forward.x + nx * view.right.x + ny * view.up.x,
            view.forward.y + nx * view.right.y + ny * view.up.y,
            view.forward.z + nx * view.right.z + ny * view.up.z,
        ),
    )
}

fun dirToPixel(view: PinholeView, d: Vec3): PixelPoint? {
    val z = dot(d, view.forward)
    if (z <= 0.0) return null
    val tx = kotlin.math.tan((view.hfovDeg * PI / 180.0) / 2.0)
    val ty = kotlin.math.tan((view.vfovDeg * PI / 180.0) / 2.0)
    val x = dot(d, view.right) / z
    val y = dot(d, view.up) / z
    return PixelPoint(
        u = ((x / tx + 1.0) / 2.0) * view.width,
        v = ((1.0 - y / ty) / 2.0) * view.height,
    )
}

fun worldAxes(rotMat: FloatArray, displayRotation: Int): CameraFrame {
    val rightLocal: Vec3
    val upLocal: Vec3
    when (displayRotation) {
        1 -> {
            rightLocal = Vec3(0.0, -1.0, 0.0)
            upLocal = Vec3(1.0, 0.0, 0.0)
        }
        3 -> {
            rightLocal = Vec3(0.0, 1.0, 0.0)
            upLocal = Vec3(-1.0, 0.0, 0.0)
        }
        2 -> {
            rightLocal = Vec3(-1.0, 0.0, 0.0)
            upLocal = Vec3(0.0, -1.0, 0.0)
        }
        else -> {
            rightLocal = Vec3(1.0, 0.0, 0.0)
            upLocal = Vec3(0.0, 1.0, 0.0)
        }
    }
    val forwardLocal = Vec3(0.0, 0.0, -1.0)
    return CameraFrame(
        forward = normalize(mulMat3Vec(rotMat, forwardLocal)),
        right = normalize(mulMat3Vec(rotMat, rightLocal)),
        up = normalize(mulMat3Vec(rotMat, upLocal)),
    )
}

fun rollDeg(frame: CameraFrame): Double =
    atan2(frame.right.z, frame.up.z) * 180.0 / PI