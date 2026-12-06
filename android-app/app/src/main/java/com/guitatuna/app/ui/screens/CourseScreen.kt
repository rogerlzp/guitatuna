package com.guitatuna.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import com.guitatuna.app.core.AndroidGuitarAudioEngine
import com.guitatuna.app.core.HomeworkAssignment
import com.guitatuna.app.core.PosterAndHomeworkHelper
import com.guitatuna.app.data.ChordVoicing
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.ui.ResponsiveSpec

private data class CourseDaySpec(
    val day: Int,
    val title: String,
    val subtitle: String,
    val drillTip: String,
    val practiceChords: List<String>,
    val targetSongId: String?
)

private val SEVEN_DAY_CURRICULUM = listOf(
    CourseDaySpec(
        1, "Day 1 · 调准第一把琴 & 认识空弦音",
        "掌握 6 弦 E2 到 1 弦 E4 标准音高，建立正确持琴手型",
        "左手拇指轻靠琴颈后方中线，切勿整个手掌死握琴颈；先去调音台把 6 根弦全部调成绿色锁定！",
        listOf("Em"), null
    ),
    CourseDaySpec(
        2, "Day 2 · 两指神仙和弦 Em 与 Am 丝滑切换",
        "无需横按，仅用中指和无名指保留指法完成第一次和声连接",
        "按 Em (022000) 换 Am (X02210) 时，中指和无名指整体往下平移一根弦并补上食指即可！",
        listOf("Em", "Am"), "pd_kangdingqingge"
    ),
    CourseDaySpec(
        3, "Day 3 · 攻克国民和弦 C 与 G 转换",
        "立起指尖第一关节，彻底告别高音 1 弦被食指肚碰哑闷音",
        "按好 C 和弦后逐根拨响 5~1 弦自检；若 1 弦闷死，将左手手腕略微向前送出空隙！",
        listOf("C", "G"), "pd_ode_to_joy"
    ),
    CourseDaySpec(
        4, "Day 4 · 免大横按秘籍：用 Fmaj7 攻克 F 难关",
        "学会阶梯式 Fmaj7 指法，解锁 80% 华语流行 C 调歌曲",
        "食指 2弦1品、中指 3弦2品、无名指 4弦3品，1弦空弦自然发声，温暖通透零酸痛！",
        listOf("C", "Am", "Fmaj7", "G"), "pd_songbie"
    ),
    CourseDaySpec(
        5, "Day 5 · 民谣黄金四拍扫弦律动『下-下上-上下上』",
        "手腕像甩水珠一样松弛摆动，建立稳定的强弱节拍律动感",
        "口念『下 - 下上 - 空上 - 下上』（第 3 拍前半拍手往下挥但不碰弦制造切分律动）！",
        listOf("Em", "C", "G", "D"), "cn_tongnian"
    ),
    CourseDaySpec(
        6, "Day 6 · 右手 53231323 经典抒情分解和弦",
        "大拇指负责 6/5/4 低音根音，食指/中指/无名指各管 3/2/1 弦",
        "右手各司其职不要低头找弦，配合 0.75x 慢速伴奏把《成都》主歌弹出颗粒感！",
        listOf("C", "Em", "Fmaj7", "G"), "cn_chengdu"
    ),
    CourseDaySpec(
        7, "Day 7 · 毕业公演：完整跟弹通关《平凡之路》",
        "变调夹夹 2 品，用 Em-C-G-D 四和弦配合四轨伴奏拿下人生第一首代表作！",
        "进入跟弹室开启『静音吉他伴奏轨』，由你担任乐队主吉他手完成全曲演出并生成毕业战报！",
        listOf("Em", "C", "G", "D"), "cn_pingfanzhilu"
    )
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CourseScreen(
    spec: ResponsiveSpec,
    songs: List<SongItem>,
    chords: List<ChordVoicing>,
    audioEngine: AndroidGuitarAudioEngine,
    onJumpToTuner: () -> Unit,
    onOpenSongWithHomework: (SongItem, HomeworkAssignment?) -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("gt_course_v3", Context.MODE_PRIVATE) }

    val completedDays = remember {
        mutableStateListOf<Int>().apply {
            for (d in 1..7) {
                if (prefs.getBoolean("day_done_$d", d == 1)) add(d)
            }
        }
    }
    var selectedDay by remember { mutableIntStateOf(1) }
    var homeworkInput by remember { mutableStateOf("") }
    var teacherSongIdx by remember { mutableIntStateOf(0) }
    var teacherNote by remember { mutableStateOf("每天0.75倍速跟弹3遍，注意高音1弦不要闷弦，达85%截图打卡！") }

    val activeSpec = SEVEN_DAY_CURRICULUM.find { it.day == selectedDay } ?: SEVEN_DAY_CURRICULUM[0]

    fun toggleDayDone(day: Int) {
        if (day in completedDays) {
            completedDays.remove(day)
            prefs.edit().putBoolean("day_done_$day", false).apply()
        } else {
            completedDays.add(day)
            prefs.edit().putBoolean("day_done_$day", true).apply()
            audioEngine.playSuccessChime()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spec.horizontalPadding, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. 顶部进度看板与战报生成按钮
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF112224))
                .border(1.dp, Color(0x6610B981), RoundedCornerShape(16.dp))
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("🏆 零基础 7 天弹出第一首歌", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    text = "已通关进度：${completedDays.size} / 7 关  ·  坚持每天 15 分钟建立肌肉记忆",
                    color = Color(0xFF34D399),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Text(
                text = "🏅 生成今日战报",
                color = Color(0xFF042F2E),
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF10B981))
                    .clickable {
                        PosterAndHomeworkHelper.generateAndSharePracticePoster(
                            context = context,
                            songTitle = activeSpec.title,
                            score = completedDays.size * 350 + 600,
                            accuracy = 92,
                            combo = completedDays.size * 4 + 6,
                            diagnosisTip = "已完成 ${completedDays.size}/7 天核心手型与和弦转换训练，换把流畅度稳步提升！",
                            completedDays = completedDays.size
                        )
                    }
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            )
        }

        // 2. 7天闯关节点胶囊横向矩阵
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF131A26))
                .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(16.dp))
                .padding(14.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SEVEN_DAY_CURRICULUM.forEach { item ->
                    val done = item.day in completedDays
                    val active = item.day == selectedDay
                    Text(
                        text = "${if (done) "✅" else "🔒"} Day ${item.day}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            active -> Color(0xFF042F2E)
                            done -> Color(0xFF34D399)
                            else -> Color(0xFFCBD5E1)
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when {
                                    active -> Color(0xFF10B981)
                                    done -> Color(0x2610B981)
                                    else -> Color(0xFF0D131F)
                                }
                            )
                            .border(
                                1.dp,
                                if (active || done) Color(0xFF10B981) else Color(0xFF263248),
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { selectedDay = item.day }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(activeSpec.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            Text(activeSpec.subtitle, color = Color(0xFFFBBF24), fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
            Text(
                text = "💡 动作要领：${activeSpec.drillTip}",
                color = Color(0xFFCBD5E1),
                fontSize = 12.sp,
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF0B0F17))
                    .padding(10.dp)
            )

            // 本关交互试听和弦热身
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("点击跟练本关和弦：", color = Color(0xFF94A3B8), fontSize = 11.sp)
                activeSpec.practiceChords.forEach { sym ->
                    Text(
                        text = "🔊 $sym",
                        color = Color(0xFF34D399),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1C2536))
                            .clickable {
                                chords.find { it.symbol == sym }?.let {
                                    audioEngine.strumMidiNotes(it.midiNotes, 0.32)
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (activeSpec.targetSongId == null) {
                    Text(
                        text = "🎯 前往调音台完成本关实操 ▸",
                        color = Color(0xFF042F2E),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF10B981))
                            .clickable { onJumpToTuner() }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                } else {
                    Text(
                        text = "🎵 进入本关实战曲目 (0.75x慢速模式) ▸",
                        color = Color(0xFF042F2E),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF10B981))
                            .clickable {
                                val s = songs.find { it.id == activeSpec.targetSongId } ?: songs.firstOrNull()
                                if (s != null) {
                                    onOpenSongWithHomework(
                                        s,
                                        HomeworkAssignment(s.id, 0.75, true, "${activeSpec.title} 闯关曲目：建议先用 0.75x 慢速跟弹！")
                                    )
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }

                val isDone = activeSpec.day in completedDays
                Text(
                    text = if (isDone) "✓ 已打卡通关 (点击取消)" else "⭐ 标记本关打卡完成",
                    color = if (isDone) Color(0xFF34D399) else Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1C2536))
                        .border(1.dp, Color(0xFF334155), RoundedCornerShape(10.dp))
                        .clickable { toggleDayDone(activeSpec.day) }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }

        // 3. 琴行老师微信群作业口令码收发中心 (B2B2C 增长飞轮)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF131A26))
                .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("🎓 琴行师生作业口令中心 (微信群一键发作业/交战报)", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(
                text = "学员把老师发在微信群的 GT3:... 作业口令粘贴在下方，即可自动配好慢速与免横按要求进入指定曲谱：",
                color = Color(0xFF94A3B8),
                fontSize = 11.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = homeworkInput,
                    onValueChange = { homeworkInput = it },
                    singleLine = true,
                    placeholder = { Text("粘贴 GT3:... 老师作业口令码", fontSize = 12.sp) },
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "领作业",
                    color = Color(0xFF042F2E),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF10B981))
                        .clickable {
                            val parsed = PosterAndHomeworkHelper.parseHomeworkCode(homeworkInput)
                            if (parsed == null) {
                                Toast.makeText(context, "未识别到有效 GT3 口令码，可先点下方『生成作业口令』体验！", Toast.LENGTH_SHORT).show()
                            } else {
                                val target = songs.find { it.id == parsed.songId } ?: songs.firstOrNull()
                                if (target != null) {
                                    onOpenSongWithHomework(target, parsed)
                                }
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                )
            }

            // 老师端一键出题器
            val selectedTeacherSong = songs.getOrNull(teacherSongIdx) ?: songs.firstOrNull()
            if (selectedTeacherSong != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0B0F17))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "👩‍🏫 我是老师 · 布置曲目：《${selectedTeacherSong.title}》",
                            color = Color(0xFF93C5FD),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "换一首 ↻",
                            color = Color(0xFF38BDF8),
                            fontSize = 11.sp,
                            modifier = Modifier.clickable {
                                teacherSongIdx = (teacherSongIdx + 1) % songs.size.coerceAtLeast(1)
                            }
                        )
                    }

                    OutlinedTextField(
                        value = teacherNote,
                        onValueChange = { teacherNote = it },
                        singleLine = true,
                        label = { Text("作业要求备注", fontSize = 11.sp) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "📋 一键生成并复制微信群作业口令（同时填入上方输入框方便体验）",
                        color = Color(0xFF93C5FD),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x2E3B82F6))
                            .border(1.dp, Color(0x733B82F6), RoundedCornerShape(8.dp))
                            .clickable {
                                val tokenMsg = PosterAndHomeworkHelper.generateHomeworkCode(
                                    songId = selectedTeacherSong.id,
                                    songTitle = selectedTeacherSong.title,
                                    speed = 0.75,
                                    simplify = true,
                                    note = teacherNote
                                )
                                homeworkInput = tokenMsg
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("GuitaTunaHomework", tokenMsg))
                                Toast.makeText(context, "已复制微信群作业口令！点『领作业』可立即体验学员视角", Toast.LENGTH_LONG).show()
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}
