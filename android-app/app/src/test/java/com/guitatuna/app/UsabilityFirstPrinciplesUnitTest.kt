package com.guitatuna.app

import com.guitatuna.app.core.UsabilityPolicy
import com.guitatuna.app.learner.PracticeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsabilityFirstPrinciplesUnitTest {

    @Test
    fun coldStartAlwaysLandsOnTuner() {
        assertEquals("tuner", UsabilityPolicy.resolveColdStartTab(launchedFromReminder = false))
        assertEquals("tuner", UsabilityPolicy.resolveColdStartTab(launchedFromReminder = true))
    }

    @Test
    fun autoStartMicRespectsPermissionAndManualPause() {
        assertTrue(UsabilityPolicy.shouldAutoStartMic(hasMicPermission = true, userManuallyPaused = false))
        assertFalse(UsabilityPolicy.shouldAutoStartMic(hasMicPermission = true, userManuallyPaused = true))
        assertFalse(UsabilityPolicy.shouldAutoStartMic(hasMicPermission = false, userManuallyPaused = false))
    }

    @Test
    fun instrumentSyncMapsTuningAndLibraryFilter() {
        assertEquals("ukulele_standard", UsabilityPolicy.defaultTuningIdForInstrument("ukulele"))
        assertEquals("bass_standard_4", UsabilityPolicy.defaultTuningIdForInstrument("bass"))
        assertEquals("guitar_standard", UsabilityPolicy.defaultTuningIdForInstrument("guitar"))
        assertEquals("guitar_standard", UsabilityPolicy.defaultTuningIdForInstrument("classical"))

        assertEquals("ukulele", UsabilityPolicy.defaultLibraryFilterForInstrument("ukulele"))
        assertEquals("bass", UsabilityPolicy.defaultLibraryFilterForInstrument("bass"))
        assertEquals("guitar", UsabilityPolicy.defaultLibraryFilterForInstrument("guitar"))
    }

    @Test
    fun libraryQuickLaunchDefaultsToSlowWaitMode() {
        val waitCfg = UsabilityPolicy.libraryQuickLaunchConfig(canFollow = true)
        assertEquals(0.75, waitCfg.initialSpeed ?: -1.0, 0.001)
        assertEquals(PracticeMode.WAIT, waitCfg.initialMode)

        val slowCfg = UsabilityPolicy.libraryQuickLaunchConfig(canFollow = false)
        assertEquals(0.75, slowCfg.initialSpeed ?: -1.0, 0.001)
        assertEquals(PracticeMode.SLOW, slowCfg.initialMode)
    }

    @Test
    fun fretWindowLabelMatchesRealStartFret() {
        assertEquals("0–5", UsabilityPolicy.formatFretWindowLabel(0, 5))
        assertEquals("4–9", UsabilityPolicy.formatFretWindowLabel(4, 5))
        assertEquals("7–12", UsabilityPolicy.formatFretWindowLabel(7, 5))
    }
}
