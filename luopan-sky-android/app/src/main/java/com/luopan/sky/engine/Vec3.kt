package com.luopan.sky.engine

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class Vec3(val x: Double, val y: Double, val z: Double)

data class AzEl(val azDeg: Double, val elDeg: Double)

fun wrapDeg360(deg: Double): Double {
    var v = deg % 360.0
    if (v < 0) v += 360.0
    return if (v == 0.0) 0.0 else v
}

fun wrapDeg180(deg: Double): Double {
    var v = wrapDeg360(deg)
    if (v > 180.0) v -= 360.0
    return if (v == 0.0) 0.0 else v
}

fun azElToVec(azDeg: Double, elDeg: Double): Vec3 {
    val az = azDeg * PI / 180.0
    val el = elDeg * PI / 180.0
    val cosEl = cos(el)
    return Vec3(
        cosEl * sin(az),
        cosEl * cos(az),
        sin(el),
    )
}

fun vecToAzEl(v: Vec3): AzEl {
    val len = hypot3(v.x, v.y, v.z)
    if (len == 0.0) return AzEl(0.0, 0.0)
    val z = v.z / len
    val clamped = z.coerceIn(-1.0, 1.0)
    val elDeg = asin(clamped) * 180.0 / PI
    val azDeg = wrapDeg360(atan2(v.x, v.y) * 180.0 / PI)
    return AzEl(azDeg, elDeg)
}

fun mulMat3Vec(m: FloatArray, v: Vec3): Vec3 {
    require(m.size == 9) { "Expected 3x3 row-major matrix with 9 elements" }
    return Vec3(
        m[0].toDouble() * v.x + m[1].toDouble() * v.y + m[2].toDouble() * v.z,
        m[3].toDouble() * v.x + m[4].toDouble() * v.y + m[5].toDouble() * v.z,
        m[6].toDouble() * v.x + m[7].toDouble() * v.y + m[8].toDouble() * v.z,
    )
}

fun dot(a: Vec3, b: Vec3): Double = a.x * b.x + a.y * b.y + a.z * b.z

fun cross(a: Vec3, b: Vec3): Vec3 = Vec3(
    a.y * b.z - a.z * b.y,
    a.z * b.x - a.x * b.z,
    a.x * b.y - a.y * b.x,
)

fun normalize(v: Vec3): Vec3 {
    val len = hypot3(v.x, v.y, v.z)
    if (len == 0.0) return Vec3(0.0, 0.0, 0.0)
    return Vec3(v.x / len, v.y / len, v.z / len)
}

private fun hypot3(x: Double, y: Double, z: Double): Double = kotlin.math.sqrt(x * x + y * y + z * z)

fun angleBetweenDeg(a: Vec3, b: Vec3): Double {
    val la = hypot3(a.x, a.y, a.z)
    val lb = hypot3(b.x, b.y, b.z)
    if (la == 0.0 || lb == 0.0) return 0.0
    val c = (dot(a, b) / (la * lb)).coerceIn(-1.0, 1.0)
    return acos(c) * 180.0 / PI
}