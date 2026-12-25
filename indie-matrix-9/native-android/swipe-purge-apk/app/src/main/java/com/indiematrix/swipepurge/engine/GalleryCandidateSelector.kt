package com.indiematrix.swipepurge.engine

/**
 * Pure Kotlin media selection helper (zero Android dependencies, JVM-testable).
 * Solves the recency-truncation flaw by prioritizing exact-size duplicate groups and
 * largest historical videos from a single lightweight full-gallery cursor pass.
 */
data class RawCursorRow(
    val index: Int,
    val mediaId: Long,
    val sizeBytes: Long,
    val timestampMs: Long
)

object GalleryCandidateSelector {

    fun selectOptimalImageIndices(
        rows: List<RawCursorRow>,
        maxCount: Int,
        recentRatio: Double = 0.60
    ): Set<Int> {
        if (maxCount <= 0 || rows.isEmpty()) return emptySet()
        if (rows.size <= maxCount) return rows.mapTo(HashSet(rows.size)) { it.index }

        val selected = LinkedHashSet<Int>(maxCount)
        val recentQuota = (maxCount * recentRatio).toInt().coerceIn(1, maxCount)
        for (i in 0 until recentQuota) {
            selected.add(rows[i].index)
        }

        // Cross-year exact-size duplicate buckets sorted by reclaimable bytes descending
        val dupCap = (maxCount * 0.90).toInt().coerceAtLeast(selected.size)
        val sizeGroups = rows
            .filter { it.sizeBytes > 0L }
            .groupBy { it.sizeBytes }
            .values
            .filter { it.size >= 2 }
            .sortedByDescending { group -> group[0].sizeBytes * (group.size - 1).toLong() }

        for (group in sizeGroups) {
            if (selected.size >= dupCap) break
            val missing = group.filter { it.index !in selected }
            if (missing.isEmpty()) continue
            if (selected.size + missing.size <= dupCap) {
                for (row in missing) {
                    selected.add(row.index)
                }
            }
        }

        // Fill remaining quota with largest historical images
        if (selected.size < maxCount) {
            val remainingBySize = rows
                .asSequence()
                .filter { it.index !in selected }
                .sortedByDescending { it.sizeBytes }
            for (row in remainingBySize) {
                selected.add(row.index)
                if (selected.size >= maxCount) break
            }
        }
        return selected
    }

    fun selectOptimalVideoIndices(
        rows: List<RawCursorRow>,
        maxCount: Int,
        largestRatio: Double = 0.50
    ): Set<Int> {
        if (maxCount <= 0 || rows.isEmpty()) return emptySet()
        if (rows.size <= maxCount) return rows.mapTo(HashSet(rows.size)) { it.index }

        val selected = LinkedHashSet<Int>(maxCount)
        val largestQuota = (maxCount * largestRatio).toInt().coerceIn(1, maxCount)
        val sortedBySize = rows.sortedByDescending { it.sizeBytes }
        for (row in sortedBySize) {
            if (selected.size >= largestQuota) break
            selected.add(row.index)
        }

        // Include exact-size video duplicate buckets across full history (up to 80% quota)
        val dupCap = (maxCount * 0.80).toInt().coerceAtLeast(selected.size)
        val sizeGroups = rows
            .filter { it.sizeBytes > 0L }
            .groupBy { it.sizeBytes }
            .values
            .filter { it.size >= 2 }
            .sortedByDescending { group -> group[0].sizeBytes * (group.size - 1).toLong() }

        for (group in sizeGroups) {
            if (selected.size >= dupCap) break
            val missing = group.filter { it.index !in selected }
            if (missing.isEmpty()) continue
            if (selected.size + missing.size <= dupCap) {
                for (row in missing) {
                    selected.add(row.index)
                }
            }
        }

        // Fill remaining quota with most recent videos (input rows are date-descending)
        if (selected.size < maxCount) {
            for (row in rows) {
                if (selected.add(row.index) && selected.size >= maxCount) break
            }
        }
        return selected
    }
}
