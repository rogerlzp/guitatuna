package com.indiematrix.swipepurge.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.indiematrix.swipepurge.engine.CalibLabel
import com.indiematrix.swipepurge.engine.CalibrationExporter
import com.indiematrix.swipepurge.engine.CalibrationMath
import com.indiematrix.swipepurge.engine.EmbeddingThresholds
import com.indiematrix.swipepurge.ui.theme.NeonPalette
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * 真机阈值标定实验室（开发者）：本机提取数字特征、实时评估召回/误合并、导出 JSON。
 * 全程不保存照片像素/文件名/URI，不联网。
 */
@Composable
fun CalibrationLabDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf<List<CalibrationExporter.CalibGroup>>(emptyList()) }
    var statusHint by remember { mutableStateOf<String?>(null) }
    var isComputing by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var pendingLabel by remember { mutableStateOf<CalibLabel?>(null) }

    LaunchedEffect(Unit) {
        groups = CalibrationExporter.loadSession(context)
    }

    val pickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8)
    ) { uris ->
        val label = pendingLabel
        pendingLabel = null
        if (label == null) return@rememberLauncherForActivityResult
        if (uris.size < 2) {
            statusHint = "每组至少 2 张"
            return@rememberLauncherForActivityResult
        }
        statusHint = null
        isComputing = true
        val groupId = (groups.maxOfOrNull { it.groupId } ?: 0) + 1
        scope.launch {
            val images = CalibrationExporter.computeGroup(context, groupId, label, uris)
            if (images.size < 2) {
                statusHint = "每组至少 2 张（部分照片解码失败）"
            } else {
                val updated = groups + CalibrationExporter.CalibGroup(groupId, label, images)
                groups = updated
                CalibrationExporter.saveSession(context, updated)
            }
            isComputing = false
        }
    }

    val burstCount = groups.count { it.label == CalibLabel.BURST }
    val notBurstCount = groups.count { it.label == CalibLabel.NOT_BURST }
    val pairs = remember(groups) { CalibrationMath.buildPairs(groups.flatMap { it.images }) }
    val summary = remember(pairs) { CalibrationMath.evaluate(pairs) }
    fun pct(value: Float): String = String.format(Locale.US, "%.1f", value * 100f)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = NeonPalette.ObsidianBg,
            border = BorderStroke(1.dp, NeonPalette.ElectricViolet),
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "🧪 阈值标定实验室（开发者）",
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = onDismiss) {
                        Text("✕", color = NeonPalette.TextMuted, fontSize = 18.sp)
                    }
                }

                Text(
                    text = "连拍组 $burstCount/50 · 像但不是连拍 $notBurstCount/50",
                    color = NeonPalette.CyberCyan,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "每组选 2–8 张：连拍组覆盖人像/风景/宠物/美食/文档/夜景；「像但不是连拍」选同地不同天、同衣服不同场景等易混淆照片。目标各 50 组（最低 30 组）。",
                    color = NeonPalette.TextMuted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            pendingLabel = CalibLabel.BURST
                            pickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NeonPalette.KeepEmerald)
                    ) {
                        Text("➕ 添加一组连拍", color = NeonPalette.KeepEmerald, fontSize = 11.5.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            pendingLabel = CalibLabel.NOT_BURST
                            pickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NeonPalette.NeonMagenta)
                    ) {
                        Text("➕ 添加一组「像但不是连拍」", color = NeonPalette.NeonMagenta, fontSize = 11.sp)
                    }
                }

                if (isComputing) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.padding(end = 10.dp))
                        Text("正在本机计算特征…", color = NeonPalette.CyberCyan, fontSize = 12.sp)
                    }
                } else if (statusHint != null) {
                    Text(statusHint!!, color = NeonPalette.StarAmber, fontSize = 12.sp)
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = NeonPalette.CardSurface,
                    border = BorderStroke(1.dp, NeonPalette.CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "当前阈值（${EmbeddingThresholds.CALIBRATION_TAG}）：连拍召回 ${pct(summary.recall)}% · 相似非连拍误合并 ${pct(summary.hardFalseMergeRate)}%",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "连拍对 ${summary.positives} · 相似非连拍对 ${summary.hardNegatives} · 跨组连拍对 ${summary.easyNegatives}",
                            color = NeonPalette.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(groups, key = { it.groupId }) { group ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${if (group.label == CalibLabel.BURST) "连拍" else "像但不是连拍"} #${group.groupId} · ${group.images.size} 张",
                                color = if (group.label == CalibLabel.BURST) NeonPalette.KeepEmerald else NeonPalette.NeonMagenta,
                                fontSize = 12.sp
                            )
                            TextButton(
                                onClick = {
                                    val updated = groups.filter { it.groupId != group.groupId }
                                    groups = updated
                                    CalibrationExporter.saveSession(context, updated)
                                }
                            ) {
                                Text("删除", color = NeonPalette.PurgeRose, fontSize = 11.sp)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = {
                            val updated = groups.dropLast(1)
                            groups = updated
                            CalibrationExporter.saveSession(context, updated)
                        },
                        enabled = groups.isNotEmpty()
                    ) {
                        Text("撤销上一组", color = NeonPalette.TextSecondary, fontSize = 12.sp)
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(onClick = { showClearConfirm = true }, enabled = groups.isNotEmpty()) {
                        Text("清空全部", color = NeonPalette.PurgeRose, fontSize = 12.sp)
                    }
                }

                Button(
                    onClick = {
                        if (groups.isNotEmpty()) {
                            CalibrationExporter.exportAndShare(context, groups)
                        } else {
                            statusHint = "请先添加至少 2 组照片"
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.ElectricViolet),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("📤 导出标定数据 (JSON)", color = Color.White, fontWeight = FontWeight.SemiBold)
                }

                Text(
                    text = "只导出数字特征（哈希 / 128 维向量 / 拍摄时间），不含任何照片像素或文件名，App 仍无联网权限",
                    color = NeonPalette.TextMuted,
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(2.dp))
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清空全部标定数据？", color = Color.White) },
            text = { Text("将删除本机保存的所有标定分组（仅数值特征），此操作不可撤销。", color = NeonPalette.TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    CalibrationExporter.clearSession(context)
                    groups = emptyList()
                    statusHint = null
                    showClearConfirm = false
                }) {
                    Text("确认清空", color = NeonPalette.PurgeRose)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("取消", color = NeonPalette.TextMuted)
                }
            }
        )
    }
}
