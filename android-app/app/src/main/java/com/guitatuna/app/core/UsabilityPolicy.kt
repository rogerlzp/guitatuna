package com.guitatuna.app.core

import com.guitatuna.app.learner.PracticeLaunchConfig
import com.guitatuna.app.learner.PracticeMode

/**
 * First-principles usability policies (pure JVM, unit-tested).
 *
 * Design anchors:
 * 1. Hands are on the guitar.
 * 2. Phone sits 50-80 cm away on a music stand or desk.
 * 3. Beginners should never face engineering jargon or mandatory pre-flight walls.
 */
object UsabilityPolicy {

    /** Normal cold starts always land on the tuner to reinforce instant-tune muscle memory. */
    fun resolveColdStartTab(launchedFromReminder: Boolean): String {
        return "tuner"
    }

    /** Auto-start the microphone immediately when permission is granted and the user didn't pause it. */
    fun shouldAutoStartMic(hasMicPermission: Boolean, userManuallyPaused: Boolean): Boolean {
        return hasMicPermission && !userManuallyPaused
    }

    /** Map user instrument preference directly to the matching standard tuning ID. */
    fun defaultTuningIdForInstrument(instrument: String): String {
        return when (instrument) {
            "ukulele" -> "ukulele_standard"
            "bass" -> "bass_standard_4"
            else -> "guitar_standard"
        }
    }

    /** Map user instrument preference directly to the Library default filter chip. */
    fun defaultLibraryFilterForInstrument(instrument: String): String {
        return when (instrument) {
            "ukulele" -> "ukulele"
            "bass" -> "bass"
            else -> "guitar"
        }
    }

    /** Beginner-friendly default practice launch from the Library (slow wait-mode first). */
    fun libraryQuickLaunchConfig(canFollow: Boolean): PracticeLaunchConfig {
        return if (canFollow) {
            PracticeLaunchConfig(
                entry = "library",
                initialSpeed = 0.75,
                initialMode = PracticeMode.WAIT
            )
        } else {
            PracticeLaunchConfig(
                entry = "library",
                initialSpeed = 0.75,
                initialMode = PracticeMode.SLOW
            )
        }
    }

    /** Accurate human-readable fret-window label so startFret=0 is never mislabelled as "1–5". */
    fun formatFretWindowLabel(startFret: Int, span: Int): String {
        val safeStart = startFret.coerceAtLeast(0)
        val safeSpan = span.coerceAtLeast(1)
        return "$safeStart–${safeStart + safeSpan}"
    }
}
