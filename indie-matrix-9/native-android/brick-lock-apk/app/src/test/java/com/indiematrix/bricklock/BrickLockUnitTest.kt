package com.indiematrix.bricklock

import com.indiematrix.bricklock.data.BrickLockRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrickLockUnitTest {

    @Test
    fun manifestoOaths_areStrictly45Characters() {
        assertTrue(BrickLockRepository.MANIFESTO_OATHS.isNotEmpty())
        BrickLockRepository.MANIFESTO_OATHS.forEach { oath ->
            assertEquals("Oath must be 45 chars: $oath", 45, oath.length)
        }
    }

    @Test
    fun neuroProgress_computesStagesAccurately() {
        val start = 1_000_000_000L
        val (stage1, pct1, _) = BrickLockRepository.computeNeuroProgress(start, start + 12 * 3600_000L)
        assertEquals(1, stage1)
        assertEquals(50, pct1)

        val (stage3, _, _) = BrickLockRepository.computeNeuroProgress(start, start + 100 * 3600_000L)
        assertEquals(3, stage3)
    }
}
