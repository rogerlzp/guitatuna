package com.indiematrix.swipepurge

import com.indiematrix.swipepurge.engine.ImageAnalyzer
import com.indiematrix.swipepurge.model.StorageFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageAnalyzerTest {
    @Test
    fun hammingDistance_computesExactBitDifference() {
        val h1 = 0b1010_1111_0000L
        val h2 = 0b1010_0000_0001L
        // 5 bits differ (4 ones in middle + 1 LSB)
        assertEquals(5, ImageAnalyzer.hammingDistance(h1, h2))
        assertTrue(ImageAnalyzer.hammingDistance(h1, h2) <= ImageAnalyzer.SIMILAR_HAMMING_THRESHOLD)
    }

    @Test
    fun storageFormatter_formatsMbAndGbAccurately() {
        assertEquals("5.5 MB", StorageFormatter.formatSize((5.5 * 1024 * 1024).toLong()))
        assertEquals("1.50 GB", StorageFormatter.formatSize((1.5 * 1024 * 1024 * 1024).toLong()))
    }
}
