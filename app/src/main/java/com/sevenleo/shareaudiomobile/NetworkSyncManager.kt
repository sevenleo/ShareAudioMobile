package com.sevenleo.shareaudiomobile

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.util.Log
import kotlinx.coroutines.delay
import java.io.InputStream
import java.nio.ByteBuffer

object NetworkSyncManager {
    private const val TAG = "NetworkSyncManager"

    // --- Network Sync Parameters ---
    const val PORT = 8080
    const val PROBE_TIMEOUT_MS = 3000
    const val CONNECTION_TIMEOUT_MS = 5000
    const val SERVER_DETECTION_DELAY_MS = 150L
    const val SAL1_HEADER_SIZE = 16

    // --- Stream Buffer Sizes ---
    const val STREAM_BUFFER_SIZE_OPUS = 512
    const val STREAM_BUFFER_SIZE_PCM = 8192

    // --- SAL1 Protocol Headers ---
    private val SAL1_MAGIC = byteArrayOf('S'.code.toByte(), 'A'.code.toByte(), 'L'.code.toByte(), '1'.code.toByte())

    /**
     * Builds a 16-byte SAL1 protocol header for raw TCP streams.
     */
    fun buildSal1Header(mode: String): ByteArray {
        val header = ByteArray(SAL1_HEADER_SIZE)
        // Magic: "SAL1"
        header[0] = SAL1_MAGIC[0]
        header[1] = SAL1_MAGIC[1]
        header[2] = SAL1_MAGIC[2]
        header[3] = SAL1_MAGIC[3]
        // Version: 1
        header[4] = 1.toByte()
        // Mode: 1=balanced, 2=ultrafast, 3=quality
        val modeByte = when (mode) {
            "balanced" -> 1.toByte()
            "ultrafast" -> 2.toByte()
            else -> 3.toByte()
        }
        header[5] = modeByte
        // Codec: 1=PCM, 2=Opus
        val codecByte = if (mode == "quality") 2.toByte() else 1.toByte()
        header[6] = codecByte
        // Channels: 2
        header[7] = 2.toByte()
        // Bytes/Sample: 2
        header[8] = 2.toByte()
        // Packet Size: Big-Endian uint16
        val packetSize = when (mode) {
            "balanced" -> 2048
            "ultrafast" -> 1024
            else -> 4096
        }
        header[9] = ((packetSize shr 8) and 0xFF).toByte()
        header[10] = (packetSize and 0xFF).toByte()
        // Reserved: 0
        header[11] = 0.toByte()
        // Sample Rate: 48000 (0x0000BB80)
        header[12] = 0.toByte()
        header[13] = 0.toByte()
        header[14] = 0xBB.toByte()
        header[15] = 0x80.toByte()
        
        return header
    }

    /**
     * Validates if the given header bytes start with "SAL1".
     */
    fun validateSal1Header(headerBytes: ByteArray): Boolean {
        if (headerBytes.size < 4) return false
        return headerBytes[0] == SAL1_MAGIC[0] &&
               headerBytes[1] == SAL1_MAGIC[1] &&
               headerBytes[2] == SAL1_MAGIC[2] &&
               headerBytes[3] == SAL1_MAGIC[3]
    }

    /**
     * Non-blocking check to determine if the client is connecting via HTTP or raw TCP.
     */
    suspend fun detectClientProtocol(rawInput: InputStream, checkTimeoutMs: Long = SERVER_DETECTION_DELAY_MS): ClientProtocolResult {
        val prefix = ByteArray(4)
        var bytesRead = 0
        var isHttp = false

        try {
            val startTime = System.currentTimeMillis()
            while (rawInput.available() < 4 && (System.currentTimeMillis() - startTime) < checkTimeoutMs) {
                delay(10)
            }
            val available = rawInput.available()
            if (available >= 4) {
                bytesRead = rawInput.read(prefix, 0, 4)
                if (bytesRead == 4 &&
                    prefix[0] == 'G'.code.toByte() &&
                    prefix[1] == 'E'.code.toByte() &&
                    prefix[2] == 'T'.code.toByte() &&
                    prefix[3] == ' '.code.toByte()
                ) {
                    isHttp = true
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking client protocol header", e)
        }

        return ClientProtocolResult(isHttp, prefix, bytesRead)
    }

    /**
     * Encapsulates the AudioTrack creation with standard parameters.
     */
    fun createAudioTrack(
        sampleRate: Int,
        channelConfig: Int,
        audioFormat: Int
    ): AudioTrack {
        val minBufferSize = AudioTrack.getMinBufferSize(sampleRate, channelConfig, audioFormat)
        val bufferSize = (minBufferSize * 2).coerceAtLeast(16384)

        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(audioFormat)
                    .setSampleRate(sampleRate)
                    .setChannelMask(channelConfig)
                    .build()
            )
            .setBufferSizeInBytes(bufferSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    data class ClientProtocolResult(
        val isHttp: Boolean,
        val prefix: ByteArray,
        val bytesRead: Int
    )
}
