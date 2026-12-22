package com.indiematrix.swipepurge.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.indiematrix.swipepurge.engine.MediaStoreScanner
import com.indiematrix.swipepurge.model.MediaType
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.StorageFormatter
import com.indiematrix.swipepurge.model.SwipeActionType
import com.indiematrix.swipepurge.ui.theme.NeonPalette
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SwipeCardDeck(
    topPhoto: PhotoItem,
    nextPhoto: PhotoItem?,
    upcomingPhotos: List<PhotoItem> = emptyList(),
    programmaticTrigger: Pair<Long, SwipeActionType>?,
    onSwipeCommitted: (PhotoItem, SwipeActionType) -> Unit,
    onInspectPhoto: (PhotoItem) -> Unit,
    onCompressVideo: ((PhotoItem) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val offsetAnim = remember(topPhoto.id) {
        Animatable(Offset.Zero, Offset.VectorConverter)
    }

    LaunchedEffect(topPhoto.id) {
        if (upcomingPhotos.isNotEmpty()) {
            MediaStoreScanner.preloadBitmaps(context, upcomingPhotos.take(3), targetMaxSide = 800)
        }
    }

    val horizontalThreshold = 230f
    val verticalUpThreshold = -210f

    // Handle programmatic button triggers (Left Delete / Right Keep / Up Favorite)
    LaunchedEffect(programmaticTrigger?.first, topPhoto.id) {
        val trigger = programmaticTrigger ?: return@LaunchedEffect
        val targetOffset = when (trigger.second) {
            SwipeActionType.DELETE_LEFT -> Offset(-1150f, 90f)
            SwipeActionType.KEEP_RIGHT -> Offset(1150f, 90f)
            SwipeActionType.FAVORITE_UP -> Offset(0f, -1250f)
        }
        offsetAnim.animateTo(targetOffset, animationSpec = tween(durationMillis = 240))
        onSwipeCommitted(topPhoto, trigger.second)
    }

    val dx = offsetAnim.value.x
    val dy = offsetAnim.value.y
    val dragNorm = (max(abs(dx), abs(dy)) / 320f).coerceIn(0f, 1f)

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        // Background Next Card Preview (scales smoothly from 0.92 -> 1.0 as top card moves)
        if (nextPhoto != null) {
            val nextScale = 0.92f + 0.08f * dragNorm
            val nextAlpha = 0.58f + 0.42f * dragNorm
            PhotoCardContent(
                photo = nextPhoto,
                dragOffset = Offset.Zero,
                onInspectClick = {},
                onCompressVideo = null,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .graphicsLayer {
                        scaleX = nextScale
                        scaleY = nextScale
                        alpha = nextAlpha
                    }
            )
        }

        // Foreground Interactive Draggable Card
        val rotationDeg = (dx / 22f).coerceIn(-17f, 17f)
        PhotoCardContent(
            photo = topPhoto,
            dragOffset = offsetAnim.value,
            onInspectClick = { onInspectPhoto(topPhoto) },
            onCompressVideo = onCompressVideo?.let { cb -> { cb(topPhoto) } },
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 2.dp)
                .offset { IntOffset(dx.roundToInt(), dy.roundToInt()) }
                .graphicsLayer {
                    rotationZ = rotationDeg
                }
                .pointerInput(topPhoto.id) {
                    detectDragGestures(
                        onDragEnd = {
                            val curX = offsetAnim.value.x
                            val curY = offsetAnim.value.y
                            when {
                                curY < verticalUpThreshold && abs(curY) > abs(curX) * 1.1f -> {
                                    scope.launch {
                                        offsetAnim.animateTo(
                                            Offset(curX * 0.4f, -1300f),
                                            tween(210)
                                        )
                                        onSwipeCommitted(topPhoto, SwipeActionType.FAVORITE_UP)
                                    }
                                }

                                curX < -horizontalThreshold -> {
                                    scope.launch {
                                        offsetAnim.animateTo(
                                            Offset(-1250f, curY + 80f),
                                            tween(210)
                                        )
                                        onSwipeCommitted(topPhoto, SwipeActionType.DELETE_LEFT)
                                    }
                                }

                                curX > horizontalThreshold -> {
                                    scope.launch {
                                        offsetAnim.animateTo(
                                            Offset(1250f, curY + 80f),
                                            tween(210)
                                        )
                                        onSwipeCommitted(topPhoto, SwipeActionType.KEEP_RIGHT)
                                    }
                                }

                                else -> {
                                    scope.launch {
                                        offsetAnim.animateTo(
                                            Offset.Zero,
                                            spring(
                                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                                stiffness = Spring.StiffnessMediumLow
                                            )
                                        )
                                    }
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                offsetAnim.animateTo(Offset.Zero, spring())
                            }
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            scope.launch {
                                offsetAnim.snapTo(offsetAnim.value + dragAmount)
                            }
                        }
                    )
                }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhotoCardContent(
    photo: PhotoItem,
    dragOffset: Offset,
    onInspectClick: () -> Unit,
    onCompressVideo: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var bitmap by remember(photo.id) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(photo.id) {
        bitmap = MediaStoreScanner.loadBitmapForPhoto(context, photo, targetMaxSide = 800)
    }

    val dx = dragOffset.x
    val dy = dragOffset.y
    val leftDeleteIntensity = ((-dx - 30f) / 220f).coerceIn(0f, 1f)
    val rightKeepIntensity = ((dx - 30f) / 220f).coerceIn(0f, 1f)
    val upStarIntensity = if (abs(dy) > abs(dx)) ((-dy - 35f) / 200f).coerceIn(0f, 1f) else 0f

    val dynamicBorderColor = when {
        leftDeleteIntensity > 0.12f -> NeonPalette.PurgeRose
        rightKeepIntensity > 0.12f -> NeonPalette.KeepEmerald
        upStarIntensity > 0.12f -> NeonPalette.StarAmber
        else -> NeonPalette.CardBorder
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = NeonPalette.CardSurface,
        border = BorderStroke(
            width = if (leftDeleteIntensity > 0.1f || rightKeepIntensity > 0.1f || upStarIntensity > 0.1f) 2.5.dp else 1.2.dp,
            color = dynamicBorderColor
        ),
        shadowElevation = 14.dp,
        modifier = modifier
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Photo Bitmap Layer
            val bmp = bitmap
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = photo.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(NeonPalette.DeepSurface),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = NeonPalette.ElectricViolet,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(38.dp)
                    )
                }
            }

            // Top & Bottom Dark Scrim Gradients for HUD legibility
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(175.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                Color(0xCC090714),
                                Color(0xF2090714)
                            )
                        )
                    )
            )

            // Dynamic Swipe Tint Wash
            if (leftDeleteIntensity > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(NeonPalette.PurgeRose.copy(alpha = leftDeleteIntensity * 0.42f))
                )
            } else if (rightKeepIntensity > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(NeonPalette.KeepEmerald.copy(alpha = rightKeepIntensity * 0.36f))
                )
            } else if (upStarIntensity > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(NeonPalette.StarAmber.copy(alpha = upStarIntensity * 0.36f))
                )
            }

            // Top HUD Badges (Size, Month, CV Smart Tags)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HudChip(
                            text = StorageFormatter.formatSize(photo.sizeBytes),
                            bgColor = Color(0xCC16102C),
                            borderColor = NeonPalette.ElectricViolet
                        )
                        HudChip(
                            text = photo.monthLabel,
                            bgColor = Color(0xB30F172A),
                            borderColor = Color.White.copy(alpha = 0.25f)
                        )
                    }

                    HudChip(
                        text = if (photo.isSandbox) "🧪 沙盒像素" else "📱 真机相册",
                        bgColor = Color(0xCC120E24),
                        borderColor = if (photo.isSandbox) NeonPalette.CyberCyan else NeonPalette.KeepEmerald
                    )
                }

                // AI CV Vision Tags Row
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (photo.mediaType == MediaType.VIDEO) {
                        HudChip(
                            text = "🎬 视频 · ${StorageFormatter.formatDuration(photo.durationMs)}",
                            bgColor = Color(0xE6881337),
                            borderColor = NeonPalette.StarAmber
                        )
                    } else if (photo.similarGroupId != null) {
                        if (photo.isBestInGroup) {
                            HudChip(
                                text = "👑 连拍组 #${photo.similarGroupId} AI最佳推荐保留",
                                bgColor = Color(0xD9065F46),
                                borderColor = NeonPalette.KeepEmerald
                            )
                        } else {
                            HudChip(
                                text = "👯 连拍相似组 #${photo.similarGroupId} (汉明距离 ${photo.hammingToBest})",
                                bgColor = Color(0xD94C1D95),
                                borderColor = NeonPalette.NeonPurple
                            )
                        }
                    }

                    if (photo.isBlurry) {
                        HudChip(
                            text = String.format(Locale.US, "🌫️ 疑似手抖模糊 (清晰度 %.1f)", photo.sharpnessScore),
                            bgColor = Color(0xD9881337),
                            borderColor = NeonPalette.PurgeRose
                        )
                    }

                    if (photo.isScreenshot) {
                        HudChip(
                            text = "📱 截图专区 · Screenshots",
                            bgColor = Color(0xD90E7490),
                            borderColor = NeonPalette.CyberCyan
                        )
                    }

                    if (photo.userProtectionOverride > 0) {
                        HudChip(
                            text = "🛡️ 已手动锁定保护",
                            bgColor = Color(0xE6065F46),
                            borderColor = NeonPalette.KeepEmerald
                        )
                    } else if (photo.isProtectedDoc) {
                        HudChip(
                            text = "🛡️ 重要保护 · ${photo.protectedReason.ifBlank { "重要文档" }}",
                            bgColor = Color(0xE6065F46),
                            borderColor = NeonPalette.KeepEmerald
                        )
                    } else if (photo.isDisposableExpired) {
                        HudChip(
                            text = "⏳ ${photo.disposableReason.ifBlank { "已过期短命截屏" }}",
                            bgColor = Color(0xE67C2D12),
                            borderColor = NeonPalette.StarAmber
                        )
                    } else if (photo.isScreenshot && photo.isBatchCleanBlockedByOcr) {
                        HudChip(
                            text = "❓ OCR 未明 · 批量已跳过",
                            bgColor = Color(0xD9334155),
                            borderColor = NeonPalette.CyberCyan
                        )
                    }

                    if (photo.mediaType == MediaType.VIDEO && photo.isAccidentalClip) {
                        HudChip(
                            text = "📹 ${photo.accidentalReason.ifBlank { "疑似误录视频" }}",
                            bgColor = Color(0xE6881337),
                            borderColor = NeonPalette.PurgeRose
                        )
                    } else if (photo.mediaType == MediaType.VIDEO && photo.videoDupGroupId != null) {
                        HudChip(
                            text = "📹 ${photo.videoDupConfidence.ifBlank { "确认重复视频组 #${photo.videoDupGroupId}" }}",
                            bgColor = Color(0xD94C1D95),
                            borderColor = NeonPalette.NeonPurple
                        )
                    } else if (photo.mediaType == MediaType.VIDEO && photo.videoDupCandidateGroupId != null) {
                        HudChip(
                            text = "📹 相似视频候选（需人工复核）",
                            bgColor = Color(0xD978350F),
                            borderColor = NeonPalette.StarAmber
                        )
                    }

                    if (photo.faceCount > 0 && photo.mediaType == MediaType.IMAGE) {
                        if (photo.eyesOpenProb in 0f..0.499f) {
                            HudChip(
                                text = "😑 人像疑似闭眼 (${(photo.eyesOpenProb * 100).toInt()}%)",
                                bgColor = Color(0xE6881337),
                                borderColor = NeonPalette.PurgeRose
                            )
                        } else if (photo.smileProb >= 0.5f) {
                            HudChip(
                                text = "😊 微笑睁眼 · 笑 ${(photo.smileProb * 100).toInt()}%",
                                bgColor = Color(0xD9065F46),
                                borderColor = NeonPalette.KeepEmerald
                            )
                        }
                    }
                }
            }

            if (photo.mediaType == MediaType.VIDEO) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xB8090714))
                            .border(1.4.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                            .clickable(onClick = onInspectClick)
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "▶ 预览视频 (${StorageFormatter.formatDuration(photo.durationMs)})",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (onCompressVideo != null) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(NeonPalette.KeepEmerald.copy(alpha = 0.88f))
                                .clickable(onClick = onCompressVideo)
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "🗜️ 保留回忆 · 离线瘦身",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Giant Tantan-style Gesture Stamp Overlay
            if (leftDeleteIntensity > 0.15f) {
                SwipeStampBadge(
                    text = "🗑️ 丢入待删\n+${StorageFormatter.formatSize(photo.sizeBytes)}",
                    color = NeonPalette.PurgeRose,
                    rotation = 14f,
                    alpha = leftDeleteIntensity,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 24.dp)
                )
            } else if (rightKeepIntensity > 0.15f) {
                SwipeStampBadge(
                    text = "💚 保留原片",
                    color = NeonPalette.KeepEmerald,
                    rotation = -14f,
                    alpha = rightKeepIntensity,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 24.dp)
                )
            } else if (upStarIntensity > 0.15f) {
                SwipeStampBadge(
                    text = "⭐ 设为收藏",
                    color = NeonPalette.StarAmber,
                    rotation = -4f,
                    alpha = upStarIntensity,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // Bottom EXIF + CV Telemetry Info Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = photo.displayName,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (photo.duplicateGroupId != null) {
                        HudChip(
                            text = if (photo.isCanonicalInDup) "📋 重复组原件" else "📋 100%完全重复副本",
                            bgColor = if (photo.isCanonicalInDup) Color(0xD9065F46) else Color(0xD9881337),
                            borderColor = if (photo.isCanonicalInDup) NeonPalette.KeepEmerald else NeonPalette.PurgeRose
                        )
                    }

                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = "${photo.dateFormatted} · ${photo.width}×${photo.height}",
                        color = NeonPalette.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xCC241C44))
                        .border(1.dp, NeonPalette.CardBorder, CircleShape)
                        .clickable(onClick = onInspectClick)
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = if (photo.mediaType == MediaType.VIDEO) "▶ 播放" else "🔍 放大",
                        color = NeonPalette.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun HudChip(
    text: String,
    bgColor: Color,
    borderColor: Color
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bgColor)
            .border(1.dp, borderColor, CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun SwipeStampBadge(
    text: String,
    color: Color,
    rotation: Float,
    alpha: Float,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .graphicsLayer { this.alpha = alpha }
            .rotate(rotation)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xCC090714))
            .border(3.dp, color, RoundedCornerShape(14.dp))
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 22.sp,
            lineHeight = 27.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}
