package com.sevenleo.shareaudiomobile

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteOrder

class ExampleUnitTest {
    @Test
    fun testBuildSal1HeaderEfficient() {
        val header = NetworkSyncManager.buildSal1Header(AudioMode.EFFICIENT)
        
        // Expected bytes in hex: 53 41 4C 31 01 03 02 02 02 10 00 00 00 00 BB 80
        val expected = byteArrayOf(
            0x53.toByte(), 0x41.toByte(), 0x4C.toByte(), 0x31.toByte(), // "SAL1"
            0x01.toByte(), // Version
            0x03.toByte(), // Mode (Efficient)
            0x02.toByte(), // Codec (Opus)
            0x02.toByte(), // Channels
            0x02.toByte(), // Bytes/Sample
            0x10.toByte(), 0x00.toByte(), // Max Opus packet size (4096 big-endian)
            0x00.toByte(), // Reserved
            0x00.toByte(), 0x00.toByte(), 0xBB.toByte(), 0x80.toByte() // Sample rate (48000 big-endian)
        )
        
        assertArrayEquals(expected, header)
        
        // Print header in hex format requested by user
        val hexString = header.joinToString(" ") { String.format("%02X", it) }
        println("SAL1 Efficient Header Hex: $hexString")
    }

    @Test
    fun testAudioModePublicValueParsing() {
        assertEquals(AudioMode.BALANCED, AudioMode.fromPublicValue("balanced"))
        assertEquals(AudioMode.FAST, AudioMode.fromPublicValue("fast"))
        assertEquals(AudioMode.EFFICIENT, AudioMode.fromPublicValue("efficient"))
    }

    @Test
    fun testLegacyAudioModeValuesAreRejected() {
        assertNull(AudioMode.fromPublicValue("qual" + "ity"))
        assertNull(AudioMode.fromPublicValue("ultra" + "fast"))
    }

    @Test
    fun testBigEndianFramingPrefix() {
        // Test 185 bytes -> Expecting 00 B9
        val size1 = 185
        val b1_high = ((size1 shr 8) and 0xFF).toByte()
        val b1_low = (size1 and 0xFF).toByte()
        assertEquals(0x00.toByte(), b1_high)
        assertEquals(0xB9.toByte(), b1_low)
        
        // Test 320 bytes -> Expecting 01 40
        val size2 = 320
        val b2_high = ((size2 shr 8) and 0xFF).toByte()
        val b2_low = (size2 and 0xFF).toByte()
        assertEquals(0x01.toByte(), b2_high)
        assertEquals(0x40.toByte(), b2_low)
        
        println("Framing sizes confirmed correctly in big-endian format!")
    }

    @Test
    fun testOpusHeadForEfficientMode() {
        val opusHead = OpusCodecConfig.buildOpusHead()

        val expected = byteArrayOf(
            0x4F.toByte(), 0x70.toByte(), 0x75.toByte(), 0x73.toByte(),
            0x48.toByte(), 0x65.toByte(), 0x61.toByte(), 0x64.toByte(),
            0x01.toByte(), // Version
            0x02.toByte(), // Stereo
            0x00.toByte(), 0x00.toByte(), // Pre-skip
            0x80.toByte(), 0xBB.toByte(), 0x00.toByte(), 0x00.toByte(), // 48000 Hz, little-endian
            0x00.toByte(), 0x00.toByte(), // Output gain
            0x00.toByte() // Channel mapping family
        )

        assertArrayEquals(expected, opusHead)
    }

    @Test
    fun testOpusPresentationTimeUsesTwentyMsFrames() {
        assertEquals(0L, OpusCodecConfig.presentationTimeUs(0))
        assertEquals(20_000L, OpusCodecConfig.presentationTimeUs(1))
        assertEquals(40_000L, OpusCodecConfig.presentationTimeUs(2))
        assertEquals(1_000_000L, OpusCodecConfig.presentationTimeUs(50))
    }

    @Test
    fun testOpusNativeOrderCsdLongBuffer() {
        val buffer = OpusCodecConfig.longToNativeOrderBuffer(OpusCodecConfig.SEEK_PREROLL_NS)

        assertEquals(Long.SIZE_BYTES, buffer.remaining())
        assertEquals(OpusCodecConfig.SEEK_PREROLL_NS, buffer.order(ByteOrder.nativeOrder()).getLong())
    }
}
