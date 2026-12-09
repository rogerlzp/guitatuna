package com.guitatuna.app.core

import com.guitatuna.app.data.SongItem
import com.guitatuna.app.learner.EvidenceSource
import com.guitatuna.app.learner.ScoredChordEvent
import com.guitatuna.app.learner.SongSection

/**
 * 端侧在线乐谱跟随器 v0（支撑“等你模式”与按小节进度同步滚屏）：
 * - 维护目标段落的有序和弦步骤序列；
 * - 仅在端侧校验命中目标和弦且置信度达标（或用户手动确认）时推进一步；
 * - 自动采集每个和弦切换点的响应延迟与节奏偏差事件，供诊断与处方引擎使用。
 */
class OnlineScoreFollower(
    val steps: List<ScoreStep>,
    startTimeMs: Long = System.currentTimeMillis()
) {
    data class ScoreStep(
        val stepIndex: Int,
        val bar: Int,
        val beat: Double,
        val expectedChord: String,
        val prevChord: String?
    )

    data class FollowAdvanceResult(
        val advanced: Boolean,
        val completed: Boolean,
        val currentStepIndex: Int,
        val currentBar: Int,
        val currentTargetChord: String,
        val nextChord: String?,
        val progressRatio: Float,
        val recordedEvent: ScoredChordEvent?
    )

    var currentStepIndex: Int = 0
        private set

    var isCompleted: Boolean = steps.isEmpty()
        private set

    private var stepEnteredAtMs: Long = startTimeMs
    private val collectedEvents = ArrayList<ScoredChordEvent>()

    @Synchronized
    fun currentStep(): ScoreStep? = steps.getOrNull(currentStepIndex)

    @Synchronized
    fun nextStep(): ScoreStep? = steps.getOrNull(currentStepIndex + 1)

    @Synchronized
    fun progressRatio(): Float {
        if (steps.isEmpty()) return 1f
        if (isCompleted) return 1f
        return (currentStepIndex.toFloat() / steps.size.toFloat()).coerceIn(0f, 1f)
    }

    @Synchronized
    fun events(): List<ScoredChordEvent> = collectedEvents.toList()

    @Synchronized
    fun reset(nowMs: Long = System.currentTimeMillis()) {
        currentStepIndex = 0
        isCompleted = steps.isEmpty()
        stepEnteredAtMs = nowMs
        collectedEvents.clear()
    }

    @Synchronized
    fun onVerifiedChord(
        result: ChordDetectorEngine.VerifiedChordResult,
        nowMs: Long = System.currentTimeMillis(),
        minConfidence: Double = 0.62,
        minHoldMs: Long = 220L
    ): FollowAdvanceResult {
        val cur = currentStep()
        if (cur == null || isCompleted) {
            return FollowAdvanceResult(
                advanced = false,
                completed = true,
                currentStepIndex = currentStepIndex,
                currentBar = steps.lastOrNull()?.bar ?: 1,
                currentTargetChord = steps.lastOrNull()?.expectedChord ?: "C",
                nextChord = null,
                progressRatio = 1f,
                recordedEvent = null
            )
        }

        if (result.silent || result.confidence < minConfidence) {
            return FollowAdvanceResult(
                advanced = false,
                completed = false,
                currentStepIndex = currentStepIndex,
                currentBar = cur.bar,
                currentTargetChord = cur.expectedChord,
                nextChord = nextStep()?.expectedChord,
                progressRatio = progressRatio(),
                recordedEvent = null
            )
        }

        val elapsed = (nowMs - stepEnteredAtMs).coerceAtLeast(0L)
        if (!result.targetMatched || elapsed < minHoldMs) {
            return FollowAdvanceResult(
                advanced = false,
                completed = false,
                currentStepIndex = currentStepIndex,
                currentBar = cur.bar,
                currentTargetChord = cur.expectedChord,
                nextChord = nextStep()?.expectedChord,
                progressRatio = progressRatio(),
                recordedEvent = null
            )
        }

        val ev = ScoredChordEvent(
            bar = cur.bar,
            targetChord = cur.expectedChord,
            prevChord = cur.prevChord,
            detectedChord = result.detectedChord,
            confidence = result.confidence,
            rawOffsetMs = result.calibratedOffsetMs,
            changeLatencyMs = elapsed.toInt()
        )
        collectedEvents.add(ev)

        currentStepIndex += 1
        stepEnteredAtMs = nowMs
        if (currentStepIndex >= steps.size) {
            isCompleted = true
        }

        val afterStep = currentStep()
        return FollowAdvanceResult(
            advanced = true,
            completed = isCompleted,
            currentStepIndex = currentStepIndex,
            currentBar = afterStep?.bar ?: cur.bar,
            currentTargetChord = afterStep?.expectedChord ?: cur.expectedChord,
            nextChord = nextStep()?.expectedChord,
            progressRatio = progressRatio(),
            recordedEvent = ev
        )
    }

    /**
     * 用于演示/自测或无法开启麦克风时手动确认当前步骤推进
     */
    @Synchronized
    fun confirmCurrentStep(
        nowMs: Long = System.currentTimeMillis(),
        simulatedLatencyMs: Int? = null
    ): FollowAdvanceResult {
        val cur = currentStep() ?: return FollowAdvanceResult(
            false, true, currentStepIndex, steps.lastOrNull()?.bar ?: 1,
            steps.lastOrNull()?.expectedChord ?: "C", null, 1f, null
        )
        val lat = simulatedLatencyMs ?: (nowMs - stepEnteredAtMs).toInt().coerceIn(240, 2200)
        val ev = ScoredChordEvent(
            bar = cur.bar,
            targetChord = cur.expectedChord,
            prevChord = cur.prevChord,
            detectedChord = cur.expectedChord,
            confidence = 0.88,
            rawOffsetMs = 0,
            changeLatencyMs = lat,
            evidenceSource = EvidenceSource.SIMULATED
        )
        collectedEvents.add(ev)
        currentStepIndex += 1
        stepEnteredAtMs = nowMs
        if (currentStepIndex >= steps.size) isCompleted = true
        val after = currentStep()
        return FollowAdvanceResult(
            advanced = true,
            completed = isCompleted,
            currentStepIndex = currentStepIndex,
            currentBar = after?.bar ?: cur.bar,
            currentTargetChord = after?.expectedChord ?: cur.expectedChord,
            nextChord = nextStep()?.expectedChord,
            progressRatio = progressRatio(),
            recordedEvent = ev
        )
    }

    companion object {
        @JvmOverloads
        fun buildForSection(
            song: SongItem,
            section: SongSection,
            transpose: Int,
            simplify: Boolean,
            baseKey: String,
            barStart: Int? = null,
            barEnd: Int? = null
        ): OnlineScoreFollower {
            if (!ScoreTrustPolicy.canRunNoteHighwayOrFollow(song)) {
                return OnlineScoreFollower(emptyList())
            }
            val steps = ArrayList<ScoreStep>()
            var prevChord: String? = null
            val effStart = (barStart ?: section.barStart).coerceAtLeast(1)
            val effEnd = (barEnd ?: section.barEnd).coerceAtLeast(effStart)
            for (barNum in effStart..effEnd) {
                val measure = song.tabMeasures.getOrNull(barNum - 1) ?: continue
                val chordEvents = measure.events.filter { !it.chord.isNullOrEmpty() }
                if (chordEvents.isEmpty()) continue
                chordEvents.forEach { ev ->
                    val transformed = ScoreTheoryEngine.transformChord(
                        ev.chord, transpose, simplify, false, baseKey
                    )
                    if (transformed.isNotEmpty()) {
                        steps.add(
                            ScoreStep(
                                stepIndex = steps.size,
                                bar = barNum,
                                beat = ev.beat,
                                expectedChord = transformed,
                                prevChord = prevChord
                            )
                        )
                        prevChord = transformed
                    }
                }
            }
            if (steps.isEmpty()) {
                val fallback = song.chords
                fallback.forEachIndexed { idx, raw ->
                    val transformed = ScoreTheoryEngine.transformChord(raw, transpose, simplify, false, baseKey)
                    steps.add(ScoreStep(idx, section.barStart + idx, 1.0, transformed, prevChord))
                    prevChord = transformed
                }
            }
            return OnlineScoreFollower(steps)
        }
    }
}
