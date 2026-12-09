package com.guitatuna.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AndroidGbankFallbackDecoderTest {

    private val imaIndexTable = intArrayOf(
        -1, -1, -1, -1, 2, 4, 6, 8,
        -1, -1, -1, -1, 2, 4, 6, 8
    )

    private val imaStepTable = intArrayOf(
        7, 8, 9, 10, 11, 12, 13, 14, 16, 17,
        19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
        50, 55, 60, 66, 73, 80, 88, 97, 107, 118,
        130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
        337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
        876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
        2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358,
        5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
        15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767
    )

    private data class TestZoneSpec(
        val instrId: Int,
        val midi: Int,
        val velMin: Int,
        val velMax: Int,
        val rr: Int,
        val srOverride: Int,
        val payload: ByteArray,
        val frameCount: Int
    )

    private fun encodeImaAdpcmTestBlock(
        initialPredictor: Int,
        initialStepIdx: Int,
        nibbles: IntArray
    ): Pair<ByteArray, FloatArray> {
        val frameCount = 1 + nibbles.size
        val byteLen = 4 + (nibbles.size + 1) / 2
        val block = ByteArray(byteLen)
        block[0] = (initialPredictor and 0xFF).toByte()
        block[1] = ((initialPredictor ushr 8) and 0xFF).toByte()
        block[2] = initialStepIdx.toByte()
        block[3] = 0

        var predictor = initialPredictor.toShort().toInt()
        var stepIdx = initialStepIdx.coerceIn(0, 88)
        val expected = FloatArray(frameCount)
        expected[0] = predictor / 32768f

        for (i in nibbles.indices) {
            val nib = nibbles[i] and 0x0F
            val byteIdx = 4 + i / 2
            if ((i and 1) == 0) {
                block[byteIdx] = nib.toByte()
            } else {
                block[byteIdx] = ((block[byteIdx].toInt() and 0x0F) or (nib shl 4)).toByte()
            }

            val step = imaStepTable[stepIdx]
            var diff = step shr 3
            if ((nib and 1) != 0) diff += (step shr 2)
            if ((nib and 2) != 0) diff += (step shr 1)
            if ((nib and 4) != 0) diff += step
            predictor = if ((nib and 8) != 0) predictor - diff else predictor + diff
            predictor = predictor.coerceIn(-32768, 32767)
            stepIdx = (stepIdx + imaIndexTable[nib]).coerceIn(0, 88)
            expected[1 + i] = predictor / 32768f
        }
        return block to expected
    }

    private fun buildSyntheticGbank(
        codec: Int,
        sampleRate: Int,
        zones: List<TestZoneSpec>
    ): ByteArray {
        val headerSize = 32
        val tableSize = zones.size * 24
        val payloadOffset = headerSize + tableSize
        val totalPayloadBytes = zones.sumOf { it.payload.size }
        val buf = ByteBuffer.allocate(payloadOffset + totalPayloadBytes).order(ByteOrder.LITTLE_ENDIAN)

        buf.putInt(0x4B4E4247) // "GBNK"
        buf.putShort(1)        // version
        buf.putShort(codec.toShort())
        buf.putInt(zones.size)
        buf.putInt(sampleRate)
        buf.putInt(payloadOffset)
        buf.putInt(totalPayloadBytes)
        buf.putInt(0)          // flags
        buf.putInt(0)          // crc32 (0 skips CRC check)

        var dataOffset = 0
        for (z in zones) {
            buf.put(z.instrId.toByte())
            buf.put(z.midi.toByte())
            buf.put(z.velMin.toByte())
            buf.put(z.velMax.toByte())
            buf.put(z.rr.toByte())
            buf.put(0) // articulation
            buf.putShort(z.srOverride.toShort())
            buf.putInt(dataOffset)
            buf.putInt(z.payload.size)
            buf.putInt(z.frameCount)
            buf.putShort(0) // attackSamples
            buf.putShort(0) // fineTuneCents
            dataOffset += z.payload.size
        }

        for (z in zones) {
            buf.put(z.payload)
        }
        return buf.array()
    }

    @Test
    fun decodeImaAdpcmBlock_decodesKnownBlockAndRejectsInvalidBounds() {
        val nibbles = intArrayOf(
            0x2, 0xB, 0x7, 0xF, 0x0, 0x8, 0x4, 0xC,
            0x1, 0x9, 0x3, 0xA, 0x5, 0xD, 0x6, 0xE, 0x2
        )
        val (block, expected) = encodeImaAdpcmTestBlock(
            initialPredictor = 1234,
            initialStepIdx = 12,
            nibbles = nibbles
        )

        val padded = ByteArray(block.size + 6)
        System.arraycopy(block, 0, padded, 3, block.size)

        val decoded = AndroidGuitarAudioEngine.decodeImaAdpcmBlock(
            bytes = padded,
            offset = 3,
            dataBytes = block.size,
            frameCount = expected.size
        )
        assertNotNull(decoded)
        assertEquals(expected.size, decoded!!.size)
        for (i in expected.indices) {
            assertEquals("Mismatch at frame $i", expected[i], decoded[i], 1e-6f)
        }

        // Validation guards
        assertNull(AndroidGuitarAudioEngine.decodeImaAdpcmBlock(block, 0, 3, 1))
        assertNull(AndroidGuitarAudioEngine.decodeImaAdpcmBlock(block, 0, block.size, 0))
        assertNull(AndroidGuitarAudioEngine.decodeImaAdpcmBlock(block, 0, block.size - 1, expected.size))
        assertNull(AndroidGuitarAudioEngine.decodeImaAdpcmBlock(block, -1, block.size, expected.size))
    }

    @Test
    fun parseGbankPreferredZones_prefersSteelAndSelectsHighestVelocityLayer() {
        val (nylonPayload, _) = encodeImaAdpcmTestBlock(500, 5, IntArray(19) { it and 0x0F })
        val (steelLowPayload, _) = encodeImaAdpcmTestBlock(1000, 8, IntArray(19) { (it + 1) and 0x0F })
        val (steelHighPayload, steelHighExpected) = encodeImaAdpcmTestBlock(4000, 15, IntArray(19) { (it + 3) and 0x0F })
        val (steelRr1Payload, _) = encodeImaAdpcmTestBlock(-2000, 10, IntArray(19) { 0x07 })
        val (steel55Payload, steel55Expected) = encodeImaAdpcmTestBlock(2500, 6, IntArray(19) { 0x02 })
        val (bassPayload, _) = encodeImaAdpcmTestBlock(-1000, 4, IntArray(19) { 0x01 })

        val gbank = buildSyntheticGbank(
            codec = 2,
            sampleRate = 48000,
            zones = listOf(
                TestZoneSpec(instrId = 0, midi = 40, velMin = 0, velMax = 127, rr = 0, srOverride = 0, payload = nylonPayload, frameCount = 20),
                TestZoneSpec(instrId = 3, midi = 40, velMin = 0, velMax = 63, rr = 0, srOverride = 0, payload = steelLowPayload, frameCount = 20),
                TestZoneSpec(instrId = 3, midi = 40, velMin = 64, velMax = 127, rr = 0, srOverride = 0, payload = steelHighPayload, frameCount = 20),
                TestZoneSpec(instrId = 3, midi = 40, velMin = 0, velMax = 127, rr = 1, srOverride = 0, payload = steelRr1Payload, frameCount = 20),
                TestZoneSpec(instrId = 3, midi = 55, velMin = 0, velMax = 100, rr = 0, srOverride = 44100, payload = steel55Payload, frameCount = 20),
                TestZoneSpec(instrId = 1, midi = 28, velMin = 0, velMax = 127, rr = 0, srOverride = 0, payload = bassPayload, frameCount = 20)
            )
        )

        val zones = AndroidGuitarAudioEngine.parseGbankPreferredZones(gbank)
        assertEquals(2, zones.size)

        val z40 = zones.firstOrNull { it.first == 40 }
        assertNotNull(z40)
        assertEquals(48000, z40!!.third)
        assertEquals(steelHighExpected.size, z40.second.size)
        for (i in steelHighExpected.indices) {
            assertEquals(steelHighExpected[i], z40.second[i], 1e-6f)
        }

        val z55 = zones.firstOrNull { it.first == 55 }
        assertNotNull(z55)
        assertEquals(44100, z55!!.third)
        for (i in steel55Expected.indices) {
            assertEquals(steel55Expected[i], z55.second[i], 1e-6f)
        }
    }

    @Test
    fun parseGbankPreferredZones_fallsBackToNylonAndSupportsPcm16() {
        val (nylonLow, _) = encodeImaAdpcmTestBlock(200, 4, IntArray(15) { 0x01 })
        val (nylonHigh, nylonHighExpected) = encodeImaAdpcmTestBlock(3200, 11, IntArray(15) { 0x05 })
        val (nylonRr1, _) = encodeImaAdpcmTestBlock(-3200, 11, IntArray(15) { 0x09 })

        val adpcmNylonOnly = buildSyntheticGbank(
            codec = 2,
            sampleRate = 48000,
            zones = listOf(
                TestZoneSpec(instrId = 0, midi = 45, velMin = 0, velMax = 82, rr = 0, srOverride = 0, payload = nylonLow, frameCount = 16),
                TestZoneSpec(instrId = 0, midi = 45, velMin = 83, velMax = 127, rr = 0, srOverride = 0, payload = nylonHigh, frameCount = 16),
                TestZoneSpec(instrId = 0, midi = 45, velMin = 0, velMax = 127, rr = 1, srOverride = 0, payload = nylonRr1, frameCount = 16)
            )
        )

        val fallbackZones = AndroidGuitarAudioEngine.parseGbankPreferredZones(adpcmNylonOnly)
        assertEquals(1, fallbackZones.size)
        assertEquals(45, fallbackZones[0].first)
        assertEquals(48000, fallbackZones[0].third)
        for (i in nylonHighExpected.indices) {
            assertEquals(nylonHighExpected[i], fallbackZones[0].second[i], 1e-6f)
        }

        // Also verify codec == 0 (PCM16_LE) decoding
        val pcmSamples = ShortArray(20) { i -> ((i - 10) * 1000).toShort() }
        val pcmBytes = ByteBuffer.allocate(pcmSamples.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            pcmSamples.forEach { putShort(it) }
        }.array()
        val pcmGbank = buildSyntheticGbank(
            codec = 0,
            sampleRate = 48000,
            zones = listOf(
                TestZoneSpec(instrId = 0, midi = 64, velMin = 0, velMax = 127, rr = 0, srOverride = 0, payload = pcmBytes, frameCount = pcmSamples.size)
            )
        )
        val pcmZones = AndroidGuitarAudioEngine.parseGbankPreferredZones(pcmGbank)
        assertEquals(1, pcmZones.size)
        assertEquals(64, pcmZones[0].first)
        for (i in pcmSamples.indices) {
            assertEquals(pcmSamples[i] / 32768.0f, pcmZones[0].second[i], 1e-6f)
        }

        // Invalid magic returns empty
        val corrupt = pcmGbank.copyOf().also { it[0] = 0 }
        assertTrue(AndroidGuitarAudioEngine.parseGbankPreferredZones(corrupt).isEmpty())
    }
}
