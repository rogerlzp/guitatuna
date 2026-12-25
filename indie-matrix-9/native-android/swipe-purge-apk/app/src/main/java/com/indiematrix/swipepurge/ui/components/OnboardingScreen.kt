package com.indiematrix.swipepurge.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.indiematrix.swipepurge.model.DeviceStorageInfo
import com.indiematrix.swipepurge.model.StorageFormatter
import com.indiematrix.swipepurge.ui.theme.NeonPalette

/**
 * v3.3 极简单屏欢迎页（彻底移除 3 步营销痛点问卷与价格锚定）：
 * - 直接呈现本机可用空间状态
 * - 3 条清晰透明的事实承诺（零联网 / 永久免费不限次 / 默认 30 天回收站）
 * - 一键开始整理或进入沙盒体验
 */
@Composable
fun OnboardingScreen(
    storageInfo: DeviceStorageInfo,
    onGrantAndScanSystem: () -> Unit,
    onEnterSandboxDemo: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NeonPalette.ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Spacer(modifier = Modifier.height(8.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(NeonPalette.CardElevated)
                        .border(1.2.dp, NeonPalette.KeepEmerald.copy(alpha = 0.6f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("🗂️", fontSize = 24.sp)
                }
                Column {
                    Text(
                        text = "滑滑清相册",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "SwipePurge v3.6 · 离线相册整理工具",
                        color = NeonPalette.TextMuted,
                        fontSize = 12.sp
                    )
                }
            }

            Text(
                text = "把几千张相册的整理\n变成轻松、安心的 5 分钟",
                color = Color.White,
                fontSize = 26.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.Bold
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = NeonPalette.DeepSurface,
                border = BorderStroke(1.dp, NeonPalette.CardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "本机存储概览",
                            color = NeonPalette.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "可用 ${StorageFormatter.formatSize(storageInfo.freeBytes)} / 共 ${StorageFormatter.formatSize(storageInfo.totalBytes)}",
                            color = NeonPalette.TextMuted,
                            fontSize = 11.5.sp
                        )
                    }
                    LinearProgressIndicator(
                        progress = { storageInfo.usedFraction },
                        color = if (storageInfo.usedFraction > 0.85f) NeonPalette.PurgeRose else NeonPalette.KeepEmerald,
                        trackColor = NeonPalette.CardElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CalmPillarRow(
                    icon = "🔒",
                    title = "100% 离线零联网权限",
                    desc = "人脸识别、中文截屏保护与视频压缩全部在本机完成，APK 不含 INTERNET 权限。"
                )
                CalmPillarRow(
                    icon = "🛡️",
                    title = "删除前先进待删区确认",
                    desc = "Android 11 及以上默认移入系统 30 天回收站；常见证件票据截图默认保护，压缩视频保留原片。"
                )
                CalmPillarRow(
                    icon = "✨",
                    title = "核心清理全部免费、不限张数",
                    desc = "没有每日限额，没有中途弹付费墙；按「重复 → 视频 → 连拍 → 按月」从易到难。"
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onGrantAndScanSystem,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.KeepEmerald),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Text(
                    text = "开始整理本机相册",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            OutlinedButton(
                onClick = onEnterSandboxDemo,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, NeonPalette.CardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(
                    text = "先用 33 项示例相册体验",
                    color = NeonPalette.TextSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Text(
                text = "支持 Android 14「仅选择部分照片」授权",
                color = NeonPalette.TextMuted,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp)
            )
        }
    }
}

@Composable
private fun CalmPillarRow(icon: String, title: String, desc: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(NeonPalette.CardSurface)
                .border(1.dp, NeonPalette.CardBorder, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(icon, fontSize = 16.sp)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = desc,
                color = NeonPalette.TextMuted,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
        }
    }
}
