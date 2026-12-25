package com.indiematrix.bricklock

import com.indiematrix.bricklock.data.BrickLockRepository
import com.indiematrix.bricklock.service.BrickAccessibilityService
import com.indiematrix.bricklock.ui.screens.isLikelyOathPaste
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrickLockUnitTest {

    @Test
    fun manifestoOaths_areStrictly45Characters() {
        assertTrue(BrickLockRepository.MANIFESTO_OATHS.isNotEmpty())
        BrickLockRepository.MANIFESTO_OATHS.forEach { oath ->
            assertEquals("Oath must be 45 chars: $oath", 45, oath.length)
        }
    }

    @Test
    fun neuroProgress_computesStagesAccurately() {
        val start = 1_000_000_000L
        val (stage1, pct1, _) = BrickLockRepository.computeNeuroProgress(start, start + 12 * 3600_000L)
        assertEquals(1, stage1)
        assertEquals(50, pct1)

        val (stage3, _, _) = BrickLockRepository.computeNeuroProgress(start, start + 100 * 3600_000L)
        assertEquals(3, stage3)
    }

    @Test
    fun breatherAndGraceMath_computesAutoResumeAccurately() {
        val now = 2_000_000_000L
        val pauseUntil = now + 600_000L
        assertEquals(600L, BrickLockRepository.computeRemainingBreatherSeconds(pauseUntil, now))
        assertEquals(1L, BrickLockRepository.computeRemainingBreatherSeconds(pauseUntil, pauseUntil - 100L))
        assertEquals(0L, BrickLockRepository.computeRemainingBreatherSeconds(pauseUntil, pauseUntil))
        assertEquals(0L, BrickLockRepository.computeRemainingBreatherSeconds(pauseUntil, pauseUntil + 10_000L))

        BrickLockRepository.grantSettingsGraceWindow(durationMs = 90_000L, nowMs = now)
        assertTrue(BrickLockRepository.isInSettingsGraceWindow(now + 10_000L))
        assertFalse(BrickLockRepository.isInSettingsGraceWindow(now + 90_000L))
    }

    @Test
    fun accessibilityEscapeSurface_matchesOemAndGenericSettings() {
        assertTrue(
            BrickAccessibilityService.isAccessibilityEscapeSurface(
                pkg = "com.android.settings",
                cls = "com.android.settings.accessibility.AccessibilitySettings",
                eventTexts = emptyList()
            )
        )
        assertTrue(
            BrickAccessibilityService.isAccessibilityEscapeSurface(
                pkg = "com.miui.securitycenter",
                cls = "com.miui.appmanager.ApplicationsDetailsActivity",
                eventTexts = listOf("BrickLock", "强行停止")
            )
        )
        assertTrue(
            BrickAccessibilityService.isAccessibilityEscapeSurface(
                pkg = "com.coloros.safecenter",
                cls = "android.widget.FrameLayout",
                eventTexts = listOf("无障碍", "已下载的服务")
            )
        )
        assertTrue(
            BrickAccessibilityService.isAccessibilityEscapeSurface(
                pkg = "com.huawei.systemmanager",
                cls = "com.android.settings.SubSettings",
                eventTexts = listOf("BrickLock 专注保险柜")
            )
        )
        assertTrue(
            BrickAccessibilityService.isAccessibilityEscapeSurface(
                pkg = "com.samsung.accessibility",
                cls = "com.samsung.accessibility.AccessibilitySettingsActivity",
                eventTexts = emptyList()
            )
        )
        assertFalse(
            BrickAccessibilityService.isAccessibilityEscapeSurface(
                pkg = "com.android.settings",
                cls = "com.android.settings.wifi.WifiSettings",
                eventTexts = listOf("WLAN", "已连接")
            )
        )
        assertFalse(
            BrickAccessibilityService.isAccessibilityEscapeSurface(
                pkg = "com.android.settings",
                cls = "com.android.settings.SubSettings",
                eventTexts = listOf("蓝牙", "设备连接")
            )
        )
    }

    @Test
    fun oathAntiPaste_allowsChineseImeAndBlocksClipboardOrBulkPaste() {
        assertFalse(
            isLikelyOathPaste(
                previous = "",
                candidate = "此刻顺手点开屏幕五分钟就会滑走一整小时",
                isComposing = true,
                clipboardText = "此刻顺手点开屏幕五分钟就会滑走一整小时"
            )
        )
        assertFalse(
            isLikelyOathPaste(
                previous = "此刻",
                candidate = "此刻顺手点开屏幕五分钟就会",
                isComposing = false,
                clipboardText = ""
            )
        )
        assertTrue(
            isLikelyOathPaste(
                previous = "此刻",
                candidate = "此刻顺手",
                isComposing = false,
                clipboardText = "顺手"
            )
        )
        assertTrue(
            isLikelyOathPaste(
                previous = "",
                candidate = "此刻顺手点开屏幕，五分钟就会滑走一整小时。",
                isComposing = false,
                clipboardText = ""
            )
        )
    }
}
