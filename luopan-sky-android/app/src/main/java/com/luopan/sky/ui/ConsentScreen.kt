package com.luopan.sky.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun ConsentScreen(onAccept: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "测窗前看一眼",
            style = MaterialTheme.typography.headlineMedium,
            color = SkyWarm,
            modifier = Modifier.padding(bottom = 20.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
            Text(
                "照片和传感器数据只在本机处理，不会自动上传。",
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                "项目随时可删，原始照片也在本地。",
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                "日照时段是估算值，受天气和设备影响，仅供参考。",
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        Button(
            onClick = onAccept,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 32.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = SkyWarm,
                contentColor = SkyOnWarm,
            ),
        ) {
            Text("开始测窗")
        }
    }
}