package com.indiematrix.swipepurge.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.indiematrix.swipepurge.engine.MediaStoreScanner
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.StorageFormatter
import com.indiematrix.swipepurge.ui.theme.NeonPalette

@Composable
fun BurstCompareWorkspace(
    burstPhotos: List<PhotoItem>,
    onResolveBurstGroup: (keepItems: List<PhotoItem>, trashItems: List<PhotoItem>) -> Unit,
    onResolveAllBest: (keepItems: List<PhotoItem>, trashItems: List<PhotoItem>) -> Unit,
    onInspectPhoto: (PhotoItem) -> Unit,
    canUndo: Boolean = false,
    onUndo: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val groups = remember(burstPhotos) {
        burstPhotos
            .filter { it.similarGroupId != null }
            .groupBy { it.similarGroupId!! }
            .entries
            .filter { it.value.size >= 2 }
            .map { (gid, list) ->
                val sorted = list.sortedWith(
                    compareByDescending<PhotoItem> { it.isBestInGroup }
                        .thenByDescending { it.qualityScore }
                        .thenByDescending { it.sharpnessScore }
                )
                val reclaimBytes = sorted.filter { !it.isBestInGroup }.sumOf { it.sizeBytes }
                Triple(gid, sorted, reclaimBytes)
            }
            .sortedByDescending { it.third }
    }

    val totalKeepAll = remember(groups) { groups.flatMap { g -> g.second.filter { it.isBestInGroup } } }
    val totalTrashAll = remember(groups) { groups.flatMap { g -> g.second.filter { !it.isBestInGroup } } }
    val totalReclaimAll = remember(totalTrashAll) { totalTrashAll.sumOf { it.sizeBytes } }

    Column(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (groups.isNotEmpty() && totalTrashAll.isNotEmpty()) {
                item(key = "burst_summary_header") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = NeonPalette.DeepSurface,
                        border = BorderStroke(1.2.dp, NeonPalette.ElectricViolet.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text(
                                text = "🎞️ 共 ${groups.size} 组连拍 · 每组挑 1 张留，其余移入待删",
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp
                            )
                            Text(
                                text = "默认保留每组「👑 推荐」，其余 ${totalTrashAll.size} 张可释放 ${StorageFormatter.formatSize(totalReclaimAll)}",
                                color = NeonPalette.TextMuted,
                                fontSize = 10.5.sp
                            )
                        }
                    }
                }
            }

            items(groups, key = { "burst_group_${it.first}" }) { (gid, members, _) ->
                BurstGroupCard(
                    groupId = gid,
                    members = members,
                    onResolveGroup = onResolveBurstGroup,
                    onInspectPhoto = onInspectPhoto
                )
            }
        }

        if (groups.isNotEmpty() && totalTrashAll.isNotEmpty()) {
            Surface(
                color = NeonPalette.DeepSurface,
                border = BorderStroke(1.dp, NeonPalette.CardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (canUndo && onUndo != null) {
                        OutlinedButton(onClick = onUndo) {
                            Text("↩ 撤回")
                        }
                    }
                    Button(
                        onClick = { onResolveAllBest(totalKeepAll, totalTrashAll) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.PurgeRose),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "全部留最佳 (+${StorageFormatter.formatSize(totalReclaimAll)})",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * 第一阶：100% 完全相同重复文件（字节级 SHA-256）零思考极速去重工作台
 */
@Composable
fun ExactDuplicateWorkspace(
    dupPhotos: List<PhotoItem>,
    onResolveDupGroup: (keepItems: List<PhotoItem>, trashItems: List<PhotoItem>) -> Unit,
    onResolveAllDups: (keepItems: List<PhotoItem>, trashItems: List<PhotoItem>) -> Unit,
    onInspectPhoto: (PhotoItem) -> Unit,
    canUndo: Boolean = false,
    onUndo: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val groups = remember(dupPhotos) {
        dupPhotos
            .filter { it.duplicateGroupId != null }
            .groupBy { it.duplicateGroupId!! }
            .entries
            .filter { it.value.size >= 2 }
            .map { (gid, list) ->
                val sorted = list.sortedWith(
                    compareByDescending<PhotoItem> { it.isCanonicalInDup }
                        .thenBy { it.dateTimestampMs }
                )
                val saveBytes = sorted.filter { !it.isCanonicalInDup }.sumOf { it.sizeBytes }
                Triple(gid, sorted, saveBytes)
            }
            .sortedByDescending { it.third }
    }

    val allKeep = remember(groups) { groups.flatMap { g -> g.second.filter { it.isCanonicalInDup } } }
    val allTrash = remember(groups) { groups.flatMap { g -> g.second.filter { !it.isCanonicalInDup } } }
    val allSaveBytes = remember(allTrash) { allTrash.sumOf { it.sizeBytes } }

    Column(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (groups.isNotEmpty() && allTrash.isNotEmpty()) {
                item(key = "dup_summary_header") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = NeonPalette.DeepSurface,
                        border = BorderStroke(1.2.dp, NeonPalette.KeepEmerald.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text(
                                text = "📋 发现 ${groups.size} 组字节完全相同文件",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Text(
                                text = "保留每份原件，其余副本可释放 ${StorageFormatter.formatSize(allSaveBytes)}",
                                color = NeonPalette.TextMuted,
                                fontSize = 10.5.sp
                            )
                        }
                    }
                }
            }

            items(groups, key = { "dup_group_${it.first}" }) { (gid, members, saveBytes) ->
                val keepList = members.filter { it.isCanonicalInDup }
                val trashList = members.filter { !it.isCanonicalInDup }
                DupGroupCard(
                    groupId = gid,
                    members = members,
                    saveBytes = saveBytes,
                    keepList = keepList,
                    trashList = trashList,
                    onResolveDupGroup = onResolveDupGroup,
                    onInspectPhoto = onInspectPhoto
                )
            }
        }

        if (allTrash.isNotEmpty()) {
            Surface(
                color = NeonPalette.DeepSurface,
                border = BorderStroke(1.dp, NeonPalette.CardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (canUndo && onUndo != null) {
                        OutlinedButton(onClick = onUndo) {
                            Text("↩ 撤回")
                        }
                    }
                    Button(
                        onClick = { onResolveAllDups(allKeep, allTrash) },
                        enabled = allTrash.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.PurgeRose),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "一键清全部副本 (+${StorageFormatter.formatSize(allSaveBytes)})",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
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
private fun DupGroupCard(
    groupId: Int,
    members: List<PhotoItem>,
    saveBytes: Long,
    keepList: List<PhotoItem>,
    trashList: List<PhotoItem>,
    onResolveDupGroup: (keepItems: List<PhotoItem>, trashItems: List<PhotoItem>) -> Unit,
    onInspectPhoto: (PhotoItem) -> Unit
) {
    val context = LocalContext.current
    val hero = members.first()
    var heroThumb by remember(hero.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(hero.id) {
        heroThumb = MediaStoreScanner.loadBitmapForPhoto(context, hero, targetMaxSide = 256)
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = NeonPalette.CardSurface,
        border = BorderStroke(1.dp, NeonPalette.CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val bmp = heroThumb
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(NeonPalette.DeepSurface)
                        .border(1.dp, NeonPalette.CardBorder, RoundedCornerShape(12.dp))
                        .clickable { onInspectPhoto(hero) },
                    contentAlignment = Alignment.Center
                ) {
                    if (bmp != null && !bmp.isRecycled) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = hero.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "重复组 #$groupId · ${members.size} 份完全一致",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "可省 ${StorageFormatter.formatSize(saveBytes)}",
                        color = NeonPalette.KeepEmerald,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    )
                }
            }

            members.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(NeonPalette.DeepSurface)
                        .border(
                            1.dp,
                            if (item.isCanonicalInDup) NeonPalette.KeepEmerald.copy(alpha = 0.7f) else NeonPalette.PurgeRose.copy(alpha = 0.45f),
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onInspectPhoto(item) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.displayName,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${item.relativePath} · ${StorageFormatter.formatSize(item.sizeBytes)}",
                            color = NeonPalette.TextMuted,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (item.isCanonicalInDup) "保留原件" else "重复副本",
                        color = if (item.isCanonicalInDup) NeonPalette.KeepEmerald else NeonPalette.PurgeRose,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Button(
                onClick = { onResolveDupGroup(keepList, trashList) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.PurgeRose),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
            ) {
                Text(
                    text = "保留 1 份原件 · 移走 ${trashList.size} 份重复副本",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun BurstGroupCard(
    groupId: Int,
    members: List<PhotoItem>,
    onResolveGroup: (keepItems: List<PhotoItem>, trashItems: List<PhotoItem>) -> Unit,
    onInspectPhoto: (PhotoItem) -> Unit
) {
    val keepMap = remember(groupId, members.map { it.id }) {
        mutableStateMapOf<String, Boolean>().apply {
            val hasBest = members.any { it.isBestInGroup }
            members.forEachIndexed { idx, p ->
                this[p.id] = if (hasBest) p.isBestInGroup else (idx == 0)
            }
        }
    }

    val keepItems = members.filter { keepMap[it.id] == true }
    val trashItems = members.filter { keepMap[it.id] != true }
    val reclaimBytes = trashItems.sumOf { it.sizeBytes }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = NeonPalette.CardSurface,
        border = BorderStroke(1.dp, NeonPalette.CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "👯 连拍组 #$groupId · ${members.size} 张",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = "${members.first().dateFormatted} · 拟清理可省 ${StorageFormatter.formatSize(reclaimBytes)}",
                        color = NeonPalette.TextMuted,
                        fontSize = 11.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(NeonPalette.KeepEmerald.copy(alpha = 0.16f))
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "留 ${keepItems.size} / 清 ${trashItems.size}",
                        color = NeonPalette.KeepEmerald,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(members, key = { it.id }) { photo ->
                    val isKeep = keepMap[photo.id] == true
                    BurstThumbCard(
                        photo = photo,
                        isKeep = isKeep,
                        onToggleKeep = { keepMap[photo.id] = !isKeep },
                        onInspect = { onInspectPhoto(photo) }
                    )
                }
            }

            Button(
                onClick = { onResolveGroup(keepItems, trashItems) },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (trashItems.isNotEmpty()) NeonPalette.PurgeRose else NeonPalette.KeepEmerald
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .height(44.dp)
            ) {
                val btnText = if (trashItems.isNotEmpty()) {
                    "⚡ 保留 ${keepItems.size} 张 · 一键清理其余 ${trashItems.size} 张 (+${StorageFormatter.formatSize(reclaimBytes)})"
                } else {
                    "💚 全部保留这 ${keepItems.size} 张"
                }
                Text(
                    text = btnText,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun BurstThumbCard(
    photo: PhotoItem,
    isKeep: Boolean,
    onToggleKeep: () -> Unit,
    onInspect: () -> Unit
) {
    val context = LocalContext.current
    var thumb by remember(photo.id) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(photo.id) {
        thumb = MediaStoreScanner.loadBitmapForPhoto(context, photo, targetMaxSide = 360)
    }

    val borderCol = if (isKeep) NeonPalette.KeepEmerald else NeonPalette.PurgeRose
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = NeonPalette.DeepSurface,
        border = BorderStroke(if (isKeep) 2.2.dp else 1.6.dp, borderCol),
        modifier = Modifier.width(138.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.78f)
                    .clickable(onClick = onInspect)
            ) {
                val bmp = thumb
                if (bmp != null && !bmp.isRecycled) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = photo.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                if (!isKeep) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(NeonPalette.PurgeRose.copy(alpha = 0.24f))
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.55f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.55f)
                                )
                            )
                        )
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when {
                        photo.isBestInGroup -> {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color(0xE6065F46))
                                    .border(1.dp, NeonPalette.KeepEmerald, CircleShape)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "推荐",
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                        photo.faceCount > 0 && photo.eyesOpenProb in 0f..0.499f -> {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color(0xE6881337))
                                    .border(1.dp, NeonPalette.PurgeRose, CircleShape)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "闭眼",
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                        else -> Spacer(modifier = Modifier.width(1.dp))
                    }
                }

                Text(
                    text = StorageFormatter.formatSize(photo.sizeBytes),
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(7.dp)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp)
                    .clip(RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp))
                    .background(borderCol.copy(alpha = 0.92f))
                    .clickable(onClick = onToggleKeep),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isKeep) "💚 保留" else "🗑️ 清理",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}