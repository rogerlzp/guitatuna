package com.indiematrix.bricklock.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.indiematrix.bricklock.data.BrickLockRepository
import com.indiematrix.bricklock.ui.theme.BrickAmber
import com.indiematrix.bricklock.ui.theme.BrickCrimson
import com.indiematrix.bricklock.ui.theme.BrickGold
import com.indiematrix.bricklock.ui.theme.BrickGoldBright
import com.indiematrix.bricklock.ui.theme.GoldPrimaryButton
import com.indiematrix.bricklock.ui.theme.IndustrialCard
import com.indiematrix.bricklock.ui.theme.ObsidianBg
import com.indiematrix.bricklock.ui.theme.ObsidianElevated
import com.indiematrix.bricklock.ui.theme.SteelBorder
import com.indiematrix.bricklock.ui.theme.SteelTextPrimary
import com.indiematrix.bricklock.ui.theme.SteelTextSecondary
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun OnboardingScreen(
    initialHours: Float,
    initialPainPoints: Set<String>,
    onComplete: (dailyHours: Float, selectedPainPoints: Set<String>) -> Unit
) {
    var dailyHours by remember { mutableFloatStateOf(initialHours.coerceIn(1f, 9f)) }
    var selectedPoints by remember {
        mutableStateOf(
            initialPainPoints.ifEmpty { setOf(BrickLockRepository.PAIN_POINT_OPTIONS.first()) }
        )
    }

    // 每年按 16 小时清醒时间折算被吞噬的整日清醒生命
    val yearlyHours = (dailyHours * 365f).roundToInt()
    val yearlyWakefulDays = (yearlyHours / 16f).roundToInt()
    val tenYearWakefulYears = (dailyHours * 365f * 10f) / (16f * 365f)
    val desensitizeScore = (32 + dailyHours * 7.2f + selectedPoints.size * 4.5f)
        .roundToInt()
        .coerceIn(38, 97)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Surface(
            color = BrickGold.copy(alpha = 0.16f),
            shape = RoundedCornerShape(99.dp),
            border = BorderStroke(1.dp, BrickGold.copy(alpha = 0.6f))
        ) {
            Text(
                text = "🧱 BRICKLOCK NATIVE v2.0 · 多巴胺神经痛点诊断",
                color = BrickGoldBright,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "为什么软件限额永远锁不住你？",
            color = SteelTextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = "因为“再看15分钟”按钮就在屏幕里。BrickLock 将解锁钥匙绑定到玄关实体 NFC 卡，用真实物理空间距离切断廉价多巴胺回路。",
            color = SteelTextSecondary,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            modifier = Modifier.padding(top = 6.dp, bottom = 18.dp)
        )

        // 1. 痛点勾选
        IndustrialCard {
            Text(
                text = "1. 勾选最困扰你的失控场景（可多选）",
                color = BrickGoldBright,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))

            BrickLockRepository.PAIN_POINT_OPTIONS.forEach { option ->
                val checked = option in selectedPoints
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clickable {
                            selectedPoints = if (checked && selectedPoints.size > 1) {
                                selectedPoints - option
                            } else {
                                selectedPoints + option
                            }
                        },
                    shape = RoundedCornerShape(10.dp),
                    color = if (checked) BrickGold.copy(alpha = 0.16f) else ObsidianElevated,
                    border = BorderStroke(1.dp, if (checked) BrickGold else SteelBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (checked) "▣" else "▢",
                            color = if (checked) BrickGoldBright else SteelTextSecondary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = option,
                            color = if (checked) SteelTextPrimary else SteelTextSecondary,
                            fontSize = 13.sp,
                            fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.padding(start = 10.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 2. 每日刷手机损耗滑杆
        IndustrialCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "2. 每日被无意义滑动吞噬时长",
                    color = BrickGoldBright,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = String.format(Locale.US, "%.1f 小时 / 天", dailyHours),
                    color = BrickAmber,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            Slider(
                value = dailyHours,
                onValueChange = { dailyHours = (it * 2f).roundToInt() / 2f },
                valueRange = 1f..9f,
                steps = 15,
                colors = SliderDefaults.colors(
                    thumbColor = BrickGoldBright,
                    activeTrackColor = BrickGold,
                    inactiveTrackColor = SteelBorder
                )
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 3. 触目惊心的前额叶损耗账单
        IndustrialCard(borderColor = BrickCrimson.copy(alpha = 0.65f)) {
            Text(
                text = "⚠️ 算法黑洞生命折算报告",
                color = BrickCrimson,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                DiagMetricBox(
                    value = "${yearlyWakefulDays}天",
                    label = "每年吞噬清醒生命",
                    highlight = BrickAmber,
                    modifier = Modifier.weight(1f)
                )
                DiagMetricBox(
                    value = String.format(Locale.US, "%.1f年", tenYearWakefulYears),
                    label = "未来10年流失人生",
                    highlight = BrickCrimson,
                    modifier = Modifier.weight(1f)
                )
                DiagMetricBox(
                    value = "${desensitizeScore}%",
                    label = "前额叶脱敏指数",
                    highlight = BrickGoldBright,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "处方建议：开启「无障碍系统级拦截盾」+ 绑定一张放在玄关/客厅的「实体 NFC 门禁/公交卡」，睡前与专注时段彻底物理断联。",
                color = SteelTextSecondary,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        GoldPrimaryButton(
            text = "🧱 铸造我的物理断网锁 · 进入系统主控台",
            onClick = { onComplete(dailyHours, selectedPoints) }
        )

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun DiagMetricBox(
    value: String,
    label: String,
    highlight: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            color = highlight,
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = label,
            color = SteelTextSecondary,
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}
