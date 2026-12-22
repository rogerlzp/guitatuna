package com.guitatuna.app.core

import java.util.Locale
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

/** 与中文文案解耦的机读安全码，供埋点/UI 分支/回归测试稳定断言。 */
enum class TunerSafetyReasonCode {
    READY,
    OCTAVE_HIGH,
    OCTAVE_LOW,
    RAPID_RISE,
    WRONG_DIRECTION,
    STALLED_PEG,
    DANGER_OVER_TARGET,
    CAUTION_HIGH_TENSION,
    FLAT_NEEDS_TIGHTEN,
    SAFE_IN_RANGE
}

data class TunerSafetyAssessment(
    val level: TunerSafetyAlertLevel,
    val semitonesAboveTarget: Double,
    val centsFromTarget: Int,
    val turnDirection: String,
    val warningTitle: String,
    val warningBody: String,
    val triggerHapticWarning: Boolean,
    val reasonCode: TunerSafetyReasonCode = TunerSafetyReasonCode.SAFE_IN_RANGE
)

/**
 * 4 层防断弦安全护栏（纯信号推理 + 诚实物理边界）：
 * 1) 目标弦超张力阈值（正常弦 +2.0/+3.5 半音；新换弦模式收紧至 +1.5/+2.5 半音）
 * 2) 高/低八度泛音误判检测（±12 ± 1.5 半音附近提示先复拨确认，防止误拧过头）
 * 3) 速率与方向双看门狗：1.5s 内音高陡升 > +2.5 半音，或 > +0.5 半音仍连续 3 帧升高（方向拧反），
 *    以及持续 >= 3.5s 音高完全不动（< 0.8%，疑似拧错旁边弦钮）
 * 4) 新换弦保护模式 & 物理疲劳边界诚实声明；方向指引不写死顺/逆时针，适配 3+3 / 6L / 左手琴头
 */
class TunerSafetyGuard {

    companion object {
        const val HONEST_PHYSICAL_DISCLAIMER =
            "张力风险提醒仅基于音高超限、八度误判与升降速率信号推理，无法直接测量老旧或锈蚀琴弦的物理疲劳度；3+3琴头左右两侧拧紧方向相反，请以音高变化为准"
        private const val HISTORY_WINDOW_MS = 1500L
        private const val WATCHDOG_WINDOW_MS = 4500L
        private const val MAX_HISTORY_SAMPLES = 360
    }

    private data class PitchSample(val tsMs: Long, val hz: Double, val semitones: Double)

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
                warningTitle = "弦张力风险提醒就绪",
                warningBody = HONEST_PHYSICAL_DISCLAIMER,
                triggerHapticWarning = false,
                reasonCode = TunerSafetyReasonCode.READY
            )
        }

        val semitonesAbove = 12.0 * ln(detectedHz / targetHz) / ln(2.0)
        val cents = (semitonesAbove * 100.0).roundToInt()

        while (history.isNotEmpty() && (nowMs - history.first().tsMs) > WATCHDOG_WINDOW_MS) {
            history.removeFirst()
        }
        if (history.size >= MAX_HISTORY_SAMPLES) {
            history.removeFirst()
        }

        val recentRapidRise = history.any { sample ->
            (nowMs - sample.tsMs) <= HISTORY_WINDOW_MS &&
                (semitonesAbove - sample.semitones) > 2.5
        }
        history.addLast(PitchSample(nowMs, detectedHz, semitonesAbove))

        // Layer 2: Octave / harmonic confusion around +-12 semitones (±1.5 st window)
        if (abs(semitonesAbove - 12.0) <= 1.5 || abs(semitonesAbove + 12.0) <= 1.5) {
            val isHighOct = semitonesAbove > 0
            return TunerSafetyAssessment(
                level = TunerSafetyAlertLevel.OCTAVE_CONFUSION,
                semitonesAboveTarget = semitonesAbove,
                centsFromTarget = cents,
                turnDirection = "先停手轻弹空弦复核",
                warningTitle = if (isHighOct) "疑似高八度泛音误读" else "疑似低八度基频偏移",
                warningBody = "当前读数偏离目标约 ±12 半音，可能是泛音或隔弦串音，请勿盲目拉紧，请重新单拨当前弦核对。",
                triggerHapticWarning = true,
                reasonCode = if (isHighOct) TunerSafetyReasonCode.OCTAVE_HIGH else TunerSafetyReasonCode.OCTAVE_LOW
            )
        }

        // Layer 3a: Rapid tension rate-of-change monitor (> +2.5 st inside 1.5s while already above target)
        if (recentRapidRise && semitonesAbove > 0.8) {
            return TunerSafetyAssessment(
                level = TunerSafetyAlertLevel.DANGER_OVER_TARGET,
                semitonesAboveTarget = semitonesAbove,
                centsFromTarget = cents,
                turnDirection = "立即停手！向调低音高方向回松琴弦",
                warningTitle = "⚠️ 弦张力正在急速拉升，立即停止！",
                warningBody = "1.5 秒内音高陡升超过 2.5 半音且已高于目标音高，请立刻朝降低音高方向慢退 1/4 圈再拨音。",
                triggerHapticWarning = true,
                reasonCode = TunerSafetyReasonCode.RAPID_RISE
            )
        }

        // Layer 3b: Wrong-direction guard — already sharp (> +0.5 st) yet last 3 samples keep rising (>= +0.25 st)
        if (history.size >= 3 && semitonesAbove > 0.5) {
            val n = history.size
            val s0 = history[n - 3]
            val s1 = history[n - 2]
            val s2 = history[n - 1]
            if (s0.semitones > 0.4 && s1.semitones > s0.semitones && s2.semitones > s1.semitones && (s2.semitones - s0.semitones) >= 0.25) {
                return TunerSafetyAssessment(
                    level = TunerSafetyAlertLevel.DANGER_OVER_TARGET,
                    semitonesAboveTarget = semitonesAbove,
                    centsFromTarget = cents,
                    turnDirection = "疑似方向拧反！请向相反方向退松琴弦",
                    warningTitle = "⚠️ 音高正在继续升高（可能拧反方向）",
                    warningBody = "当前已高于目标音且仍在连续上升，请立即反方向回退弦钮（3+3 琴头左右两侧方向相反），避免拉断。",
                    triggerHapticWarning = true,
                    reasonCode = TunerSafetyReasonCode.WRONG_DIRECTION
                )
            }
        }

        // Layer 1 & Layer 4: Static over-tension ceiling (tightened for new strings)
        val cautionThresholdSt = if (isNewStringMode) 1.5 else if (isBass) 1.8 else 2.0
        val dangerThresholdSt = if (isNewStringMode) 2.5 else if (isBass) 3.0 else 3.5

        if (semitonesAbove >= dangerThresholdSt) {
            return TunerSafetyAssessment(
                level = TunerSafetyAlertLevel.DANGER_OVER_TARGET,
                semitonesAboveTarget = semitonesAbove,
                centsFromTarget = cents,
                turnDirection = "立即停止拉紧，向调低音高方向回松",
                warningTitle = if (isNewStringMode) "⚠️ 新弦超限风险！请立刻回松" else "⚠️ 高于目标音高较多，存在断弦风险！",
                warningBody = String.format(
                    Locale.US,
                    "已高于目标 +%.1f 半音（%s）。%s",
                    semitonesAbove,
                    if (isNewStringMode) "新换弦风险提醒上限 +2.5 半音" else "风险提醒上限 +3.5 半音",
                    HONEST_PHYSICAL_DISCLAIMER
                ),
                triggerHapticWarning = true,
                reasonCode = TunerSafetyReasonCode.DANGER_OVER_TARGET
            )
        }

        if (semitonesAbove >= cautionThresholdSt) {
            return TunerSafetyAssessment(
                level = TunerSafetyAlertLevel.CAUTION_HIGH_TENSION,
                semitonesAboveTarget = semitonesAbove,
                centsFromTarget = cents,
                turnDirection = "张力偏高，请向调低音高方向轻微回松",
                warningTitle = "张力偏高，请轻微放松琴弦",
                warningBody = String.format(
                    Locale.US,
                    "当前高于目标 +%.1f 半音，建议边拨弦边向音低方向微调，勿一口气猛拧。",
                    semitonesAbove
                ),
                triggerHapticWarning = false,
                reasonCode = TunerSafetyReasonCode.CAUTION_HIGH_TENSION
            )
        }

        // Layer 3c: Stalled-pitch / wrong-peg watchdog (>= 4 samples spanning >= 3.5s, flat <= -0.35st, delta < 0.8%)
        if (history.size >= 4 && semitonesAbove <= -0.35) {
            val spanMs = history.last().tsMs - history.first().tsMs
            val minHz = history.minOf { it.hz }
            val maxHz = history.maxOf { it.hz }
            val spreadRatio = if (minHz > 0.0) (maxHz - minHz) / minHz else 0.0
            if (spanMs >= 3500L && spreadRatio < 0.008) {
                return TunerSafetyAssessment(
                    level = TunerSafetyAlertLevel.CAUTION_HIGH_TENSION,
                    semitonesAboveTarget = semitonesAbove,
                    centsFromTarget = cents,
                    turnDirection = "音高长时间无变化，请核对是否拧错了旁边弦钮",
                    warningTitle = "👀 疑似拧错旁弦或弦钮打滑",
                    warningBody = "连续超过 3.5 秒音高几乎无变化但仍偏低，请先停手摸准当前目标弦对应的旋钮再微调。",
                    triggerHapticWarning = true,
                    reasonCode = TunerSafetyReasonCode.STALLED_PEG
                )
            }
        }

        if (semitonesAbove <= -0.25) {
            return TunerSafetyAssessment(
                level = TunerSafetyAlertLevel.FLAT_NEEDS_TIGHTEN,
                semitonesAboveTarget = semitonesAbove,
                centsFromTarget = cents,
                turnDirection = "音偏低，向调高音高方向缓慢微调",
                warningTitle = "音高偏低，可少量调高微调",
                warningBody = "每微调 1/4 圈先拨响确认一次音高趋势（3+3 琴头左右方向相反），不要猛拧。",
                triggerHapticWarning = false,
                reasonCode = TunerSafetyReasonCode.FLAT_NEEDS_TIGHTEN
            )
        }

        return TunerSafetyAssessment(
            level = TunerSafetyAlertLevel.SAFE,
            semitonesAboveTarget = semitonesAbove,
            centsFromTarget = cents,
            turnDirection = "音高处于常规区间",
            warningTitle = if (isNewStringMode) "新换弦风险提醒开启中" else "未检测到明显过紧风险",
            warningBody = HONEST_PHYSICAL_DISCLAIMER,
            triggerHapticWarning = false,
            reasonCode = TunerSafetyReasonCode.SAFE_IN_RANGE
        )
    }
}
