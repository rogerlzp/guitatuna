package com.indiematrix.swipepurge.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.indiematrix.swipepurge.model.FilterMode
import com.indiematrix.swipepurge.model.StorageFormatter
import com.indiematrix.swipepurge.ui.theme.NeonPalette

data class HeroCategoryChip(
    val label: String,
    val bytes: Long,
    val count: Int,
    val targetFilter: FilterMode
)

data class HeroSavingsEstimate(
    val totalReclaimBytes: Long,
    val exactDupCopyCount: Int,
    val exactDupCopyBytes: Long,
    val chips: List<HeroCategoryChip>,
    val topJumpFilter: FilterMode
)

/**
 * 「打开就爽」首屏价值卡（v3.4.0）：
 * - 直接显示预计可释放空间（仅计入未受保护、非原件、非连拍最佳帧的 PENDING 项）
 * - 展示最多 3 个高收益分类标签 + 单一主按钮（有 100% 重复时一键清副本，否则直达最大收益分类）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeroSavingsCard(
    estimate: HeroSavingsEstimate,
    isDupDetecting: Boolean,
    cumulativeFreedBytes: Long = 0L,
    isPartialAccess: Boolean = false,
    onRequestMorePhotos: (() -> Unit)? = null,
    onPrimaryAction: () -> Unit,
    onChipClick: (FilterMode) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = NeonPalette.DeepSurface,
        border = BorderStroke(1.2.dp, NeonPalette.KeepEmerald.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color(0xFF0E2925),
                            NeonPalette.DeepSurface
                        )
                    )
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (isDupDetecting) "正在比对 100% 重复…" else "预计可无痛释放",
                            color = NeonPalette.TextSecondary,
                            fontSize = 11.sp
                        )
                        if (isPartialAccess && onRequestMorePhotos != null) {
                            Text(
                                text = "仅已选照片 · 添加更多",
                                color = NeonPalette.CyberCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable(onClick = onRequestMorePhotos)
                            )
                        } else if (cumulativeFreedBytes > 0L) {
                            Text(
                                text = "累计腾出 ${StorageFormatter.formatSize(cumulativeFreedBytes)}",
                                color = NeonPalette.KeepEmerald,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Text(
                        text = StorageFormatter.formatSize(estimate.totalReclaimBytes),
                        color = NeonPalette.KeepEmerald,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .semantics {
                            role = Role.Button
                            contentDescription = "关闭首屏空间建议卡"
                        }
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    Text("✕", color = NeonPalette.TextMuted, fontSize = 13.sp)
                }
            }

            if (estimate.chips.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    estimate.chips.take(3).forEach { chip ->
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(NeonPalette.CardElevated)
                                .clickable { onChipClick(chip.targetFilter) }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "${chip.label} ${chip.count} · ${StorageFormatter.formatSize(chip.bytes)}",
                                color = Color.White,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            Button(
                onClick = onPrimaryAction,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.KeepEmerald),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
            ) {
                val cta = if (estimate.exactDupCopyCount > 0) {
                    "⚡ 一键清 100% 重复 · 可省 ${StorageFormatter.formatSize(estimate.exactDupCopyBytes)}"
                } else {
                    "去整理最大空间项（${estimate.topJumpFilter.label}）→"
                }
                Text(
                    text = cta,
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
