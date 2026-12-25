package com.indiematrix.swipepurge

import com.indiematrix.swipepurge.engine.CalibImage
import com.indiematrix.swipepurge.engine.CalibLabel
import com.indiematrix.swipepurge.engine.CalibPair
import com.indiematrix.swipepurge.engine.CalibPairKind
import com.indiematrix.swipepurge.engine.CalibrationMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalibrationMathTest {

    private fun img(
        groupId: Int,
        label: CalibLabel,
        index: Int,
        dHash: Long = 0L,
        timestampMs: Long = 0L,
        embV2: ByteArray? = null,
        embV2Ver: Int = 0,
        embFallback: ByteArray? = null
    ): CalibImage = CalibImage(
        groupId = groupId,
        label = label,
        index = index,
        dHash = dHash,
        timestampMs = timestampMs,
        embV2 = embV2,
        embV2Ver = embV2Ver,
        embFallback = embFallback
    )

    @Test
    fun buildPairs_countsAndKindsMatchBurstDefinition() {
        val images = listOf(
            // BURST group 1: 3 images -> 3 POSITIVE
            img(1, CalibLabel.BURST, 0, dHash = 0b1010L, timestampMs = 1000L),
            img(1, CalibLabel.BURST, 1, dHash = 0b1011L, timestampMs = 4000L),
            img(1, CalibLabel.BURST, 2, dHash = 0b0000L, timestampMs = 0L),
            // BURST group 2: 2 images -> 1 POSITIVE
            img(2, CalibLabel.BURST, 0, dHash = 0b0000L, timestampMs = 2000L),
            img(2, CalibLabel.BURST, 1, dHash = 0b0110L, timestampMs = 9000L),
            // NOT_BURST group 3: 3 images -> 3 HARD_NEGATIVE
            img(3, CalibLabel.NOT_BURST, 0, dHash = 0L, timestampMs = 100L),
            img(3, CalibLabel.NOT_BURST, 1, dHash = 1L, timestampMs = 201L),
            img(3, CalibLabel.NOT_BURST, 2, dHash = 3L, timestampMs = 0L)
        )
        val pairs = CalibrationMath.buildPairs(images)
        assertEquals(4, pairs.count { it.kind == CalibPairKind.POSITIVE })
        assertEquals(3, pairs.count { it.kind == CalibPairKind.HARD_NEGATIVE })
        assertEquals(1, pairs.count { it.kind == CalibPairKind.EASY_NEGATIVE })
        assertEquals(8, pairs.size)

        val g1 = pairs.filter { it.kind == CalibPairKind.POSITIVE && it.hamming == 1 }
        assertEquals(1, g1.size)
        assertEquals(3000L, g1.first().deltaMs)
        assertNull(g1.first().cosV2)
        assertNull(g1.first().cosFallback)
        assertTrue(g1.first().predictedMerge) // dHash-only fallback: hamming 1 <= 10
        assertTrue(pairs.any { it.kind == CalibPairKind.HARD_NEGATIVE && it.deltaMs == -1L })
    }

    @Test
    fun buildPairs_easyNegativeCapAt2000() {
        val images = (1..65).map { gid ->
            img(gid, CalibLabel.BURST, 0, dHash = gid.toLong())
        }
        val pairs = CalibrationMath.buildPairs(images)
        assertEquals(2000, pairs.count { it.kind == CalibPairKind.EASY_NEGATIVE })
        assertEquals(CalibrationMath.MAX_EASY_NEGATIVE_PAIRS, 2000)
        assertEquals(0, pairs.count { it.kind == CalibPairKind.POSITIVE })
        assertEquals(0, pairs.count { it.kind == CalibPairKind.HARD_NEGATIVE })
    }

    @Test
    fun evaluate_computesRatesAndHandlesEmpty() {
        val pairs = listOf(
            CalibPair(CalibPairKind.POSITIVE, 2, 0.95f, null, 100L, true),
            CalibPair(CalibPairKind.POSITIVE, 3, 0.95f, null, 100L, true),
            CalibPair(CalibPairKind.POSITIVE, 4, 0.95f, null, 100L, true),
            CalibPair(CalibPairKind.POSITIVE, 20, 0.20f, null, 100L, false),
            CalibPair(CalibPairKind.HARD_NEGATIVE, 3, 0.98f, null, 100L, true),
            CalibPair(CalibPairKind.HARD_NEGATIVE, 20, 0.20f, null, 100L, false),
            CalibPair(CalibPairKind.HARD_NEGATIVE, 25, 0.10f, null, 100L, false),
            CalibPair(CalibPairKind.HARD_NEGATIVE, 30, 0.05f, null, 100L, false),
            CalibPair(CalibPairKind.EASY_NEGATIVE, 3, 0.95f, null, 100L, true),
            CalibPair(CalibPairKind.EASY_NEGATIVE, 30, 0.05f, null, 100L, false)
        )
        val summary = CalibrationMath.evaluate(pairs)
        assertEquals(4, summary.positives)
        assertEquals(4, summary.hardNegatives)
        assertEquals(2, summary.easyNegatives)
        assertEquals(0.75f, summary.recall, 1e-6f)
        assertEquals(0.25f, summary.hardFalseMergeRate, 1e-6f)
        assertEquals(0.50f, summary.easyFalseMergeRate, 1e-6f)

        val empty = CalibrationMath.evaluate(emptyList())
        assertEquals(0, empty.positives)
        assertEquals(0, empty.hardNegatives)
        assertEquals(0, empty.easyNegatives)
        assertEquals(0f, empty.recall, 1e-6f)
        assertEquals(0f, empty.hardFalseMergeRate, 1e-6f)
        assertEquals(0f, empty.easyFalseMergeRate, 1e-6f)
        assertFalse(empty.recall.isNaN())
        assertFalse(empty.hardFalseMergeRate.isNaN())
        assertFalse(empty.easyFalseMergeRate.isNaN())
    }

    @Test
    fun crossVersionEmbMismatch_setsCosV2NullAndFallsBackToDHashOnly() {
        val v2 = ByteArray(128) { 100 }
        val v1 = ByteArray(128) { 100 }
        val fb = ByteArray(128) { 100 }
        val close = listOf(
            img(1, CalibLabel.BURST, 0, dHash = 0L, embV2 = v2, embV2Ver = 2, embFallback = fb),
            img(1, CalibLabel.BURST, 1, dHash = 3L, embV2 = v1, embV2Ver = 1, embFallback = fb)
        )
        val closePair = CalibrationMath.buildPairs(close).single()
        assertNull(closePair.cosV2)
        assertEquals(1.0f, closePair.cosFallback!!, 1e-6f)
        assertEquals(2, closePair.hamming)
        assertTrue(closePair.predictedMerge)

        val far = listOf(
            img(1, CalibLabel.BURST, 0, dHash = 0L, embV2 = v2, embV2Ver = 2),
            img(1, CalibLabel.BURST, 1, dHash = 0xFFFFL, embV2 = v2, embV2Ver = 1)
        )
        val farPair = CalibrationMath.buildPairs(far).single()
        assertNull(farPair.cosV2)
        assertFalse(farPair.predictedMerge)

        val sameVersion = listOf(
            img(1, CalibLabel.BURST, 0, dHash = 0L, embV2 = v2, embV2Ver = 2),
            img(1, CalibLabel.BURST, 1, dHash = 2L, embV2 = v2, embV2Ver = 2)
        )
        assertEquals(1.0f, CalibrationMath.buildPairs(sameVersion).single().cosV2!!, 1e-6f)
    }
}
