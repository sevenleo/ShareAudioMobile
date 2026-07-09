package com.sevenleo.shareaudiomobile

import android.content.ClipboardManager
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.sevenleo.shareaudiomobile.ui.theme.MyApplicationTheme
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private val projectionManager by lazy {
        getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    }

    private val startMediaProjection = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            val intent = Intent(this, AudioStreamingService::class.java).apply {
                action = AudioStreamingService.ACTION_START
                putExtra(AudioStreamingService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(AudioStreamingService.EXTRA_RESULT_DATA, result.data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } else {
            Toast.makeText(this, "Screen capture permission is required to capture system audio.", Toast.LENGTH_LONG).show()
        }
    }

    private val requestPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val recordAudioGranted = permissions[android.Manifest.permission.RECORD_AUDIO] ?: false
        if (recordAudioGranted) {
            launchMediaProjection()
        } else {
            Toast.makeText(this, "Audio recording permission is required to capture system audio.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            var darkThemeState by remember { mutableStateOf(false) }
            val systemTheme = isSystemInDarkTheme()
            val isDarkTheme = remember(darkThemeState) { darkThemeState }

            val configuration = LocalConfiguration.current
            val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

            MyApplicationTheme(darkTheme = isDarkTheme) {
                var currentTab by remember { mutableStateOf("transmitter") }

                if (isLandscape) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            header = {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(vertical = 16.dp)
                                ) {
                                    LogoIcon(
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "SAL",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        ) {
                            Spacer(modifier = Modifier.weight(1f))
                            NavigationRailItem(
                                selected = currentTab == "transmitter",
                                onClick = { currentTab = "transmitter" },
                                label = { Text("Transmitter") },
                                icon = {
                                    Icon(
                                        imageVector = if (currentTab == "transmitter") Icons.Default.Sensors else Icons.Outlined.Sensors,
                                        contentDescription = "Transmitter icon"
                                    )
                                },
                                modifier = Modifier.tvFocusable(shape = RoundedCornerShape(16.dp), borderWidth = 2.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            NavigationRailItem(
                                selected = currentTab == "receiver",
                                onClick = { currentTab = "receiver" },
                                label = { Text("Receiver") },
                                icon = {
                                    Icon(
                                        imageVector = if (currentTab == "receiver") Icons.Default.Hearing else Icons.Outlined.Hearing,
                                        contentDescription = "Receiver icon"
                                    )
                                },
                                modifier = Modifier.tvFocusable(shape = RoundedCornerShape(16.dp), borderWidth = 2.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            NavigationRailItem(
                                selected = currentTab == "settings",
                                onClick = { currentTab = "settings" },
                                label = { Text("Settings") },
                                icon = {
                                    Icon(
                                        imageVector = if (currentTab == "settings") Icons.Default.Settings else Icons.Outlined.Settings,
                                        contentDescription = "Settings icon"
                                    )
                                },
                                modifier = Modifier.tvFocusable(shape = RoundedCornerShape(16.dp), borderWidth = 2.dp)
                            )
                            Spacer(modifier = Modifier.weight(1f))

                            IconButton(
                                onClick = { darkThemeState = !darkThemeState },
                                modifier = Modifier
                                    .padding(bottom = 16.dp)
                                    .tvFocusable(shape = CircleShape, borderWidth = 2.dp)
                            ) {
                                Icon(
                                    imageVector = if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                                    contentDescription = "Toggle theme",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .weight(1f)
                                .windowInsetsPadding(WindowInsets.safeContent)
                        ) {
                            AnimatedContent(
                                targetState = currentTab,
                                transitionSpec = {
                                    fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(220))
                                },
                                label = "TabTransition"
                            ) { tab ->
                                when (tab) {
                                    "transmitter" -> {
                                        TransmitterScreen(
                                            onStartStreaming = { checkPermissionsAndStart() },
                                            onStopStreaming = { stopStreamingService() }
                                        )
                                    }
                                    "receiver" -> {
                                        ReceiverScreen()
                                    }
                                    "settings" -> {
                                        SettingsScreen()
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        topBar = {
                            Header(
                                isDark = isDarkTheme,
                                onThemeToggle = { darkThemeState = !darkThemeState }
                            )
                        },
                        bottomBar = {
                            BottomNavBar(
                                currentTab = currentTab,
                                onTabSelected = { currentTab = it }
                            )
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            AnimatedContent(
                                targetState = currentTab,
                                transitionSpec = {
                                    fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(220))
                                },
                                label = "TabTransition"
                            ) { tab ->
                                when (tab) {
                                    "transmitter" -> {
                                        TransmitterScreen(
                                            onStartStreaming = { checkPermissionsAndStart() },
                                            onStopStreaming = { stopStreamingService() }
                                        )
                                    }
                                    "receiver" -> {
                                        ReceiverScreen()
                                    }
                                    "settings" -> {
                                        SettingsScreen()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun checkPermissionsAndStart() {
        val permissionsNeeded = mutableListOf(android.Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionsNeeded.add(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        requestPermissionsLauncher.launch(permissionsNeeded.toTypedArray())
    }

    private fun launchMediaProjection() {
        startMediaProjection.launch(projectionManager.createScreenCaptureIntent())
    }

    private fun stopStreamingService() {
        val intent = Intent(this, AudioStreamingService::class.java).apply {
            action = AudioStreamingService.ACTION_STOP
        }
        startService(intent)
    }
}

// Generate ZXing QR Code bitmap
fun generateQrCodeBitmap(text: String, size: Int): android.graphics.Bitmap? {
    return try {
        val writer = QRCodeWriter()
        val bitMatrix = writer.encode(text, BarcodeFormat.QR_CODE, size, size)
        val width = bitMatrix.width
        val height = bitMatrix.height
        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        for (x in 0 until width) {
            for (y in 0 until height) {
                bitmap.setPixel(
                    x, y,
                    if (bitMatrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
                )
            }
        }
        bitmap
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}

@Composable
fun LogoIcon(
    modifier: Modifier = Modifier,
    color: Color? = null
) {
    Canvas(modifier = modifier) {
        val scaleX = size.width / 24.0f
        val scaleY = size.height / 24.0f
        
        val brush = if (color != null) {
            androidx.compose.ui.graphics.SolidColor(color)
        } else {
            val startOffset = androidx.compose.ui.geometry.Offset(12.0f * scaleX, 24.0f * scaleY)
            val endOffset = androidx.compose.ui.geometry.Offset(12.0f * scaleX, 0.0f * scaleY)
            Brush.linearGradient(
                colors = listOf(Color(0xFF00A8FF), Color(0xFF2EF598)),
                start = startOffset,
                end = endOffset
            )
        }
        
        val strokeWidthPx = 1.8f * scaleX
        
        val bars = listOf(
            3.0f to (11.0f..13.0f),
            6.0f to (10.0f..14.0f),
            9.0f to (11.0f..13.0f),
            12.0f to (9.0f..15.0f),
            15.0f to (6.0f..18.0f),
            18.0f to (10.0f..14.0f),
            21.0f to (11.0f..13.0f)
        )
        
        for (bar in bars) {
            val x = bar.first
            val yRange = bar.second
            drawLine(
                brush = brush,
                start = androidx.compose.ui.geometry.Offset(x * scaleX, yRange.start * scaleY),
                end = androidx.compose.ui.geometry.Offset(x * scaleX, yRange.endInclusive * scaleY),
                strokeWidth = strokeWidthPx,
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        }
    }
}

@Composable
fun Header(
    isDark: Boolean,
    onThemeToggle: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.shadow(1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(64.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "ShareAudioMobile",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                )
            }

            IconButton(
                onClick = onThemeToggle,
                modifier = Modifier
                    .testTag("theme_toggle")
                    .tvFocusable(shape = CircleShape, borderWidth = 2.dp, borderColor = Color(0xFF52B3FF))
            ) {
                Icon(
                    imageVector = if (isDark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                    contentDescription = "Toggle theme icon"
                )
            }
        }
    }
}

@Composable
fun TransmitterScreen(
    onStartStreaming: () -> Unit,
    onStopStreaming: () -> Unit
) {
    val serviceState by AudioStreamingService.serviceState.collectAsState()
    val connectedClients by AudioStreamingService.connectedClientsCount.collectAsState()

    val context = LocalContext.current
    var isQrZoomed by remember { mutableStateOf(false) }

    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    if (isLandscape) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Left column (Status + Start Button)
            Column(
                modifier = Modifier
                    .weight(1.1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                StatusCard(serviceState, connectedClients)

                val isDark = isSystemInDarkTheme()
                val isRunning = serviceState is AudioStreamingService.Companion.State.Streaming
                val isStarting = serviceState is AudioStreamingService.Companion.State.Starting

                val buttonBrush = if (isRunning) {
                    if (isDark) {
                        Brush.linearGradient(colors = listOf(Color(0xFF27272A), Color(0xFF18181B)))
                    } else {
                        Brush.linearGradient(colors = listOf(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.errorContainer))
                    }
                } else {
                    if (isDark) {
                        Brush.linearGradient(colors = listOf(Color(0xFF52B3FF), Color(0xFF007BFF)))
                    } else {
                        Brush.linearGradient(colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary))
                    }
                }

                Button(
                    onClick = {
                        if (isRunning) {
                            onStopStreaming()
                        } else if (!isStarting) {
                            onStartStreaming()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                    contentPadding = PaddingValues(),
                    shape = RoundedCornerShape(9999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .clip(RoundedCornerShape(9999.dp))
                        .border(
                            width = 1.dp,
                            color = if (isDark) Color.Transparent else if (isRunning) MaterialTheme.colorScheme.error.copy(alpha = 0.3f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                            shape = RoundedCornerShape(9999.dp)
                        )
                        .testTag("stream_toggle_button")
                        .tvFocusable(shape = RoundedCornerShape(9999.dp), borderWidth = 3.dp, borderColor = Color(0xFF52B3FF))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(buttonBrush)
                            .padding(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val iconColor = if (isDark) {
                            if (isRunning) Color(0xFFE4E4E7) else Color(0xFF000000)
                        } else {
                            if (isRunning) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimary
                        }
                        LogoIcon(color = iconColor, modifier = Modifier.size(32.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = if (isRunning) "Stop Streaming" else if (isStarting) "Starting..." else "Start Streaming",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = iconColor
                            )
                        )
                    }
                }
            }

            // Right column (Info + QR Code)
            Column(
                modifier = Modifier
                    .weight(0.9f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (serviceState is AudioStreamingService.Companion.State.Streaming) {
                    val state = serviceState as AudioStreamingService.Companion.State.Streaming
                    InfoTile(
                        title = "IP ADDRESS",
                        value = state.ipAddress,
                        icon = Icons.Default.Router,
                        onCopy = { copyToClipboard(context, "IP Address", state.ipAddress) }
                    )
                    InfoTile(
                        title = "STREAM URL",
                        value = state.url,
                        icon = Icons.Default.Link,
                        onCopy = { copyToClipboard(context, "Stream URL", state.url) },
                        onShare = { shareText(context, "Connect to Android Audio Stream", state.url) }
                    )
                    QrCodeCard(
                        url = state.url,
                        onZoomClick = { isQrZoomed = true }
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Ready icon",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = "Transmitter Ready",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Configure parameters in Settings and click Start Streaming to begin broadcasting your device audio to the local network.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Status Card
            item {
                StatusCard(serviceState, connectedClients)
            }

            // Action Streaming Button
            item {
                val isDark = isSystemInDarkTheme()
                val isRunning = serviceState is AudioStreamingService.Companion.State.Streaming
                val isStarting = serviceState is AudioStreamingService.Companion.State.Starting

                val buttonBrush = if (isRunning) {
                    if (isDark) {
                        // Monochrome neutral Stop button for dark theme
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF27272A),
                                Color(0xFF18181B)
                            )
                        )
                    } else {
                        Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.error,
                                MaterialTheme.colorScheme.errorContainer
                            )
                        )
                    }
                } else {
                    if (isDark) {
                        // Start Streaming button in beautiful electric light blue for dark theme
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF52B3FF), // Gorgeous Vivid Light Blue
                                Color(0xFF007BFF)  // Premium Depth Blue
                            )
                        )
                    } else {
                        Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.tertiary
                            )
                        )
                    }
                }

                Button(
                    onClick = {
                        if (isRunning) {
                            onStopStreaming()
                        } else if (!isStarting) {
                            onStartStreaming()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                    contentPadding = PaddingValues(),
                    shape = RoundedCornerShape(9999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .clip(RoundedCornerShape(9999.dp))
                        .border(
                            width = 1.dp,
                            color = if (isDark) {
                                Color.Transparent
                            } else if (isRunning) {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.3f)
                            } else {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                            },
                            shape = RoundedCornerShape(9999.dp)
                        )
                        .testTag("stream_toggle_button")
                        .tvFocusable(shape = RoundedCornerShape(9999.dp), borderWidth = 3.dp, borderColor = Color(0xFF52B3FF))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(buttonBrush)
                            .padding(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val iconColor = if (isDark) {
                            if (isRunning) Color(0xFFE4E4E7) else Color(0xFF000000)
                        } else {
                            if (isRunning) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimary
                        }
                        LogoIcon(
                            color = iconColor,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = if (isRunning) "Stop Streaming" else if (isStarting) "Starting..." else "Start Streaming",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) {
                                    if (isRunning) Color(0xFFE4E4E7) else Color(0xFF000000)
                                } else {
                                    if (isRunning) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimary
                                }
                            )
                        )
                    }
                }
            }

            // Network Cards Block
            if (serviceState is AudioStreamingService.Companion.State.Streaming) {
                val state = serviceState as AudioStreamingService.Companion.State.Streaming

                item {
                    InfoTile(
                        title = "IP ADDRESS",
                        value = state.ipAddress,
                        icon = Icons.Default.Router,
                        onCopy = {
                            copyToClipboard(context, "IP Address", state.ipAddress)
                        }
                    )
                }

                item {
                    InfoTile(
                        title = "STREAM URL",
                        value = state.url,
                        icon = Icons.Default.Link,
                        onCopy = {
                            copyToClipboard(context, "Stream URL", state.url)
                        },
                        onShare = {
                            shareText(context, "Connect to Android Audio Stream", state.url)
                        }
                    )
                }

                // QR Code Section
                item {
                    QrCodeCard(
                        url = state.url,
                        onZoomClick = { isQrZoomed = true }
                    )
                }
            }

            // Footer Section
            item {
                Spacer(modifier = Modifier.height(24.dp))
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(bottom = 32.dp)
                ) {
                    Text(
                        text = "© 2024 ShareAudioMobile • Open Source",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(
                            text = "Privacy",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { }
                        )
                        Text(
                            text = "Help",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { }
                        )
                    }
                }
            }
        }
    }

    if (isQrZoomed && serviceState is AudioStreamingService.Companion.State.Streaming) {
        val state = serviceState as AudioStreamingService.Companion.State.Streaming
        Dialog(onDismissRequest = { isQrZoomed = false }) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier
                    .padding(16.dp)
                    .widthIn(max = 320.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = "Scan to Connect",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    val bitmap = remember(state.url) { generateQrCodeBitmap(state.url, 512) }
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "Zoomed QR Code",
                            modifier = Modifier
                                .size(240.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                        )
                    }
                    Button(
                        onClick = { isQrZoomed = false },
                        shape = RoundedCornerShape(9999.dp)
                    ) {
                        Text("Close")
                    }
                }
            }
        }
    }
}

@Composable
fun StatusCard(
    state: AudioStreamingService.Companion.State,
    clientsCount: Int
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val alphaPulse by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val scalePulse by infiniteTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = EaseInOutQuad),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f),
                shape = RoundedCornerShape(24.dp)
            )
            .shadow(
                elevation = 2.dp,
                shape = RoundedCornerShape(24.dp)
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(72.dp)
            ) {
                when (state) {
                    is AudioStreamingService.Companion.State.Streaming -> {
                        // Glowing animated ring
                        val primaryColor = MaterialTheme.colorScheme.primary
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                color = primaryColor.copy(alpha = alphaPulse * 0.15f),
                                radius = size.minDimension / 2f * scalePulse
                            )
                            drawCircle(
                                color = primaryColor.copy(alpha = 0.1f),
                                radius = size.minDimension / 2.5f
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .background(primaryColor, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Active status",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    is AudioStreamingService.Companion.State.Starting -> {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        )
                    }
                    is AudioStreamingService.Companion.State.Error -> {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .background(MaterialTheme.colorScheme.errorContainer, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = "Error status",
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.15f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Ready status",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                }
            }

            val titleText = when (state) {
                is AudioStreamingService.Companion.State.Streaming -> "Streaming Active"
                is AudioStreamingService.Companion.State.Starting -> "System Initializing"
                is AudioStreamingService.Companion.State.Error -> "System Error"
                else -> "System Ready"
            }

            val bodyText = when (state) {
                is AudioStreamingService.Companion.State.Streaming -> "High-fidelity PCM engine transmitting system audio continuously with ultra-low latency."
                is AudioStreamingService.Companion.State.Starting -> "Preparing playback capture token and starting background transmitter."
                is AudioStreamingService.Companion.State.Error -> state.message
                else -> "High-fidelity audio engine initialized and awaiting transmission."
            }

            Text(
                text = titleText,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )

            Text(
                text = bodyText,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (state is AudioStreamingService.Companion.State.Streaming) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.3f))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(MaterialTheme.colorScheme.secondary, CircleShape)
                    )
                    Text(
                        text = "Clients Connected: $clientsCount",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }
    }
}

@Composable
fun InfoTile(
    title: String,
    value: String,
    icon: ImageVector,
    onCopy: () -> Unit,
    onShare: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                shape = RoundedCornerShape(20.dp)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(MaterialTheme.colorScheme.surface, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = "Info icon",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.outline
                    )
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier.tvFocusable(shape = CircleShape, borderWidth = 2.dp, borderColor = Color(0xFF52B3FF))
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy text",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                if (onShare != null) {
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier.tvFocusable(shape = CircleShape, borderWidth = 2.dp, borderColor = Color(0xFF52B3FF))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Share text",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun QrCodeCard(
    url: String,
    onZoomClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                shape = RoundedCornerShape(24.dp)
            )
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(160.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White)
                    .clickable { onZoomClick() }
                    .tvFocusable(shape = RoundedCornerShape(12.dp), borderWidth = 3.dp, borderColor = Color(0xFF52B3FF))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                val bitmap = remember(url) { generateQrCodeBitmap(url, 320) }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "QR Code to connect",
                        modifier = Modifier.size(140.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.02f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ZoomIn,
                        contentDescription = "Zoom QR Code",
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                        modifier = Modifier
                            .size(36.dp)
                            .background(Color.White.copy(alpha = 0.9f), CircleShape)
                            .padding(6.dp)
                    )
                }
            }

            Text(
                text = "Scan this code with any device on the same Wi-Fi to listen.",
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.widthIn(max = 240.dp)
            )
        }
    }
}

data class AudioModeOption(
    val id: String,
    val title: String,
    val description: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
)

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val sharedPreferences = remember { context.getSharedPreferences("app_settings", Context.MODE_PRIVATE) }
    
    val initialMode = remember {
        val mode = sharedPreferences.getString("audio_mode", null)
        if (mode != null) {
            mode
        } else {
            val wasUltrafast = sharedPreferences.getBoolean("ultrafast_mode", false)
            val computed = if (wasUltrafast) "ultrafast" else "quality"
            sharedPreferences.edit().putString("audio_mode", computed).apply()
            computed
        }
    }
    
    var selectedMode by remember { mutableStateOf(initialMode) }
    val serviceState by AudioStreamingService.serviceState.collectAsState()

    val options = listOf(
        AudioModeOption(
            id = "quality",
            title = "Quality Mode",
            description = "Maximum quality using high-fidelity Opus audio compression (128kbps). Ideal for music with standard delay (~15ms).",
            icon = Icons.Default.MusicNote
        ),
        AudioModeOption(
            id = "balanced",
            title = "Balanced Mode",
            description = "Perfect balance. Lossless PCM transmission with medium buffer size. Low delay (~10ms) and stable audio.",
            icon = Icons.Default.GraphicEq
        ),
        AudioModeOption(
            id = "ultrafast",
            title = "Ultrafast Mode",
            description = "Absolute minimum delay (~3ms). Direct PCM transmission with micro buffer. May experience minor crackles on unstable Wi-Fi connections.",
            icon = Icons.Default.Speed
        )
    )
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    if (isLandscape) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1.1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Latency & Quality Mode",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(vertical = 4.dp)
                )

                options.forEach { option ->
                    val isSelected = selectedMode == option.id
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        border = androidx.compose.foundation.BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f)
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                selectedMode = option.id
                                sharedPreferences.edit().putString("audio_mode", option.id).apply()
                                sharedPreferences.edit().putBoolean("ultrafast_mode", option.id == "ultrafast").apply()

                                val isRunning = serviceState is AudioStreamingService.Companion.State.Streaming
                                if (isRunning) {
                                    val intent = Intent(context, AudioStreamingService::class.java).apply {
                                        action = AudioStreamingService.ACTION_RESTART_PIPELINE
                                    }
                                    context.startService(intent)
                                }
                            }
                            .testTag("audio_mode_${option.id}")
                            .tvFocusable(shape = RoundedCornerShape(16.dp), borderWidth = 3.dp, borderColor = Color(0xFF52B3FF))
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = option.icon,
                                        contentDescription = option.title,
                                        tint = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.title,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = option.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            RadioButton(
                                selected = isSelected,
                                onClick = null,
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = MaterialTheme.colorScheme.primary,
                                    unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                )
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(0.9f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "System Diagnostics",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(vertical = 4.dp)
                )

                DiagnosticItem(
                    title = "Pipeline Protocol",
                    description = "Custom Binary Framing over TCP/HTTP chunked-alternative.",
                    icon = Icons.Default.Info
                )

                DiagnosticItem(
                    title = "Supported Audio",
                    description = "Unprotected audio (Media players, games, browser output). System DRM prevents capturing protected audio streams.",
                    icon = Icons.Default.LockOpen
                )

                DiagnosticItem(
                    title = "Latency Guide",
                    description = "For best performance, connect to 5GHz Wi-Fi networks and disable background browser downloads.",
                    icon = Icons.Default.NetworkCheck
                )

                DiagnosticItem(
                    title = "Audio Codec Modes",
                    description = "Quality uses Opus compression at 128 kbps. Balanced and Ultrafast use raw PCM at 48,000 Hz, stereo, 16-bit for lower latency.",
                    icon = Icons.Default.MusicNote
                )
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text(
                    text = "Latency & Quality Mode",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }

            options.forEach { option ->
                item {
                    val isSelected = selectedMode == option.id
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        border = androidx.compose.foundation.BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f)
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                selectedMode = option.id
                                sharedPreferences.edit().putString("audio_mode", option.id).apply()
                                sharedPreferences.edit().putBoolean("ultrafast_mode", option.id == "ultrafast").apply()

                                val isRunning = serviceState is AudioStreamingService.Companion.State.Streaming
                                if (isRunning) {
                                    val intent = Intent(context, AudioStreamingService::class.java).apply {
                                        action = AudioStreamingService.ACTION_RESTART_PIPELINE
                                    }
                                    context.startService(intent)
                                }
                            }
                            .testTag("audio_mode_${option.id}")
                            .tvFocusable(shape = RoundedCornerShape(16.dp), borderWidth = 3.dp, borderColor = Color(0xFF52B3FF))
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = option.icon,
                                        contentDescription = option.title,
                                        tint = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.title,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = option.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            RadioButton(
                                selected = isSelected,
                                onClick = null,
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = MaterialTheme.colorScheme.primary,
                                    unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                )
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    text = "System Diagnostics",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }

            item {
                DiagnosticItem(
                    title = "Pipeline Protocol",
                    description = "Custom Binary Framing over TCP/HTTP chunked-alternative.",
                    icon = Icons.Default.Info
                )
            }

            item {
                DiagnosticItem(
                    title = "Supported Audio",
                    description = "Unprotected audio (Media players, games, browser output). System DRM prevents capturing protected audio streams.",
                    icon = Icons.Default.LockOpen
                )
            }

            item {
                DiagnosticItem(
                    title = "Latency Guide",
                    description = "For best performance, connect to 5GHz Wi-Fi networks and disable background browser downloads.",
                    icon = Icons.Default.NetworkCheck
                )
            }

            item {
                DiagnosticItem(
                    title = "Audio Codec Modes",
                    description = "Quality uses Opus compression at 128 kbps. Balanced and Ultrafast use raw PCM at 48,000 Hz, stereo, 16-bit for lower latency.",
                    icon = Icons.Default.MusicNote
                )
            }
        }
    }
}

@Composable
fun DiagnosticItem(
    title: String,
    description: String,
    icon: ImageVector
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                shape = RoundedCornerShape(16.dp)
            )
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = "Info icon",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(24.dp)
                    .padding(top = 2.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun BottomNavBar(
    currentTab: String,
    onTabSelected: (String) -> Unit
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        NavigationBarItem(
            selected = currentTab == "transmitter",
            onClick = { onTabSelected("transmitter") },
            label = { Text("Transmitter") },
            icon = {
                Icon(
                    imageVector = if (currentTab == "transmitter") Icons.Default.Sensors else Icons.Outlined.Sensors,
                    contentDescription = "Transmitter icon"
                )
            },
            modifier = Modifier.tvFocusable(shape = RoundedCornerShape(16.dp), borderWidth = 2.dp)
        )
        NavigationBarItem(
            selected = currentTab == "receiver",
            onClick = { onTabSelected("receiver") },
            label = { Text("Receiver") },
            icon = {
                Icon(
                    imageVector = if (currentTab == "receiver") Icons.Default.Hearing else Icons.Outlined.Hearing,
                    contentDescription = "Receiver icon"
                )
            },
            modifier = Modifier.tvFocusable(shape = RoundedCornerShape(16.dp), borderWidth = 2.dp)
        )
        NavigationBarItem(
            selected = currentTab == "settings",
            onClick = { onTabSelected("settings") },
            label = { Text("Settings") },
            icon = {
                Icon(
                    imageVector = if (currentTab == "settings") Icons.Default.Settings else Icons.Outlined.Settings,
                    contentDescription = "Settings icon"
                )
            },
            modifier = Modifier.tvFocusable(shape = RoundedCornerShape(16.dp), borderWidth = 2.dp)
        )
    }
}

// Helpers
fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText(label, text)
    clipboard.setPrimaryClip(clip)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, "$label copied to clipboard!", Toast.LENGTH_SHORT).show()
    }
}

fun shareText(context: Context, title: String, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "Share Stream Link"))
}

@Composable
fun Modifier.tvFocusable(
    shape: Shape = RoundedCornerShape(12.dp),
    borderWidth: Dp = 3.dp,
    borderColor: Color = Color(0xFF52B3FF)
): Modifier {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.05f else 1.0f,
        animationSpec = tween(durationMillis = 150),
        label = "tv_focus_scale"
    )
    return this
        .onFocusChanged { isFocused = it.isFocused }
        .scale(scale)
        .border(
            width = if (isFocused) borderWidth else 0.dp,
            color = if (isFocused) borderColor else Color.Transparent,
            shape = shape
        )
}

@Composable
fun ReceiverStatusCard(
    state: AudioReceiverService.Companion.State
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val alphaPulse by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val scalePulse by infiniteTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = EaseInOutQuad),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f),
                shape = RoundedCornerShape(24.dp)
            )
            .shadow(
                elevation = 2.dp,
                shape = RoundedCornerShape(24.dp)
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(72.dp)
            ) {
                when (state) {
                    is AudioReceiverService.Companion.State.Connected -> {
                        val activeColor = Color(0xFF2EF598)
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                color = activeColor.copy(alpha = alphaPulse * 0.15f),
                                radius = size.minDimension / 2f * scalePulse
                            )
                            drawCircle(
                                color = activeColor.copy(alpha = 0.1f),
                                radius = size.minDimension / 2.5f
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .background(activeColor, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Hearing,
                                contentDescription = "Receiver connected",
                                tint = Color(0xFF121212),
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    is AudioReceiverService.Companion.State.Connecting -> {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        )
                    }
                    is AudioReceiverService.Companion.State.Error -> {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .background(MaterialTheme.colorScheme.errorContainer, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = "Receiver error",
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.HearingDisabled,
                                contentDescription = "Receiver stopped",
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                }
            }

            val titleText = when (state) {
                is AudioReceiverService.Companion.State.Connected -> "Connected & Listening"
                is AudioReceiverService.Companion.State.Connecting -> "Connecting..."
                is AudioReceiverService.Companion.State.Error -> "Connection Failed"
                else -> "Receiver Disconnected"
            }

            val subtitleText = when (state) {
                is AudioReceiverService.Companion.State.Connected -> "Address: ${state.ipAddress}\nCodec: ${state.codec.uppercase()}"
                is AudioReceiverService.Companion.State.Connecting -> "Negotiating headers and buffers with the LAN transmitter..."
                is AudioReceiverService.Companion.State.Error -> state.message
                else -> "Enter the transmitter IP address to start real-time audio playback."
            }

            Text(
                text = titleText,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                textAlign = TextAlign.Center
            )

            Text(
                text = subtitleText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

private fun isLocalIpAddress(ipAddress: String): Boolean {
    val trimmed = ipAddress.trim().lowercase()
    if (trimmed == "127.0.0.1" || trimmed == "localhost" || trimmed == "::1") {
        return true
    }
    try {
        val interfaces = java.net.NetworkInterface.getNetworkInterfaces()
        if (interfaces != null) {
            for (intf in java.util.Collections.list(interfaces)) {
                val addrs = java.util.Collections.list(intf.inetAddresses)
                for (addr in addrs) {
                    val sAddr = addr.hostAddress ?: continue
                    val cleanAddr = sAddr.split("%").firstOrNull() ?: sAddr
                    if (cleanAddr.lowercase() == trimmed) {
                        return true
                    }
                }
            }
        }
    } catch (e: Exception) {
        // Fallback or ignore
    }
    return false
}

@Composable
fun ReceiverScreen() {
    val context = LocalContext.current
    val receiverState by AudioReceiverService.receiverState.collectAsState()
    val isRunning = receiverState is AudioReceiverService.Companion.State.Connected ||
            receiverState is AudioReceiverService.Companion.State.Connecting

    val prefs = remember { context.getSharedPreferences("receiver_prefs", Context.MODE_PRIVATE) }
    var ipAddressInput by remember { mutableStateOf<String>(prefs.getString("last_ip", "") ?: "") }

    var recentIps by remember {
        mutableStateOf<List<String>>(
            (prefs.getStringSet("recent_ips", null) ?: emptySet()).toList().sorted()
        )
    }

    fun saveRecentIp(ip: String) {
        if (ip.isBlank()) return
        val currentSet = prefs.getStringSet("recent_ips", null)?.toMutableSet() ?: mutableSetOf()
        currentSet.add(ip)
        prefs.edit()
            .putStringSet("recent_ips", currentSet)
            .putString("last_ip", ip)
            .apply()
        recentIps = currentSet.toList().sorted()
    }

    fun clearRecentIps() {
        prefs.edit().remove("recent_ips").apply()
        recentIps = emptyList()
    }

    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    if (isLandscape) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Left Column: Status Card
            Column(
                modifier = Modifier
                    .weight(1.1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ReceiverStatusCard(receiverState)
            }

            // Right Column: Connection Setup & Recent Devices & Tips
            Column(
                modifier = Modifier
                    .weight(0.9f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(24.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(
                            text = "Connection Setup",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        OutlinedTextField(
                            value = ipAddressInput,
                            onValueChange = { ipAddressInput = it },
                            label = { Text("Transmitter IP Address") },
                            placeholder = { Text("e.g., 192.168.1.15") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusable(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, borderColor = Color(0xFF52B3FF)),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Wifi,
                                    contentDescription = "WiFi Icon"
                                )
                            },
                            trailingIcon = {
                                if (ipAddressInput.isNotEmpty() && !isRunning) {
                                    IconButton(
                                        onClick = { ipAddressInput = "" },
                                        modifier = Modifier.tvFocusable(shape = CircleShape, borderWidth = 2.dp)
                                    ) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear text")
                                    }
                                }
                            },
                            enabled = !isRunning
                        )

                        val isDark = isSystemInDarkTheme()
                        val buttonBrush = if (isRunning) {
                            if (isDark) {
                                Brush.linearGradient(colors = listOf(Color(0xFF27272A), Color(0xFF18181B)))
                            } else {
                                Brush.linearGradient(colors = listOf(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.errorContainer))
                            }
                        } else {
                            if (isDark) {
                                Brush.linearGradient(colors = listOf(Color(0xFF52B3FF), Color(0xFF007BFF)))
                            } else {
                                Brush.linearGradient(colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary))
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .shadow(4.dp, RoundedCornerShape(16.dp))
                                .background(buttonBrush, RoundedCornerShape(16.dp))
                                .clickable {
                                    if (isRunning) {
                                        val intent = Intent(context, AudioReceiverService::class.java).apply {
                                            action = AudioReceiverService.ACTION_STOP
                                        }
                                        context.startService(intent)
                                    } else {
                                        if (ipAddressInput.isBlank()) {
                                            Toast.makeText(context, "Please enter a valid IP address", Toast.LENGTH_SHORT).show()
                                        } else {
                                            val trimmedIp = ipAddressInput.trim()
                                            if (isLocalIpAddress(trimmedIp)) {
                                                Toast.makeText(
                                                    context,
                                                    "Cannot connect to yourself! Please connect to another device on the network.",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            } else {
                                                saveRecentIp(trimmedIp)
                                                val intent = Intent(context, AudioReceiverService::class.java).apply {
                                                    action = AudioReceiverService.ACTION_START
                                                    putExtra(AudioReceiverService.EXTRA_IP, trimmedIp)
                                                }
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                                    context.startForegroundService(intent)
                                                } else {
                                                    context.startService(intent)
                                                }
                                            }
                                        }
                                    }
                                }
                                .tvFocusable(shape = RoundedCornerShape(16.dp), borderWidth = 3.dp, borderColor = Color(0xFF52B3FF)),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val buttonIconColor = if (isRunning) {
                                    if (isDark) Color(0xFFE4E4E7) else MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    if (isDark) Color(0xFF121212) else MaterialTheme.colorScheme.onPrimary
                                }
                                LogoIcon(
                                    color = buttonIconColor,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = if (isRunning) "Disconnect" else "Connect & Listen",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = buttonIconColor
                                )
                            }
                        }
                    }
                }

                if (recentIps.isNotEmpty() && !isRunning) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(24.dp)
                            )
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Recent Devices",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                TextButton(
                                    onClick = { clearRecentIps() },
                                    modifier = Modifier.tvFocusable(shape = RoundedCornerShape(8.dp), borderWidth = 2.dp)
                                ) {
                                    Text("Clear", color = MaterialTheme.colorScheme.error)
                                }
                            }

                            recentIps.forEach { ip ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { ipAddressInput = ip }
                                        .tvFocusable(shape = RoundedCornerShape(12.dp), borderWidth = 3.dp, borderColor = Color(0xFF52B3FF))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.History,
                                                contentDescription = "History icon",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = ip,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Default.ArrowForward,
                                            contentDescription = "Select IP icon",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(24.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Connectivity Tips",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Default.Wifi,
                                contentDescription = "Wifi Tip",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Both devices must be connected to the same local Wi-Fi network (LAN) for streaming to work.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayCircle,
                                contentDescription = "Native Audio Tip",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Unlike listening in a web browser, this native receiver runs in the background and won't be paused or killed when the screen turns off.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Status Card
            item {
                ReceiverStatusCard(receiverState)
            }

            // Action / Config Card
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(24.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(
                            text = "Connection Setup",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        OutlinedTextField(
                            value = ipAddressInput,
                            onValueChange = { ipAddressInput = it },
                            label = { Text("Transmitter IP Address") },
                            placeholder = { Text("e.g., 192.168.1.15") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusable(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, borderColor = Color(0xFF52B3FF)),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Wifi,
                                    contentDescription = "WiFi Icon"
                                )
                            },
                            trailingIcon = {
                                if (ipAddressInput.isNotEmpty() && !isRunning) {
                                    IconButton(
                                        onClick = { ipAddressInput = "" },
                                        modifier = Modifier.tvFocusable(shape = CircleShape, borderWidth = 2.dp)
                                    ) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear text")
                                    }
                                }
                            },
                            enabled = !isRunning
                        )

                        val isDark = isSystemInDarkTheme()
                        val buttonBrush = if (isRunning) {
                            if (isDark) {
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF27272A), Color(0xFF18181B))
                                )
                            } else {
                                Brush.linearGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.error,
                                        MaterialTheme.colorScheme.errorContainer
                                    )
                                )
                            }
                        } else {
                            if (isDark) {
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF52B3FF), Color(0xFF007BFF))
                                )
                            } else {
                                Brush.linearGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.tertiary
                                    )
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .shadow(4.dp, RoundedCornerShape(16.dp))
                                .background(buttonBrush, RoundedCornerShape(16.dp))
                                .clickable {
                                    if (isRunning) {
                                        val intent = Intent(context, AudioReceiverService::class.java).apply {
                                            action = AudioReceiverService.ACTION_STOP
                                        }
                                        context.startService(intent)
                                    } else {
                                        if (ipAddressInput.isBlank()) {
                                            Toast.makeText(context, "Please enter a valid IP address", Toast.LENGTH_SHORT).show()
                                        } else {
                                            val trimmedIp = ipAddressInput.trim()
                                            if (isLocalIpAddress(trimmedIp)) {
                                                Toast.makeText(
                                                    context,
                                                    "Cannot connect to yourself! Please connect to another device on the network.",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            } else {
                                                saveRecentIp(trimmedIp)
                                                val intent = Intent(context, AudioReceiverService::class.java).apply {
                                                    action = AudioReceiverService.ACTION_START
                                                    putExtra(AudioReceiverService.EXTRA_IP, trimmedIp)
                                                }
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                                    context.startForegroundService(intent)
                                                } else {
                                                    context.startService(intent)
                                                }
                                            }
                                        }
                                    }
                                }
                                .tvFocusable(shape = RoundedCornerShape(16.dp), borderWidth = 3.dp, borderColor = Color(0xFF52B3FF)),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val buttonIconColor = if (isRunning) {
                                    if (isDark) Color(0xFFE4E4E7) else MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    if (isDark) Color(0xFF121212) else MaterialTheme.colorScheme.onPrimary
                                }
                                LogoIcon(
                                    color = buttonIconColor,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = if (isRunning) "Disconnect" else "Connect & Listen",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = buttonIconColor
                                )
                            }
                        }
                    }
                }
            }

            // Recent IPs List
            if (recentIps.isNotEmpty() && !isRunning) {
                item {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(24.dp)
                            )
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Recent Devices",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                TextButton(
                                    onClick = { clearRecentIps() },
                                    modifier = Modifier.tvFocusable(shape = RoundedCornerShape(8.dp), borderWidth = 2.dp)
                                ) {
                                    Text("Clear", color = MaterialTheme.colorScheme.error)
                                }
                            }

                            recentIps.forEach { ip ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { ipAddressInput = ip }
                                        .tvFocusable(shape = RoundedCornerShape(12.dp), borderWidth = 3.dp, borderColor = Color(0xFF52B3FF))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.History,
                                                contentDescription = "History icon",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = ip,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Default.ArrowForward,
                                            contentDescription = "Select IP icon",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Troubleshooting / Info Card
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(24.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Connectivity Tips",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Default.Wifi,
                                contentDescription = "Wifi Tip",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Both devices must be connected to the same local Wi-Fi network (LAN) for streaming to work.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayCircle,
                                contentDescription = "Native Audio Tip",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Unlike listening in a web browser, this native receiver runs in the background and won't be paused or killed when the screen turns off.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}


@Preview(showBackground = true)
@Composable
fun DefaultPreview() {
    MyApplicationTheme {
        TransmitterScreen(onStartStreaming = {}, onStopStreaming = {})
    }
}
