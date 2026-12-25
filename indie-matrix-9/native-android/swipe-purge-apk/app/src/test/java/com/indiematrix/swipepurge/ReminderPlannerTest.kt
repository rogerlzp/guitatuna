package com.indiematrix.swipepurge

import com.indiematrix.swipepurge.model.StorageFormatter
import com.indiematrix.swipepurge.reminder.OnThisDayReminderWorker
import com.indiematrix.swipepurge.reminder.ReminderContentPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderPlannerTest {

    private val nowMs = 1_700_000_000_000L
    private val sevenDaysMs = 7L * 86_400_000L

    @Test
    fun onThisDay_beatsExpiringTrashAndDupCopies() {
        val onThisDayBytes = 12L * 1024L * 1024L
        val plan = ReminderContentPlanner.plan(
            onThisDayCount = 4,
            onThisDayBytes = onThisDayBytes,
            expiringTrashCount = 3,
            dupCopies = 8,
            dupBytes = 40L * 1024L * 1024L,
            lastDupNudgeMs = 0L,
            nowMs = nowMs
        )
        assertNotNull(plan)
        assertEquals(OnThisDayReminderWorker.TARGET_ON_THIS_DAY, plan!!.target)
        assertEquals("✨ 历史上的今天 · 4 份往年回忆等你翻阅", plan.title)
        assertTrue(plan.body.contains(StorageFormatter.formatSize(onThisDayBytes)))
        assertTrue(plan.body.contains("历史上的今天"))
    }

    @Test
    fun expiringTrash_beatsDupCopies_whenOnThisDayIsZero() {
        val plan = ReminderContentPlanner.plan(
            onThisDayCount = 0,
            onThisDayBytes = 0L,
            expiringTrashCount = 2,
            dupCopies = 9,
            dupBytes = 80L * 1024L * 1024L,
            lastDupNudgeMs = 0L,
            nowMs = nowMs
        )
        assertNotNull(plan)
        assertEquals(OnThisDayReminderWorker.TARGET_TRASH, plan!!.target)
        assertEquals("🗑️ 系统 30 天回收站有 2 项即将到期", plan.title)
        assertEquals("确认不需要后可彻底腾出空间，或趁到期前一键恢复。", plan.body)
    }

    @Test
    fun dupCopies_triggersOnFirstRunAndAfterSevenDays() {
        val dupBytes = 25L * 1024L * 1024L
        val firstRun = ReminderContentPlanner.plan(
            onThisDayCount = 0,
            onThisDayBytes = 0L,
            expiringTrashCount = 0,
            dupCopies = ReminderContentPlanner.MIN_DUP_COPIES_TO_NUDGE,
            dupBytes = dupBytes,
            lastDupNudgeMs = 0L,
            nowMs = nowMs
        )
        assertNotNull(firstRun)
        assertEquals(OnThisDayReminderWorker.TARGET_EXACT_DUP, firstRun!!.target)
        assertEquals("📋 相册新增 5 份 100% 重复副本", firstRun.title)
        assertTrue(firstRun.body.contains(StorageFormatter.formatSize(dupBytes)))

        val afterSevenDays = ReminderContentPlanner.plan(
            onThisDayCount = 0,
            onThisDayBytes = 0L,
            expiringTrashCount = 0,
            dupCopies = 7,
            dupBytes = dupBytes,
            lastDupNudgeMs = nowMs - sevenDaysMs,
            nowMs = nowMs
        )
        assertNotNull(afterSevenDays)
        assertEquals(OnThisDayReminderWorker.TARGET_EXACT_DUP, afterSevenDays!!.target)
        assertEquals("📋 相册新增 7 份 100% 重复副本", afterSevenDays.title)
    }

    @Test
    fun dupCopies_throttledWithinSevenDays() {
        val plan = ReminderContentPlanner.plan(
            onThisDayCount = 0,
            onThisDayBytes = 0L,
            expiringTrashCount = 0,
            dupCopies = 6,
            dupBytes = 30L * 1024L * 1024L,
            lastDupNudgeMs = nowMs - sevenDaysMs + 1L,
            nowMs = nowMs
        )
        assertNull(plan)
    }

    @Test
    fun belowThreshold_returnsNull() {
        val plan = ReminderContentPlanner.plan(
            onThisDayCount = 0,
            onThisDayBytes = 0L,
            expiringTrashCount = 0,
            dupCopies = 4,
            dupBytes = 18L * 1024L * 1024L,
            lastDupNudgeMs = 0L,
            nowMs = nowMs
        )
        assertNull(plan)
    }
}
