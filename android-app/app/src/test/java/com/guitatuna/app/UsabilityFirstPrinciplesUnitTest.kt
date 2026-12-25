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

    @Test
    fun responsiveSpecHeightTiersFitZeroScrollBudgets() {
        val compact = com.guitatuna.app.ui.computeResponsiveSpec(widthDp = 360, heightDp = 640)
        assertTrue(compact.isCompactHeight)
        assertFalse(compact.isTwoPaneTuner)
        assertEquals(64, compact.tunerNoteFontSp)
        assertEquals(112f, compact.headstockCanvasHeight.value, 0.01f)
        assertEquals(38f, compact.headstockPegMinHeight.value, 0.01f)

        val tallPhone = com.guitatuna.app.ui.computeResponsiveSpec(widthDp = 390, heightDp = 844)
        assertFalse(tallPhone.isCompactHeight)
        assertFalse(tallPhone.isTwoPaneTuner)
        assertEquals(72, tallPhone.tunerNoteFontSp)
        assertEquals(164f, tallPhone.headstockCanvasHeight.value, 0.01f)
        assertEquals(44f, tallPhone.headstockPegMinHeight.value, 0.01f)

        val landscapePhone = com.guitatuna.app.ui.computeResponsiveSpec(widthDp = 800, heightDp = 390)
        assertTrue(landscapePhone.isCompactHeight)
        assertTrue(landscapePhone.isTwoPaneTuner)
        assertTrue(landscapePhone.useSideRail)
        assertEquals(56, landscapePhone.tunerNoteFontSp)

        val largeFontCompact = com.guitatuna.app.ui.computeResponsiveSpec(widthDp = 360, heightDp = 640, fontScale = 1.3f)
        assertTrue(largeFontCompact.isCompactHeight)
        assertTrue(largeFontCompact.tunerNoteFontSp <= 52)
        assertEquals(112f, largeFontCompact.headstockCanvasHeight.value, 0.01f)
    }
}
