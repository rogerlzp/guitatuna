package com.guitatuna.app.core

import com.guitatuna.app.data.TuningStringItem
import kotlin.math.roundToInt

/**
 * Single source of truth for calibrated target pitch calculation across display,
 * reference tone synthesis, and pitch detection targets.
 */
fun computeCalibratedTargetHz(baseMidi: Int, capo: Int, a4Hz: Int): Double {
    val shiftedMidi = VirtualGuitarEngine.midiForStringFret(baseMidi, 0, capo)
    return VirtualGuitarEngine.midiToHz(shiftedMidi, a4Hz.toDouble())
}

fun formatDisplayHz(exactHz: Double): Double = (exactHz * 100.0).roundToInt() / 100.0

/**
 * Tracks per-string tuning lock progress strictly against the real string set of the
 * active instrument/tuning preset (e.g., 6/6 for 6-string guitar, 4/4 for bass/ukulele),
 * with physical drift & staleness invalidation so a previously locked string that drifts
 * out of tune or goes stale is demoted instead of staying permanently "6/6 complete".
 */
class TunerCompletionTracker(
    private val staleAfterMs: Long = DEFAULT_STALE_AFTER_MS
) {
    companion object {
        const val DEFAULT_STALE_AFTER_MS = 35_000L
        const val DRIFT_INVALIDATE_CENTS = 8
    }

    private val lockedAtMs = LinkedHashMap<Int, Long>()
    private val staleStringsSet = LinkedHashSet<Int>()
    var completeEventSent: Boolean = false
        private set

    fun requiredStringCount(strings: List<TuningStringItem>): Int = strings.size

    fun tunedCount(validStringNums: Set<Int>, nowMs: Long = System.currentTimeMillis()): Int {
        if (validStringNums.isEmpty()) return 0
        expireStaleEntries(nowMs)
        return lockedAtMs.keys.count { it in validStringNums }
    }

    fun isComplete(validStringNums: Set<Int>, nowMs: Long = System.currentTimeMillis()): Boolean {
        return validStringNums.isNotEmpty() && tunedCount(validStringNums, nowMs) >= validStringNums.size
    }

    fun remainingStrings(
        strings: List<TuningStringItem>,
        nowMs: Long = System.currentTimeMillis()
    ): List<TuningStringItem> {
        expireStaleEntries(nowMs)
        return strings.filter { it.stringNum !in lockedAtMs }
    }

    fun staleStrings(
        strings: List<TuningStringItem>,
        nowMs: Long = System.currentTimeMillis()
    ): List<TuningStringItem> {
        expireStaleEntries(nowMs)
        return strings.filter { it.stringNum in staleStringsSet }
    }

    fun isStringStale(stringNum: Int, nowMs: Long = System.currentTimeMillis()): Boolean {
        expireStaleEntries(nowMs)
        return stringNum in staleStringsSet
    }

    private fun expireStaleEntries(nowMs: Long) {
        if (staleAfterMs <= 0L) return
        val it = lockedAtMs.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if ((nowMs - e.value) > staleAfterMs) {
                staleStringsSet.add(e.key)
                it.remove()
                completeEventSent = false
            }
        }
    }

    /**
     * Demotes a previously locked string if live pitch later drifts past [driftThresholdCents].
     * Returns true when a previously locked string was invalidated.
     */
    fun invalidateIfDrifted(
        stringNum: Int,
        absCents: Int,
        driftThresholdCents: Int = DRIFT_INVALIDATE_CENTS
    ): Boolean {
        if (absCents <= driftThresholdCents) return false
        val removed = lockedAtMs.remove(stringNum) != null
        if (removed) {
            staleStringsSet.add(stringNum)
            completeEventSent = false
        }
        return removed
    }

    /**
     * Records a locked string. Returns true only on the transition where the final
     * remaining string locks and [completeEventSent] had not yet been dispatched.
     */
    fun markStringLocked(
        stringNum: Int,
        validStringNums: Set<Int>,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (stringNum !in validStringNums) return false
        expireStaleEntries(nowMs)
        staleStringsSet.remove(stringNum)
        lockedAtMs[stringNum] = nowMs
        if (!completeEventSent && isComplete(validStringNums, nowMs)) {
            completeEventSent = true
            return true
        }
        return false
    }

    fun isStringTuned(stringNum: Int, nowMs: Long = System.currentTimeMillis()): Boolean {
        expireStaleEntries(nowMs)
        return stringNum in lockedAtMs
    }

    fun reset() {
        lockedAtMs.clear()
        staleStringsSet.clear()
        completeEventSent = false
    }
}
