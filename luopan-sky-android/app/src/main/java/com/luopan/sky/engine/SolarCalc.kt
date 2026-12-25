package com.luopan.sky.engine

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

private const val J2000 = 2451545.0
private const val JD_UNIX_EPOCH = 2440587.5
private const val MS_PER_DAY = 86400000L
private const val SECONDS_PER_DAY = 86400.0
private const val DEG = PI / 180.0

data class HorizontalPos(val azimuthDeg: Double, val altitudeDeg: Double)

data class LocalDateYmd(val y: Int, val m: Int, val d: Int)

data class CityPreset(
    val name: String,
    val latDeg: Double,
    val lonDeg: Double,
    val tzOffsetMinutes: Int = 480,
)

private fun utcMsToJdUt(ms: Long): Double = ms.toDouble() / MS_PER_DAY + JD_UNIX_EPOCH

private fun jdToUtcMs(jd: Double): Long = ((jd - JD_UNIX_EPOCH) * MS_PER_DAY).toLong()

private fun deltaTSeconds(jdUt: Double): Double {
    val year = 2000.0 + (jdUt - J2000) / 365.25
    val t = year - 2000.0
    return 62.92 + 0.32217 * t + 0.005589 * t * t
}

private fun utcMsToJde(ms: Long): Double {
    val jdUt = utcMsToJdUt(ms)
    return jdUt + deltaTSeconds(jdUt) / SECONDS_PER_DAY
}

private fun jdUtToJde(jdUt: Double): Double = jdUt + deltaTSeconds(jdUt) / SECONDS_PER_DAY

private fun jdeToJdUt(jde: Double): Double {
    val jdUtApprox = jde - deltaTSeconds(jde) / SECONDS_PER_DAY
    return jde - deltaTSeconds(jdUtApprox) / SECONDS_PER_DAY
}

internal fun apparentSolarLongitudeDeg(jde: Double): Double {
    val T = (jde - J2000) / 36525.0
    val L0 = 280.46646 + 36000.76983 * T + 0.0003032 * T * T
    val M = 357.52911 + 35999.05029 * T - 0.0001537 * T * T
    val Mr = M * DEG
    val C = (1.914602 - 0.004817 * T - 0.000014 * T * T) * sin(Mr) +
        (0.019993 - 0.000101 * T) * sin(2 * Mr) +
        0.000289 * sin(3 * Mr)
    val Om = 125.04 - 1934.136 * T
    return L0 + C - 0.00569 - 0.00478 * sin(Om * DEG)
}

private data class SunEq(val raRad: Double, val decRad: Double, val epsRad: Double, val omRad: Double)

private fun sunEquatorial(jde: Double): SunEq {
    val T = (jde - J2000) / 36525.0
    val Om = 125.04 - 1934.136 * T
    val omRad = Om * DEG
    val lam = apparentSolarLongitudeDeg(jde) * DEG
    val eps0 = 23.0 + (26.0 + (21.448 - T * (46.8150 + T * (0.00059 - T * 0.001813))) / 60.0) / 60.0
    val eps = (eps0 + 0.00256 * cos(omRad)) * DEG
    var ra = atan2(cos(eps) * sin(lam), cos(lam))
    if (ra < 0) ra += 2 * PI
    val dec = asin(sin(eps) * sin(lam))
    return SunEq(ra, dec, eps, omRad)
}

private fun greenwichMeanSiderealTimeDeg(jdUt: Double): Double {
    val T = (jdUt - J2000) / 36525.0
    val theta = 280.46061837 +
        360.98564736629 * (jdUt - J2000) +
        0.000387933 * T * T -
        T * T * T / 38710000.0
    return wrapDeg360(theta)
}

fun sunHorizontal(utcMs: Long, latDeg: Double, lonDeg: Double): HorizontalPos {
    val jdUt = utcMsToJdUt(utcMs)
    val jde = utcMsToJde(utcMs)
    val eq = sunEquatorial(jde)
    var gast = greenwichMeanSiderealTimeDeg(jdUt) - 0.00478 * sin(eq.omRad) * cos(eq.epsRad)
    gast = wrapDeg360(gast)
    val last = wrapDeg360(gast + lonDeg)
    val H = wrapDeg180(last - eq.raRad / DEG)
    val phi = latDeg * DEG
    val sinH = sin(H * DEG)
    val cosH = cos(H * DEG)
    val sinAlt = sin(phi) * sin(eq.decRad) + cos(phi) * cos(eq.decRad) * cosH
    val alt = asin(sinAlt)
    val az = atan2(-sinH, tan(eq.decRad) * cos(phi) - sin(phi) * cosH)
    return HorizontalPos(wrapDeg360(az / DEG), alt / DEG)
}

private fun searchSolarLongitudeJde(targetDeg: Double, startJde: Double, windowDays: Int = 400): Double {
    val startRaw = apparentSolarLongitudeDeg(startJde)
    var delta = (targetDeg - startRaw) % 360.0
    if (delta < 0) delta += 360.0
    val targetUnwrapped = startRaw + delta
    var lo = startJde
    var accLo = startRaw
    var rawLo = startRaw
    var hi = Double.NaN
    var t = startJde + 1.0
    while (t <= startJde + windowDays) {
        val raw = apparentSolarLongitudeDeg(t)
        var d = raw - rawLo
        if (d < -180) d += 360.0 else if (d > 180) d -= 360.0
        val acc = accLo + d
        if (acc >= targetUnwrapped) {
            hi = t
            break
        }
        lo = t
        accLo = acc
        rawLo = raw
        t += 1.0
    }
    if (hi.isNaN()) error("searchSolarLongitudeJde failed for $targetDeg")
    var a = lo
    var b = hi
    repeat(45) {
        val mid = (a + b) / 2.0
        var m = apparentSolarLongitudeDeg(mid)
        while (m < accLo - 180) m += 360.0
        while (m > accLo + 180) m -= 360.0
        if (m >= targetUnwrapped) b = mid else a = mid
    }
    return (a + b) / 2.0
}

private fun solarTermLocalDateFromJde(jde: Double, tzOffsetMinutes: Int): LocalDateYmd {
    val jdUtc = jdeToJdUt(jde)
    val localMs = jdToUtcMs(jdUtc) + tzOffsetMinutes * 60_000L
    val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
    cal.timeInMillis = localMs
    return LocalDateYmd(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
}

fun defaultKeyDates(year: Int, tzOffsetMinutes: Int = 480): Triple<LocalDateYmd, LocalDateYmd, LocalDateYmd> {
    val winter = solarTermLocalDateFromJde(
        searchSolarLongitudeJde(
            270.0,
            jdUtToJde(utcMsToJdUt(localMidnightUtcMs(year, 6, 1, tzOffsetMinutes))),
            400,
        ),
        tzOffsetMinutes,
    )
    val cold = solarTermLocalDateFromJde(
        searchSolarLongitudeJde(
            300.0,
            jdUtToJde(utcMsToJdUt(localMidnightUtcMs(year, 1, 1, tzOffsetMinutes))),
            60,
        ),
        tzOffsetMinutes,
    )
    val summer = solarTermLocalDateFromJde(
        searchSolarLongitudeJde(
            90.0,
            jdUtToJde(utcMsToJdUt(localMidnightUtcMs(year, 3, 1, tzOffsetMinutes))),
            120,
        ),
        tzOffsetMinutes,
    )
    return Triple(winter, cold, summer)
}

private fun localMidnightUtcMs(y: Int, m: Int, d: Int, tzOffsetMinutes: Int): Long =
    Calendar.getInstance(TimeZone.getTimeZone("UTC")).run {
        set(y, m - 1, d, 0, 0, 0)
        set(Calendar.MILLISECOND, 0)
        timeInMillis - tzOffsetMinutes * 60_000L
    }

val CHINA_CITY_PRESETS: List<CityPreset> = listOf(
    CityPreset("北京", 39.9, 116.4),
    CityPreset("上海", 31.23, 121.47),
    CityPreset("广州", 23.13, 113.26),
    CityPreset("深圳", 22.54, 114.06),
    CityPreset("杭州", 30.25, 120.17),
    CityPreset("南京", 32.06, 118.80),
    CityPreset("成都", 30.67, 104.07),
    CityPreset("武汉", 30.59, 114.31),
    CityPreset("西安", 34.27, 108.95),
    CityPreset("重庆", 29.56, 106.55),
    CityPreset("天津", 39.13, 117.20),
    CityPreset("苏州", 31.30, 120.62),
    CityPreset("沈阳", 41.80, 123.43),
    CityPreset("哈尔滨", 45.75, 126.65),
    CityPreset("青岛", 36.07, 120.38),
    CityPreset("厦门", 24.48, 118.09),
    CityPreset("香港", 22.32, 114.17),
    CityPreset("台北", 25.04, 121.57),
)