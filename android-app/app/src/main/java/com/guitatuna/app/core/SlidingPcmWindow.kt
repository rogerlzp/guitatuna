package com.guitatuna.app.core

/**
 * Contiguous sliding PCM window for feeding overlapping 2048-sample analysis frames
 * (e.g. ChordDetectorEngine + GCNN2) from non-overlapping 1024-sample mic hops.
 */
class SlidingPcmWindow(val windowSize: Int = 2048) {

    init {
        require(windowSize > 0) { "windowSize must be positive, got $windowSize" }
    }

    private val ring = ShortArray(windowSize)
    private var filled = 0

    @Synchronized
    fun reset() {
        ring.fill(0)
        filled = 0
    }

    @Synchronized
    fun pushAndCopy(chunk: ShortArray, len: Int, out: ShortArray): Int {
        val n = len.coerceIn(0, chunk.size)
        if (n >= windowSize) {
            System.arraycopy(chunk, n - windowSize, ring, 0, windowSize)
            filled = windowSize
        } else if (n > 0) {
            val overflow = filled + n - windowSize
            if (overflow > 0) {
                System.arraycopy(ring, overflow, ring, 0, filled - overflow)
                filled -= overflow
            }
            System.arraycopy(chunk, 0, ring, filled, n)
            filled += n
        }
        val copyLen = filled.coerceAtMost(out.size)
        if (copyLen > 0) {
            System.arraycopy(ring, filled - copyLen, out, 0, copyLen)
        }
        return copyLen
    }

    @Synchronized
    fun isFull(): Boolean = filled >= windowSize
}
