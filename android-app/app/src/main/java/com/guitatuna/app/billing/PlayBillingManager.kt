package com.guitatuna.app.billing

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.guitatuna.app.BuildConfig
import com.guitatuna.app.R
import com.guitatuna.app.core.OpsTelemetryClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BillingUiState(
    val isStoreConnected: Boolean = false,
    val isBusy: Boolean = false,
    val priceBySku: Map<String, String> = emptyMap(),
    val statusMessage: String? = null
)

class PlayBillingManager(context: Context) : PurchasesUpdatedListener {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val productDetailsBySku = HashMap<String, ProductDetails>()

    private val _entitlement = MutableStateFlow(loadPersistedSnapshot())
    val entitlement: StateFlow<EntitlementSnapshot> = _entitlement.asStateFlow()

    private val _uiState = MutableStateFlow(BillingUiState())
    val uiState: StateFlow<BillingUiState> = _uiState.asStateFlow()

    private val billingClient: BillingClient = BillingClient.newBuilder(appContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build()
        )
        .build()

    fun startConnection() {
        if (billingClient.isReady) {
            queryAllProducts()
            refreshPurchases()
            return
        }
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                val connected = billingResult.responseCode == BillingClient.BillingResponseCode.OK
                mainHandler.post {
                    _uiState.value = _uiState.value.copy(isStoreConnected = connected)
                    if (connected) {
                        queryAllProducts()
                        refreshPurchases()
                    }
                }
            }

            override fun onBillingServiceDisconnected() {
                mainHandler.post {
                    _uiState.value = _uiState.value.copy(isStoreConnected = false)
                }
            }
        })
    }

    fun launchPurchase(activity: Activity, product: ProProductId) {
        val details = productDetailsBySku[product.sku]
        if (!billingClient.isReady || details == null) {
            OpsTelemetryClient.track(
                "paywall_purchase_unavailable",
                mapOf("sku" to product.sku, "connected" to billingClient.isReady)
            )
            _uiState.value = _uiState.value.copy(
                statusMessage = appContext.getString(R.string.billing_not_ready)
            )
            return
        }

        val productParamsBuilder = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)

        if (product.isSubscription) {
            val offerToken = details.subscriptionOfferDetails?.firstOrNull()?.offerToken
            if (offerToken.isNullOrBlank()) {
                OpsTelemetryClient.track(
                    "paywall_purchase_unavailable",
                    mapOf("sku" to product.sku, "reason" to "missing_offer_token")
                )
                _uiState.value = _uiState.value.copy(
                    statusMessage = appContext.getString(R.string.billing_missing_offer)
                )
                return
            }
            productParamsBuilder.setOfferToken(offerToken)
        }

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParamsBuilder.build()))
            .build()

        _uiState.value = _uiState.value.copy(isBusy = true, statusMessage = null)
        val result = billingClient.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            _uiState.value = _uiState.value.copy(
                isBusy = false,
                statusMessage = appContext.getString(R.string.billing_launch_failed, result.debugMessage)
            )
        }
    }

    fun restorePurchases() {
        if (!billingClient.isReady) {
            _uiState.value = _uiState.value.copy(
                statusMessage = appContext.getString(R.string.billing_play_disconnected)
            )
            startConnection()
            return
        }
        _uiState.value = _uiState.value.copy(isBusy = true, statusMessage = null)
        refreshPurchases(notifyWhenEmpty = true)
    }

    fun recordPrivateImport() {
        val updated = _entitlement.value.recordPrivateImport(currentYearMonth())
        persistSnapshot(updated)
        _entitlement.value = updated
    }

    fun clearStatusMessage() {
        _uiState.value = _uiState.value.copy(statusMessage = null)
    }

    fun setDebugProOverride(enabled: Boolean?) {
        if (!BuildConfig.ENABLE_DEV_TOOLS) return
        val editor = prefs.edit()
        when (enabled) {
            null -> editor.remove(KEY_DEBUG_OVERRIDE)
            true -> editor.putBoolean(KEY_DEBUG_OVERRIDE, true)
            false -> editor.putBoolean(KEY_DEBUG_OVERRIDE, false)
        }
        editor.apply()

        val cur = _entitlement.value.normalizedForMonth(currentYearMonth())
        val next = when (enabled) {
            true -> cur.copy(tier = PlanTier.PRO, activeProductId = "debug_override", isDebugOverride = true)
            false -> cur.copy(tier = PlanTier.FREE, activeProductId = null, isDebugOverride = true)
            null -> cur.copy(isDebugOverride = false)
        }
        persistSnapshot(next)
        _entitlement.value = next
        if (enabled == null && billingClient.isReady) {
            refreshPurchases()
        }
    }

    fun release() {
        if (billingClient.isReady) {
            billingClient.endConnection()
        }
    }

    override fun onPurchasesUpdated(
        billingResult: BillingResult,
        purchases: MutableList<Purchase>?
    ) {
        mainHandler.post {
            when (billingResult.responseCode) {
                BillingClient.BillingResponseCode.OK -> {
                    val list = purchases.orEmpty()
                    if (list.isNotEmpty()) {
                        handleActivePurchases(list, notifyEmpty = false)
                    } else {
                        _uiState.value = _uiState.value.copy(isBusy = false)
                    }
                }
                BillingClient.BillingResponseCode.USER_CANCELED -> {
                    _uiState.value = _uiState.value.copy(
                        isBusy = false,
                        statusMessage = appContext.getString(R.string.billing_canceled)
                    )
                }
                else -> {
                    _uiState.value = _uiState.value.copy(
                        isBusy = false,
                        statusMessage = appContext.getString(R.string.billing_incomplete, billingResult.debugMessage)
                    )
                }
            }
        }
    }

    private fun queryAllProducts() {
        queryProductsForType(
            BillingClient.ProductType.SUBS,
            ProProductId.entries.filter { it.isSubscription }.map { it.sku }
        )
        queryProductsForType(
            BillingClient.ProductType.INAPP,
            ProProductId.entries.filter { !it.isSubscription }.map { it.sku }
        )
    }

    private fun queryProductsForType(productType: String, skus: List<String>) {
        if (skus.isEmpty()) return
        val products = skus.map { sku ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(sku)
                .setProductType(productType)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(products)
            .build()

        billingClient.queryProductDetailsAsync(params) { billingResult, productDetailsList ->
            if (billingResult.responseCode != BillingClient.BillingResponseCode.OK) return@queryProductDetailsAsync
            mainHandler.post {
                val updatedPrices = HashMap(_uiState.value.priceBySku)
                for (details in productDetailsList) {
                    productDetailsBySku[details.productId] = details
                    val formatted = if (productType == BillingClient.ProductType.SUBS) {
                        details.subscriptionOfferDetails
                            ?.firstOrNull()
                            ?.pricingPhases
                            ?.pricingPhaseList
                            ?.firstOrNull()
                            ?.formattedPrice
                    } else {
                        details.oneTimePurchaseOfferDetails?.formattedPrice
                    }
                    if (!formatted.isNullOrBlank()) {
                        updatedPrices[details.productId] = formatted
                    }
                }
                _uiState.value = _uiState.value.copy(priceBySku = updatedPrices)
            }
        }
    }

    private fun refreshPurchases(notifyWhenEmpty: Boolean = false) {
        val collected = ArrayList<Purchase>()
        val subsParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        billingClient.queryPurchasesAsync(subsParams) { subsResult, subsList ->
            if (subsResult.responseCode == BillingClient.BillingResponseCode.OK) {
                collected.addAll(subsList)
            }
            val inappParams = QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
            billingClient.queryPurchasesAsync(inappParams) { inappResult, inappList ->
                if (inappResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    collected.addAll(inappList)
                }
                mainHandler.post {
                    handleActivePurchases(collected, notifyWhenEmpty)
                }
            }
        }
    }

    private fun handleActivePurchases(purchases: List<Purchase>, notifyEmpty: Boolean) {
        val validSkus = ProProductId.entries.map { it.sku }.toSet()
        var matchedSku: String? = null
        var hasPending = false

        for (purchase in purchases) {
            if (purchase.purchaseState == Purchase.PurchaseState.PENDING) {
                hasPending = true
                continue
            }
            if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) continue

            val sku = purchase.products.firstOrNull { it in validSkus } ?: continue
            matchedSku = sku

            if (!purchase.isAcknowledged) {
                val ackParams = AcknowledgePurchaseParams.newBuilder()
                    .setPurchaseToken(purchase.purchaseToken)
                    .build()
                billingClient.acknowledgePurchase(ackParams) { }
            }
        }

        val current = _entitlement.value.normalizedForMonth(currentYearMonth())
        if (BuildConfig.ENABLE_DEV_TOOLS && prefs.contains(KEY_DEBUG_OVERRIDE)) {
            _uiState.value = _uiState.value.copy(isBusy = false)
            return
        }

        val next = if (matchedSku != null) {
            current.copy(
                tier = PlanTier.PRO,
                activeProductId = matchedSku,
                isDebugOverride = false
            )
        } else {
            current.copy(
                tier = PlanTier.FREE,
                activeProductId = null,
                isDebugOverride = false
            )
        }
        persistSnapshot(next)
        _entitlement.value = next

        val msg = when {
            matchedSku != null -> appContext.getString(R.string.billing_unlocked)
            hasPending -> appContext.getString(R.string.billing_pending)
            notifyEmpty -> appContext.getString(R.string.billing_restore_empty)
            else -> null
        }
        _uiState.value = _uiState.value.copy(isBusy = false, statusMessage = msg)
    }

    private fun loadPersistedSnapshot(): EntitlementSnapshot {
        val ym = currentYearMonth()
        val tierName = prefs.getString(KEY_TIER, PlanTier.FREE.name) ?: PlanTier.FREE.name
        val persistedTier = runCatching { PlanTier.valueOf(tierName) }.getOrDefault(PlanTier.FREE)
        val activeSku = prefs.getString(KEY_ACTIVE_SKU, null)
        val savedMonth = prefs.getString(KEY_IMPORT_MONTH, ym) ?: ym
        val used = prefs.getInt(KEY_IMPORT_COUNT, 0)

        val base = EntitlementSnapshot(
            tier = persistedTier,
            activeProductId = activeSku,
            currentYearMonth = savedMonth,
            privateImportsUsedThisMonth = used,
            isDebugOverride = false
        ).normalizedForMonth(ym)

        if (BuildConfig.ENABLE_DEV_TOOLS && prefs.contains(KEY_DEBUG_OVERRIDE)) {
            val forced = prefs.getBoolean(KEY_DEBUG_OVERRIDE, false)
            return base.copy(
                tier = if (forced) PlanTier.PRO else PlanTier.FREE,
                activeProductId = if (forced) "debug_override" else null,
                isDebugOverride = true
            )
        }
        return base
    }

    private fun persistSnapshot(snapshot: EntitlementSnapshot) {
        prefs.edit()
            .putString(KEY_TIER, snapshot.tier.name)
            .putString(KEY_ACTIVE_SKU, snapshot.activeProductId)
            .putString(KEY_IMPORT_MONTH, snapshot.currentYearMonth)
            .putInt(KEY_IMPORT_COUNT, snapshot.privateImportsUsedThisMonth)
            .apply()
    }

    private fun currentYearMonth(): String {
        return SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
    }

    companion object {
        private const val PREFS_NAME = "daishu_entitlements"
        private const val KEY_TIER = "tier"
        private const val KEY_ACTIVE_SKU = "active_product_id"
        private const val KEY_IMPORT_MONTH = "import_month"
        private const val KEY_IMPORT_COUNT = "import_count"
        private const val KEY_DEBUG_OVERRIDE = "debug_override"
    }
}
