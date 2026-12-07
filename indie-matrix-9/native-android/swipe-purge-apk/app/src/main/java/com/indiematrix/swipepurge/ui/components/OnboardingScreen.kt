package com.indiematrix.swipepurge.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.indiematrix.swipepurge.model.DeviceStorageInfo
import com.indiematrix.swipepurge.model.StorageFormatter
import com.indiematrix.swipepurge.ui.theme.NeonPalette
import java.util.Locale

@Composable
fun OnboardingScreen(
    storageInfo: DeviceStorageInfo,
    onGrantAndScanSystem: () -> Unit,
    onEnterSandboxDemo: () -> Unit
) {
    var step by remember { mutableIntStateOf(0) }
    val selectedPains = remember { mutableStateListOf(0, 1) }

    val painOptions = listOf(
        Triple("📸", "连拍 10 张只发 1 张", "每次拍照狂按快门，剩下 9 张近似废片常年堆积占满闪存"),
        Triple("📱", "临时截屏过期不删", "取件码、外卖券、群聊截图散落各处，翻找原图大海捞针"),
        Triple("🌫️", "手抖糊片/口袋误触", "夜拍虚影、对焦失败废片默默吃掉数 GB 宝贵空间"),
        Triple("🚨", "拍视频突发空间告急", "关键时刻弹窗『存储空间不足』，只能手忙脚乱盲删照片")
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF150B2E),
                        NeonPalette.ObsidianBg,
                        Color(0xFF0C081D)
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Step Indicator & Skip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(3) { idx ->
                        val active = idx <= step
                        Box(
                            modifier = Modifier
                                .height(6.dp)
                                .width(if (idx == step) 34.dp else 16.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) {
                                        Brush.horizontalGradient(
                                            listOf(NeonPalette.ElectricViolet, NeonPalette.NeonMagenta)
                                        )
                                    } else {
                                        Brush.horizontalGradient(
                                            listOf(NeonPalette.CardBorder, NeonPalette.CardBorder)
                                        )
                                    }
                                )
                        )
                    }
                }

                Text(
                    text = "步骤 ${step + 1} / 3",
                    color = NeonPalette.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Main Step Content
            AnimatedContent(
                targetState = step,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                label = "onboarding_step"
            ) { currentStep ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    when (currentStep) {
                        0 -> {
                            StorageBadgePill("🩺 第一步 · 手机闪存焦虑痛点诊断")
                            Text(
                                text = "你的相册正在被多少\n「隐形废片」悄悄吞噬？",
                                color = NeonPalette.TextPrimary,
                                fontSize = 26.sp,
                                lineHeight = 33.sp,
                                fontWeight = FontWeight.ExtraBold
                            )

                            // Live Hardware Flash Storage Bar
                            val pct = (storageInfo.usedFraction * 100f)
                            val animFrac by animateFloatAsState(
                                targetValue = storageInfo.usedFraction,
                                animationSpec = tween(700),
                                label = "storage_bar"
                            )
                            Surface(
                                color = NeonPalette.CardSurface,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, NeonPalette.CardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "💾 本机物理闪存实时负载",
                                            color = NeonPalette.TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                        Text(
                                            text = String.format(Locale.US, "%.1f%% 已用", pct),
                                            color = if (pct > 75f) NeonPalette.PurgeRose else NeonPalette.CyberCyan,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 14.sp
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(10.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF0D0A1A))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(animFrac)
                                                .height(10.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    Brush.horizontalGradient(
                                                        listOf(
                                                            NeonPalette.ElectricViolet,
                                                            NeonPalette.NeonMagenta,
                                                            NeonPalette.PurgeRose
                                                        )
                                                    )
                                                )
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "已用 ${StorageFormatter.formatSize(storageInfo.usedBytes)} / 总计 ${StorageFormatter.formatSize(storageInfo.totalBytes)}（剩余可用 ${StorageFormatter.formatSize(storageInfo.freeBytes)}）",
                                        color = NeonPalette.TextMuted,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            Text(
                                text = "勾选你最头疼的相册症状（可多选）：",
                                color = NeonPalette.TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )

                            painOptions.forEachIndexed { idx, (emoji, title, desc) ->
                                val isSelected = selectedPains.contains(idx)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(
                                            if (isSelected) NeonPalette.CardElevated else NeonPalette.DeepSurface
                                        )
                                        .border(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) NeonPalette.ElectricViolet else NeonPalette.CardBorder,
                                            shape = RoundedCornerShape(16.dp)
                                        )
                                        .clickable {
                                            if (isSelected && selectedPains.size > 1) {
                                                selectedPains.remove(idx)
                                            } else if (!isSelected) {
                                                selectedPains.add(idx)
                                            }
                                        }
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(text = emoji, fontSize = 24.sp)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = title,
                                            color = NeonPalette.TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp
                                        )
                                        Text(
                                            text = desc,
                                            color = NeonPalette.TextMuted,
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isSelected) NeonPalette.ElectricViolet else Color.Transparent
                                            )
                                            .border(1.5.dp, NeonPalette.TextSecondary, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSelected) {
                                            Text("✓", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }

                        1 -> {
                            StorageBadgePill("🧠 第二步 · 端侧原生视觉分拣黑科技")
                            Text(
                                text = "探探式左滑删废片\nAI 帮你揪出每一张冗余照",
                                color = NeonPalette.TextPrimary,
                                fontSize = 26.sp,
                                lineHeight = 33.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "基于 Kotlin 原生像素矩阵运算，不申请任何联网权限，私密照片 100% 留在手机本地。",
                                color = NeonPalette.TextMuted,
                                fontSize = 13.sp
                            )

                            FeatureHighlightCard(
                                badge = "64-BIT DHASH 感知哈希",
                                emoji = "👯",
                                title = "连拍相似组自动聚类 + 最佳照加冕",
                                desc = "实时提取 9×8 灰度梯度指纹，汉明距离 ≤ 10 自动归入同一连拍组，并对比清晰度为你标出『👑 最佳保留推荐』。",
                                accent = NeonPalette.ElectricViolet
                            )
                            FeatureHighlightCard(
                                badge = "LAPLACIAN 二阶边缘算子",
                                emoji = "🌫️",
                                title = "手抖模糊照 & 截图专区精准分流",
                                desc = "计算拉普拉斯卷积方差评分，一键筛出失焦糊片与 Screenshots 过期截图，告别肉眼逐张排查。",
                                accent = NeonPalette.CyberCyan
                            )
                            FeatureHighlightCard(
                                badge = "MEDIASTORE 物理闪存清理",
                                emoji = "🔥",
                                title = "左滑暂存防误删 · 系统授权真释放",
                                desc = "左滑先入待删回收站并支持随时撤回；二次确认时调用 Android 系统级 MediaStore.createDeleteRequest 彻底释放手机闪存！",
                                accent = NeonPalette.PurgeRose
                            )
                        }

                        else -> {
                            StorageBadgePill("🚀 第三步 · 诊断完成 · 准备释放闪存")
                            Text(
                                text = "平均每 5 分钟畅快左滑\n即可腾出 1.5 ~ 6.8 GB 空间",
                                color = NeonPalette.TextPrimary,
                                fontSize = 25.sp,
                                lineHeight = 32.sp,
                                fontWeight = FontWeight.ExtraBold
                            )

                            Surface(
                                color = NeonPalette.CardElevated,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.5.dp, NeonPalette.ElectricViolet),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "📋 你的专属清理处方已生成",
                                        color = NeonPalette.TextSecondary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = "• 命中痛点 ${selectedPains.size} 项：优先为你开启「按月闯关 + 连拍相似组 + 模糊/截图专清」四维雷达\n" +
                                            "• 隐私安全等级：🔒 零网络权限 APK（AndroidManifest 未声明 INTERNET）\n" +
                                            "• 删除安全机制：Android 系统原生确认弹窗双重护航",
                                        color = NeonPalette.TextPrimary,
                                        fontSize = 13.sp,
                                        lineHeight = 20.sp
                                    )
                                }
                            }

                            Surface(
                                color = NeonPalette.DeepSurface,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, NeonPalette.CardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(15.dp)) {
                                    Text(
                                        text = "🧪 无照片模拟器 / 免授权快速体验提示",
                                        color = NeonPalette.StarAmber,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "若当前测试机相册为空或暂不授予权限，可随时点击下方「沙盒模拟 24 张演示照片模式」，由 Canvas 动态生成真实像素连拍/糊片/截图完整跑通端侧视觉算法！",
                                        color = NeonPalette.TextMuted,
                                        fontSize = 12.sp,
                                        lineHeight = 18.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Navigation Buttons
            if (step < 2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (step > 0) {
                        OutlinedButton(
                            onClick = { step -= 1 },
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, NeonPalette.CardBorder),
                            modifier = Modifier
                                .height(54.dp)
                                .weight(0.38f)
                        ) {
                            Text("上一步", color = NeonPalette.TextSecondary)
                        }
                    }
                    Button(
                        onClick = { step += 1 },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.ElectricViolet),
                        modifier = Modifier
                            .height(54.dp)
                            .weight(1f)
                    ) {
                        Text(
                            text = if (step == 0) "生成诊断方案 →" else "下一步 · 开始清理 →",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onGrantAndScanSystem,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.ElectricViolet),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                    ) {
                        Text(
                            text = "⚡ 授权扫描系统相册 · 释放真机闪存",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    }

                    OutlinedButton(
                        onClick = onEnterSandboxDemo,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.2.dp, NeonPalette.CyberCyan),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text(
                            text = "🧪 免授权进入 24 张沙盒模拟照片演练",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NeonPalette.CyberCyan,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageBadgePill(text: String) {
    Surface(
        color = NeonPalette.CardElevated,
        shape = CircleShape,
        border = BorderStroke(1.dp, NeonPalette.ElectricViolet.copy(alpha = 0.6f))
    ) {
        Text(
            text = text,
            color = NeonPalette.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun FeatureHighlightCard(
    badge: String,
    emoji: String,
    title: String,
    desc: String,
    accent: Color
) {
    Surface(
        color = NeonPalette.CardSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(15.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Text(text = emoji, fontSize = 22.sp)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = badge,
                    color = accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = title,
                    color = NeonPalette.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = desc,
                    color = NeonPalette.TextMuted,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
        }
    }
}
