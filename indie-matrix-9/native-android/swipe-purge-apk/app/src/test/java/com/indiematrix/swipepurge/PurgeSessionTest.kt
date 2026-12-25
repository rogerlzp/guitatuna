package com.indiematrix.swipepurge

import com.indiematrix.swipepurge.purge.LegacyPurgeSession
import com.indiematrix.swipepurge.purge.PurgeStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PurgeSessionTest {

    @Test
    fun fiveItems_secondNeedsGrantAndGranted_deletesAllAndFinishesOnce() {
        var session = LegacyPurgeSession.start(listOf("p1", "p2", "p3", "p4", "p5"))
        var finishCount = 0
        var finalDeleted: Set<String>
        var finalSkipped: Set<String>
        var grantPromptedFor: String? = null
        var p2AlreadyPrompted = false

        while (true) {
            when (val step = session.nextStep()) {
                is PurgeStep.DeleteNext -> {
                    if (step.id == "p2" && !p2AlreadyPrompted) {
                        p2AlreadyPrompted = true
                        session = session.onNeedsGrant("p2")
                    } else {
                        session = session.onDeleted(step.id)
                    }
                }
                is PurgeStep.RequestGrant -> {
                    grantPromptedFor = step.id
                    session = session.onGrantResult(granted = true)
                }
                is PurgeStep.Finish -> {
                    finishCount++
                    finalDeleted = step.deleted
                    finalSkipped = step.skipped
                    break
                }
            }
        }

        assertEquals("p2", grantPromptedFor)
        assertEquals(1, finishCount)
        assertEquals(setOf("p1", "p2", "p3", "p4", "p5"), finalDeleted)
        assertTrue(finalSkipped.isEmpty())
    }

    @Test
    fun fiveItems_thirdDenied_deletesTwoAndSkipsThree() {
        var session = LegacyPurgeSession.start(listOf("p1", "p2", "p3", "p4", "p5"))
        var finishStep: PurgeStep.Finish? = null

        while (finishStep == null) {
            when (val step = session.nextStep()) {
                is PurgeStep.DeleteNext -> {
                    session = if (step.id == "p3") {
                        session.onNeedsGrant("p3")
                    } else {
                        session.onDeleted(step.id)
                    }
                }
                is PurgeStep.RequestGrant -> {
                    session = session.onGrantResult(granted = false)
                }
                is PurgeStep.Finish -> finishStep = step
            }
        }

        assertEquals(setOf("p1", "p2"), finishStep.deleted)
        assertEquals(setOf("p3", "p4", "p5"), finishStep.skipped)
    }

    @Test
    fun zeroItems_finishesImmediatelyEmpty() {
        val session = LegacyPurgeSession.start(emptyList())
        val step = session.nextStep()
        assertEquals(PurgeStep.Finish(emptySet(), emptySet()), step)
    }

    @Test
    fun allItemsFail_finishesWithZeroDeletedAndAllSkipped() {
        var session = LegacyPurgeSession.start(listOf("a", "b", "c"))
        var finishStep: PurgeStep.Finish? = null
        while (finishStep == null) {
            when (val step = session.nextStep()) {
                is PurgeStep.DeleteNext -> session = session.onFailed(step.id)
                is PurgeStep.RequestGrant -> error("Unexpected grant")
                is PurgeStep.Finish -> finishStep = step
            }
        }
        assertTrue(finishStep.deleted.isEmpty())
        assertEquals(setOf("a", "b", "c"), finishStep.skipped)
    }
}
