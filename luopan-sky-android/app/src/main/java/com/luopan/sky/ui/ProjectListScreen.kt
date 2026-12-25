package com.luopan.sky.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import com.luopan.sky.project.ProjectStore
import com.luopan.sky.project.SkyCaptureProject
import com.luopan.sky.project.defaultHouseName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class HouseGroupItem(
    val houseId: String,
    val houseName: String,
    val cityLabel: String,
    val floor: Int,
    val latestCreatedAtUtcMs: Long,
    val windows: List<SkyCaptureProject>,
)

@Composable
fun ProjectListScreen(
    store: ProjectStore,
    embeddedInTab: Boolean = true,
    onBackToCapture: () -> Unit,
    onStartNewHouse: () -> Unit,
    onManualSetup: () -> Unit,
    onOpenHouse: (String) -> Unit,
    @Suppress("UNUSED_PARAMETER")
    onOpenProject: (String) -> Unit,
) {
    BackHandler { onBackToCapture() }

    val scope = rememberCoroutineScope()
    var houses by remember { mutableStateOf<List<HouseGroupItem>>(emptyList()) }
    var deleteTargetHouse by remember { mutableStateOf<HouseGroupItem?>(null) }

    suspend fun refresh() {
        val grouped = withContext(Dispatchers.Default) {
            val all = store.listAllProjects()
            all.groupBy { it.houseId.ifBlank { it.id } }
                .map { (hId, rawList) ->
                    val windows = rawList.sortedBy { it.createdAtUtcMs }
                    val latest = windows.maxByOrNull { it.createdAtUtcMs } ?: windows.first()
                    val resolvedName = windows.firstOrNull { it.houseName.isNotBlank() }?.houseName
                        ?: defaultHouseName(latest.createdAtUtcMs, latest.cityLabel)
                    HouseGroupItem(
                        houseId = hId,
                        houseName = resolvedName,
                        cityLabel = latest.cityLabel,
                        floor = latest.floor,
                        latestCreatedAtUtcMs = latest.createdAtUtcMs,
                        windows = windows,
                    )
                }
                .sortedByDescending { it.latestCreatedAtUtcMs }
        }
        houses = grouped
    }

    LaunchedEffect(Unit) { refresh() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!embeddedInTab) {
                TextButton(onClick = onBackToCapture) {
                    Text("← 返回")
                }
            }
            Text(
                text = "看房档案",
                style = MaterialTheme.typography.headlineSmall,
                color = SkyWarm,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = onStartNewHouse,
                colors = ButtonDefaults.buttonColors(containerColor = SkyWarm, contentColor = SkyOnWarm),
            ) {
                Text("＋ 新套房")
            }
            OutlinedButton(onClick = onManualSetup) {
                Text("手动算")
            }
        }

        Text(
            text = "按套房聚合整屋多扇窗，点卡片看整套房对比与问中介清单",
            style = MaterialTheme.typography.bodySmall,
            color = SkyMuted,
            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
        )

        if (houses.isEmpty()) {
            Text(
                text = "还没有保存的房源，拍完一扇窗会自动出现在这里。",
                color = SkyMuted,
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(houses, key = { it.houseId }) { house ->
                    HouseRow(
                        house = house,
                        onOpen = { onOpenHouse(house.houseId) },
                        onDeleteRequest = { deleteTargetHouse = house },
                    )
                }
            }
        }
    }

    val pendingDelete = deleteTargetHouse
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { deleteTargetHouse = null },
            title = { Text("删除套房「${pendingDelete.houseName}」") },
            text = { Text("将删除该套房下的 ${pendingDelete.windows.size} 扇窗记录、本地照片与导出数据。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteTargetHouse = null
                        scope.launch(Dispatchers.Default) {
                            store.deleteHouse(pendingDelete.houseId)
                            withContext(Dispatchers.Main) { refresh() }
                        }
                    },
                ) {
                    Text("删除", color = SkyWarm)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargetHouse = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun HouseRow(
    house: HouseGroupItem,
    onOpen: () -> Unit,
    onDeleteRequest: () -> Unit,
) {
    val created = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(house.latestCreatedAtUtcMs))
    val roomSummary = house.windows.mapIndexed { idx, w ->
        w.roomLabel.ifBlank { "窗户 ${idx + 1}" }
    }.joinToString(" · ")

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = SkyCard),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = house.houseName, style = MaterialTheme.typography.titleMedium, color = SkyWarm)
                Text(
                    text = "${house.cityLabel.ifBlank { "未命名位置" }} · 约 ${house.floor} 层 · 共 ${house.windows.size} 窗",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = roomSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = SkyMuted,
                )
                Text(
                    text = created,
                    style = MaterialTheme.typography.bodySmall,
                    color = SkyMuted,
                )
            }
            OutlinedButton(onClick = onDeleteRequest) {
                Text("删除")
            }
        }
    }
}

fun windowKindLabel(kind: String): String = when (kind) {
    "balcony" -> "阳台"
    "bay" -> "飘窗"
    else -> "普通窗"
}
