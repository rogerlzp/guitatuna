package com.indiematrix.swipepurge.ui.components

import android.graphics.Bitmap
import android.widget.VideoView
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.util.UnstableApi
import com.indiematrix.swipepurge.engine.MediaStoreScanner
import com.indiematrix.swipepurge.engine.MotionPhotoStripper
import com.indiematrix.swipepurge.engine.OnDeviceEmbeddingEngine
import com.indiematrix.swipepurge.engine.PreferenceLearner
import com.indiematrix.swipepurge.engine.VideoCompressResult
import com.indiematrix.swipepurge.engine.VideoCompressor
import com.indiematrix.swipepurge.model.GalleryAccessMode
import com.indiematrix.swipepurge.model.GalleryPermissionState
import com.indiematrix.swipepurge.model.MediaType
import com.indiematrix.swipepurge.model.OcrShieldState
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PhotoStatus
import com.indiematrix.swipepurge.model.PurgeBattleReport
import com.indiematrix.swipepurge.model.PurgeMode
import com.indiematrix.swipepurge.model.StorageFormatter
import com.indiematrix.swipepurge.model.VideoCompressPreset
import com.indiematrix.swipepurge.ui.theme.NeonPalette
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * 待删回收站二次确认面板：
 * 支持勾选/反选、单张一键恢复，以及拉起 Android 系统级 MediaStore.createDeleteRequest 物理删除！
 */
@Composable
fun TrashBinScreen(
    trashedPhotos: List<PhotoItem>,
    purgeMode: PurgeMode,
    onPurgeModeChange: (PurgeMode) -> Unit,
    supportsSafeTrash: Boolean,
    onToggleCheck: (String) -> Unit,
    onSelectAllToggle: () -> Unit,
    onRestorePhoto: (String) -> Unit,
    onCloseBackToSwipe: () -> Unit,
    onConfirmPhysicalPurge: () -> Unit,
    modifier: Modifier = Modifier
) {
    val checkedPhotos = trashedPhotos.filter { it.checkedInTrash }
    val checkedBytes = checkedPhotos.sumOf { it.sizeBytes }
    val hasRealMedia = checkedPhotos.any { !it.isSandbox && it.contentUri != null }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NeonPalette.ObsidianBg)
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "🗑️ 待删回收站 · 二次确认",
                    color = NeonPalette.TextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp
                )
                Text(
                    text = if (hasRealMedia) {
                        if (supportsSafeTrash && purgeMode == PurgeMode.SAFE_TRASH_30D) {
                            "默认移入 Android 系统 30 天回收站，反悔随时可恢复"
                        } else {
                            "点击底部按钮将拉起 Android 系统级永久删除确认框"
                        }
                    } else {
                        "勾选确认要清理的照片/视频，误滑项点「恢复」即刻归位"
                    },
                    color = NeonPalette.TextMuted,
                    fontSize = 11.sp
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (trashedPhotos.isNotEmpty()) {
                    TextButton(onClick = onSelectAllToggle) {
                        Text("全选/反选", color = NeonPalette.TextSecondary, fontSize = 12.sp)
                    }
                }
                OutlinedButton(
                    onClick = onCloseBackToSwipe,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, NeonPalette.CardBorder),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text("返回滑屏", color = NeonPalette.TextPrimary, fontSize = 12.sp)
                }
            }
        }

        if (trashedPhotos.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("✨", fontSize = 48.sp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "待删回收站空空如也",
                        color = NeonPalette.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "在照片卡片上向左滑动，即可将冗余连拍、模糊照或过期截图暂存至此，确认无误后再彻底释放手机闪存。",
                        color = NeonPalette.TextMuted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(
                        onClick = onCloseBackToSwipe,
                        colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.ElectricViolet),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("👈 返回继续左滑分拣", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(trashedPhotos, key = { it.id }) { item ->
                    TrashGridCard(
                        photo = item,
                        onToggleCheck = { onToggleCheck(item.id) },
                        onRestore = { onRestorePhoto(item.id) }
                    )
                }
            }

            // Bottom Physical Purge Sticky Bar
            Surface(
                color = NeonPalette.DeepSurface,
                border = BorderStroke(1.dp, NeonPalette.CardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "已勾选 ${checkedPhotos.size} / ${trashedPhotos.size} 张待删废片",
                            color = NeonPalette.TextMuted,
                            fontSize = 12.sp
                        )
                        Text(
                            text = "预计释放 ${StorageFormatter.formatSize(checkedBytes)}",
                            color = NeonPalette.PurgeRose,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                    }

                    if (supportsSafeTrash) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val isSafe = purgeMode == PurgeMode.SAFE_TRASH_30D
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSafe) NeonPalette.KeepEmerald.copy(alpha = 0.22f) else NeonPalette.CardSurface)
                                    .border(1.2.dp, if (isSafe) NeonPalette.KeepEmerald else NeonPalette.CardBorder, RoundedCornerShape(12.dp))
                                    .clickable { onPurgeModeChange(PurgeMode.SAFE_TRASH_30D) }
                                    .padding(vertical = 8.dp, horizontal = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "🛡️ 系统30天回收站",
                                    color = if (isSafe) NeonPalette.KeepEmerald else NeonPalette.TextMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (!isSafe) NeonPalette.PurgeRose.copy(alpha = 0.22f) else NeonPalette.CardSurface)
                                    .border(1.2.dp, if (!isSafe) NeonPalette.PurgeRose else NeonPalette.CardBorder, RoundedCornerShape(12.dp))
                                    .clickable { onPurgeModeChange(PurgeMode.PERMANENT_DELETE) }
                                    .padding(vertical = 8.dp, horizontal = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "🔥 永久彻底粉碎",
                                    color = if (!isSafe) NeonPalette.PurgeRose else NeonPalette.TextMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    val isSafeBtn = supportsSafeTrash && purgeMode == PurgeMode.SAFE_TRASH_30D
                    Button(
                        onClick = onConfirmPhysicalPurge,
                        enabled = checkedPhotos.isNotEmpty(),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSafeBtn) NeonPalette.KeepEmerald else NeonPalette.PurgeRose,
                            disabledContainerColor = NeonPalette.CardElevated
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                    ) {
                        val actionLabel = if (isSafeBtn) {
                            "🛡️ 移入系统30天回收站释放 (${StorageFormatter.formatSize(checkedBytes)})"
                        } else {
                            "🔥 从系统相册永久粉碎释放 (${StorageFormatter.formatSize(checkedBytes)})"
                        }
                        Text(
                            text = actionLabel,
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrashGridCard(
    photo: PhotoItem,
    onToggleCheck: () -> Unit,
    onRestore: () -> Unit
) {
    val context = LocalContext.current
    var thumb by remember(photo.id) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(photo.id) {
        thumb = MediaStoreScanner.loadBitmapForPhoto(context, photo, targetMaxSide = 256)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = NeonPalette.CardSurface,
        border = BorderStroke(
            width = if (photo.checkedInTrash) 1.8.dp else 1.dp,
            color = if (photo.checkedInTrash) NeonPalette.PurgeRose else NeonPalette.CardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.82f)
            .clickable(onClick = onToggleCheck)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val bmp = thumb
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = photo.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.45f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.82f)
                            )
                        )
                    )
            )

            // Top row: checkbox + size
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(
                            if (photo.checkedInTrash) NeonPalette.PurgeRose else Color.Black.copy(alpha = 0.55f)
                        )
                        .border(1.5.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (photo.checkedInTrash) {
                        Text("✓", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xCC090714))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = StorageFormatter.formatSize(photo.sizeBytes),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Bottom row: filename + Restore pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = photo.displayName,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val tag = when {
                        photo.isProtectedDoc -> "🛡️ ${photo.protectedReason.ifBlank { "重要保护" }}"
                        photo.mediaType == MediaType.VIDEO -> "🎬 ${StorageFormatter.formatDuration(photo.durationMs)}"
                        photo.isBlurry -> "🌫️ 模糊照"
                        photo.similarGroupId != null -> "👯 连拍相似"
                        photo.isScreenshot -> "📱 截屏"
                        else -> photo.monthLabel
                    }
                    Text(text = tag, color = NeonPalette.TextSecondary, fontSize = 10.sp)
                }

                Spacer(modifier = Modifier.width(4.dp))

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(NeonPalette.KeepEmerald.copy(alpha = 0.9f))
                        .clickable(onClick = onRestore)
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "↩ 恢复",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

/**
 * 释放空间战报弹窗 (Purge Battle Report Modal)
 */
@Composable
fun PurgeBattleReportDialog(
    report: PurgeBattleReport,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = NeonPalette.CardSurface,
            border = BorderStroke(1.8.dp, NeonPalette.ElectricViolet),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {
            Column(
                modifier = Modifier
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF281754), NeonPalette.CardSurface, NeonPalette.ObsidianBg)
                        )
                    )
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(NeonPalette.ElectricViolet.copy(alpha = 0.22f))
                        .border(1.dp, NeonPalette.ElectricViolet, CircleShape)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = if (report.isSystemPhysicalPurge) {
                            if (report.purgeMode == PurgeMode.SAFE_TRASH_30D) {
                                "🛡️ 已安全移入系统 30 天回收站（随时可反悔）"
                            } else {
                                "🏆 真机闪存物理粉碎成功 · 清理战报"
                            }
                        } else {
                            "🧪 沙盒演练空间清理战报"
                        },
                        color = NeonPalette.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "整理完成",
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${report.timestampLabel} · 100% 端侧隐私引擎",
                    color = NeonPalette.TextMuted,
                    fontSize = 12.sp
                )

                Spacer(modifier = Modifier.height(18.dp))

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = NeonPalette.ObsidianBg.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, NeonPalette.KeepEmerald.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 18.dp, horizontal = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "本次成功释放存储空间",
                            color = NeonPalette.TextMuted,
                            fontSize = 12.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "+${StorageFormatter.formatSize(report.freedBytes)}",
                            color = NeonPalette.KeepEmerald,
                            fontSize = 36.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "🎬 折算可多拍约 ${StorageFormatter.estimate4KVideoMinutes(report.freedBytes)} 分钟 4K 高清视频",
                            color = NeonPalette.CyberCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val countText = if (report.videoCount > 0) {
                        "${report.purgedCount}项(含${report.videoCount}视频)"
                    } else {
                        "${report.purgedCount} 张"
                    }
                    StatMiniBox(
                        label = if (report.purgeMode == PurgeMode.SAFE_TRASH_30D && report.isSystemPhysicalPurge) "移入回收站" else "本次粉碎",
                        value = countText,
                        modifier = Modifier.weight(1f)
                    )
                    StatMiniBox("累计审阅", "${report.reviewedCount} 项", Modifier.weight(1f))
                    StatMiniBox("历史累计释放", StorageFormatter.formatSize(report.cumulativeFreedBytes), Modifier.weight(1f))
                }

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.ElectricViolet),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(
                        text = "继续整理",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun StatMiniBox(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = NeonPalette.DeepSurface,
        border = BorderStroke(1.dp, NeonPalette.CardBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                color = NeonPalette.TextMuted,
                fontSize = 10.sp,
                maxLines = 1
            )
        }
    }
}

/**
 * 头部应用工厂级 Pro 付费墙弹窗 (终身买断 ¥28 / 7天免费试用 + 免费续命额度)
 */
@Composable
fun ProPaywallDialog(
    isProUnlocked: Boolean,
    reasonBanner: String?,
    onUnlockProLifetime: () -> Unit,
    onStartFreeTrial: () -> Unit,
    onClaimBonusQuota: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedPlan by remember { mutableIntStateOf(0) } // 0 = Lifetime ¥28, 1 = 7-day Trial

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = NeonPalette.ObsidianBg,
            border = BorderStroke(1.5.dp, NeonPalette.NeonPurple),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF2B1254), NeonPalette.DeepSurface, NeonPalette.ObsidianBg)
                        )
                    )
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(NeonPalette.StarAmber.copy(alpha = 0.2f))
                            .border(1.dp, NeonPalette.StarAmber, CircleShape)
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "👑 SWIPEPURGE PRO · 旗舰完全体",
                            color = NeonPalette.StarAmber,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.1f))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("✕", color = Color.White, fontSize = 14.sp)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "告别天价周订阅套路\n一次买断，永久释放几十 GB 闪存",
                    color = Color.White,
                    fontSize = 22.sp,
                    lineHeight = 29.sp,
                    fontWeight = FontWeight.ExtraBold
                )

                if (!reasonBanner.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = reasonBanner,
                        color = NeonPalette.NeonMagenta,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Competitor anchor vs Our Lifetime Deal
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = NeonPalette.CardSurface,
                    border = BorderStroke(1.dp, NeonPalette.CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaywallPerkRow("♾️", "无限张数极速左滑审阅", "解除每日免费额度限制，上万张大相册一气呵成")
                        PaywallPerkRow("👯", "连拍组 AI 一键清理冗余", "自动保留拉普拉斯最高清最佳照，其余废片秒入回收站")
                        PaywallPerkRow("⚡", "模糊照 & 截图一键批量全清", "端侧 dHash + 二阶导数算力全开，省下买 512G 新机差价")
                        PaywallPerkRow("🔒", "零联网权限纯净买断承诺", "无广告 · 无后台上传 · 含未来全部原生功能升级")
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Plan 0: Lifetime Buyout
                PlanOptionCard(
                    selected = selectedPlan == 0,
                    badge = "🔥 92% 用户选择 · 独立开发者诚意买断",
                    title = "终身买断旗舰版",
                    subtitle = "一次支付永久有效 · 0 自动续费",
                    priceMain = "¥28",
                    priceStrike = "同类订阅 ¥1,980/年",
                    onClick = { selectedPlan = 0 }
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Plan 1: 7-Day Free Trial
                PlanOptionCard(
                    selected = selectedPlan == 1,
                    badge = "🎁 零门槛体验全功能",
                    title = "7 天 Pro 免费试用",
                    subtitle = "立即解锁全部 AI 批量智清特权，随时可取消",
                    priceMain = "¥0 试用",
                    priceStrike = "期满 ¥18/年",
                    onClick = { selectedPlan = 1 }
                )

                Spacer(modifier = Modifier.height(16.dp))

                if (isProUnlocked) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = NeonPalette.KeepEmerald.copy(alpha = 0.2f),
                        border = BorderStroke(1.dp, NeonPalette.KeepEmerald),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "✅ 当前已激活 Pro 尊享会员 · 无限畅滑与批量 AI 清理已全开",
                            color = NeonPalette.KeepEmerald,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else {
                    Button(
                        onClick = {
                            if (selectedPlan == 0) onUnlockProLifetime() else onStartFreeTrial()
                        },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.ElectricViolet),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                    ) {
                        Text(
                            text = if (selectedPlan == 0) {
                                "⚡ 立即 ¥28 买断解锁终身版"
                            } else {
                                "🎁 免费开启 7 天 Pro 全功能试用"
                            },
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    TextButton(
                        onClick = onClaimBonusQuota,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "暂不升级，免费领取今日 +20 张畅滑体验额度 →",
                            color = NeonPalette.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaywallPerkRow(icon: String, title: String, desc: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(text = icon, fontSize = 18.sp)
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(text = title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(text = desc, color = NeonPalette.TextMuted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun PlanOptionCard(
    selected: Boolean,
    badge: String,
    title: String,
    subtitle: String,
    priceMain: String,
    priceStrike: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) NeonPalette.CardElevated else NeonPalette.DeepSurface,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) NeonPalette.ElectricViolet else NeonPalette.CardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = badge,
                color = if (selected) NeonPalette.StarAmber else NeonPalette.TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = title, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    Text(text = subtitle, color = NeonPalette.TextMuted, fontSize = 11.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = priceMain,
                        color = if (selected) NeonPalette.CyberCyan else Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 22.sp
                    )
                    Text(
                        text = priceStrike,
                        color = NeonPalette.TextMuted,
                        fontSize = 10.sp,
                        textDecoration = TextDecoration.LineThrough
                    )
                }
            }
        }
    }
}

/**
 * 全屏双指缩放灯箱 & 视频预览/瘦身入口（技术详情默认折叠，让照片本身成为主角）
 */
@Composable
fun PhotoInspectDialog(
    photo: PhotoItem,
    onCompressVideo: ((PhotoItem) -> Unit)? = null,
    onFindSimilar: ((PhotoItem) -> Unit)? = null,
    onToggleManualProtect: ((PhotoItem, Int) -> Unit)? = null,
    motionPhotoBetaEnabled: Boolean = false,
    onMotionPhotoExported: ((PhotoItem, MotionPhotoStripper.MotionPhotoExportResult.Success) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showTechDetails by remember(photo.id) { mutableStateOf(false) }
    var motionExportBusy by remember(photo.id) { mutableStateOf(false) }
    var motionExportHint by remember(photo.id) { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color(0xF507060F),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = photo.displayName,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${photo.dateFormatted} · ${StorageFormatter.formatSize(photo.sizeBytes)} · ${photo.width}×${photo.height}",
                            color = NeonPalette.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("✕", color = Color.White, fontSize = 15.sp)
                    }
                }

                // Center viewport: VideoView OR Pinch-to-Zoom Image
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    if (photo.mediaType == MediaType.VIDEO) {
                        val videoUri = photo.contentUri
                        if (videoUri != null && !photo.isSandbox) {
                            var isPlaying by remember(photo.id) { mutableStateOf(true) }
                            var videoViewRef by remember(photo.id) { mutableStateOf<VideoView?>(null) }

                            DisposableEffect(photo.id) {
                                onDispose { runCatching { videoViewRef?.stopPlayback() } }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clickable {
                                        val vv = videoViewRef ?: return@clickable
                                        if (vv.isPlaying) {
                                            vv.pause()
                                            isPlaying = false
                                        } else {
                                            vv.start()
                                            isPlaying = true
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                AndroidView(
                                    factory = { ctx ->
                                        VideoView(ctx).apply {
                                            setVideoURI(videoUri)
                                            setOnPreparedListener { mp ->
                                                mp.isLooping = true
                                                mp.setVolume(0f, 0f)
                                                start()
                                            }
                                            videoViewRef = this
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(12.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.65f))
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = if (isPlaying) "静音循环 · 点击暂停" else "已暂停 · 点击播放",
                                        color = Color.White,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        } else {
                            var sandboxThumb by remember(photo.id) { mutableStateOf<Bitmap?>(null) }
                            LaunchedEffect(photo.id) {
                                sandboxThumb = MediaStoreScanner.loadBitmapForPhoto(context, photo, targetMaxSide = 800)
                            }
                            sandboxThumb?.let { bmp ->
                                if (!bmp.isRecycled) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = photo.displayName,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black.copy(alpha = 0.68f))
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "示例视频 (${StorageFormatter.formatDuration(photo.durationMs)})\n真机相册可在此静音循环播放",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        var zoomBmp by remember(photo.id) { mutableStateOf<Bitmap?>(null) }
                        var scale by remember(photo.id) { mutableFloatStateOf(1f) }
                        var offset by remember(photo.id) { mutableStateOf(Offset.Zero) }

                        LaunchedEffect(photo.id) {
                            zoomBmp = MediaStoreScanner.loadBitmapForPhoto(context, photo, targetMaxSide = 1280)
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(photo.id) {
                                    detectTapGestures(
                                        onDoubleTap = {
                                            if (scale > 1.2f) {
                                                scale = 1f
                                                offset = Offset.Zero
                                            } else {
                                                scale = 2.6f
                                            }
                                        }
                                    )
                                }
                                .pointerInput(photo.id) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        val nextScale = (scale * zoom).coerceIn(1f, 5f)
                                        scale = nextScale
                                        offset = if (nextScale > 1.01f) {
                                            offset + pan
                                        } else {
                                            Offset.Zero
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            zoomBmp?.let { bmp ->
                                if (!bmp.isRecycled) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = photo.displayName,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer(
                                                scaleX = scale,
                                                scaleY = scale,
                                                translationX = offset.x,
                                                translationY = offset.y
                                            )
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(10.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (scale > 1.05f) String.format(Locale.US, "放大 %.1fx · 双击复位", scale) else "双指捏合或双击放大查看对焦细节",
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 10.5.sp
                                )
                            }
                        }
                    }
                }

                // Bottom actions + collapsible technical details
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (photo.isProtectedDoc) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = NeonPalette.KeepEmerald.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, NeonPalette.KeepEmerald),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "🛡️ 已识别重要凭证（${photo.protectedReason}），批量清理截屏时自动跳过",
                                color = NeonPalette.KeepEmerald,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (photo.faceCount > 0) {
                        val eyesTxt = if (photo.eyesOpenProb >= 0f) "${(photo.eyesOpenProb * 100).toInt()}%" else "未知"
                        val smileTxt = if (photo.smileProb >= 0f) "${(photo.smileProb * 100).toInt()}%" else "未知"
                        Text(
                            text = "👤 检出 ${photo.faceCount} 人 · 睁眼 $eyesTxt · 微笑 $smileTxt · 人像评分 ${String.format(Locale.US, "%.1f", photo.faceScore)}",
                            color = NeonPalette.TextSecondary,
                            fontSize = 11.5.sp
                        )
                    }

                    if (showTechDetails) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = NeonPalette.DeepSurface,
                            border = BorderStroke(1.dp, NeonPalette.CardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (photo.mediaType == MediaType.IMAGE) {
                                    Canvas(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    ) {
                                        val cw = size.width / 8f
                                        val ch = size.height / 8f
                                        for (r in 0 until 8) {
                                            for (c in 0 until 8) {
                                                val bitOn = ((photo.dHash ushr (r * 8 + c)) and 1L) == 1L
                                                drawRect(
                                                    color = if (bitOn) NeonPalette.CyberCyan else Color(0xFF100C24),
                                                    topLeft = Offset(c * cw, r * ch),
                                                    size = Size(cw, ch)
                                                )
                                            }
                                        }
                                    }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "路径: ${photo.relativePath}",
                                        color = NeonPalette.TextMuted,
                                        fontSize = 10.5.sp
                                    )
                                    if (photo.mediaType == MediaType.IMAGE) {
                                        Text(
                                            text = "dHash: 0x${photo.dHashHex.uppercase(Locale.US)} · 锐度 ${String.format(Locale.US, "%.1f", photo.sharpnessScore)}",
                                            color = NeonPalette.TextSecondary,
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                    if (photo.fullHashHex.isNotBlank()) {
                                        Text(
                                            text = "SHA-256: ${photo.fullHashHex.take(16)}…",
                                            color = NeonPalette.KeepEmerald,
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                    if (photo.aestheticScore >= 0f || photo.embeddingVer != 0) {
                                        val embLabel = when (photo.embeddingVer) {
                                            OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT -> "LiteRT MobileNetV3 (1024→JL128 Int8 v2)"
                                            OnDeviceEmbeddingEngine.MODEL_VERSION_LEGACY_BLOCK_AVG -> "旧版块均值向量 (待重算)"
                                            OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK -> "视觉HSV+梯度 (128d Int8 降级)"
                                            else -> "待充电索引"
                                        }
                                        val aesTxt = if (photo.aestheticScore >= 0f) String.format(Locale.US, "构图 %.1f · ", photo.aestheticScore) else ""
                                        Text(
                                            text = "${aesTxt}向量: $embLabel",
                                            color = NeonPalette.CyberCyan,
                                            fontSize = 10.sp
                                        )
                                    }
                                    if (photo.mediaType == MediaType.VIDEO && (photo.videoAnalyzed || photo.videoFrameError.isNotBlank())) {
                                        val maskBin = photo.validFrameMask.toString(2).padStart(3, '0')
                                        val errTxt = if (photo.videoFrameError.isNotBlank()) " · 异常:${photo.videoFrameError}" else ""
                                        Text(
                                            text = "视频有效帧: $maskBin (${photo.validFrameMask.countOneBits()}/3)$errTxt",
                                            color = NeonPalette.TextSecondary,
                                            fontSize = 10.sp
                                        )
                                    }
                                    if (photo.videoDupConfidence.isNotBlank()) {
                                        Text(
                                            text = "视频去重证据: ${photo.videoDupConfidence}",
                                            color = if (photo.videoDupGroupId != null) NeonPalette.KeepEmerald else NeonPalette.StarAmber,
                                            fontSize = 10.sp
                                        )
                                    }
                                    if (photo.lastModelFailure.isNotBlank()) {
                                        Text(
                                            text = "诊断: ${photo.lastModelFailure}",
                                            color = NeonPalette.StarAmber,
                                            fontSize = 9.5.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (photo.faceCount > 0 && photo.faceSharpness >= 0f) {
                                        Text(
                                            text = String.format(
                                                Locale.US,
                                                "脸域锐度 %.1f · 姿态扣分 %.1f",
                                                photo.faceSharpness,
                                                photo.facePosePenalty
                                            ),
                                            color = NeonPalette.TextSecondary,
                                            fontSize = 10.sp
                                        )
                                    }
                                    if (photo.isDisposableExpired && photo.disposableReason.isNotBlank()) {
                                        Text(
                                            text = "短命雷达: ${photo.disposableReason}",
                                            color = NeonPalette.StarAmber,
                                            fontSize = 10.sp
                                        )
                                    }
                                    if (photo.isAccidentalClip && photo.accidentalReason.isNotBlank()) {
                                        Text(
                                            text = "视频诊断: ${photo.accidentalReason}",
                                            color = NeonPalette.PurgeRose,
                                            fontSize = 10.sp
                                        )
                                    }
                                    if (photo.ocrText.isNotBlank()) {
                                        Text(
                                            text = "OCR: ${photo.ocrText.replace('\n', ' ').take(80)}",
                                            color = NeonPalette.TextMuted,
                                            fontSize = 9.5.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (photo.isScreenshot) {
                                        val lockTxt = when {
                                            photo.userProtectionOverride > 0 -> "手动锁定保护"
                                            photo.userProtectionOverride < 0 -> "手动解除保护"
                                            else -> "自动"
                                        }
                                        Text(
                                            text = "护盾状态: ${photo.ocrShieldState.name} · 覆盖: $lockTxt",
                                            color = NeonPalette.TextSecondary,
                                            fontSize = 9.5.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (onToggleManualProtect != null) {
                        val isLocked = photo.isEffectivelyProtected
                        val nextOverride = if (isLocked) -1 else 1
                        OutlinedButton(
                            onClick = {
                                onToggleManualProtect(photo, nextOverride)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (isLocked) NeonPalette.CardBorder else NeonPalette.KeepEmerald),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isLocked) "🔓 解除保护锁定（允许后续清理）" else "🛡️ 手动锁定保护（防算法误删）",
                                color = if (isLocked) NeonPalette.TextSecondary else NeonPalette.KeepEmerald,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // v4.0 Experimental: Whitelist JPEG Motion Photo still extractor (default OFF)
                    if (motionPhotoBetaEnabled && !photo.isSandbox && photo.mediaType == MediaType.IMAGE) {
                        OutlinedButton(
                            onClick = {
                                if (!motionExportBusy) {
                                    motionExportBusy = true
                                    motionExportHint = "正在校验 JPEG/XMP/MP4 偏移并导出静态副本..."
                                    scope.launch {
                                        when (val res = MotionPhotoStripper.exportStillCopySafely(context, photo)) {
                                            is MotionPhotoStripper.MotionPhotoExportResult.Success -> {
                                                motionExportBusy = false
                                                val tailNote = if (res.canOfferSystemTrashForOriginal) {
                                                    "原片完好保留，可在相册核查后手动移入回收站"
                                                } else {
                                                    "当前系统低于 Android 11，仅导出副本、原片不动"
                                                }
                                                motionExportHint = "✅ 已导出静态副本 ${res.outputDisplayName}（节省 ${StorageFormatter.formatSize(res.savedBytes)}）· $tailNote"
                                                onMotionPhotoExported?.invoke(photo, res)
                                            }
                                            is MotionPhotoStripper.MotionPhotoExportResult.Failed -> {
                                                motionExportBusy = false
                                                motionExportHint = "ℹ️ ${res.reason}"
                                            }
                                        }
                                    }
                                }
                            },
                            enabled = !motionExportBusy,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, NeonPalette.CyberCyan.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (motionExportBusy) "⏳ 校验与导出中..." else "✨ 实验：检测并导出静态图副本（不动原片）",
                                color = NeonPalette.CyberCyan,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        motionExportHint?.let { msg ->
                            Text(
                                text = msg,
                                color = NeonPalette.TextSecondary,
                                fontSize = 10.5.sp,
                                lineHeight = 15.sp
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (photo.mediaType == MediaType.VIDEO && onCompressVideo != null) {
                            Button(
                                onClick = {
                                    onDismiss()
                                    onCompressVideo(photo)
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.KeepEmerald),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("🗜️ 离线瘦身", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                            }
                        } else if (photo.mediaType == MediaType.IMAGE && photo.embeddingInt8 != null && onFindSimilar != null) {
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onFindSimilar(photo)
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, NeonPalette.CyberCyan),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("🔍 找相似图", color = NeonPalette.CyberCyan, fontSize = 12.sp)
                            }
                        }
                        OutlinedButton(
                            onClick = { showTechDetails = !showTechDetails },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, NeonPalette.CardBorder)
                        ) {
                            Text(if (showTechDetails) "收起详情" else "技术详情", color = NeonPalette.TextSecondary, fontSize = 12.sp)
                        }
                        Button(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.CardElevated)
                        ) {
                            Text("关闭", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

/**
 * 「历史上的今天」每日轻量本地提醒设置弹窗（WorkManager，纯离线零联网）
 */
@Composable
fun ReminderSettingsDialog(
    enabled: Boolean,
    hour: Int,
    minute: Int,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectTime: (Int, Int) -> Unit,
    onSendTestNotification: () -> Unit,
    onDismiss: () -> Unit
) {
    val presets = listOf(
        Triple(12, 30, "12:30 午休"),
        Triple(20, 30, "20:30 推荐"),
        Triple(22, 0, "22:00 睡前")
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = NeonPalette.CardSurface,
            border = BorderStroke(1.5.dp, NeonPalette.CyberCyan),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "🔔 历史上的今天 · 每日提醒",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp
                    )
                    Text(
                        text = "✕",
                        color = NeonPalette.TextMuted,
                        modifier = Modifier.clickable(onClick = onDismiss)
                    )
                }

                Text(
                    text = "每天用 2 分钟翻看往年今日照片，顺手留下高光、删掉废片。全程由 WorkManager 纯离线本地调度，不联网、不上传。",
                    color = NeonPalette.TextMuted,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(NeonPalette.DeepSurface)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "开启每日轻量本地通知",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (enabled) String.format(Locale.US, "已设定每天 %02d:%02d 扫描提醒", hour, minute) else "当前已关闭",
                            color = if (enabled) NeonPalette.KeepEmerald else NeonPalette.TextMuted,
                            fontSize = 10.5.sp
                        )
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = onToggleEnabled,
                        colors = SwitchDefaults.colors(checkedTrackColor = NeonPalette.KeepEmerald)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "提醒时间段",
                        color = NeonPalette.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        presets.forEach { (h, m, label) ->
                            val selected = h == hour && m == minute
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) NeonPalette.ElectricViolet.copy(alpha = 0.28f) else NeonPalette.DeepSurface)
                                    .border(1.2.dp, if (selected) NeonPalette.CyberCyan else NeonPalette.CardBorder, RoundedCornerShape(10.dp))
                                    .clickable { onSelectTime(h, m) }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) NeonPalette.CyberCyan else NeonPalette.TextMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onSendTestNotification,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, NeonPalette.CyberCyan),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("🔔 立即发送一条测试通知", color = NeonPalette.CyberCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.ElectricViolet),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("完成", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * 离线视频瘦身压缩弹窗（Media3 Transformer，先出副本并校验，原片始终完好不动）
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoCompressDialog(
    video: PhotoItem,
    onCompressedSaved: (PhotoItem, VideoCompressResult) -> Unit,
    onMoveOriginalToSafeTrash: (PhotoItem, VideoCompressResult) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedPreset by remember(video.id) { mutableStateOf(VideoCompressPreset.BALANCED_1080P) }
    var isRunning by remember(video.id) { mutableStateOf(false) }
    var progress by remember(video.id) { mutableFloatStateOf(0f) }
    var result by remember(video.id) { mutableStateOf<VideoCompressResult?>(null) }
    var job by remember(video.id) { mutableStateOf<Job?>(null) }

    DisposableEffect(video.id) {
        onDispose { job?.cancel() }
    }

    Dialog(
        onDismissRequest = {
            if (!isRunning) onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = NeonPalette.CardSurface,
            border = BorderStroke(1.2.dp, NeonPalette.KeepEmerald.copy(alpha = 0.65f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "🗜️ 离线视频瘦身（不删回忆）",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    if (!isRunning) {
                        Text(
                            text = "✕",
                            color = NeonPalette.TextMuted,
                            modifier = Modifier.clickable(onClick = onDismiss)
                        )
                    }
                }

                Text(
                    text = "${video.displayName}\n原体积 ${StorageFormatter.formatSize(video.sizeBytes)} · 时长 ${StorageFormatter.formatDuration(video.durationMs)} · ${video.width}×${video.height}",
                    color = NeonPalette.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )

                val doneResult = result
                when {
                    isRunning -> {
                        Text(
                            text = "正在本机离线编码（请保持屏幕常亮，原视频完好未动）… ${(progress * 100).toInt()}%",
                            color = NeonPalette.CyberCyan,
                            fontSize = 12.sp
                        )
                        LinearProgressIndicator(
                            progress = { progress },
                            color = NeonPalette.KeepEmerald,
                            trackColor = NeonPalette.DeepSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape)
                        )
                        OutlinedButton(
                            onClick = {
                                job?.cancel()
                                isRunning = false
                                progress = 0f
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, NeonPalette.CardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("取消压缩", color = NeonPalette.TextSecondary)
                        }
                    }

                    doneResult != null -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = NeonPalette.DeepSurface,
                            border = BorderStroke(
                                1.dp,
                                if (doneResult.success) NeonPalette.KeepEmerald else NeonPalette.CardBorder
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = doneResult.message,
                                    color = if (doneResult.success) NeonPalette.KeepEmerald else NeonPalette.TextSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (doneResult.success) {
                                    Text(
                                        text = "${StorageFormatter.formatSize(doneResult.originalBytes)} → ${StorageFormatter.formatSize(doneResult.compressedBytes)}（净省 ${StorageFormatter.formatSize(doneResult.savedBytes)}）",
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        if (doneResult.success) {
                            Button(
                                onClick = {
                                    onMoveOriginalToSafeTrash(video, doneResult)
                                    onDismiss()
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.KeepEmerald),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Text("🛡️ 将原大视频移入 30 天回收站", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = onDismiss,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, NeonPalette.CardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("两个版本都保留，稍后决定", color = NeonPalette.TextSecondary, fontSize = 12.5.sp)
                            }
                        } else {
                            Button(
                                onClick = onDismiss,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.CardElevated),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("知道了", color = Color.White)
                            }
                        }
                    }

                    else -> {
                        VideoCompressPreset.entries.forEach { preset ->
                            val selected = preset == selectedPreset
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) NeonPalette.KeepEmerald.copy(alpha = 0.16f) else NeonPalette.DeepSurface,
                                border = BorderStroke(
                                    1.2.dp,
                                    if (selected) NeonPalette.KeepEmerald else NeonPalette.CardBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedPreset = preset }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = preset.label,
                                        color = if (selected) NeonPalette.KeepEmerald else Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp
                                    )
                                    Text(
                                        text = preset.desc,
                                        color = NeonPalette.TextMuted,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }

                        Text(
                            text = "安全承诺：会先生成新视频并保留拍摄日期，确认体积更小后再由你决定是否将原片移入系统 30 天回收站。",
                            color = NeonPalette.TextMuted,
                            fontSize = 10.5.sp,
                            lineHeight = 15.sp
                        )

                        Button(
                            onClick = {
                                isRunning = true
                                progress = 0f
                                job = scope.launch {
                                    val r = VideoCompressor.compressVideoSafely(
                                        context = context,
                                        item = video,
                                        preset = selectedPreset,
                                        onProgress = { p -> progress = p }
                                    )
                                    result = r
                                    isRunning = false
                                    if (r.success) {
                                        onCompressedSaved(video, r)
                                    }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.KeepEmerald),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text("开始离线压缩", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
}

/**
 * 关于与自愿支持弹窗（替代一切硬付费墙：核心清理永久免费、无弹窗打扰、无价格锚定）
 */
@Composable
fun AboutAndSupportDialog(
    permissionState: GalleryPermissionState,
    onRequestMorePhotos: () -> Unit,
    onTriggerDeepIndex: (() -> Unit)? = null,
    onOpenAuditLog: (() -> Unit)? = null,
    motionPhotoBetaEnabled: Boolean = false,
    onToggleMotionPhotoBeta: ((Boolean) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var thanked by remember { mutableStateOf(false) }
    var deepIndexTriggered by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = NeonPalette.CardSurface,
            border = BorderStroke(1.dp, NeonPalette.CardBorder),
            modifier = Modifier.fillMaxWidth()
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
                            text = "滑滑清相册 v4.0",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = "端侧 AI 纯净版 · 零联网 · 零广告 · 不限张数",
                            color = NeonPalette.KeepEmerald,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Text(
                        text = "✕",
                        color = NeonPalette.TextMuted,
                        modifier = Modifier.clickable(onClick = onDismiss)
                    )
                }

                // Factual privacy & architecture transparency panel (no fake health scores!)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = NeonPalette.DeepSurface,
                    border = BorderStroke(1.dp, NeonPalette.KeepEmerald.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "🔒 隐私与架构透明声明",
                            color = NeonPalette.KeepEmerald,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "• 网络权限：无 INTERNET / ACCESS_NETWORK_STATE（CI 门禁强制审计）\n" +
                                "• 数据库：Room v8（无损迁移，含 PurgeAuditLog 回收站账本）\n" +
                                "• 端侧模型：MobileNetV3-Small（1024→JL128 Int8 v2）+ ML Kit 人脸与中文 OCR\n" +
                                "• 当前验证状态：代码与 CI 已通过；真机与真实数据集验收待完成（PENDING_DEVICE_VALIDATION / PENDING_DATASET_VALIDATION）",
                            color = NeonPalette.TextSecondary,
                            fontSize = 10.5.sp,
                            lineHeight = 15.5.sp
                        )
                    }
                }

                if (onOpenAuditLog != null) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenAuditLog()
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NeonPalette.CyberCyan.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("📋 查看 30 天回收站与清理账本", color = NeonPalette.CyberCyan, fontSize = 11.5.sp)
                    }
                }

                if (onToggleMotionPhotoBeta != null) {
                    OutlinedButton(
                        onClick = { onToggleMotionPhotoBeta(!motionPhotoBetaEnabled) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (motionPhotoBetaEnabled) NeonPalette.StarAmber else NeonPalette.CardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (motionPhotoBetaEnabled) {
                                "🧪 动态照片静态化（白名单 JPEG 实验开关）：已开启"
                            } else {
                                "🧪 动态照片静态化（默认关闭 · 待真机矩阵验证）"
                            },
                            color = if (motionPhotoBetaEnabled) NeonPalette.StarAmber else NeonPalette.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                }

                if (onTriggerDeepIndex != null) {
                    OutlinedButton(
                        onClick = {
                            deepIndexTriggered = true
                            onTriggerDeepIndex()
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NeonPalette.CardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (deepIndexTriggered) "✅ 已加入后台深度索引队列（受温控保护）" else "⚡ 立即后台深度索引（默认充电时自动运行）",
                            color = if (deepIndexTriggered) NeonPalette.KeepEmerald else NeonPalette.CyberCyan,
                            fontSize = 11.5.sp
                        )
                    }
                }

                if (permissionState.mode != GalleryAccessMode.FULL_ALL) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = NeonPalette.DeepSurface,
                        border = BorderStroke(1.dp, NeonPalette.CyberCyan.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "当前权限状态：${permissionState.summaryLabel}",
                                color = NeonPalette.CyberCyan,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = when (permissionState.mode) {
                                    GalleryAccessMode.FULL_IMAGES_PARTIAL_VIDEOS -> "当前可访问全部图片和部分已选视频，补充完整视频权限后可覆盖全部视频瘦身与查重。"
                                    GalleryAccessMode.FULL_VIDEOS_PARTIAL_IMAGES -> "当前可访问全部视频和部分已选图片，补充完整图片权限后可覆盖全部连拍与截屏护盾。"
                                    GalleryAccessMode.IMAGES_ONLY -> "当前未授予视频权限，视频瘦身与重复视频检测暂不可用。"
                                    GalleryAccessMode.VIDEOS_ONLY -> "当前未授予图片权限，照片连拍与截屏护盾暂不可用。"
                                    GalleryAccessMode.PARTIAL_USER_SELECTED -> "当前仅可访问你勾选的部分照片/视频，可随时添加更多授权。"
                                    else -> "授予媒体读取权限即可开始整理本机相册与视频。"
                                },
                                color = NeonPalette.TextMuted,
                                fontSize = 11.sp
                            )
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onRequestMorePhotos()
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, NeonPalette.CyberCyan)
                            ) {
                                Text("管理/补充照片与视频权限", color = NeonPalette.CyberCyan, fontSize = 11.5.sp)
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = NeonPalette.DeepSurface,
                    border = BorderStroke(1.dp, NeonPalette.CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "☕ 自愿支持独立开发",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "全部核心清理功能永久免费且无次数限制。如果这款工具帮你省下了宝贵空间，未来上架商店版本后欢迎随心支持一杯咖啡。",
                            color = NeonPalette.TextMuted,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                        TextButton(onClick = { thanked = true }) {
                            Text(
                                text = if (thanked) "💚 谢谢你的鼓励，祝整理愉快！" else "给作者点个赞鼓励一下",
                                color = NeonPalette.KeepEmerald,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.CardElevated),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("返回整理", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/**
 * 离线语义/OCR 搜图弹窗（零联网）：支持文本关键词、快捷胶囊筛选、以及「以图搜图」余弦相似度检索
 */
@Composable
fun OfflineSearchDialog(
    photos: List<PhotoItem>,
    initialAnchor: PhotoItem? = null,
    onInspectPhoto: (PhotoItem) -> Unit,
    onBatchMoveToTrash: (List<PhotoItem>, String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var activeTag by remember(initialAnchor?.id) { mutableStateOf(if (initialAnchor != null) "SIMILAR" else "ALL") }
    var anchor by remember(initialAnchor?.id) { mutableStateOf(initialAnchor) }

    val results = remember(photos, query, activeTag, anchor) {
        if (activeTag == "SIMILAR" && anchor != null) {
            PreferenceLearner.findVisuallySimilar(anchor!!, photos, topK = 24, minCosine = 0.72f)
        } else {
            val q = query.trim().lowercase(Locale.ROOT)
            photos.asSequence()
                .filter { item ->
                    when (activeTag) {
                        "PROTECTED" -> item.isEffectivelyProtected
                        "EXPIRED" -> item.ocrShieldState == OcrShieldState.DISPOSABLE_EXPIRED && !item.isBatchCleanBlockedByOcr
                        "VIDEO_ISSUE" -> item.mediaType == MediaType.VIDEO && (item.isAccidentalClip || item.videoDupGroupId != null)
                        "BEST" -> item.isBestInGroup
                        else -> true
                    }
                }
                .filter { item ->
                    if (q.isEmpty()) true else {
                        item.displayName.lowercase(Locale.ROOT).contains(q) ||
                            item.ocrText.lowercase(Locale.ROOT).contains(q) ||
                            item.protectedReason.lowercase(Locale.ROOT).contains(q) ||
                            item.disposableReason.lowercase(Locale.ROOT).contains(q) ||
                            item.accidentalReason.lowercase(Locale.ROOT).contains(q) ||
                            item.relativePath.lowercase(Locale.ROOT).contains(q)
                    }
                }
                .take(40)
                .map { it to -1f }
                .toList()
        }
    }

    val cleanableResults = remember(results) {
        results.map { it.first }.filter { it.status == PhotoStatus.PENDING && !it.isBatchCleanBlockedByOcr }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = NeonPalette.ObsidianBg,
            border = BorderStroke(1.dp, NeonPalette.CardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxSize(0.9f)
                .padding(horizontal = 12.dp, vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (activeTag == "SIMILAR" && anchor != null) "🔍 以图搜相似" else "🔍 本地离线搜图",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                    Text(
                        text = "✕",
                        color = NeonPalette.TextMuted,
                        fontSize = 16.sp,
                        modifier = Modifier.clickable(onClick = onDismiss)
                    )
                }

                if (activeTag != "SIMILAR") {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = {
                            Text("搜 OCR 文字（如 发票 / 取件码 / 密码）或文件名", fontSize = 12.sp, color = NeonPalette.TextMuted)
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NeonPalette.CyberCyan,
                            unfocusedBorderColor = NeonPalette.CardBorder,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (anchor != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(NeonPalette.DeepSurface)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "参照: ${anchor!!.displayName}",
                            color = NeonPalette.CyberCyan,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "切回文字搜",
                            color = NeonPalette.TextSecondary,
                            fontSize = 11.sp,
                            modifier = Modifier.clickable {
                                anchor = null
                                activeTag = "ALL"
                            }
                        )
                    }
                }

                val chips = listOf(
                    "ALL" to "全部",
                    "EXPIRED" to "⏳ 过期码/券",
                    "PROTECTED" to "🛡️ 发票/证件",
                    "VIDEO_ISSUE" to "📹 误录/重复视频",
                    "BEST" to "👑 连拍最佳"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    chips.forEach { (key, label) ->
                        val selected = activeTag == key
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (selected) NeonPalette.ElectricViolet else NeonPalette.CardSurface)
                                .border(1.dp, if (selected) NeonPalette.CyberCyan else NeonPalette.CardBorder, CircleShape)
                                .clickable {
                                    anchor = null
                                    activeTag = key
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (selected) Color.White else NeonPalette.TextMuted,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }

                Text(
                    text = "找到 ${results.size} 项（纯本地检索，数据不出设备）",
                    color = NeonPalette.TextMuted,
                    fontSize = 11.sp
                )

                if (results.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("未命中相关记录，换个关键词试试", color = NeonPalette.TextMuted, fontSize = 13.sp)
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(results, key = { it.first.id }) { (item, sim) ->
                            val context = LocalContext.current
                            var bmp by remember(item.id) { mutableStateOf<Bitmap?>(null) }
                            LaunchedEffect(item.id) {
                                bmp = MediaStoreScanner.loadBitmapForPhoto(context, item, targetMaxSide = 256)
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = NeonPalette.CardSurface,
                                border = BorderStroke(
                                    1.dp,
                                    if (item.isProtectedDoc) NeonPalette.KeepEmerald else NeonPalette.CardBorder
                                ),
                                modifier = Modifier
                                    .aspectRatio(0.85f)
                                    .clickable { onInspectPhoto(item) }
                            ) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    val b = bmp
                                    if (b != null && !b.isRecycled) {
                                        Image(
                                            bitmap = b.asImageBitmap(),
                                            contentDescription = item.displayName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .align(Alignment.BottomCenter)
                                            .background(Color.Black.copy(alpha = 0.68f))
                                            .padding(horizontal = 4.dp, vertical = 3.dp)
                                    ) {
                                        val caption = if (sim >= 0f) {
                                            "相似 ${(sim * 100).toInt()}%"
                                        } else {
                                            item.displayName
                                        }
                                        Text(
                                            text = caption,
                                            color = Color.White,
                                            fontSize = 9.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (cleanableResults.isNotEmpty() && activeTag != "PROTECTED") {
                    Button(
                        onClick = {
                            onBatchMoveToTrash(cleanableResults, "离线搜索筛选结果（已跳过保护文档）")
                            onDismiss()
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.PurgeRose),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "移入待删回收站 (${cleanableResults.size} 项)",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp
                        )
                    }
                }
            }
        }
    }
}
