package com.guitatuna.app

import com.guitatuna.app.billing.BuyoutOfferCatalog
import com.guitatuna.app.billing.LifetimeBuyoutManager
import com.guitatuna.app.billing.OfflineFreeGateway
import com.guitatuna.app.billing.PlanTier
import com.guitatuna.app.billing.ProProductId
import com.guitatuna.app.billing.shouldPresentSoftBuyoutOffer
import com.guitatuna.app.core.ChordConfidenceCalibrator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Track D1：一次性终身买断就绪模型 + 校准器契约测试（纯 JVM，无 Android 依赖）。
 */
class LifetimeBuyoutAndCalibratorUnitTest {

    // ---------- BuyoutOfferCatalog ----------

    @Test
    fun testBuyoutCatalogAllCurrenciesAreOneTimeNonRenewing() {
        val expectedLabels = mapOf(
            "CNY" to "¥68",
            "USD" to "$9.99",
            "EUR" to "€9.99",
            "JPY" to "¥1,500",
            "GBP" to "£8.99"
        )
        assertEquals(expectedLabels.keys, BuyoutOfferCatalog.offers.map { it.currencyCode }.toSet())

        for (offer in BuyoutOfferCatalog.offers) {
            assertTrue(offer.isOneTimeLifetime)
            assertFalse(offer.autoRenewing)
            assertEquals(ProProductId.PRO_LIFETIME, offer.productId)
            assertEquals(expectedLabels[offer.currencyCode], offer.priceLabel)
        }

        val cny = BuyoutOfferCatalog.offerForCurrency("CNY")!!
        assertEquals(6800L, cny.priceMinorUnits)
        assertTrue(cny.isLaunchOffer)
        assertEquals("¥128", cny.standardPriceLabel)
        assertEquals(12800L, cny.standardPriceMinorUnits)
    }

    @Test
    fun testResolveOfferByLocaleWithUsdFallback() {
        assertEquals("CNY", BuyoutOfferCatalog.resolve(Locale.forLanguageTag("zh-CN")).currencyCode)
        assertEquals("USD", BuyoutOfferCatalog.resolve(Locale.forLanguageTag("en-US")).currencyCode)
        assertEquals("EUR", BuyoutOfferCatalog.resolve(Locale.forLanguageTag("de-DE")).currencyCode)
        assertEquals("JPY", BuyoutOfferCatalog.resolve(Locale.forLanguageTag("ja-JP")).currencyCode)
        assertEquals("GBP", BuyoutOfferCatalog.resolve(Locale.forLanguageTag("en-GB")).currencyCode)
        // 未知币种回退 USD
        assertEquals("USD", BuyoutOfferCatalog.resolve(Locale.forLanguageTag("fr-CA")).currencyCode)
        // 大小写不敏感
        assertNotNull(BuyoutOfferCatalog.offerForCurrency("cny"))
    }

    // ---------- shouldPresentSoftBuyoutOffer 前 7 天拦截 ----------

    @Test
    fun testSoftBuyoutOfferBlockedWhilePaywallDisabled() {
        // v4.x 免费上线口径：paywallEnabled = false 时一律不弹
        for (streak in 0..30) {
            for (attempts in 0..20) {
                assertFalse(
                    "paywall disabled must never present offer (streak=$streak, attempts=$attempts)",
                    shouldPresentSoftBuyoutOffer(streak, attempts, totalSessions = 99, paywallEnabled = false)
                )
            }
        }
    }

    @Test
    fun testSoftBuyoutOfferBlockedDuringFirstWeekAndLowAttempts() {
        // streakDays < 7 且 completedAttempts < 5：任何组合都拦截，杜绝首日弹付费墙
        for (streak in 0..6) {
            for (attempts in 0..4) {
                assertFalse(
                    "must block before value formed (streak=$streak, attempts=$attempts)",
                    shouldPresentSoftBuyoutOffer(streak, attempts, totalSessions = 999, paywallEnabled = true)
                )
            }
        }
        // 边界：第 7 天起可提示
        assertTrue(shouldPresentSoftBuyoutOffer(7, 0, totalSessions = 7, paywallEnabled = true))
        // 边界：完成 5 次练习后可提示（即使 streak 未达 7 天）
        assertTrue(shouldPresentSoftBuyoutOffer(0, 5, totalSessions = 5, paywallEnabled = true))
        assertTrue(shouldPresentSoftBuyoutOffer(30, 20, totalSessions = 60, paywallEnabled = true))
    }

    // ---------- OfflineFreeGateway / LifetimeBuyoutManager ----------

    private fun newBaseDir(): File {
        val dir = File(
            System.getProperty("java.io.tmpdir"),
            "daishu_buyout_test_${System.nanoTime()}"
        )
        assertTrue(dir.mkdirs() || dir.isDirectory)
        return dir
    }

    @Test
    fun testOfflineFreeGatewayDefaultsToFreeSnapshot() {
        val gateway = OfflineFreeGateway()
        val snap = gateway.loadSnapshot()
        assertEquals(PlanTier.FREE, snap.tier)
        assertFalse(snap.isPro)
    }

    @Test
    fun testSaveOfflineLicensePersistsAndRestoresProSnapshot() {
        val baseDir = newBaseDir()
        try {
            val manager = LifetimeBuyoutManager()
            // 未购买前为 FREE
            assertEquals(PlanTier.FREE, manager.loadSnapshot(baseDir).tier)

            val snap = manager.saveOfflineLicense(
                baseDir,
                token = "test-offline-token-123456",
                productId = ProProductId.PRO_LIFETIME.sku
            )
            assertEquals(PlanTier.PRO, snap.tier)
            assertTrue(snap.isPro)
            assertEquals(ProProductId.PRO_LIFETIME.sku, snap.activeProductId)

            // 原子落盘后重新加载恢复 PRO
            val restored = LifetimeBuyoutManager().loadSnapshot(baseDir)
            assertEquals(PlanTier.PRO, restored.tier)
            assertEquals(ProProductId.PRO_LIFETIME.sku, restored.activeProductId)
            assertTrue(restored.canImportPrivateScore("2026-12"))
        } finally {
            baseDir.deleteRecursively()
        }
    }

    @Test
    fun testOfflineLicenseRejectsBlankOrShortToken() {
        val baseDir = newBaseDir()
        try {
            val manager = LifetimeBuyoutManager()
            try {
                manager.saveOfflineLicense(baseDir, token = "", productId = ProProductId.PRO_LIFETIME.sku)
                fail("blank token must be rejected")
            } catch (expected: IllegalArgumentException) {
            }
            try {
                manager.saveOfflineLicense(baseDir, token = "short", productId = ProProductId.PRO_LIFETIME.sku)
                fail("short token must be rejected")
            } catch (expected: IllegalArgumentException) {
            }
            // 校验失败不应留下可用收据
            assertEquals(PlanTier.FREE, LifetimeBuyoutManager().loadSnapshot(baseDir).tier)
        } finally {
            baseDir.deleteRecursively()
        }
    }

    @Test
    fun testCorruptedReceiptFallsBackToFree() {
        val baseDir = newBaseDir()
        try {
            val billingDir = File(baseDir, "billing")
            assertTrue(billingDir.mkdirs() || billingDir.isDirectory)
            // 结构非法：错误的 magic 行
            File(billingDir, "license.dat").writeText("BOGUS\nproductId=x\n")
            assertEquals(PlanTier.FREE, LifetimeBuyoutManager().loadSnapshot(baseDir).tier)
        } finally {
            baseDir.deleteRecursively()
        }
    }

    @Test
    fun testResolveOfferForLocaleFromManager() {
        val manager = LifetimeBuyoutManager()
        val offer = manager.resolveOfferForLocale(Locale.forLanguageTag("zh-CN"))
        assertEquals("CNY", offer.currencyCode)
        assertTrue(offer.isOneTimeLifetime)
        assertFalse(offer.autoRenewing)
        assertEquals(ProProductId.PRO_LIFETIME, offer.productId)
    }

    // ---------- ChordConfidenceCalibrator（身份回退与单调性契约） ----------

    @Test
    fun testCalibratorIdentityFallbackIsDeterministic() {
        ChordConfidenceCalibrator.installGlobalInstance(null)
        assertNull(ChordConfidenceCalibrator.getGlobalInstance())
        assertNotNull(ChordConfidenceCalibrator.identity())
        // 无全局实例安装时返回身份回退（不影响确定性测试）
        for (raw in doubleArrayOf(0.0, 0.25, 0.5, 0.75, 1.0)) {
            val out = ChordConfidenceCalibrator.calibrateGlobal(raw, false)
            assertEquals(raw, out, 1e-9)
            assertTrue(out in 0.0..1.0)
        }
    }

    @Test
    fun testCalibratorMonotonePiecewiseLinear() {
        val cal = ChordConfidenceCalibrator(
            "test", "UNIT_TEST", false,
            doubleArrayOf(0.0, 0.5, 1.0),
            doubleArrayOf(0.0, 0.6, 0.9),
            doubleArrayOf(0.0, 1.0),
            doubleArrayOf(0.1, 0.8)
        )
        // 输出有界且在锚点之间单调不减
        var prev = -1.0
        for (i in 0..100) {
            val raw = i / 100.0
            val out = cal.calibrate(raw, true)
            assertTrue(out in 0.0..1.0)
            assertTrue(out + 1e-9 >= prev)
            prev = out
        }
        // 锚点处插值正确
        assertEquals(0.0, cal.calibrate(0.0, true), 1e-9)
        assertEquals(0.6, cal.calibrate(0.5, true), 1e-9)
        assertEquals(0.9, cal.calibrate(1.0, true), 1e-9)
        // 非 CNN 支撑路径使用 dsp 曲线
        assertEquals(0.1, cal.calibrate(0.0, false), 1e-9)
    }
}
