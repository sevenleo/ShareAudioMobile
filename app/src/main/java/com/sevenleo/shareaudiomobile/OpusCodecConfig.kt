package com.sevenleo.shareaudiomobile

import android.media.MediaFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object OpusCodecConfig {
    const val SAMPLE_RATE = 48_000
    const val CHANNEL_COUNT = 2
    const val FRAME_DURATION_US = 20_000L
    const val MAX_PACKET_SIZE = 4_096
    const val SEEK_PREROLL_NS = 80_000_000L

    private const val OPUS_VERSION = 1
    private const val PRE_SKIP_SAMPLES = 0
    private const val OUTPUT_GAIN = 0
    private const val CHANNEL_MAPPING_FAMILY = 0
    private const val CODEC_DELAY_NS = 0L

    fun createDecoderFormat(): MediaFormat {
        return MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_OPUS,
            SAMPLE_RATE,
            CHANNEL_COUNT
        ).apply {
            setByteBuffer("csd-0", ByteBuffer.wrap(buildOpusHead()))
            setByteBuffer("csd-1", longToNativeOrderBuffer(CODEC_DELAY_NS))
            setByteBuffer("csd-2", longToNativeOrderBuffer(SEEK_PREROLL_NS))
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, MAX_PACKET_SIZE)
        }
    }

    fun buildOpusHead(
        sampleRate: Int = SAMPLE_RATE,
        channelCount: Int = CHANNEL_COUNT,
        preSkipSamples: Int = PRE_SKIP_SAMPLES
    ): ByteArray {
        require(channelCount in 1..255) { "Opus channel count must fit in one byte." }
        require(preSkipSamples in 0..0xFFFF) { "Opus pre-skip must fit in uint16." }

        return byteArrayOf(
            'O'.code.toByte(),
            'p'.code.toByte(),
            'u'.code.toByte(),
            's'.code.toByte(),
            'H'.code.toByte(),
            'e'.code.toByte(),
            'a'.code.toByte(),
            'd'.code.toByte(),
            OPUS_VERSION.toByte(),
            channelCount.toByte(),
            (preSkipSamples and 0xFF).toByte(),
            ((preSkipSamples shr 8) and 0xFF).toByte(),
            (sampleRate and 0xFF).toByte(),
            ((sampleRate shr 8) and 0xFF).toByte(),
            ((sampleRate shr 16) and 0xFF).toByte(),
            ((sampleRate shr 24) and 0xFF).toByte(),
            (OUTPUT_GAIN and 0xFF).toByte(),
            ((OUTPUT_GAIN shr 8) and 0xFF).toByte(),
            CHANNEL_MAPPING_FAMILY.toByte()
        )
    }

    fun presentationTimeUs(frameIndex: Long): Long {
        return frameIndex * FRAME_DURATION_US
    }

    fun longToNativeOrderBuffer(value: Long): ByteBuffer {
        val buffer = ByteBuffer.allocate(Long.SIZE_BYTES).order(ByteOrder.nativeOrder())
        buffer.putLong(value)
        buffer.flip()
        return buffer
    }
}
