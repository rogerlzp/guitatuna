package com.indiematrix.swipepurge.ui.components

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.indiematrix.swipepurge.data.PurgeAuditExporter
import com.indiematrix.swipepurge.data.PurgeAuditLogEntity
import com.indiematrix.swipepurge.model.PurgeBatchCoordinator
import com.indiematrix.swipepurge.model.StorageFormatter
import com.indiematrix.swipepurge.ui.theme.NeonPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 诚实回收站账本（Room v8 PurgeAuditLog）：
 * - 严格区分「已移入系统 30 天回收站（清空后才释放空间）」与「已确认永久删除」，绝不虚标「已释放 X GB」
 * - 外部跳转系统相册仅做 best-effort Intent + ActivityNotFoundException / SecurityException 兜底指引
 * - 仅导出目录分类统计 JSON（零文件名、零路径、零联网）
 */
@Composable
fun PurgeAuditDialog(
    logs: List<PurgeAuditLogEntity>,
    onClearLogs: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var guideMessage by remember { mutableStateOf<String?>(null) }
    val timeFmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.US) }

    val totalConfirmedTrashedBytes = remember(logs) {
        logs.filter { it.status == PurgeBatchCoordinator.STATUS_CONFIRMED_TRASHED }
            .sumOf { it.confirmedTrashedBytes }
    }
    val totalConfirmedDeletedBytes = remember(logs) {
        logs.filter { it.status == PurgeBatchCoordinator.STATUS_CONFIRMED_DELETED }
            .sumOf { it.confirmedTrashedBytes }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = NeonPalette.CardSurface,
            border = BorderStroke(1.dp, NeonPalette.CardBorder),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 680.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "📋 30 天回收站与清理账本",
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp
                        )
                        Text(
                            text = "仅记录本机确认批次 · 不含文件路径 · 零联网",
                            color = NeonPalette.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                    Text(
                        text = "✕",
                        color = NeonPalette.TextMuted,
                        fontSize = 18.sp,
                        modifier = Modifier.clickable(onClick = onDismiss)
                    )
                }

                // Honest summary cards — never conflate 30-day trash with freed disk space
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = NeonPalette.DeepSurface,
                        border = BorderStroke(1.dp, NeonPalette.CyberCyan.copy(alpha = 0.45f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "移入系统回收站",
                                color = NeonPalette.CyberCyan,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = StorageFormatter.formatSize(totalConfirmedTrashedBytes),
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "清空系统回收站后释放",
                                color = NeonPalette.TextMuted,
                                fontSize = 9.5.sp
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = NeonPalette.DeepSurface,
                        border = BorderStroke(1.dp, NeonPalette.PurgeRose.copy(alpha = 0.4f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "确认永久删除",
                                color = NeonPalette.PurgeRose,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = StorageFormatter.formatSize(totalConfirmedDeletedBytes),
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "实际占用以系统存储为准",
                                color = NeonPalette.TextMuted,
                                fontSize = 9.5.sp
                            )
                        }
                    }
                }

                guideMessage?.let { msg ->
                    Text(
                        text = msg,
                        color = NeonPalette.StarAmber,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }

                // Batch list
                if (logs.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(NeonPalette.DeepSurface)
                            .padding(vertical = 26.dp, horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "暂无清理批次记录。\n每次向系统发起回收站或删除确认后都会如实记录在此。",
                            color = NeonPalette.TextMuted,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        logs.forEach { entry ->
                            val statusColor = when (entry.status) {
                                PurgeBatchCoordinator.STATUS_CONFIRMED_TRASHED -> NeonPalette.CyberCyan
                                PurgeBatchCoordinator.STATUS_CONFIRMED_DELETED -> NeonPalette.PurgeRose
                                PurgeBatchCoordinator.STATUS_EXPORTED_ORIGINAL_KEPT -> NeonPalette.KeepEmerald
                                PurgeBatchCoordinator.STATUS_CANCELLED -> NeonPalette.StarAmber
                                else -> NeonPalette.TextMuted
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = NeonPalette.DeepSurface,
                                border = BorderStroke(1.dp, NeonPalette.CardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = timeFmt.format(Date(entry.createdAtMs)),
                                            color = NeonPalette.TextSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "${entry.confirmedCount}/${entry.requestedCount} 项 · ${
                                                StorageFormatter.formatSize(
                                                    if (entry.confirmedTrashedBytes > 0L) entry.confirmedTrashedBytes else entry.requestedBytes
                                                )
                                            }",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Text(
                                        text = PurgeBatchCoordinator.formatAuditStatusLabel(entry.status),
                                        color = statusColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (entry.sourceSummary.isNotBlank()) {
                                        Text(
                                            text = "来源分布：${entry.sourceSummary}",
                                            color = NeonPalette.TextMuted,
                                            fontSize = 10.5.sp
                                        )
                                    }
                                    if (entry.note.isNotBlank()) {
                                        Text(
                                            text = entry.note,
                                            color = NeonPalette.TextMuted,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Best-effort gallery open + local JSON ShareSheet export
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val opened = try {
                                val galleryIntent = Intent(Intent.ACTION_VIEW).apply {
                                    type = "image/*"
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(galleryIntent)
                                true
                            } catch (_: ActivityNotFoundException) {
                                false
                            } catch (_: SecurityException) {
                                false
                            } catch (_: Throwable) {
                                false
                            }
                            guideMessage = if (opened) {
                                "💡 不同机型系统相册路径不同，请在相册中打开「最近删除 / 回收站」核查或恢复文件。"
                            } else {
                                "未能直接拉起系统相册，请手动打开系统相册 →「最近删除 / 回收站」查看或恢复。"
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NeonPalette.CyberCyan),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("打开系统相册", color = NeonPalette.CyberCyan, fontSize = 11.5.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            val json = PurgeAuditExporter.formatLocalReportJson(logs)
                            runCatching {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "SwipePurge 本地回收站账本（不含文件路径）")
                                    putExtra(Intent.EXTRA_TEXT, json)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "本地导出审计记录"))
                            }.onFailure {
                                guideMessage = "当前环境没有可接收文本的系统分享目标"
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NeonPalette.CardBorder),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("导出本地记录", color = NeonPalette.TextSecondary, fontSize = 11.5.sp)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            onClearLogs()
                            guideMessage = "已清空本应用记录（不影响系统回收站中的任何文件）"
                        },
                        enabled = logs.isNotEmpty()
                    ) {
                        Text(
                            text = "清空本地记录（不影响回收站）",
                            color = if (logs.isNotEmpty()) NeonPalette.TextMuted else NeonPalette.TextMuted.copy(alpha = 0.4f),
                            fontSize = 10.5.sp
                        )
                    }
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.CardElevated)
                    ) {
                        Text("关闭", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
