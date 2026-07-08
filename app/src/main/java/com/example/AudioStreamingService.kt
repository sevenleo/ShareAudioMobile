package com.example

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.*
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections

@RequiresApi(Build.VERSION_CODES.Q)
class AudioStreamingService : Service() {

    companion object {
        private const val TAG = "AudioStreamingService"
        private const val CHANNEL_ID = "share_audio_lan_channel"
        private const val NOTIFICATION_ID = 1047

        const val ACTION_START = "com.example.action.START"
        const val ACTION_STOP = "com.example.action.STOP"
        const val ACTION_RESTART_PIPELINE = "com.example.action.RESTART_PIPELINE"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        const val PORT = 8080

        // Live stats Flow
        private val _serviceState = MutableStateFlow<State>(State.Stopped)
        val serviceState: StateFlow<State> = _serviceState.asStateFlow()

        private val _connectedClientsCount = MutableStateFlow(0)
        val connectedClientsCount: StateFlow<Int> = _connectedClientsCount.asStateFlow()

        sealed class State {
            object Stopped : State()
            object Starting : State()
            data class Streaming(val ipAddress: String, val url: String) : State()
            data class Error(val message: String) : State()
        }
    }

    inner class LocalBinder : Binder() {
        fun getService(): AudioStreamingService = this@AudioStreamingService
    }

    private val binder = LocalBinder()

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Uncaught coroutine exception in serviceScope", throwable)
        _serviceState.value = State.Error(throwable.message ?: "Unexpected stream crash")
    }

    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob() + exceptionHandler)
    private var serverSocket: ServerSocket? = null
    
    private data class ClientSession(val socket: Socket, val format: String)
    private val activeClients = mutableListOf<ClientSession>()
    private val clientMutex = Mutex()

    private var mediaProjection: MediaProjection? = null
    private var audioRecord: AudioRecord? = null
    private var mediaCodec: MediaCodec? = null

    private var isStreaming = false

    // Save intent data for clean pipeline restarts (without prompt)
    private var savedResultCode: Int = Activity.RESULT_CANCELED
    private var savedResultData: Intent? = null

    override fun onBind(intent: Intent?): IBinder {
        return binder
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            startForegroundServiceWithNotification()
            stopSelf()
            return START_NOT_STICKY
        }

        val action = intent.action
        if (action == ACTION_STOP) {
            stopStreaming()
            stopSelf()
            return START_NOT_STICKY
        }

        if (action == ACTION_START) {
            val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(EXTRA_RESULT_DATA)
            }

            if (resultCode != Activity.RESULT_OK || resultData == null) {
                _serviceState.value = State.Error("Media projection permissions rejected.")
                startForegroundServiceWithNotification()
                stopSelf()
                return START_NOT_STICKY
            }

            // Save for clean restarts
            savedResultCode = resultCode
            savedResultData = resultData

            _serviceState.value = State.Starting
            startForegroundServiceWithNotification()

            // Initialize Streaming
            serviceScope.launch {
                try {
                    startStreamingServer(resultCode, resultData)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to start streaming", e)
                    _serviceState.value = State.Error(e.message ?: "Unknown error")
                    stopSelf()
                }
            }
        }

        if (action == ACTION_RESTART_PIPELINE) {
            val code = savedResultCode
            val data = savedResultData
            if (code == Activity.RESULT_OK && data != null) {
                _serviceState.value = State.Starting
                serviceScope.launch {
                    try {
                        stopStreaming()
                        delay(400) // Allow sockets to release cleanly
                        startStreamingServer(code, data)
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to restart streaming pipeline", e)
                        _serviceState.value = State.Error(e.message ?: "Failed to restart")
                        stopSelf()
                    }
                }
            } else {
                stopStreaming()
                stopSelf()
            }
        }

        return START_STICKY
    }

    private fun startForegroundServiceWithNotification() {
        val notification = createNotification("Initializing streaming service...")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "ShareAudioLite Stream",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Transmitting device audio over LAN"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(contentText: String): Notification {
        val stopIntent = Intent(this, AudioStreamingService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 1, stopIntent, PendingIntent.FLAG_IMMUTABLE
        )

        val pendingIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("ShareAudioLite")
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPendingIntent)
            .build()
    }

    private fun updateNotification(contentText: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, createNotification(contentText))
    }

    private suspend fun startStreamingServer(resultCode: Int, resultData: Intent) {
        val ip = getLocalIpAddress() ?: "127.0.0.1"
        val url = "http://$ip:$PORT"

        // Delay to prevent Android 14 race condition between startForeground and getMediaProjection
        delay(200)

        // Step 1: Start media projection on the main/UI thread
        val proj = withContext(Dispatchers.Main) {
            try {
                val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                projectionManager.getMediaProjection(resultCode, resultData)
            } catch (e: Exception) {
                Log.e(TAG, "Error getting MediaProjection on UI Thread", e)
                null
            }
        }
        
        if (proj == null) {
            throw Exception("Failed to get screen capture. Please try restarting the service and granting permission.")
        }
        mediaProjection = proj

        // Step 2: Set up Server Socket with reuseAddress enabled
        val socket = ServerSocket()
        socket.reuseAddress = true
        try {
            socket.bind(java.net.InetSocketAddress(PORT))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to bind ServerSocket to port $PORT", e)
            throw Exception("Local port $PORT is already in use by another connection.", e)
        }
        serverSocket = socket
        isStreaming = true

        // Step 3: Set up Audio Capture & Encoding
        setupAudioCaptureAndEncoding()

        _serviceState.value = State.Streaming(ipAddress = ip, url = url)
        updateNotification("Active at $url")

        // Step 4: Accept clients
        serviceScope.launch(Dispatchers.IO) {
            while (isStreaming) {
                try {
                    val clientSocket = socket.accept()
                    clientSocket.tcpNoDelay = true // Disables Nagle's algorithm for low-latency
                    clientSocket.sendBufferSize = 65536
                    handleClientConnection(clientSocket)
                } catch (e: Exception) {
                    if (isStreaming) {
                        Log.e(TAG, "Error accepting client", e)
                    }
                }
            }
        }
    }

    private fun getSelectedAudioMode(): String {
        val prefs = getSharedPreferences("app_settings", MODE_PRIVATE)
        return prefs.getString("audio_mode", "quality") ?: "quality"
    }

    private fun handleClientConnection(client: Socket) {
        serviceScope.launch(Dispatchers.IO) {
            try {
                val rawInput = client.getInputStream()
                val pushbackInput = java.io.PushbackInputStream(rawInput, 4)
                val prefix = ByteArray(4)
                var bytesRead = 0
                var isHttp = false

                try {
                    client.soTimeout = 150
                    while (bytesRead < 4) {
                        val r = pushbackInput.read(prefix, bytesRead, 4 - bytesRead)
                        if (r == -1) break
                        bytesRead += r
                    }
                    if (bytesRead == 4 &&
                        prefix[0] == 'G'.code.toByte() &&
                        prefix[1] == 'E'.code.toByte() &&
                        prefix[2] == 'T'.code.toByte() &&
                        prefix[3] == ' '.code.toByte()
                    ) {
                        isHttp = true
                    }
                } catch (e: java.net.SocketTimeoutException) {
                    // Timeout expired - treat as native client
                } catch (e: Exception) {
                    Log.e(TAG, "Error checking client header", e)
                }

                // Push back any read bytes so the subsequent reader can read them
                if (bytesRead > 0) {
                    pushbackInput.unread(prefix, 0, bytesRead)
                }

                // Reset socket timeout back to 0 (infinite)
                client.soTimeout = 0

                if (isHttp) {
                    val reader = pushbackInput.bufferedReader()
                    val reqLine = reader.readLine() ?: return@launch
                    val parts = reqLine.split(" ")
                    if (parts.size < 2) return@launch
                    val path = parts[1]

                    // Read request headers
                    var headerLine: String? = reader.readLine()
                    while (!headerLine.isNullOrEmpty()) {
                        headerLine = reader.readLine()
                    }

                    val out = client.getOutputStream()

                    when {
                        path.startsWith("/stream") -> {
                            // Keep alive live audio stream
                            val mode = getSelectedAudioMode()
                            val format = if (mode == "quality") "opus" else "pcm"
                            val headers = """
                                HTTP/1.1 200 OK
                                Content-Type: application/octet-stream
                                Connection: keep-alive
                                Cache-Control: no-cache, no-store, must-revalidate
                                Pragma: no-cache
                                Access-Control-Allow-Origin: *
                            """.trimIndent().replace("\r\n", "\n").replace("\n", "\r\n") + "\r\n\r\n"
                            out.write(headers.toByteArray(Charsets.UTF_8))
                            out.flush()

                            clientMutex.withLock {
                                activeClients.add(ClientSession(client, format))
                                _connectedClientsCount.value = activeClients.size
                            }
                        }
                        path == "/info" -> {
                            val clientsCount = clientMutex.withLock { activeClients.size }
                            val mode = getSelectedAudioMode()
                            val codec = if (mode == "quality") "opus" else "pcm"
                            val bitrate = if (mode == "quality") 128000 else 1536000
                            val chunkSize = when (mode) {
                                "balanced" -> 2048
                                "ultrafast" -> 1024
                                else -> 4096
                            }
                            val json = """{"status":"streaming","connectedClients":$clientsCount,"sampleRate":48000,"channels":2,"codec":"$codec","bitrate":$bitrate,"chunkSize":$chunkSize}"""
                            val headers = """
                                HTTP/1.1 200 OK
                                Content-Type: application/json
                                Content-Length: ${json.toByteArray(Charsets.UTF_8).size}
                                Access-Control-Allow-Origin: *
                                Connection: close
                            """.trimIndent().replace("\r\n", "\n").replace("\n", "\r\n") + "\r\n\r\n"
                            out.write(headers.toByteArray(Charsets.UTF_8))
                            out.write(json.toByteArray(Charsets.UTF_8))
                            out.flush()
                            client.close()
                        }
                        path == "/" || path.startsWith("/?") -> {
                            val html = getReceiverHtml()
                            val htmlBytes = html.toByteArray(Charsets.UTF_8)
                            val headers = """
                                HTTP/1.1 200 OK
                                Content-Type: text/html; charset=utf-8
                                Content-Length: ${htmlBytes.size}
                                Access-Control-Allow-Origin: *
                                Connection: close
                            """.trimIndent().replace("\r\n", "\n").replace("\n", "\r\n") + "\r\n\r\n"
                            out.write(headers.toByteArray(Charsets.UTF_8))
                            out.write(htmlBytes)
                            out.flush()
                            client.close()
                        }
                        else -> {
                            val notFound = "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                            out.write(notFound.toByteArray(Charsets.UTF_8))
                            out.flush()
                            client.close()
                        }
                    }
                } else {
                    // Native client connection: Send SAL1 header and add to active clients directly
                    val mode = getSelectedAudioMode()
                    val header = buildSal1Header(mode)
                    val out = client.getOutputStream()
                    out.write(header)
                    out.flush()

                    val format = if (mode == "quality") "opus" else "pcm"
                    clientMutex.withLock {
                        activeClients.add(ClientSession(client, format))
                        _connectedClientsCount.value = activeClients.size
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error handling client", e)
                try { client.close() } catch (ex: Exception) {}
            }
        }
    }

    internal fun buildSal1Header(mode: String): ByteArray {
        val header = ByteArray(16)
        // Magic: "SAL1"
        header[0] = 'S'.code.toByte()
        header[1] = 'A'.code.toByte()
        header[2] = 'L'.code.toByte()
        header[3] = '1'.code.toByte()
        // Version: 1
        header[4] = 1.toByte()
        // Mode
        val modeByte = when (mode) {
            "balanced" -> 1.toByte()
            "ultrafast" -> 2.toByte()
            else -> 3.toByte() // quality
        }
        header[5] = modeByte
        // Codec: 1 = PCM, 2 = Opus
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

    private fun setupAudioCaptureAndEncoding() {
        val sampleRate = 48000
        val channels = 2
        val mode = getSelectedAudioMode()

        val audioFormat = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            .build()

        val minBufferSize = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = (minBufferSize * 2).coerceAtLeast(8192)

        val audioRecordBuilder = AudioRecord.Builder()
        try {
            val builderClass = Class.forName("android.media.AudioPlaybackCaptureConfiguration\$Builder")
            val builderConstructor = builderClass.getConstructor(MediaProjection::class.java)
            val builderInstance = builderConstructor.newInstance(mediaProjection)

            val addMatchingUsageMethod = builderClass.getMethod("addMatchingUsage", Int::class.javaPrimitiveType)
            addMatchingUsageMethod.invoke(builderInstance, AudioAttributes.USAGE_MEDIA)
            addMatchingUsageMethod.invoke(builderInstance, AudioAttributes.USAGE_GAME)
            addMatchingUsageMethod.invoke(builderInstance, AudioAttributes.USAGE_UNKNOWN)

            val buildMethod = builderClass.getMethod("build")
            val configInstance = buildMethod.invoke(builderInstance)

            val captureConfigClass = Class.forName("android.media.AudioPlaybackCaptureConfiguration")
            val setAudioPlaybackCaptureConfigMethod = AudioRecord.Builder::class.java.getMethod(
                "setAudioPlaybackCaptureConfig",
                captureConfigClass
            )
            setAudioPlaybackCaptureConfigMethod.invoke(audioRecordBuilder, configInstance)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to apply AudioPlaybackCaptureConfiguration via reflection", e)
            throw Exception("Failed to configure system audio playback capture: ${e.localizedMessage}", e)
        }

        try {
            audioRecord = audioRecordBuilder
                .setAudioFormat(audioFormat)
                .setBufferSizeInBytes(bufferSize)
                .build()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to build AudioRecord", e)
            throw Exception("Failed to initialize system audio recording recorder: ${e.localizedMessage}", e)
        }

        if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
            throw Exception("AudioRecord recorder failed to initialize. Please check recording permissions.")
        }

        // Configure MediaCodec as standard Opus Encoder if we are in Quality mode
        if (mode == "quality") {
            try {
                val mediaFormat = MediaFormat.createAudioFormat("audio/opus", sampleRate, channels).apply {
                    setInteger(MediaFormat.KEY_BIT_RATE, 128000)
                    setInteger(MediaFormat.KEY_COMPLEXITY, 5) // Low-Mid complexity for ultra low-latency & low power
                }

                mediaCodec = MediaCodec.createEncoderByType("audio/opus").apply {
                    configure(mediaFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    start()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to configure MediaCodec", e)
                throw Exception("Your device does not support standard high-fidelity Opus audio encoding: ${e.localizedMessage}", e)
            }
        }

        try {
            audioRecord?.startRecording()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start AudioRecord recording", e)
            throw Exception("Failed to start audio capture recorder: ${e.localizedMessage}", e)
        }

        // Capture system audio loop
        serviceScope.launch(Dispatchers.IO) {
            try {
                val chunkSize = when (mode) {
                    "ultrafast" -> 1024
                    "balanced" -> 2048
                    else -> 4096
                }
                val pcmBuffer = ByteArray(chunkSize)
                val accumulator = java.io.ByteArrayOutputStream()
                
                while (isStreaming) {
                    val record = audioRecord ?: break
                    val bytesRead = record.read(pcmBuffer, 0, pcmBuffer.size)
                    if (bytesRead > 0) {
                        if (mode == "quality") {
                            accumulator.write(pcmBuffer, 0, bytesRead)
                            while (accumulator.size() >= 3840) {
                                val accumulatedBytes = accumulator.toByteArray()
                                val frameToFeed = accumulatedBytes.copyOfRange(0, 3840)
                                feedEncoder(frameToFeed, 3840)
                                
                                accumulator.reset()
                                if (accumulatedBytes.size > 3840) {
                                    accumulator.write(accumulatedBytes, 3840, accumulatedBytes.size - 3840)
                                }
                            }
                        } else {
                            val pcmChunk = pcmBuffer.copyOf(bytesRead)
                            broadcastPcmPacket(pcmChunk)
                        }
                    } else if (bytesRead < 0) {
                        Log.e(TAG, "AudioRecord reading error code: $bytesRead")
                        break
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error in audio capture loop", e)
            }
        }

        // Poll encoded Opus data from MediaCodec and broadcast
        if (mode == "quality") {
            serviceScope.launch(Dispatchers.IO) {
                try {
                    val bufferInfo = MediaCodec.BufferInfo()
                    var opusFrameCount = 0
                    while (isStreaming) {
                        val codec = mediaCodec ?: break
                        try {
                            val outputBufferId = codec.dequeueOutputBuffer(bufferInfo, 10000L) // 10ms timeout
                            if (outputBufferId >= 0) {
                                val outputBuffer = codec.getOutputBuffer(outputBufferId)
                                if (outputBuffer != null && bufferInfo.size > 0) {
                                    val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                                    if (isConfig) {
                                        Log.i(TAG, "OPUS_CONFIG_LOG: Skipping configuration buffer (BUFFER_FLAG_CODEC_CONFIG) of size ${bufferInfo.size} bytes")
                                    } else {
                                        val opusPacket = ByteArray(bufferInfo.size)
                                        outputBuffer.position(bufferInfo.offset)
                                        outputBuffer.get(opusPacket)

                                        if (opusFrameCount < 5) {
                                            val first8Bytes = opusPacket.take(8).joinToString(" ") { String.format("%02X", it) }
                                            Log.i(TAG, "OPUS_FRAME_LOG: Frame #${opusFrameCount + 1}, size=${opusPacket.size} bytes, first 8 bytes=[$first8Bytes]")
                                            opusFrameCount++
                                        }

                                        broadcastPacket(opusPacket)
                                    }
                                }
                                codec.releaseOutputBuffer(outputBufferId, false)
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Error dequeuing encoder output", e)
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error in encoder loop", e)
                }
            }
        }
    }

    private fun feedEncoder(data: ByteArray, length: Int) {
        val codec = mediaCodec ?: return
        try {
            val inputBufferId = codec.dequeueInputBuffer(10000L) // 10ms timeout
            if (inputBufferId >= 0) {
                val inputBuffer = codec.getInputBuffer(inputBufferId)
                if (inputBuffer != null) {
                    inputBuffer.clear()
                    if (inputBuffer.remaining() >= length) {
                        inputBuffer.put(data, 0, length)
                        val presentationTimeUs = System.nanoTime() / 1000L
                        codec.queueInputBuffer(inputBufferId, 0, length, presentationTimeUs, 0)
                    } else {
                        Log.e(TAG, "Encoder input buffer too small! remaining: ${inputBuffer.remaining()}, expected: $length")
                    }
                }
            } else {
                Log.w(TAG, "No input buffer available, skipping frame of size $length")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error feeding encoder", e)
        }
    }

    private suspend fun broadcastPacket(packet: ByteArray) {
        clientMutex.withLock {
            val iterator = activeClients.iterator()
            while (iterator.hasNext()) {
                val client = iterator.next()
                if (client.format != "opus") continue
                try {
                    val out = client.socket.getOutputStream()
                    val len = packet.size
                    // 2-byte Length prefix
                    out.write((len shr 8) and 0xFF)
                    out.write(len and 0xFF)
                    out.write(packet)
                    out.flush()
                } catch (e: Exception) {
                    Log.d(TAG, "Client disconnected or failed write, removing: ${client.socket.inetAddress}")
                    try { client.socket.close() } catch (ex: Exception) {}
                    iterator.remove()
                    _connectedClientsCount.value = activeClients.size
                }
            }
        }
    }

    private fun isUltrafastModeEnabled(): Boolean {
        return getSelectedAudioMode() == "ultrafast"
    }

    private suspend fun broadcastPcmPacket(packet: ByteArray) {
        clientMutex.withLock {
            val iterator = activeClients.iterator()
            while (iterator.hasNext()) {
                val client = iterator.next()
                if (client.format != "pcm") continue
                try {
                    val out = client.socket.getOutputStream()
                    out.write(packet)
                    out.flush()
                } catch (e: Exception) {
                    Log.d(TAG, "Client disconnected or failed write, removing: ${client.socket.inetAddress}")
                    try { client.socket.close() } catch (ex: Exception) {}
                    iterator.remove()
                    _connectedClientsCount.value = activeClients.size
                }
            }
        }
    }

    private fun stopStreaming() {
        isStreaming = false

        // Close sockets
        try {
            serverSocket?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Error closing ServerSocket", e)
        }
        serverSocket = null

        clientScopeCloseAll()

        // Stop media recorders
        try {
            audioRecord?.stop()
            audioRecord?.release()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping AudioRecord", e)
        }
        audioRecord = null

        try {
            mediaCodec?.stop()
            mediaCodec?.release()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping MediaCodec", e)
        }
        mediaCodec = null

        try {
            mediaProjection?.stop()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping MediaProjection", e)
        }
        mediaProjection = null

        _serviceState.value = State.Stopped
        _connectedClientsCount.value = 0
    }

    private fun clientScopeCloseAll() {
        runBlocking {
            clientMutex.withLock {
                for (client in activeClients) {
                    try { client.socket.close() } catch (e: Exception) {}
                }
                activeClients.clear()
                _connectedClientsCount.value = 0
            }
        }
    }

    override fun onDestroy() {
        stopStreaming()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun getLocalIpAddress(): String? {
        try {
            val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces())
            for (intf in interfaces) {
                val addrs = Collections.list(intf.inetAddresses)
                for (addr in addrs) {
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        val sAddr = addr.hostAddress ?: continue
                        // Ensure it's not a generic container default
                        if (!sAddr.startsWith("10.0.2.")) {
                            return sAddr
                        }
                    }
                }
            }
        } catch (ex: Exception) {
            Log.e(TAG, "Error fetching IP address", ex)
        }
        return null
    }

    private fun getReceiverHtml(): String {
        return """<!DOCTYPE html>
<html class="light" lang="en">
<head>
    <meta charset="utf-8"/>
    <meta content="width=device-width, initial-scale=1.0" name="viewport"/>
    <title>ShareAudioLite - Receiver Client</title>
    <!-- Tailwind CSS -->
    <script src="https://cdn.tailwindcss.com?plugins=forms,container-queries"></script>
    <!-- Google Fonts: Inter -->
    <link href="https://fonts.googleapis.com/css2?family=Inter:wght@400;500;600;700&amp;display=swap" rel="stylesheet"/>
    <!-- Material Symbols -->
    <link href="https://fonts.googleapis.com/css2?family=Material+Symbols+Outlined:wght,FILL@100..700,0..1&amp;display=swap" rel="stylesheet"/>
    <script id="tailwind-config">
        tailwind.config = {
            darkMode: "class",
            theme: {
                extend: {
                    "colors": {
                        "primary": "var(--color-primary)",
                        "primary-container": "var(--color-primary-container)",
                        "on-primary": "var(--color-on-primary)",
                        "on-primary-container": "var(--color-on-primary-container)",
                        
                        "secondary": "var(--color-secondary)",
                        "secondary-container": "var(--color-secondary-container)",
                        "on-secondary": "var(--color-on-secondary)",
                        "on-secondary-container": "var(--color-on-secondary-container)",
                        
                        "tertiary": "var(--color-tertiary)",
                        "tertiary-container": "var(--color-tertiary-container)",
                        "on-tertiary": "var(--color-on-tertiary)",
                        "on-tertiary-container": "var(--color-on-tertiary-container)",
                        
                        "background": "var(--color-background)",
                        "on-background": "var(--color-on-background)",
                        
                        "surface": "var(--color-surface)",
                        "on-surface": "var(--color-on-surface)",
                        "surface-variant": "var(--color-surface-variant)",
                        "on-surface-variant": "var(--color-on-surface-variant)",
                        
                        "outline": "var(--color-outline)",
                        "outline-variant": "var(--color-outline-variant)",
                        
                        "error": "var(--color-error)",
                        "error-container": "var(--color-error-container)",
                        "on-error": "var(--color-on-error)",
                        
                        "surface-container-lowest": "var(--color-surface)",
                        "surface-container": "var(--color-surface-variant)",
                        "surface-container-low": "var(--color-surface)",
                        "surface-container-high": "var(--color-surface-variant)",
                        "surface-container-highest": "var(--color-surface-variant)",
                        "primary-fixed-dim": "var(--color-primary)",
                        "surface-dim": "var(--color-surface)",
                        "surface-bright": "var(--color-surface)",
                        "inverse-surface": "var(--color-on-background)",
                        "inverse-on-surface": "var(--color-background)"
                    },
                    "borderRadius": {
                        "DEFAULT": "1rem",
                        "lg": "2rem",
                        "xl": "3rem",
                        "full": "9999px"
                    },
                    "spacing": {
                        "gutter": "24px",
                        "lg": "24px",
                        "md": "16px",
                        "sm": "8px",
                        "xs": "4px",
                        "2xl": "48px",
                        "xl": "32px",
                        "3xl": "64px",
                        "margin-desktop": "40px",
                        "unit": "4px",
                        "margin-mobile": "16px"
                    },
                    "fontFamily": {
                        "headline-xl": ["Inter"],
                        "headline-lg": ["Inter"],
                        "headline-md": ["Inter"],
                        "label-md": ["Inter"],
                        "headline-lg-mobile": ["Inter"],
                        "body-md": ["Inter"],
                        "label-sm": ["Inter"],
                        "body-lg": ["Inter"]
                    },
                    "fontSize": {
                        "headline-xl": ["48px", {"lineHeight": "56px", "letterSpacing": "-0.02em", "fontWeight": "700"}],
                        "headline-lg": ["32px", {"lineHeight": "40px", "letterSpacing": "-0.02em", "fontWeight": "700"}],
                        "headline-md": ["24px", {"lineHeight": "32px", "letterSpacing": "-0.01em", "fontWeight": "600"}],
                        "label-md": ["14px", {"lineHeight": "20px", "letterSpacing": "0.01em", "fontWeight": "500"}],
                        "headline-lg-mobile": ["28px", {"lineHeight": "36px", "letterSpacing": "-0.01em", "fontWeight": "700"}],
                        "body-md": ["16px", {"lineHeight": "24px", "letterSpacing": "0", "fontWeight": "400"}],
                        "label-sm": ["12px", {"lineHeight": "16px", "letterSpacing": "0.02em", "fontWeight": "600"}],
                        "body-lg": ["18px", {"lineHeight": "28px", "letterSpacing": "0", "fontWeight": "400"}]
                    }
                },
            },
        }
    </script>
    <style>
        :root {
            --color-primary: #0050CB;
            --color-primary-container: #DAE1FF;
            --color-on-primary: #FFFFFF;
            --color-on-primary-container: #001849;
            
            --color-secondary: #00696F;
            --color-secondary-container: #74F5FF;
            --color-on-secondary: #FFFFFF;
            --color-on-secondary-container: #002022;
            
            --color-tertiary: #4345D1;
            --color-tertiary-container: #E1E0FF;
            --color-on-tertiary: #FFFFFF;
            --color-on-tertiary-container: #07006C;
            
            --color-background: #FFFFFF;
            --color-on-background: #131B2E;
            
            --color-surface: #FFFFFF;
            --color-on-surface: #131B2E;
            --color-surface-variant: #F0F4FF;
            --color-on-surface-variant: #424656;
            
            --color-outline: #727687;
            --color-outline-variant: #C2C6D8;
            
            --color-error: #BA1A1A;
            --color-error-container: #FFDAD6;
            --color-on-error: #FFFFFF;
        }

        html.dark {
            --color-primary: #B3C5FF;
            --color-primary-container: #003FA4;
            --color-on-primary: #002A72;
            --color-on-primary-container: #DAE1FF;
            
            --color-secondary: #00DBC7;
            --color-secondary-container: #004F54;
            --color-on-secondary: #00373B;
            --color-on-secondary-container: #74F5FF;
            
            --color-tertiary: #C0C1FF;
            --color-tertiary-container: #2F2EBE;
            --color-on-tertiary: #0B01A3;
            --color-on-tertiary-container: #E1E0FF;
            
            --color-background: #131B2E;
            --color-on-background: #E2E2E9;
            
            --color-surface: #131B2E;
            --color-on-surface: #E2E2E9;
            --color-surface-variant: #424656;
            --color-on-surface-variant: #C2C6D8;
            
            --color-outline: #8C90A1;
            --color-outline-variant: #424656;
            
            --color-error: #FFB4AB;
            --color-error-container: #93000A;
            --color-on-error: #690005;
        }

        body {
            background-color: var(--color-background);
            color: var(--color-on-background);
            font-family: 'Inter', sans-serif;
            transition: background-color 0.3s ease, color 0.3s ease;
            min-height: max(884px, 100dvh);
        }
        .material-symbols-outlined {
            font-variation-settings: 'FILL' 0, 'wght' 400, 'GRAD' 0, 'opsz' 24;
            vertical-align: middle;
        }
        .glass-card {
            background: rgba(255, 255, 255, 0.85);
            backdrop-filter: blur(20px);
            -webkit-backdrop-filter: blur(20px);
            border: 1px solid rgba(0, 80, 203, 0.1);
            box-shadow: 0 4px 30px rgba(0, 0, 0, 0.03);
            transition: background 0.3s ease, border-color 0.3s ease, box-shadow 0.3s ease;
        }
        html.dark .glass-card {
            background: rgba(30, 41, 59, 0.6);
            border: 1px solid rgba(255, 255, 255, 0.08);
            box-shadow: 0 4px 30px rgba(0, 0, 0, 0.2);
        }
    </style>
</head>
<body class="bg-background text-on-background min-h-screen flex flex-col transition-colors duration-300">
    <!-- Top Bar Component -->
    <header class="w-full top-0 sticky z-50 bg-surface/80 dark:bg-surface-dim/80 backdrop-blur-md border-b border-outline-variant/30 dark:border-outline/20">
        <div class="flex justify-between items-center px-margin-mobile md:px-margin-desktop h-16 w-full">
            <div class="flex items-center gap-sm">
                <svg class="w-8 h-8" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
                    <defs>
                        <linearGradient id="a" x1="12" y1="24" x2="12" y2="0" gradientUnits="userSpaceOnUse">
                            <stop offset="0%" stop-color="#00a8ff"/>
                            <stop offset="100%" stop-color="#2ef598"/>
                        </linearGradient>
                    </defs>
                    <path d="M12 9v6m-3-4v2m-3-3v4m-3-3v2m12-7v12m3-8v4m3-3v2" stroke="url(#a)" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"/>
                </svg>
                <span class="font-headline-md text-headline-md font-bold text-primary dark:text-primary-fixed-dim">ShareAudioLite</span>
            </div>
            <button aria-label="Toggle Theme" class="p-2 text-on-surface-variant dark:text-surface-variant hover:bg-surface-container dark:hover:bg-surface-container-highest rounded-full transition-colors active:scale-95 duration-150" onclick="toggleTheme()">
                <span class="material-symbols-outlined" id="theme-icon">dark_mode</span>
            </button>
        </div>
    </header>

    <!-- Main Content Area -->
    <main class="flex-grow flex flex-col items-center justify-center px-margin-mobile md:px-margin-desktop py-xl md:py-8 relative overflow-hidden">
        <div class="w-full max-w-2xl md:max-w-5xl flex flex-col md:grid md:grid-cols-2 md:gap-16 items-center text-center md:text-left space-y-xl md:space-y-0">
            <!-- Left Column: Branding, Hero, and Status -->
            <div class="flex flex-col items-center md:items-start space-y-lg md:space-y-xl">
                <!-- Connection Status Badge -->
                <div class="inline-flex items-center gap-sm px-md py-xs rounded-full bg-surface-variant text-on-surface-variant transition-all duration-500" id="status-badge">
                    <span class="w-2.5 h-2.5 rounded-full bg-outline animate-pulse" id="status-dot"></span>
                    <span class="font-label-md text-label-md uppercase tracking-wider" id="status-text">Disconnected</span>
                </div>

                <!-- Hero Section -->
                <div class="space-y-md">
                    <h1 class="font-headline-xl text-headline-lg-mobile md:text-headline-xl text-on-surface max-w-lg">
                        Ready to Stream Audio?
                    </h1>
                    <p class="font-body-lg text-body-lg text-on-surface-variant max-w-md mx-auto md:mx-0">
                        Connect this browser to your local transmitter to receive high-fidelity, low-latency audio over your network.
                    </p>
                </div>

                <!-- Subtle Illustration (In Left Column on desktop) -->
                <div class="w-full flex justify-center md:justify-start py-md md:py-2">
                    <div class="relative w-36 h-36 md:w-40 md:h-40 flex items-center justify-center">
                        <div class="absolute inset-0 bg-primary/10 dark:bg-primary-container/20 rounded-full animate-ping-slow"></div>
                        <div class="absolute inset-3 bg-primary/20 dark:bg-primary-container/30 rounded-full"></div>
                        <span class="material-symbols-outlined text-primary/40 dark:text-primary-fixed-dim/40 text-5xl md:text-6xl" style="font-variation-settings: 'opsz' 48;">podcasts</span>
                    </div>
                </div>
            </div>

            <!-- Right Column: Interaction Card and Warnings -->
            <div class="w-full flex flex-col space-y-lg">
                <!-- Compatibility Alert (Hidden by default) -->
                <div class="hidden w-full glass-card p-xl rounded-lg border-error/20 flex flex-col items-center gap-md" id="compat-alert">
                    <span class="material-symbols-outlined text-error text-4xl">warning</span>
                    <div class="space-y-xs">
                        <h3 class="font-headline-md text-headline-md text-error">Incompatible Browser</h3>
                        <p class="font-body-md text-body-md text-on-surface-variant">Your browser doesn't support the required WebCodecs Audio APIs. Please try modern Google Chrome or Chromium-based browsers.</p>
                    </div>
                </div>

                <!-- Interactive Receiver Controller -->
                <div class="w-full glass-card p-xl rounded-xl shadow-sm space-y-xl transition-all duration-500" id="main-controls">
                    <!-- Main Action Button -->
                    <button class="group relative inline-flex items-center justify-center w-full min-h-16 bg-primary dark:bg-primary-container text-on-primary font-label-md text-label-md font-bold rounded-full transition-all duration-300 hover:scale-[1.02] hover:shadow-lg active:scale-95" id="connect-btn" onclick="handleConnect()">
                        <span class="flex items-center gap-md px-xl">
                            <span class="material-symbols-outlined text-2xl" id="btn-icon">cast_connected</span>
                            <span id="btn-text">Connect Audio</span>
                        </span>
                        <div class="absolute inset-0 rounded-full bg-white opacity-0 group-hover:opacity-10 transition-opacity"></div>
                    </button>

                    <!-- Visualization Area (Active when streaming) -->
                    <div class="h-16 w-full flex items-center justify-center gap-1 opacity-20 transition-opacity duration-700" id="visualizer-container">
                        <div class="w-1 h-4 bg-primary rounded-full"></div>
                        <div class="w-1 h-8 bg-primary rounded-full"></div>
                        <div class="w-1 h-12 bg-primary rounded-full"></div>
                        <div class="w-1 h-6 bg-primary rounded-full"></div>
                        <div class="w-1 h-10 bg-primary rounded-full"></div>
                        <div class="w-1 h-4 bg-primary rounded-full"></div>
                        <div class="w-1 h-8 bg-primary rounded-full"></div>
                    </div>

                    <!-- Info Grid -->
                    <div class="grid grid-cols-2 gap-md pt-md border-t border-outline-variant/30 dark:border-outline/20">
                        <div class="text-left">
                            <p class="font-label-sm text-label-sm text-outline">Network</p>
                            <p class="font-label-md text-label-md text-on-surface font-semibold" id="network-info">Scanning...</p>
                        </div>
                        <div class="text-right">
                            <p class="font-label-sm text-label-sm text-outline">Latency</p>
                            <p class="font-label-md text-label-md text-on-surface font-semibold" id="latency-info">-- ms</p>
                        </div>
                    </div>
                </div>
            </div>
        </div>
    </main>

    <!-- Footer Component -->
    <footer class="flex flex-col items-center justify-center gap-sm mb-24 md:mb-0 py-6 md:py-4 w-full bg-transparent text-outline font-label-sm text-label-sm">
        <div class="flex gap-md">
            <a class="hover:text-primary transition-colors" href="#">Privacy</a>
            <span class="text-outline-variant">•</span>
            <a class="hover:text-primary transition-colors" href="#">Help</a>
        </div>
        <p class="font-bold opacity-80">© 2024 ShareAudioLite • Open Source</p>
    </footer>

    <!-- Bottom Navigation (Contextual) -->
    <nav class="fixed bottom-0 left-0 w-full z-50 flex justify-around items-center h-20 px-4 pb-safe bg-surface-container-low dark:bg-surface-container-lowest border-t border-outline-variant shadow-sm md:hidden">
        <a class="flex flex-col items-center justify-center bg-primary-container dark:bg-primary-fixed text-on-primary-container dark:text-on-primary-fixed rounded-full px-6 py-1 transition-all" href="#">
            <span class="material-symbols-outlined" style="font-variation-settings: 'FILL' 1;">cast_connected</span>
            <span class="font-label-md text-label-md">Receiver</span>
        </a>
        <a class="flex flex-col items-center justify-center text-on-surface-variant dark:text-surface-variant px-6 py-1 hover:bg-surface-container-high dark:hover:bg-surface-container-highest rounded-full transition-all active:scale-90 duration-200" href="#">
            <span class="material-symbols-outlined">settings</span>
            <span class="font-label-md text-label-md">Settings</span>
        </a>
    </nav>

    <script>
        // Initialize Theme from localStorage or media preference immediately
        (function() {
            const savedTheme = localStorage.getItem('theme');
            const systemPrefersDark = window.matchMedia('(prefers-color-scheme: dark)').matches;
            if (savedTheme === 'dark' || (!savedTheme && systemPrefersDark)) {
                document.documentElement.classList.add('dark');
                document.documentElement.classList.remove('light');
            } else {
                document.documentElement.classList.add('light');
                document.documentElement.classList.remove('dark');
            }
        })();

        const ACTIVE_MODE = "${getSelectedAudioMode()}";
        let isStreaming = false;
        let audioContext = null;
        let audioDecoder = null;
        let nextPlayTime = 0;
        let reader = null;
        let animId = null;

        function toggleTheme() {
            const html = document.documentElement;
            const themeIcon = document.getElementById('theme-icon');
            if (html.classList.contains('dark')) {
                html.classList.remove('dark');
                html.classList.add('light');
                themeIcon.textContent = 'dark_mode';
                localStorage.setItem('theme', 'light');
            } else {
                html.classList.add('dark');
                html.classList.remove('light');
                themeIcon.textContent = 'light_mode';
                localStorage.setItem('theme', 'dark');
            }
        }

        function updateStatusDisconnected(errText) {
            isStreaming = false;
            
            const btn = document.getElementById('connect-btn');
            const btnText = document.getElementById('btn-text');
            const btnIcon = document.getElementById('btn-icon');
            const statusText = document.getElementById('status-text');
            const statusDot = document.getElementById('status-dot');
            const statusBadge = document.getElementById('status-badge');
            const visualizer = document.getElementById('visualizer-container');
            const networkInfo = document.getElementById('network-info');
            const latencyInfo = document.getElementById('latency-info');

            btn.classList.replace('bg-tertiary', 'bg-primary');
            btn.classList.replace('dark:bg-tertiary-container', 'dark:bg-primary-container');
            btnText.textContent = 'Connect Audio';
            btnIcon.textContent = 'cast_connected';
            
            statusText.textContent = errText || 'Disconnected';
            statusDot.classList.replace('bg-secondary', 'bg-outline');
            statusBadge.classList.replace('bg-secondary-container', 'bg-surface-variant');
            statusBadge.classList.remove('text-on-secondary-container');
            
            visualizer.classList.replace('opacity-100', 'opacity-20');
            networkInfo.textContent = 'Scanning...';
            latencyInfo.textContent = '-- ms';
            
            if (animId) {
                cancelAnimationFrame(animId);
                animId = null;
            }
        }

        async function handleConnect() {
            const btn = document.getElementById('connect-btn');
            const btnText = document.getElementById('btn-text');
            const btnIcon = document.getElementById('btn-icon');
            const statusText = document.getElementById('status-text');
            const statusDot = document.getElementById('status-dot');
            const statusBadge = document.getElementById('status-badge');
            const visualizer = document.getElementById('visualizer-container');
            const networkInfo = document.getElementById('network-info');
            const latencyInfo = document.getElementById('latency-info');

            if (!isStreaming) {
                try {
                    btn.classList.add('opacity-80', 'pointer-events-none');
                    btnText.textContent = 'Connecting...';

                    // Initialize WebAudio context
                    audioContext = new (window.AudioContext || window.webkitAudioContext)({ sampleRate: 48000 });
                    if (audioContext.state === "suspended") {
                        await audioContext.resume();
                    }

                    if (ACTIVE_MODE === "quality") {
                        if (typeof AudioDecoder === "undefined") {
                            throw new Error("Opus decoding (AudioDecoder) is not supported under HTTP connections on this browser. Try 'Balanced' or 'Low Latency'.");
                        }
                        // Setup AudioDecoder with WebCodecs
                        audioDecoder = new AudioDecoder({
                            output: (audioData) => {
                                const numberOfChannels = audioData.numberOfChannels;
                                const sampleRate = audioData.sampleRate;
                                const numberOfFrames = audioData.numberOfFrames;
                                
                                const audioBuffer = audioContext.createBuffer(numberOfChannels, numberOfFrames, sampleRate);
                                for (let i = 0; i < numberOfChannels; i++) {
                                    audioData.copyTo(audioBuffer.getChannelData(i), {
                                        planeIndex: i,
                                        format: "f32"
                                    });
                                }
                                
                                playAudioBuffer(audioBuffer);
                                audioData.close();
                            },
                            error: (e) => {
                                console.error("AudioDecoder decoding error:", e);
                                disconnect();
                            }
                        });

                        // Construct 19-byte OpusHead description for raw Opus packets
                        const opusHead = new Uint8Array([
                            0x4f, 0x70, 0x75, 0x73, 0x48, 0x65, 0x61, 0x64, // "OpusHead"
                            1,               // Version
                            2,               // Channels (stereo)
                            0, 0,            // Pre-skip (0)
                            0x80, 0xbb, 0, 0, // Sample rate 48000 (0xbb80)
                            0, 0,            // Output Gain (0)
                            0                // Channel Mapping Family (0)
                        ]);

                        audioDecoder.configure({
                            codec: "opus",
                            sampleRate: 48000,
                            numberOfChannels: 2,
                            description: opusHead
                        });
                    }

                    let streamUrl = "/stream";

                    // Start streaming fetch
                    const response = await fetch(streamUrl);
                    if (!response.ok) {
                        throw new Error("Streaming endpoint unavailable (" + response.status + ")");
                    }

                    isStreaming = true;
                    btn.classList.remove('opacity-80', 'pointer-events-none');
                    btn.classList.replace('bg-primary', 'bg-tertiary');
                    btn.classList.replace('dark:bg-primary-container', 'dark:bg-tertiary-container');
                    btnText.textContent = 'Disconnect Audio';
                    btnIcon.textContent = 'link_off';
                    
                    statusText.textContent = 'Ready to Stream';
                    statusDot.classList.replace('bg-outline', 'bg-secondary');
                    statusBadge.classList.replace('bg-surface-variant', 'bg-secondary-container');
                    statusBadge.classList.add('text-on-secondary-container');
                    
                    visualizer.classList.replace('opacity-20', 'opacity-100');
                    networkInfo.textContent = window.location.hostname;
                    
                    let latencyText = '-- ms';
                    if (ACTIVE_MODE === "quality") {
                        latencyText = '15 ms (Opus)';
                    } else if (ACTIVE_MODE === "balanced") {
                        latencyText = '10 ms (Balanced)';
                    } else if (ACTIVE_MODE === "ultrafast") {
                        latencyText = '3 ms (Ultrafast)';
                    }
                    latencyInfo.textContent = latencyText;

                    animateVisualizer();

                    reader = response.body.getReader();
                    readStream(reader);

                } catch (e) {
                    console.error("Connection failed:", e);
                    btn.classList.remove('opacity-80', 'pointer-events-none');
                    updateStatusDisconnected(e.message);
                }
            } else {
                disconnect();
            }
        }

        async function readStream(reader) {
            let buffer = new Uint8Array(0);
            
            try {
                while (isStreaming) {
                    const { done, value } = await reader.read();
                    if (done) break;
                    
                    const newBuffer = new Uint8Array(buffer.length + value.length);
                    newBuffer.set(buffer);
                    newBuffer.set(value, buffer.length);
                    buffer = newBuffer;
                    
                    if (ACTIVE_MODE === "quality") {
                        // Parse custom packet boundaries: [2 bytes length][payload]
                        while (buffer.length >= 2) {
                            const length = (buffer[0] << 8) | buffer[1];
                            if (buffer.length >= 2 + length) {
                                const packetData = buffer.slice(2, 2 + length);
                                buffer = buffer.slice(2 + length);
                                
                                const chunk = new EncodedAudioChunk({
                                    type: "key",
                                    timestamp: performance.now() * 1000, // microsecond timestamp
                                    duration: 20000, // 20ms frame
                                    data: packetData
                                });
                                
                                if (audioDecoder && audioDecoder.state === "configured") {
                                    audioDecoder.decode(chunk);
                                }
                            } else {
                                break; // wait for more data to arrive
                            }
                        }
                    } else {
                        // PCM MODE:
                        const processLength = buffer.length - (buffer.length % 4);
                        const dataToProcess = buffer.slice(0, processLength);
                        buffer = buffer.slice(processLength);
                        
                        if (processLength > 0) {
                            // Read Int16 values from the buffer
                            const rawBuffer = dataToProcess.buffer.slice(dataToProcess.byteOffset, dataToProcess.byteOffset + processLength);
                            const int16Data = new Int16Array(rawBuffer);
                            const numSamples = int16Data.length / 2; // 2 channels
                            
                            const leftChannel = new Float32Array(numSamples);
                            const rightChannel = new Float32Array(numSamples);
                            for (let i = 0; i < numSamples; i++) {
                                leftChannel[i] = int16Data[i * 2] / 32768.0;
                                rightChannel[i] = int16Data[i * 2 + 1] / 32768.0;
                            }
                            
                            const audioBuffer = audioContext.createBuffer(2, numSamples, 48000);
                            audioBuffer.copyToChannel(leftChannel, 0);
                            audioBuffer.copyToChannel(rightChannel, 1);
                            playAudioBuffer(audioBuffer);
                        }
                    }
                }
            } catch (e) {
                console.error("Error reading response stream:", e);
            } finally {
                disconnect();
            }
        }

        function disconnect() {
            isStreaming = false;
            if (reader) {
                try { reader.cancel(); } catch(e){}
                reader = null;
            }
            if (audioDecoder) {
                try {
                    if (audioDecoder.state !== "closed") {
                        audioDecoder.close();
                    }
                } catch(e){}
                audioDecoder = null;
            }
            if (audioContext) {
                try { audioContext.close(); } catch(e){}
                audioContext = null;
            }
            updateStatusDisconnected();
        }

        function playAudioBuffer(audioBuffer) {
            if (!audioContext) return;
            const now = audioContext.currentTime;
            
            let latencyTarget = 0.015;
            let dropThreshold = 0.100;
            
            if (ACTIVE_MODE === "ultrafast") {
                latencyTarget = 0.003;
                dropThreshold = 0.020;
            } else if (ACTIVE_MODE === "balanced") {
                latencyTarget = 0.010;
                dropThreshold = 0.045;
            } else { // quality
                latencyTarget = 0.015;
                dropThreshold = 0.100;
            }
            
            // Adaptive Jitter Buffer: drop chunk to catch up instantly if delay is high
            if (nextPlayTime - now > dropThreshold) {
                return;
            }
            
            const source = audioContext.createBufferSource();
            source.buffer = audioBuffer;
            source.connect(audioContext.destination);
            
            if (nextPlayTime < now) {
                nextPlayTime = now + latencyTarget; 
            }
            source.start(nextPlayTime);
            nextPlayTime += audioBuffer.duration;
        }

        function animateVisualizer() {
            if (!isStreaming) return;
            const bars = document.querySelectorAll('#visualizer-container div');
            bars.forEach(bar => {
                const height = Math.floor(Math.random() * 40) + 10;
                bar.style.height = height + "px";
                bar.style.transition = 'height 0.15s ease-in-out';
            });
            animId = requestAnimationFrame(animateVisualizer);
        }

        window.addEventListener('DOMContentLoaded', () => {
            const isDark = document.documentElement.classList.contains('dark');
            const themeIcon = document.getElementById('theme-icon');
            if (themeIcon) {
                themeIcon.textContent = isDark ? 'light_mode' : 'dark_mode';
            }

            const alertDiv = document.getElementById('compat-alert');
            const connectBtn = document.getElementById('connect-btn');
            const btnText = document.getElementById('btn-text');
            const btnIcon = document.getElementById('btn-icon');
            
            alertDiv.classList.remove('hidden', 'border-error/20');
            
            if (ACTIVE_MODE === "quality" && typeof AudioDecoder === "undefined") {
                // Style as warning card using amber/error tones
                alertDiv.classList.add('border-error/30', 'bg-error/5');
                
                // Show clear, user-friendly assistance in English
                alertDiv.innerHTML = 
                    '<div class="flex flex-col md:flex-row items-start gap-md text-left w-full p-1">' +
                        '<span class="material-symbols-outlined text-error text-3xl shrink-0">warning</span>' +
                        '<div class="space-y-sm flex-1">' +
                            '<h3 class="font-label-md text-label-md text-error font-bold uppercase tracking-wider">Quality Mode Unavailable</h3>' +
                            '<p class="font-body-sm text-body-sm text-on-surface-variant leading-relaxed">' +
                                'Your browser does not support native <strong>Opus WebCodecs (AudioDecoder)</strong> decoding under insecure connections. ' +
                                'This happens because you are accessing this app over standard HTTP (local IP address <code>' + window.location.hostname + '</code>) rather than a secure context (HTTPS or localhost).' +
                            '</p>' +
                            '<div class="p-sm rounded bg-surface-container-high dark:bg-surface-container-highest border border-outline-variant/30">' +
                                '<p class="font-body-sm text-body-sm font-semibold text-primary dark:text-primary-fixed-dim">' +
                                    '💡 Quick Solution:<br>' +
                                    'On the transmitting phone, change the transmission quality to "Balanced" or "Low Latency". ' +
                                    'These modes use standard, widely compatible audio formats that work instantly on any browser, even without HTTPS!' +
                                '</p>' +
                            '</div>' +
                        '</div>' +
                    '</div>';
                
                // Refactor button styles to indicate action is blocked
                connectBtn.classList.replace('bg-primary', 'bg-error');
                connectBtn.classList.replace('dark:bg-primary-container', 'dark:bg-error/30');
                btnText.textContent = 'Unsupported / Change Mode';
                btnIcon.textContent = 'warning';
                
                // Prevent connection clicks
                window.handleConnect = () => {
                    alert("Notice: Your browser cannot decode Opus over insecure HTTP. Please change the audio mode on the transmitting device to 'Balanced' or 'Low Latency', then refresh this page.");
                };
            } else {
                alertDiv.classList.add('border-primary/20', 'bg-primary-container/10');
                
                let title = "High Fidelity Streaming";
                let desc = "Streaming audio natively over ultra-compatible formats.";
                if (ACTIVE_MODE === "quality") {
                    title = "High-Fidelity Opus Active";
                    desc = "Streaming audio compressed via standard Opus format with high-fidelity sound quality.";
                } else if (ACTIVE_MODE === "balanced") {
                    title = "Balanced Latency PCM Active";
                    desc = "Streaming audio over high-speed PCM with optimal noise/jitter reduction.";
                } else if (ACTIVE_MODE === "ultrafast") {
                    title = "Ultrafast Low-Latency Active";
                    desc = "Streaming raw PCM directly with minimal buffering to achieve sub-5ms delay.";
                }

                alertDiv.innerHTML = 
                    '<div class="flex items-center gap-md text-left w-full">' +
                        '<span class="material-symbols-outlined text-primary text-3xl">info</span>' +
                        '<div class="space-y-xs flex-1">' +
                            '<h3 class="font-label-md text-label-md text-primary font-bold uppercase tracking-wider">' + title + '</h3>' +
                            '<p class="font-body-sm text-body-sm text-on-surface-variant">' +
                                desc +
                            '</p>' +
                        '</div>' +
                    '</div>';
            }
        });
    </script>
</body>
</html>
"""
    }
}
