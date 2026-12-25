package com.luopan.sky.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.luopan.sky.beta.BuildConfig
import com.luopan.sky.engine.HouseComparisonSummary
import com.luopan.sky.engine.buildDesensitizedHouseAiJson
import com.luopan.sky.engine.buildHouseComparisonSummary
import com.luopan.sky.engine.wrapDeg360
import com.luopan.sky.export.writeHouseSummaryPng
import com.luopan.sky.project.AnchorRecord
import com.luopan.sky.project.ProjectStore
import com.luopan.sky.project.SkyCaptureProject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun HouseSummaryScreen(
    houseId: String,
    store: ProjectStore,
    onBack: () -> Unit,
    onAddWindow: (houseId: String, houseName: String, floor: Int) -> Unit,
    onOpenWindow: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var summary by remember { mutableStateOf<HouseComparisonSummary?>(null) }
    var projects by remember { mutableStateOf<List<SkyCaptureProject>>(emptyList()) }
    var cityLabel by remember { mutableStateOf("") }
    var floor by remember { mutableIntStateOf(5) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameDraft by remember { mutableStateOf("") }
    var copyFeedback by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }

    BackHandler {
        if (showRenameDialog) {
            showRenameDialog = false
        } else {
            onBack()
        }
    }

    suspend fun reload() {
        loading = true
        val loaded = withContext(Dispatchers.Default) {
            val list = store.listHouseProjects(houseId)
            val resolvedName = list.firstOrNull { it.houseName.isNotBlank() }?.houseName ?: "当前房源"
            val built = buildHouseComparisonSummary(houseId, resolvedName, list)
            Triple(list, resolvedName, built)
        }
        projects = loaded.first
        renameDraft = loaded.second
        cityLabel = loaded.first.firstOrNull()?.cityLabel ?: ""
        floor = loaded.first.lastOrNull()?.floor ?: 5
        summary = loaded.third
        loading = false
    }

    LaunchedEffect(houseId) { reload() }

    val s = summary
    if (loading && s == null) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(color = SkyWarm)
        }
        return
    }

    if (s == null) return

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("修改套房名称") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    label = { Text("如：望京某小区 2 居") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val clean = renameDraft.trim()
                        showRenameDialog = false
                        if (clean.isNotEmpty()) {
                            scope.launch(Dispatchers.Default) {
                                store.renameHouse(houseId, clean)
                                withContext(Dispatchers.Main) { reload() }
                            }
                        }
                    },
                ) {
                    Text("保存", color = SkyWarm)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("取消") }
            },
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(onClick = onBack) { Text("← 房源") }
            TextButton(onClick = { showRenameDialog = true }) {
                Text("${s.houseName} ✎", color = SkyWarm)
            }
            TextButton(onClick = { onAddWindow(houseId, s.houseName, floor) }) {
                Text("＋ 拍新窗")
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = SkyCard),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${cityLabel.ifBlank { "当前城市" }} · 约 $floor 层 · 共 ${s.windowCount} 扇窗",
                        style = MaterialTheme.typography.bodySmall,
                        color = SkyMuted,
                    )
                    Text(s.headline, style = MaterialTheme.typography.titleMedium, color = SkyWarm)
                    val b = s.brightestWindow
                    val d = s.darkestWindow
                    if (b != null && d != null && s.windowCount > 1) {
                        Text(
                            text = "冬至最亮：${b.roomLabel}（${b.winterMinutes} 分） · 最弱：${d.roomLabel}（${d.winterMinutes} 分）",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            if (s.driftHints.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = SkyCard),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("同户多窗磁偏自检", style = MaterialTheme.typography.titleSmall, color = SkyWarm)
                        s.driftHints.forEach { hint ->
                            Text(hint.reason, style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(
                                onClick = {
                                    scope.launch(Dispatchers.Default) {
                                        val target = store.loadProject(hint.targetProjectId) ?: return@launch
                                        val newAz = wrapDeg360(target.anchor.azOffsetDeg + hint.suggestedDeltaDeg)
                                        val newNormal = wrapDeg360(target.windowNormalAzDeg + hint.suggestedDeltaDeg)
                                        store.saveProject(
                                            target.copy(
                                                anchor = AnchorRecord(
                                                    source = "manual",
                                                    azOffsetDeg = newAz,
                                                    azDeltaDeg = target.anchor.azDeltaDeg,
                                                    elWarning = false,
                                                ),
                                                windowNormalAzDeg = newNormal,
                                            ),
                                        )
                                        withContext(Dispatchers.Main) { reload() }
                                    }
                                },
                            ) {
                                Text("一键对齐「${hint.targetRoomLabel}」")
                            }
                        }
                    }
                }
            }

            s.windows.forEach { win ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenWindow(win.projectId) },
                    colors = CardDefaults.cardColors(containerColor = SkyCard),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${win.roomLabel}（${win.sceneLabel}）· ${win.directionText}",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text("查看细节 ›", color = SkyWarm, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            "冬至直射：${win.winterMinutes} 分钟（${win.winterIntervalText}）",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SkyWarm,
                        )
                        Text(
                            "大寒约 ${win.coldMinutes} 分 · 夏至约 ${win.summerMinutes} 分 · ${win.mainBlockerText}",
                            style = MaterialTheme.typography.bodySmall,
                            color = SkyMuted,
                        )
                        val optTags = buildList {
                            win.windowAreaM2?.let {
                                add(String.format(java.util.Locale.US, "窗约 %.1f㎡", it))
                            }
                            if (win.glazingShortLabel.isNotBlank()) add(win.glazingShortLabel)
                        }.joinToString(" · ")
                        if (optTags.isNotEmpty()) {
                            Text(
                                optTags,
                                style = MaterialTheme.typography.labelSmall,
                                color = SkyMuted,
                            )
                        }
                    }
                }
            }

            if (s.brokerQuestions.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = SkyCard),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("看房可问中介", style = MaterialTheme.typography.titleSmall, color = SkyWarm)
                        s.brokerQuestions.forEach { q ->
                            Text("• $q", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            Button(
                onClick = { onAddWindow(houseId, s.houseName, floor) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = SkyWarm, contentColor = SkyOnWarm),
            ) {
                Text("＋ 拍这套房下一扇窗")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        scope.launch(Dispatchers.Default) {
                            shareHouseSummaryImage(context, s, cityLabel, floor)
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("分享对比图")
                }
                OutlinedButton(
                    onClick = {
                        val json = buildDesensitizedHouseAiJson(s, cityLabel, floor)
                        clipboard.setText(AnnotatedString(json))
                        copyFeedback = "已复制脱敏摘要（不含小区名、照片与坐标），可粘贴给 AI 咨询"
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("复制脱敏摘要")
                }
            }

            copyFeedback?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = SkyWarm)
            }

            Text(
                text = s.disclaimer,
                style = MaterialTheme.typography.bodySmall,
                color = SkyMuted,
                modifier = Modifier.padding(bottom = 16.dp),
            )
        }
    }
}

private suspend fun shareHouseSummaryImage(
    context: Context,
    summary: HouseComparisonSummary,
    cityLabel: String,
    floor: Int,
) {
    val dir = File(context.cacheDir, "exports").also { it.mkdirs() }
    val outFile = File(dir, "house-${summary.houseId}.png")
    writeHouseSummaryPng(summary, cityLabel, floor, outFile)
    val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", outFile)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    withContext(Dispatchers.Main) {
        context.startActivity(Intent.createChooser(intent, "分享整套房日照对比图"))
    }
}
