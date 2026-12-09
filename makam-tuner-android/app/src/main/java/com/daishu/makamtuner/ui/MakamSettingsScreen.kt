package com.daishu.makamtuner.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daishu.makamtuner.BuildConfig
import com.daishu.makamtuner.R
import com.daishu.makamtuner.billing.MakamBillingUiState
import com.daishu.makamtuner.billing.MakamEntitlementSnapshot
import com.daishu.makamtuner.core.MakamIntonationMode
import com.daishu.makamtuner.core.MakamIntonationProfile
import com.daishu.makamtuner.telemetry.MakamTelemetryClient

@Composable
fun MakamSettingsScreen(
    entitlement: MakamEntitlementSnapshot,
    billingUiState: MakamBillingUiState,
    onOpenPaywall: (String) -> Unit,
    onRestorePurchases: () -> Unit,
    onDebugProOverride: (Boolean?) -> Unit,
    intonationProfile: MakamIntonationProfile = MakamIntonationProfile.THEORY_GRID,
    onResetIntonationToTheory: () -> Unit = {}
) {
    val context = LocalContext.current
    var analyticsOptIn by remember { mutableStateOf(MakamTelemetryClient.isAnalyticsOptIn()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_title),
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold
        )

        // Pro Membership Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF131B29))
                .border(1.dp, Color(0xFF223047), RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(
                            if (entitlement.isPro) R.string.settings_pro_card_title else R.string.settings_free_card_title
                        ),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    val debugSuffix = if (entitlement.isDebugOverride) {
                        stringResource(R.string.settings_debug_suffix)
                    } else {
                        ""
                    }
                    Text(
                        text = if (entitlement.isPro) {
                            stringResource(R.string.settings_pro_card_desc, debugSuffix)
                        } else {
                            stringResource(R.string.settings_free_card_desc)
                        },
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
                Text(
                    text = stringResource(if (entitlement.isPro) R.string.badge_pro else R.string.badge_free),
                    color = if (entitlement.isPro) Color(0xFF042F2E) else Color(0xFFCBD5E1),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (entitlement.isPro) Color(0xFF34D399) else Color(0xFF1E293B))
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }

            if (!billingUiState.statusMessage.isNullOrBlank()) {
                Text(
                    text = billingUiState.statusMessage,
                    color = Color(0xFFFBBF24),
                    fontSize = 11.sp
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(
                        if (entitlement.isPro) R.string.settings_view_pro_btn else R.string.settings_upgrade_btn
                    ),
                    color = Color(0xFF34D399),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color(0x2810B981))
                        .clickable { onOpenPaywall("settings") }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
                Text(
                    text = stringResource(
                        if (billingUiState.isBusy) R.string.settings_restoring_btn else R.string.settings_restore_btn
                    ),
                    color = Color(0xFF38BDF8),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color(0xFF1E293B))
                        .clickable(enabled = !billingUiState.isBusy) { onRestorePurchases() }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            if (BuildConfig.ENABLE_DEV_TOOLS) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0B1018))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.settings_debug_toggle),
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp
                    )
                    Switch(
                        checked = entitlement.isPro,
                        onCheckedChange = { checked -> onDebugProOverride(checked) }
                    )
                }
            }
        }

        // Active Intonation Reference Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF131B29))
                .border(1.dp, Color(0xFF223047), RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Intonation Reference Profile",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "Status: ${intonationProfile.statusLabel}",
                color = if (intonationProfile.expertValidated) Color(0xFF34D399) else Color(0xFFFBBF24),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Source: ${intonationProfile.sourceLabel}",
                color = Color(0xFFCBD5E1),
                fontSize = 11.sp
            )
            if (intonationProfile.mode == MakamIntonationMode.PERFORMER_CALIBRATED) {
                Text(
                    text = "Cohort: ${intonationProfile.instrument ?: "-"} · ${intonationProfile.tradition ?: "-"} · ${intonationProfile.sampleCount} samples · expertValidated=${intonationProfile.expertValidated}",
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp
                )
            }
            if (intonationProfile.mode != MakamIntonationMode.THEORY_GRID) {
                Text(
                    text = "Reset to Theory Grid",
                    color = Color(0xFF042F2E),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color(0xFF10B981))
                        .clickable { onResetIntonationToTheory() }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        // Privacy & Microtonal Standard Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF131B29))
                .border(1.dp, Color(0xFF223047), RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_privacy_heading),
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = stringResource(R.string.settings_privacy_note),
                color = Color(0xFFA7F3D0),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x1610B981))
                    .border(1.dp, Color(0x4010B981), RoundedCornerShape(10.dp))
                    .padding(10.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_analytics_title),
                        color = Color(0xFFE2E8F0),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.settings_analytics_desc),
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
                Switch(
                    checked = analyticsOptIn,
                    onCheckedChange = { enabled ->
                        analyticsOptIn = enabled
                        MakamTelemetryClient.setAnalyticsOptIn(enabled)
                    }
                )
            }
            Text(
                text = stringResource(R.string.settings_privacy_btn),
                color = Color(0xFF34D399),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color(0xFF1E293B))
                    .clickable {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://rogerlzp.github.io/guitatuna/makam-privacy-policy.html")
                                )
                            )
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
            Text(
                text = stringResource(R.string.settings_qa_note),
                color = Color(0xFF64748B),
                fontSize = 10.sp,
                lineHeight = 14.sp
            )
            Text(
                text = "v${BuildConfig.VERSION_NAME}",
                color = Color(0xFF64748B),
                fontSize = 10.sp
            )
        }
    }
}
