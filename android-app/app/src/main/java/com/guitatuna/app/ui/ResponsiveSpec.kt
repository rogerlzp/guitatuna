package com.guitatuna.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class ScreenWidthTier {
    COMPACT_SMALL,   // 小屏紧凑手机 (< 360dp)
    COMPACT_PHONE,   // 主流全面屏手机竖屏 (360dp .. 599dp)
    MEDIUM_FOLDABLE, // 折叠屏展开内屏 / 手机横屏 / 小平板 (600dp .. 839dp)
    EXPANDED_TABLET  // 大尺寸安卓平板 / 桌面窗口 (>= 840dp)
}

@Immutable
data class ResponsiveSpec(
    val widthDp: Int,
    val heightDp: Int,
    val tier: ScreenWidthTier,
    val useSideRail: Boolean,
    val isTwoPaneTuner: Boolean,
    val songGridColumns: Int,
    val chordGridColumns: Int,
    val horizontalPadding: Dp,
    val gaugeHeight: Dp,
    val noteFontSp: Int,
    val isCompactHeight: Boolean = false,
    val tunerNoteFontSp: Int = 68,
    val headstockCanvasHeight: Dp = 152.dp,
    val headstockPegMinHeight: Dp = 44.dp
)

fun computeResponsiveSpec(widthDp: Int, heightDp: Int, fontScale: Float = 1f): ResponsiveSpec {
    val w = widthDp
    val h = heightDp
    val safeFontScale = fontScale.coerceIn(0.85f, 1.5f)
    val isLandscape = w > h

    val tier = when {
        w < 360 -> ScreenWidthTier.COMPACT_SMALL
        w < 600 -> ScreenWidthTier.COMPACT_PHONE
        w < 840 -> ScreenWidthTier.MEDIUM_FOLDABLE
        else -> ScreenWidthTier.EXPANDED_TABLET
    }

    val useSideRail = w >= 600 || (isLandscape && h < 480)
    val isTwoPaneTuner = w >= 600 || (isLandscape && w >= 540)

    val songCols = when {
        w >= 840 -> 2
        w >= 640 -> 2
        else -> 1
    }

    val chordCols = when {
        w >= 900 -> 4
        w >= 600 -> 3
        w < 350 -> 1
        else -> 2
    }

    val hPad = when {
        w >= 840 -> 24.dp
        w >= 600 -> 18.dp
        w < 360 -> 10.dp
        else -> 14.dp
    }

    val gaugeH = when {
        h < 450 -> 108.dp
        w < 360 -> 118.dp
        w >= 840 -> 170.dp
        else -> 140.dp
    }

    val noteSp = when {
        w < 360 || h < 450 -> 36
        w >= 840 -> 52
        else -> 44
    }

    val isCompactHeight = h < 680 || (h < 780 && safeFontScale >= 1.2f)
    val rawTunerNoteSp = when {
        h < 500 -> 56
        h < 720 -> 64
        else -> 72
    }
    val tunerNoteSp = if (safeFontScale > 1.05f) {
        (rawTunerNoteSp / safeFontScale.coerceAtMost(1.35f)).toInt().coerceAtLeast(48)
    } else {
        rawTunerNoteSp
    }
    val headstockCanvasH = when {
        h < 680 || (h < 760 && safeFontScale >= 1.2f) -> 112.dp
        h < 800 -> 146.dp
        else -> 164.dp
    }
    val headstockPegMinH = if (isCompactHeight) 38.dp else 44.dp

    return ResponsiveSpec(
        widthDp = w,
        heightDp = h,
        tier = tier,
        useSideRail = useSideRail,
        isTwoPaneTuner = isTwoPaneTuner,
        songGridColumns = songCols,
        chordGridColumns = chordCols,
        horizontalPadding = hPad,
        gaugeHeight = gaugeH,
        noteFontSp = noteSp,
        isCompactHeight = isCompactHeight,
        tunerNoteFontSp = tunerNoteSp,
        headstockCanvasHeight = headstockCanvasH,
        headstockPegMinHeight = headstockPegMinH
    )
}

@Composable
fun rememberResponsiveSpec(): ResponsiveSpec {
    val cfg = LocalConfiguration.current
    val density = LocalDensity.current
    return computeResponsiveSpec(cfg.screenWidthDp, cfg.screenHeightDp, density.fontScale)
}
