package com.indiematrix.swipepurge.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.indiematrix.swipepurge.engine.MediaStoreScanner
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PurgeBattleReport
import com.indiematrix.swipepurge.model.StorageFormatter
import com.indiematrix.swipepurge.ui.theme.NeonPalette
import java.util.Locale

/**
 * 待删回收站二次确认面板：
 * 支持勾选/反选、单张一键恢复，以及拉起 Android 系统级 MediaStore.createDeleteRequest 物理删除！
 */
@Composable
fun TrashBinScreen(
    trashedPhotos: List<PhotoItem>,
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
                        "点击底部按钮将拉起 Android 系统级物理删除确认框"
                    } else {
                        "勾选确认要清理的照片，误滑照片点「恢复」即刻归位"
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

                    Button(
                        onClick = onConfirmPhysicalPurge,
                        enabled = checkedPhotos.isNotEmpty(),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NeonPalette.PurgeRose,
                            disabledContainerColor = NeonPalette.CardElevated
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                    ) {
                        Text(
                            text = "🔥 从系统相册彻底删除释放空间 (${StorageFormatter.formatSize(checkedBytes)})",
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
                            "🏆 真机闪存物理删除成功 · 清理战报"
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
                    text = "相册焕然一新！",
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold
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
                    StatMiniBox("本次粉碎", "${report.purgedCount} 张", Modifier.weight(1f))
                    StatMiniBox("累计审阅", "${report.reviewedCount} 张", Modifier.weight(1f))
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
                        text = "⚡ 太爽了 · 继续畅快清理",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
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
 * 端侧视觉算子透视弹窗：展示 64-bit dHash 8×8 比特矩阵与拉普拉斯清晰度详情
 */
@Composable
fun PhotoInspectDialog(
    photo: PhotoItem,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = NeonPalette.CardSurface,
            border = BorderStroke(1.5.dp, NeonPalette.CyberCyan),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "🔬 端侧计算机视觉诊断报告",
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
                    text = photo.displayName,
                    color = NeonPalette.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Render live 8x8 64-bit dHash fingerprint grid!
                    Canvas(
                        modifier = Modifier
                            .size(88.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, NeonPalette.CardBorder, RoundedCornerShape(10.dp))
                    ) {
                        val cellW = size.width / 8f
                        val cellH = size.height / 8f
                        for (r in 0 until 8) {
                            for (c in 0 until 8) {
                                val bitOn = ((photo.dHash ushr (r * 8 + c)) and 1L) == 1L
                                drawRect(
                                    color = if (bitOn) NeonPalette.CyberCyan else Color(0xFF100C24),
                                    topLeft = Offset(c * cellW, r * cellH),
                                    size = Size(cellW, cellH)
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "64-bit dHash 指纹 (9×8 梯度):",
                            color = NeonPalette.TextMuted,
                            fontSize = 11.sp
                        )
                        Text(
                            text = "0x${photo.dHashHex.uppercase(Locale.US)}",
                            color = NeonPalette.CyberCyan,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Text(
                            text = String.format(Locale.US, "拉普拉斯边缘清晰度: %.2f / 100", photo.sharpnessScore),
                            color = if (photo.isBlurry) NeonPalette.PurgeRose else NeonPalette.KeepEmerald,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "体积: ${StorageFormatter.formatSize(photo.sizeBytes)} (${photo.width}×${photo.height})",
                            color = Color.White,
                            fontSize = 11.sp
                        )
                    }
                }

                Text(
                    text = "存储路径: ${photo.relativePath}\nURI: ${photo.contentUri?.toString() ?: "sandbox://canvas/synthesized/${photo.sandboxSceneIndex}"}",
                    color = NeonPalette.TextMuted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )

                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.ElectricViolet),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("关闭诊断面板", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
