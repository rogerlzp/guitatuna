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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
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
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object SwipePhysics {
    fun resolveSwipeOutcome(
        dx: Float,
        dy: Float,
        vx: Float,
        vy: Float,
        horizontalThresholdPx: Float,
        verticalUpThresholdPx: Float,
        flingVelocityPxPerSec: Float
    ): SwipeActionType? {
        if (
            (dy < -verticalUpThresholdPx && abs(dy) > abs(dx) * 1.15f) ||
                (vy < -flingVelocityPxPerSec &&
                    abs(vy) > abs(vx) * 1.25f &&
                    dy < -verticalUpThresholdPx * 0.45f)
        ) {
            return SwipeActionType.FAVORITE_UP
        }
        if (dx < -horizontalThresholdPx ||
            (vx < -flingVelocityPxPerSec &&
                abs(vx) > abs(vy) * 1.15f &&
                dx < -horizontalThresholdPx * 0.50f)
        ) {
            return SwipeActionType.DELETE_LEFT
        }
        if (dx > horizontalThresholdPx ||
            (vx > flingVelocityPxPerSec &&
                abs(vx) > abs(vy) * 1.15f &&
                dx > horizontalThresholdPx * 0.50f)
        ) {
            return SwipeActionType.KEEP_RIGHT
        }
        return null
    }
}

internal fun pickDecisionHudTags(photo: PhotoItem, maxTags: Int = 2): List<String> {
    val candidates = buildList {
        if (photo.isProtectedDoc) add("🛡️ 重要保护")
        if (photo.duplicateGroupId != null) {
            add(if (photo.isCanonicalInDup) "📋 重复原件" else "📋 重复副本")
        }
        if (photo.mediaType == MediaType.VIDEO && photo.isAccidentalClip) add("📹 疑似误录")
        if (photo.mediaType == MediaType.VIDEO && photo.videoDupGroupId != null) {
            add(if (photo.isCanonicalInVideoDup) "📹 重复原片" else "📹 重复视频")
        }
        if (photo.isDisposableExpired) add("⏳ 过期截屏")
        if (photo.isBestInGroup) add("👑 推荐保留")
        if (photo.faceCount > 0 && photo.eyesOpenProb in 0f..0.499f) add("😑 疑似闭眼")
        if (photo.isBlurry) add("🌫️ 疑似模糊")
        if (photo.isAlreadySlimmedVideo) add("已生成瘦身副本")
    }
    return candidates.take(maxTags)
}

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
    remainingCount: Int = 0,
    snapBackSignal: Long = 0L,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val scope = rememberCoroutineScope()
    val offsetAnim = remember(topPhoto.id) {
        Animatable(Offset.Zero, Offset.VectorConverter)
    }
    var isDragging by remember(topPhoto.id) { mutableStateOf(false) }
    var liveDragOffset by remember(topPhoto.id) { mutableStateOf(Offset.Zero) }
    var isCommitting by remember(topPhoto.id) { mutableStateOf(false) }
    val activeOffset = if (isDragging) liveDragOffset else offsetAnim.value

    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val horizontalThresholdPx = min(with(density) { 110.dp.toPx() }, screenWidthPx * 0.28f)
    val verticalUpThresholdPx = with(density) { 105.dp.toPx() }
    val flingVelocityPxPerSec = with(density) { 900.dp.toPx() }

    LaunchedEffect(topPhoto.id) {
        if (upcomingPhotos.isNotEmpty()) {
            MediaStoreScanner.preloadBitmaps(context, upcomingPhotos.take(3), targetMaxSide = 800)
        }
    }

    LaunchedEffect(snapBackSignal, topPhoto.id) {
        if (snapBackSignal <= 0L) return@LaunchedEffect
        isCommitting = false
        isDragging = false
        liveDragOffset = Offset.Zero
        offsetAnim.snapTo(Offset.Zero)
    }

    LaunchedEffect(programmaticTrigger?.first, topPhoto.id) {
        val trigger = programmaticTrigger ?: return@LaunchedEffect
        if (isCommitting) return@LaunchedEffect
        if (trigger.second == SwipeActionType.DELETE_LEFT && topPhoto.isProtectedDoc) {
            isDragging = false
            liveDragOffset = Offset.Zero
            isCommitting = false
            offsetAnim.snapTo(Offset.Zero)
            onSwipeCommitted(topPhoto, trigger.second)
            return@LaunchedEffect
        }
        isCommitting = true
        val targetOffset = when (trigger.second) {
            SwipeActionType.DELETE_LEFT -> Offset(-1150f, 90f)
            SwipeActionType.KEEP_RIGHT -> Offset(1150f, 90f)
            SwipeActionType.FAVORITE_UP -> Offset(0f, -1250f)
        }
        isDragging = false
        offsetAnim.animateTo(targetOffset, animationSpec = tween(durationMillis = 240))
        onSwipeCommitted(topPhoto, trigger.second)
    }

    val dx = activeOffset.x
    val dy = activeOffset.y
    val dragNorm = (max(abs(dx), abs(dy)) / 320f).coerceIn(0f, 1f)

    val swipeGestureModifier = Modifier.pointerInput(
        topPhoto.id,
        isCommitting,
        horizontalThresholdPx,
        verticalUpThresholdPx,
        flingVelocityPxPerSec
    ) {
        awaitEachGesture {
            if (isCommitting) return@awaitEachGesture
            val down = awaitFirstDown(requireUnconsumed = false)
            val slopChange = awaitTouchSlopOrCancellation(down.id) { change, _ ->
                change.consume()
            }
            if (slopChange == null) {
                // Only treat as tap when pointer lifted cleanly without cancellation/consumption
                if (currentEvent.changes.none { it.pressed || it.isConsumed }) {
                    onInspectPhoto(topPhoto)
                }
                return@awaitEachGesture
            }
            liveDragOffset = offsetAnim.value
            isDragging = true
            val velocityTracker = VelocityTracker()
            liveDragOffset += slopChange.positionChange()
            // Track cumulative displacement (not card-local position which shifts under .offset)
            velocityTracker.addPosition(slopChange.uptimeMillis, liveDragOffset)

            var change: PointerInputChange = slopChange
            while (change.pressed) {
                val event = awaitPointerEvent()
                val next = event.changes.firstOrNull { it.id == change.id } ?: break
                val delta = next.positionChange()
                if (delta != Offset.Zero) {
                    liveDragOffset += delta
                    velocityTracker.addPosition(next.uptimeMillis, liveDragOffset)
                    next.consume()
                }
                change = next
            }
            val endOffset = liveDragOffset
            val vel = velocityTracker.calculateVelocity()
            isDragging = false
            val outcome = SwipePhysics.resolveSwipeOutcome(
                dx = endOffset.x,
                dy = endOffset.y,
                vx = vel.x,
                vy = vel.y,
                horizontalThresholdPx = horizontalThresholdPx,
                verticalUpThresholdPx = verticalUpThresholdPx,
                flingVelocityPxPerSec = flingVelocityPxPerSec
            )
            when (outcome) {
                SwipeActionType.FAVORITE_UP -> {
                    isCommitting = true
                    scope.launch {
                        offsetAnim.snapTo(endOffset)
                        offsetAnim.animateTo(Offset(endOffset.x * 0.4f, -1300f), tween(210))
                        onSwipeCommitted(topPhoto, SwipeActionType.FAVORITE_UP)
                    }
                }
                SwipeActionType.DELETE_LEFT -> {
                    if (topPhoto.isProtectedDoc) {
                        isDragging = false
                        liveDragOffset = Offset.Zero
                        isCommitting = false
                        scope.launch {
                            offsetAnim.snapTo(endOffset)
                            offsetAnim.animateTo(
                                Offset.Zero,
                                spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            )
                        }
                        onSwipeCommitted(topPhoto, SwipeActionType.DELETE_LEFT)
                    } else {
                        isCommitting = true
                        scope.launch {
                            offsetAnim.snapTo(endOffset)
                            offsetAnim.animateTo(Offset(-1250f, endOffset.y + 80f), tween(210))
                            onSwipeCommitted(topPhoto, SwipeActionType.DELETE_LEFT)
                        }
                    }
                }
                SwipeActionType.KEEP_RIGHT -> {
                    isCommitting = true
                    scope.launch {
                        offsetAnim.snapTo(endOffset)
                        offsetAnim.animateTo(Offset(1250f, endOffset.y + 80f), tween(210))
                        onSwipeCommitted(topPhoto, SwipeActionType.KEEP_RIGHT)
                    }
                }
                null -> {
                    scope.launch {
                        offsetAnim.snapTo(endOffset)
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
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        if (nextPhoto != null) {
            val nextScale = 0.92f + 0.08f * dragNorm
            val nextAlpha = 0.58f + 0.42f * dragNorm
            PhotoCardContent(
                photo = nextPhoto,
                dragOffset = Offset.Zero,
                remainingCount = 0,
                onInspectClick = {},
                onCompressVideo = null,
                interactionModifier = Modifier,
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

        val rotationDeg = (dx / 22f).coerceIn(-17f, 17f)
        PhotoCardContent(
            photo = topPhoto,
            dragOffset = activeOffset,
            remainingCount = remainingCount,
            onInspectClick = { onInspectPhoto(topPhoto) },
            onCompressVideo = onCompressVideo?.let { cb -> { cb(topPhoto) } },
            interactionModifier = swipeGestureModifier,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 2.dp)
                .offset { IntOffset(dx.roundToInt(), dy.roundToInt()) }
                .graphicsLayer {
                    rotationZ = rotationDeg
                }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhotoCardContent(
    photo: PhotoItem,
    dragOffset: Offset,
    remainingCount: Int,
    onInspectClick: () -> Unit,
    onCompressVideo: (() -> Unit)?,
    interactionModifier: Modifier,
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
    val decisionTags = remember(photo.id) { pickDecisionHudTags(photo) }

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
        modifier = modifier.then(interactionModifier)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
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
                        .height(140.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xCC090714))
                            )
                        )
                )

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
                                bgColor = Color(0xCC181818),
                                borderColor = NeonPalette.ElectricViolet
                            )
                            HudChip(
                                text = photo.monthLabel,
                                bgColor = Color(0xB3161616),
                                borderColor = Color.White.copy(alpha = 0.22f)
                            )
                            if (photo.isSandbox) {
                                HudChip(
                                    text = "🧪 示例",
                                    bgColor = Color(0xCC161616),
                                    borderColor = NeonPalette.CyberCyan
                                )
                            }
                        }
                        if (remainingCount > 0) {
                            HudChip(
                                text = "剩余 $remainingCount 项",
                                bgColor = Color(0x99161616),
                                borderColor = Color.White.copy(alpha = 0.2f)
                            )
                        }
                    }
                    if (decisionTags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            decisionTags.forEach { tag ->
                                HudChip(
                                    text = tag,
                                    bgColor = Color(0xD91A1A1A),
                                    borderColor = NeonPalette.CardBorder
                                )
                            }
                        }
                    }
                }

                if (photo.mediaType == MediaType.VIDEO) {
                    HudChip(
                        text = "🎬 ${StorageFormatter.formatDuration(photo.durationMs)}",
                        bgColor = Color(0xCC161616),
                        borderColor = NeonPalette.StarAmber,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 52.dp, end = 14.dp)
                    )
                }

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
            }

            if (photo.mediaType == MediaType.VIDEO && onCompressVideo != null && !photo.isAlreadySlimmedVideo) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(NeonPalette.KeepEmerald.copy(alpha = 0.88f))
                        .clickable(onClick = onCompressVideo)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "🗜️ 离线瘦身",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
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
                    Spacer(modifier = Modifier.height(2.dp))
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
                        text = "轻点预览",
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
    borderColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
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