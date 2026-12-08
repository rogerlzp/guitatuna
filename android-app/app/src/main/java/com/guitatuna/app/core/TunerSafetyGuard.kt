package com.guitatuna.app.core

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

enum class TunerSafetyAlertLevel {
    SAFE,
    CAUTION_HIGH_TENSION,
    DANGER_OVER_TARGET,
    OCTAVE_CONFUSION,
    FLAT_NEEDS_TIGHTEN
}

data class TunerSafetyAssessment(
    val level: TunerSafetyAlertLevel,
    val semitonesAboveTarget: Double,
    val centsFromTarget: Int,
    val turnDirection: String,
    val warningTitle: String,
    val warningBody: String,
    val triggerHapticWarning: Boolean
)

/**
 * 4 层防断弦安全护栏（纯信号推理 + 诚实物理边界）：
 * 1) 目标弦超张力阈值（正常弦 +2.0/+3.5 半音；新换弦模式收紧至 +1.5/+2.5 半音）
 * 2) 高/低八度泛音误判检测（±12 ± 1.5 半音附近提示先复拨确认，防止误拧过头）
 * 3) 1.5 秒内音高陡升检测（> +2.5 半音且已高于目标音高 -> 立即停手警告）
 * 4) 新换弦保护模式 & 物理声明
 */
class TunerSafetyGuard {

    companion object {
        const val HONEST_PHYSICAL_DISCLAIMER =
            "防断弦基于音高超限、八度误判与张力陡升检测，无法直接测量老旧/锈蚀琴弦的物理疲劳度"
        private const val HISTORY_WINDOW_MS = 1500L
        private const val MAX_HISTORY_SAMPLES = 32
    }

    private data class PitchSample(val tsMs: Long, val semitones: Double)

    private val history = ArrayDeque<PitchSample>(MAX_HISTORY_SAMPLES)

    @Synchronized
    fun reset() {
        history.clear()
    }

    @Synchronized
    fun evaluate(
        detectedHz: Double,
        targetHz: Double,
        isNewStringMode: Boolean,
        isBass: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): TunerSafetyAssessment {
        if (detectedHz <= 0.0 || targetHz <= 0.0 || !detectedHz.isFinite() || !targetHz.isFinite()) {
            return TunerSafetyAssessment(
                level = TunerSafetyAlertLevel.SAFE,
                semitonesAboveTarget = 0.0,
                centsFromTarget = 0,
                turnDirection = "等待稳定拾音",
                warningTitle = "防断弦护栏就绪",
                warningBody = HONEST_PHYSICAL_DISCLAIMER,
                triggerHapticWarning = false
            )
        }

        val semitonesAbove = 12.0 * ln(detectedHz / targetHz) / ln(2.0)
        val cents = (semitonesAbove * 100.0).roundToInt()

        while (history.isNotEmpty() && (nowMs - history.first().tsMs) > HISTORY_WINDOW_MS) {
            history.removeFirst()
        }
        if (history.size >= MAX_HISTORY_SAMPLES) {
            history.removeFirst()
        }

        val hasRapidRise = history.any { sample ->
            (nowMs - sample.tsMs) <= HISTORY_WINDOW_MS &&
                (semitonesAbove - sample.semitones) > 2.5
        }
        history.addLast(PitchSample(nowMs, semitonesAbove))

        // Layer 2: Octave / harmonic confusion around +-12 semitones (±1.5 st window)
        if (abs(semitonesAbove - 12.0) <= 1.5 || abs(semitonesAbove + 12.0) <= 1.5) {
            val isHighOct = semitonesAbove > 0
            return TunerSafetyAssessment(
                level = TunerSafetyAlertLevel.OCTAVE_CONFUSION,
                semitonesAboveTarget = semitonesAbove,
                centsFromTarget = cents,
                turnDirection = "先停手轻弹空弦复核",
                warningTitle = if (isHighOct) "疑似高八度泛音误读" else "疑似低八度基频偏移",
                warningBody = "当前读数偏离目标约 ±12 半音，可能是泛音或隔弦串音，请勿盲目拧紧，请重新单拨当前弦核对。",
                triggerHapticWarning = true
            )
        }

        // Layer 3: Rapid tension rate-of-change monitor (> +2.5 st inside 1.5s while already above target)
        if (hasRapidRise && semitonesAbove > 0.8) {
            return TunerSafetyAssessment(
                level = TunerSafetyAlertLevel.DANGER_OVER_TARGET,
                semitonesAboveTarget = semitonesAbove,
                centsFromTarget = cents,
                turnDirection = "立即停手！逆时针放松琴弦",
                warningTitle = "⚠️ 弦张力正在急速拉升，立即停止！",
                warningBody = "1.5 秒内音高陡升超过 2.5 半音且已高于目标音高，请逆时针慢拧放松，每次回松 1/4 圈再拨音。",
                triggerHapticWarning = true
            )
        }

        // Layer 1 & Layer 4: Static over-tension ceiling (tightened for new strings)
        val cautionThresholdSt = if (isNewStringMode) 1.5 else if (isBass) 1.8 else 2.0
        val dangerThresholdSt = if (isNewStringMode) 2.5 else if (isBass) 3.0 else 3.5

        if (semitonesAbove >= dangerThresholdSt) {
            return TunerSafetyAssessment(
                level = TunerSafetyAlertLevel.DANGER_OVER_TARGET,
                semitonesAboveTarget = semitonesAbove,
                centsFromTarget = cents,
                turnDirection = "立即逆时针放松琴弦",
                warningTitle = if (isNewStringMode) "⚠️ 新弦超限危险！请立刻回松" else "⚠️ 超过目标音高较多，注意防断弦！",
                warningBody = String.format(
                    "已高于目标 +%.1f 半音（%s）。%s",
                    semitonesAbove,
                    if (isNewStringMode) "新换弦保护上限 +2.5 半音" else "警戒上限 +3.5 半音",
                    HONEST_PHYSICAL_DISCLAIMER
                ),
                triggerHapticWarning = true
            )
        }

        if (semitonesAbove >= cautionThresholdSt) {
            return TunerSafetyAssessment(
                level = TunerSafetyAlertLevel.CAUTION_HIGH_TENSION,
                semitonesAboveTarget = semitonesAbove,
                centsFromTarget = cents,
                turnDirection = "逆时针放松琴弦",
                warningTitle = "张力偏高，请逆时针轻微回松",
                warningBody = String.format(
                    "当前高于目标 +%.1f 半音，建议边拨弦边逆时针回退，勿一口气猛拧。",
                    semitonesAbove
                ),
                triggerHapticWarning = false
            )
        }

        if (semitonesAbove <= -0.25) {
            return TunerSafetyAssessment(
                level = TunerSafetyAlertLevel.FLAT_NEEDS_TIGHTEN,
                semitonesAboveTarget = semitonesAbove,
                centsFromTarget = cents,
                turnDirection = "缓慢顺时针微调",
                warningTitle = "音高偏低，可少量顺时针微调",
                warningBody = "建议每拧 1/4 圈拨弦确认一次读数，避免错弦或跨过目标音。",
                triggerHapticWarning = false
            )
        }

        return TunerSafetyAssessment(
            level = TunerSafetyAlertLevel.SAFE,
            semitonesAboveTarget = semitonesAbove,
            centsFromTarget = cents,
            turnDirection = "音高处于安全区间",
            warningTitle = if (isNewStringMode) "新换弦安全守护中" else "张力安全",
            warningBody = HONEST_PHYSICAL_DISCLAIMER,
            triggerHapticWarning = false
        )
    }
}
