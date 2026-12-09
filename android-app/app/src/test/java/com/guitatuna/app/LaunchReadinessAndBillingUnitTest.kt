package com.guitatuna.app

import com.guitatuna.app.billing.EntitlementSnapshot
import com.guitatuna.app.billing.FREE_MONTHLY_PRIVATE_IMPORT_LIMIT
import com.guitatuna.app.billing.PlanTier
import com.guitatuna.app.billing.ProFeature
import com.guitatuna.app.ui.screens.SplashGuitarMotif
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchReadinessAndBillingUnitTest {

    @Test
    fun testColdStartSplashOnlyShownOnTrueFirstRun() {
        assertTrue(
            SplashGuitarMotif.shouldShowOnColdStart(
                launchedFromReminder = false,
                hasCompletedWelcome = false
            )
        )
        assertFalse(
            SplashGuitarMotif.shouldShowOnColdStart(
                launchedFromReminder = false,
                hasCompletedWelcome = true
            )
        )
        assertFalse(
            SplashGuitarMotif.shouldShowOnColdStart(
                launchedFromReminder = true,
                hasCompletedWelcome = false
            )
        )
        assertFalse(
            SplashGuitarMotif.shouldShowOnColdStart(
                launchedFromReminder = true,
                hasCompletedWelcome = true
            )
        )
    }

    @Test
    fun testFreeMonthlyPrivateImportLimitAndRollover() {
        var snap = EntitlementSnapshot(
            tier = PlanTier.FREE,
            currentYearMonth = "2026-12",
            privateImportsUsedThisMonth = 0
        )

        assertEquals(FREE_MONTHLY_PRIVATE_IMPORT_LIMIT, snap.remainingFreeImports("2026-12"))
        assertTrue(snap.canImportPrivateScore("2026-12"))

        repeat(FREE_MONTHLY_PRIVATE_IMPORT_LIMIT) {
            assertTrue(snap.canImportPrivateScore("2026-12"))
            snap = snap.recordPrivateImport("2026-12")
        }

        assertEquals(0, snap.remainingFreeImports("2026-12"))
        assertFalse(snap.canImportPrivateScore("2026-12"))
        assertFalse(snap.canAccess(ProFeature.HD_SOUND_PACK))
        assertFalse(snap.canAccess(ProFeature.UNLIMITED_PRIVATE_IMPORT))

        // 跨月自动清零
        assertEquals(FREE_MONTHLY_PRIVATE_IMPORT_LIMIT, snap.remainingFreeImports("2027-01"))
        assertTrue(snap.canImportPrivateScore("2027-01"))
        val rolled = snap.recordPrivateImport("2027-01")
        assertEquals("2027-01", rolled.currentYearMonth)
        assertEquals(FREE_MONTHLY_PRIVATE_IMPORT_LIMIT - 1, rolled.remainingFreeImports("2027-01"))
    }

    @Test
    fun testProEntitlementAndAlwaysFreeCoreFeatures() {
        val pro = EntitlementSnapshot(
            tier = PlanTier.PRO,
            activeProductId = "daishu_pro_yearly",
            currentYearMonth = "2026-12",
            privateImportsUsedThisMonth = 99
        )
        assertTrue(pro.isPro)
        assertTrue(pro.canImportPrivateScore("2026-12"))
        assertEquals(Int.MAX_VALUE, pro.remainingFreeImports("2026-12"))
        ProFeature.entries.forEach { feature ->
            assertTrue(pro.canAccess(feature))
        }

        assertTrue(EntitlementSnapshot.isCoreFeatureAlwaysFree("tuner_guitar"))
        assertTrue(EntitlementSnapshot.isCoreFeatureAlwaysFree("tuner_bass"))
        assertTrue(EntitlementSnapshot.isCoreFeatureAlwaysFree("tuner_ukulele"))
        assertTrue(EntitlementSnapshot.isCoreFeatureAlwaysFree("tuner_safety_guard"))
        assertTrue(EntitlementSnapshot.isCoreFeatureAlwaysFree("zero_intrusive_ads"))
        assertFalse(EntitlementSnapshot.isCoreFeatureAlwaysFree("hd_sound_pack"))
    }
}
