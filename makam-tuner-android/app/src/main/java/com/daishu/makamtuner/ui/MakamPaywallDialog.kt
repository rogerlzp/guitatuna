package com.daishu.makamtuner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daishu.makamtuner.R
import com.daishu.makamtuner.billing.MakamBillingUiState
import com.daishu.makamtuner.billing.MakamEntitlementSnapshot
import com.daishu.makamtuner.billing.MakamProductId
import com.daishu.makamtuner.telemetry.MakamTelemetryClient

@Composable
fun MakamPaywallDialog(
    source: String,
    entitlement: MakamEntitlementSnapshot,
    billingUiState: MakamBillingUiState,
    onPurchase: (MakamProductId) -> Unit,
    onRestorePurchases: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedProduct by remember { mutableStateOf(MakamProductId.MAKAM_PRO_YEARLY) }

    LaunchedEffect(source) {
        MakamTelemetryClient.track(
            "paywall_viewed",
            mapOf("source" to source, "is_pro" to entitlement.isPro)
        )
    }

    val reasonText = when {
        source.startsWith("tuning") -> stringResource(R.string.paywall_reason_tuning)
        source.startsWith("scale") -> stringResource(R.string.paywall_reason_scale)
        source.startsWith("usul") -> stringResource(R.string.paywall_reason_usul)
        source.startsWith("song") -> stringResource(R.string.paywall_reason_song)
        source.startsWith("custom_offset") -> stringResource(R.string.paywall_reason_offset)
        else -> stringResource(R.string.paywall_reason_default)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF131B29),
        titleContentColor = Color(0xFFF8FAFC),
        textContentColor = Color(0xFFCBD5E1),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(
                        if (entitlement.isPro) R.string.paywall_title_active else R.string.paywall_title_upgrade
                    ),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFFF8FAFC)
                )
                Text(
                    text = reasonText,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = Color(0xFF94A3B8)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0B1018))
                        .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(12.dp))
                        .padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = stringResource(R.string.paywall_promise_heading),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF34D399)
                    )
                    Text(
                        text = stringResource(R.string.paywall_promise_free),
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = Color(0xFFCBD5E1)
                    )
                    Text(
                        text = stringResource(R.string.paywall_promise_pro),
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = Color(0xFFE2E8F0)
                    )
                }

                MakamProductId.entries.forEach { product ->
                    val selected = selectedProduct == product
                    val titleRes = if (product == MakamProductId.MAKAM_PRO_YEARLY) {
                        R.string.paywall_yearly_title
                    } else {
                        R.string.paywall_lifetime_title
                    }
                    val subRes = if (product == MakamProductId.MAKAM_PRO_YEARLY) {
                        R.string.paywall_yearly_sub
                    } else {
                        R.string.paywall_lifetime_sub
                    }
                    val fallbackRes = if (product == MakamProductId.MAKAM_PRO_YEARLY) {
                        R.string.paywall_yearly_fallback
                    } else {
                        R.string.paywall_lifetime_fallback
                    }
                    val priceLabel = billingUiState.priceBySku[product.sku] ?: stringResource(fallbackRes)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) Color(0x2210B981) else Color(0xFF0B1018))
                            .border(
                                1.5.dp,
                                if (selected) Color(0xFF10B981) else Color(0xFF223047),
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { selectedProduct = product }
                            .semantics { role = Role.Button }
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = stringResource(titleRes),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFF8FAFC)
                            )
                            Text(
                                text = stringResource(subRes),
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                color = Color(0xFF94A3B8)
                            )
                        }
                        Text(
                            text = priceLabel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (selected) Color(0xFF34D399) else Color(0xFFE2E8F0)
                        )
                    }
                }

                if (!billingUiState.statusMessage.isNullOrBlank()) {
                    Text(
                        text = billingUiState.statusMessage,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = Color(0xFFFBBF24)
                    )
                }

                Text(
                    text = stringResource(R.string.paywall_billing_disclosure),
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = Color(0xFF94A3B8)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(
                            if (billingUiState.isStoreConnected) {
                                R.string.paywall_store_connected
                            } else {
                                R.string.paywall_store_disconnected
                            }
                        ),
                        fontSize = 10.sp,
                        color = Color(0xFF64748B)
                    )
                    Text(
                        text = stringResource(R.string.settings_restore_btn),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF38BDF8),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .semantics { role = Role.Button }
                            .clickable(enabled = !billingUiState.isBusy) {
                                MakamTelemetryClient.track("paywall_restore_click", mapOf("source" to source))
                                onRestorePurchases()
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
            }
        },
        confirmButton = {
            if (!entitlement.isPro) {
                TextButton(
                    enabled = !billingUiState.isBusy,
                    onClick = {
                        MakamTelemetryClient.track(
                            "paywall_purchase_click",
                            mapOf("source" to source, "sku" to selectedProduct.sku)
                        )
                        onPurchase(selectedProduct)
                    }
                ) {
                    Text(
                        text = stringResource(
                            if (billingUiState.isBusy) R.string.paywall_cta_busy else R.string.paywall_cta_unlock
                        ),
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF34D399)
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(
                        if (entitlement.isPro) R.string.common_close else R.string.paywall_dismiss_later
                    ),
                    color = Color(0xFF94A3B8)
                )
            }
        }
    )
}
