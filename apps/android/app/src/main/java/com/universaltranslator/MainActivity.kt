package com.universaltranslator

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.CompositionLocal
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Spacer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.universaltranslator.di.AppContainer
import com.universaltranslator.audio.AudioCaptureManager
import com.universaltranslator.audio.AudioCaptureService
import com.universaltranslator.audio.MediaProjectionService
import com.universaltranslator.data.SessionRepository
import com.universaltranslator.overlay.OverlayManager
import com.universaltranslator.overlay.SubtitleOverlayService
import com.universaltranslator.preferences.UserPreferences
import com.universaltranslator.websocket.WebSocketClient
import com.universaltranslator.websocket.WebSocketClient.ConnectionState
import com.universaltranslator.websocket.ServerMessage
import com.universaltranslator.websocket.ServerMessage.SubtitleUpdate
import com.universaltranslator.websocket.ServerMessage.SessionReady
import kotlin.OptIn
import com.universaltranslator.websocket.ServerMessage.SessionReplay
import com.universaltranslator.websocket.ServerMessage.SessionError
import com.universaltranslator.websocket.ServerMessage.LanguageDetected
import com.universaltranslator.ui.theme.UniversalTranslatorTheme
import com.universaltranslator.core.VersionUpdateChecker
import com.universaltranslator.core.VersionInfo
import com.universaltranslator.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
class MainActivity : ComponentActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var appContainer: AppContainer
    private lateinit var audioCaptureManager: AudioCaptureManager
    private lateinit var webSocketClient: WebSocketClient
    private lateinit var overlayManager: OverlayManager
    private lateinit var sessionRepository: SessionRepository
    private lateinit var userPreferences: UserPreferences

    // Version update checking
    private var versionUpdateChecker: VersionUpdateChecker? = null
    private var currentVersionInfo: VersionInfo? = null

    // Version update dialog state
    private var showVersionUpdateDialog by mutableStateOf(false)
    private var pendingUpdateVersion: VersionInfo? = null
    private var isForcedUpdate by mutableStateOf(false)

    // Permission request codes
    private val REQUEST_CODE_OVERLAY = 1001
    private val REQUEST_CODE_MEDIA_PROJECTION = 1002
    private val REQUEST_CODE_BATTERY_OPTIMIZATION = 1003

    // Permission launchers
    private val requestAudioPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            // Audio permission granted, now request media projection
            requestMediaProjection()
        } else {
            updatePermissionState(PermissionState.Audio, false)
        }
    }

    private val requestOverlayPermission = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            AndroidSettings.canDrawOverlays(this)
        } else {
            true
        }
        updatePermissionState(PermissionState.Overlay, granted)
        if (granted) {
            // Start overlay service
            startOverlayService()
        }
    }

    private val requestMediaProjectionPermission = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            // Start MediaProjection service with the result
            val intent = Intent(this, MediaProjectionService::class.java).apply {
                action = MediaProjectionService.ACTION_START
                putExtra(MediaProjectionService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(MediaProjectionService.EXTRA_RESULT_DATA, result.data)
            }
            startForegroundService(intent)

            // Now start audio capture service
            startAudioCaptureService()
        } else {
            updatePermissionState(PermissionState.MediaProjection, false)
        }
    }

    // Battery optimization launcher
    private val requestBatteryOptimization = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { _ ->
        updateBatteryOptimizationState()
    }

    // UI State
    private var connectionState: WebSocketClient.ConnectionState = WebSocketClient.ConnectionState.Disconnected
    private var isCapturing by mutableStateOf(false)
    private var isPaused by mutableStateOf(false)
    private var sessionId by mutableStateOf<String?>(null)
    private var lastError by mutableStateOf<String?>(null)
    private var subtitleText by mutableStateOf("")
    private var translatedText by mutableStateOf("")

    // Permission states
    private var audioPermissionGranted by mutableStateOf(false)
    private var mediaProjectionPermissionGranted by mutableStateOf(false)
    private var overlayPermissionGranted by mutableStateOf(false)
    private var batteryOptimizationDisabled by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Get app container from application
        appContainer = (application as UniversalTranslatorApplication).getAppContainer()
        audioCaptureManager = appContainer.audioCaptureManager
        webSocketClient = appContainer.webSocketClient
        overlayManager = appContainer.overlayManager
        sessionRepository = appContainer.sessionRepository
        userPreferences = appContainer.userPreferences

        // Initialize version update checker
        versionUpdateChecker = VersionUpdateChecker(userPreferences)
        versionUpdateChecker?.setCurrentVersionCode(BuildConfig.VERSION_CODE)

        // Start version checking
        versionUpdateChecker?.startChecking(object : VersionUpdateChecker.VersionUpdateCallback {
            override fun onUpdateAvailable(versionInfo: VersionInfo, isForced: Boolean) {
                pendingUpdateVersion = versionInfo
                isForcedUpdate = isForced
                showVersionUpdateDialog = true
            }

            override fun onVersionCheckError(error: String) {
                Log.w("MainActivity", "Version check error: $error")
            }
        })

        // Observe WebSocket connection state
        scope.launch {
            webSocketClient.connectionState.collect { state ->
                connectionState = state
            }
        }

        // Observe WebSocket errors
        scope.launch {
            webSocketClient.lastError.collect { error ->
                lastError = error
            }
        }

        // Observe WebSocket events (subtitle updates)
        scope.launch {
            webSocketClient.getEvents().collect { message ->
                when (message) {
                    is ServerMessage.SubtitleUpdate -> {
                        subtitleText = message.original_text
                        translatedText = message.translated_text

                        // Update overlay
                        overlayManager.updateSubtitle(
                            message.original_text,
                            message.translated_text,
                            message.is_final,
                            message.sequence
                        )

                        // Show overlay if not showing
                        if (overlayPermissionGranted) {
                            sessionId?.let { overlayManager.showOverlay(it) }
                        }
                    }
                    is ServerMessage.SessionReady -> {
                        sessionId = message.session_id
                    }
                    is ServerMessage.SessionReplay -> {
                        // Handle replay if needed
                    }
                    is ServerMessage.SessionError -> {
                        lastError = message.message
                    }
                    else -> {}
                }
            }
        }

        // Check initial permissions
        checkPermissions()

        // Add lifecycle observer to handle audio capture lifecycle
        lifecycle.addObserver(object : LifecycleEventObserver {
            override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
                when (event) {
                    Lifecycle.Event.ON_PAUSE -> {
                        // App going to background - could pause capture
                    }
                    Lifecycle.Event.ON_RESUME -> {
                        // App coming to foreground - check battery optimization
                        updateBatteryOptimizationState()
                    }
                    Lifecycle.Event.ON_DESTROY -> {
                        cleanup()
                    }
                    else -> {}
                }
            }
        })

        // Dismiss callback for version update dialog
            val dismissVersionUpdate: () -> Unit = {
                showVersionUpdateDialog = false
                pendingUpdateVersion = null
            }

            setContent {
                UniversalTranslatorTheme {
                    MainScreen(
                        connectionState = connectionState,
                        isCapturing = isCapturing,
                        isPaused = isPaused,
                        sessionId = sessionId,
                        lastError = lastError,
                        subtitleText = subtitleText,
                        translatedText = translatedText,
                        audioPermissionGranted = audioPermissionGranted,
                        mediaProjectionPermissionGranted = mediaProjectionPermissionGranted,
                        overlayPermissionGranted = overlayPermissionGranted,
                        batteryOptimizationDisabled = batteryOptimizationDisabled,
                        showVersionUpdateDialog = showVersionUpdateDialog,
                        pendingUpdateVersion = pendingUpdateVersion,
                        isForcedUpdate = isForcedUpdate,
                        onDismissVersionUpdate = { dismissVersionUpdate() },
                        onRequestAudioPermission = { requestAudioPermission.launch(Manifest.permission.RECORD_AUDIO) },
                        onRequestOverlayPermission = { requestOverlayPermission() },
                        onRequestMediaProjection = { requestMediaProjection() },
                        onRequestBatteryOptimization = { requestBatteryOptimization() },
                        onStartCapture = { startCapture() },
                        onStopCapture = { stopCapture() },
                        onPauseCapture = { pauseCapture() },
                        onResumeCapture = { resumeCapture() },
                        onOpenSettings = { openSettings() },
                    )
                }
            }
    }

    private fun checkPermissions() {
        // Audio permission
        audioPermissionGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        // Media projection - we can't check this directly, track via state
        mediaProjectionPermissionGranted = false

        // Overlay permission
        overlayPermissionGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            AndroidSettings.canDrawOverlays(this)
        } else {
            true
        }

        // Battery optimization
        updateBatteryOptimizationState()
    }

    private fun updateBatteryOptimizationState() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            batteryOptimizationDisabled = powerManager.isIgnoringBatteryOptimizations(packageName)
        } else {
            batteryOptimizationDisabled = true
        }
    }

    private fun updatePermissionState(state: PermissionState, granted: Boolean) {
        when (state) {
            PermissionState.Audio -> audioPermissionGranted = granted
            PermissionState.MediaProjection -> mediaProjectionPermissionGranted = granted
            PermissionState.Overlay -> overlayPermissionGranted = granted
        }
    }

    private fun requestOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !overlayPermissionGranted) {
            val intent = Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName"))
            requestOverlayPermission.launch(intent)
        }
    }

    private fun requestMediaProjection() {
        if (audioPermissionGranted) {
            val mpManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
            val intent = mpManager.createScreenCaptureIntent()
            requestMediaProjectionPermission.launch(intent)
        } else {
            requestAudioPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun requestBatteryOptimization() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!powerManager.isIgnoringBatteryOptimizations(packageName)) {
                val intent = Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName"))
                requestBatteryOptimization.launch(intent)
            }
        }
    }

    private fun startCapture() {
        sessionId?.let { stopCapture() } // Stop existing session if any

        scope.launch {
            try {
                // Create new session - get target language from preferences
                val targetLanguage = userPreferences.targetLanguage.first() ?: "en"
                val newSessionId = "session_${System.currentTimeMillis()}"
                sessionId = newSessionId

                sessionRepository.insertSession(newSessionId, targetLanguage)

                // Start MediaProjection service (already running from permission grant)
                // Start AudioCapture service
                startAudioCaptureService()

                // Connect WebSocket
                val authToken = userPreferences.authToken.first()
                webSocketClient.connect(newSessionId, targetLanguage, authToken)

                // Wait for connection then start audio
                scope.launch {
                    webSocketClient.connectionState.first { it is WebSocketClient.ConnectionState.Connected }
                    // Send audio.start
                    webSocketClient.sendAudioStart(
                        sessionId = newSessionId,
                        sampleRate = AudioCaptureManager.SAMPLE_RATE,
                        channels = AudioCaptureManager.CHANNELS,
                        encoding = AudioCaptureManager.ENCODING,
                        targetLanguage = targetLanguage
                    )

                    // Start actual audio capture
                    audioCaptureManager.startCapture(
                        sessionId = newSessionId,
                        targetLanguage = targetLanguage
                    )

                    isCapturing = true
                    isPaused = false
                }
            } catch (e: Exception) {
                lastError = e.message
            }
        }
    }

    private fun getMediaProjectionFromService(): android.media.projection.MediaProjection? {
        // Get MediaProjection from the service
        // This would need a binder or shared reference
        // For now, return null and let AudioCaptureManager handle it
        return null
    }

    private fun startAudioCaptureService() {
        scope.launch {
            val targetLang = userPreferences.targetLanguage.first() ?: "en"
            val intent = Intent(this@MainActivity, AudioCaptureService::class.java).apply {
                action = AudioCaptureService.ACTION_START
                putExtra(AudioCaptureService.EXTRA_SESSION_ID, sessionId!!)
                putExtra(AudioCaptureService.EXTRA_TARGET_LANGUAGE, targetLang)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }
    }

    private fun stopCapture() {
        sessionId?.let { id ->
            audioCaptureManager.stopCapture()
            webSocketClient.sendAudioStop(id, webSocketClient.getLastSequence())
            webSocketClient.disconnect()

            val stopIntent = Intent(this, AudioCaptureService::class.java).apply {
                action = AudioCaptureService.ACTION_STOP
            }
            stopService(stopIntent)

            val mpStopIntent = Intent(this, MediaProjectionService::class.java).apply {
                action = MediaProjectionService.ACTION_STOP
            }
            stopService(mpStopIntent)

            overlayManager.hideOverlay()
            isCapturing = false
            isPaused = false
            sessionId = null
        }
    }

    private fun pauseCapture() {
        sessionId?.let { id ->
            audioCaptureManager.pauseCapture()
            webSocketClient.sendAudioPause(id)

            val pauseIntent = Intent(this, AudioCaptureService::class.java).apply {
                action = AudioCaptureService.ACTION_PAUSE
            }
            startService(pauseIntent)

            isPaused = true
        }
    }

    private fun resumeCapture() {
        sessionId?.let { id ->
            audioCaptureManager.resumeCapture()
            webSocketClient.sendAudioResume(id)

            val resumeIntent = Intent(this, AudioCaptureService::class.java).apply {
                action = AudioCaptureService.ACTION_RESUME
            }
            startService(resumeIntent)

            isPaused = false
        }
    }

    private fun startOverlayService() {
        sessionId?.let { id ->
            val intent = Intent(this, SubtitleOverlayService::class.java).apply {
                action = SubtitleOverlayService.ACTION_SHOW
                putExtra(SubtitleOverlayService.EXTRA_SESSION_ID, id)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }
    }

    private fun openSettings() {
        val intent = Intent(this, SettingsActivity::class.java)
        startActivity(intent)
    }

    private fun cleanup() {
        scope.coroutineContext.cancelChildren()
        audioCaptureManager.shutdown()
        webSocketClient.shutdown()
        overlayManager.shutdown()
        versionUpdateChecker?.shutdown()
        versionUpdateChecker = null
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    enum class PermissionState {
        Audio, MediaProjection, Overlay
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    connectionState: WebSocketClient.ConnectionState,
    isCapturing: Boolean,
    isPaused: Boolean,
    sessionId: String?,
    lastError: String?,
    subtitleText: String,
    translatedText: String,
    audioPermissionGranted: Boolean,
    mediaProjectionPermissionGranted: Boolean,
    overlayPermissionGranted: Boolean,
    batteryOptimizationDisabled: Boolean,
    showVersionUpdateDialog: Boolean,
    pendingUpdateVersion: VersionInfo?,
    isForcedUpdate: Boolean,
    onDismissVersionUpdate: () -> Unit,
    onRequestAudioPermission: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestMediaProjection: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onStartCapture: () -> Unit,
    onStopCapture: () -> Unit,
    onPauseCapture: () -> Unit,
    onResumeCapture: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top App Bar
            TopAppBar(
                title = { Text("UniversalTranslator", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(imageVector = Icons.Filled.Settings, contentDescription = "Settings")
                    }
                }
            )

            // Connection Status Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = when (connectionState) {
                        is WebSocketClient.ConnectionState.Connected -> MaterialTheme.colorScheme.primaryContainer
                        is WebSocketClient.ConnectionState.Connecting -> MaterialTheme.colorScheme.tertiaryContainer
                        else -> MaterialTheme.colorScheme.errorContainer
                    }
                )
            ) {
                Column(modifier = Modifier.padding(16.dp).fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when (connectionState) {
                                is ConnectionState.Connected -> "Connected"
                                is ConnectionState.Connecting -> "Connecting..."
                                is ConnectionState.Error -> "Error: ${connectionState.message}"
                                else -> "Disconnected"
                            },
                            fontWeight = FontWeight.Medium,
                            fontSize = 18.sp
                        )
                        when (connectionState) {
                            is ConnectionState.Connected -> {
                                Icon(imageVector = Icons.Filled.CheckCircle, contentDescription = "Connected", tint = MaterialTheme.colorScheme.primary)
                            }
                            is ConnectionState.Connecting -> {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            }
                            else -> {
                                Icon(imageVector = Icons.Filled.Error, contentDescription = "Error", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    sessionId?.let {
                        Text(text = "Session: $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            // Error display
            lastError?.let { error ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Text(text = "Error: $error", modifier = Modifier.padding(16.dp).fillMaxWidth(), color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }

            // Permissions Card
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Permissions", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Divider(modifier = Modifier.padding(vertical = 8.dp))

                    PermissionRow(
                        title = "Microphone",
                        description = "Required for audio capture",
                        granted = audioPermissionGranted,
                        onClick = { if (!audioPermissionGranted) onRequestAudioPermission() }
                    )

                    PermissionRow(
                        title = "System Audio (MediaProjection)",
                        description = "Capture system audio for translation",
                        granted = mediaProjectionPermissionGranted,
                        onClick = { if (!mediaProjectionPermissionGranted) onRequestMediaProjection() },
                        enabled = audioPermissionGranted
                    )

                    PermissionRow(
                        title = "Display Overlay",
                        description = "Show floating subtitles over other apps",
                        granted = overlayPermissionGranted,
                        onClick = { if (!overlayPermissionGranted) onRequestOverlayPermission() }
                    )

                    PermissionRow(
                        title = "Battery Optimization",
                        description = "Disable to keep capture running in background",
                        granted = batteryOptimizationDisabled,
                        onClick = { if (!batteryOptimizationDisabled) onRequestBatteryOptimization() }
                    )
                }
            }

            // Subtitle Preview Card
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Live Subtitle Preview", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Divider(modifier = Modifier.padding(vertical = 8.dp))

                    if (subtitleText.isNotBlank()) {
                        Text(
                            text = subtitleText,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (translatedText.isNotBlank() && translatedText != subtitleText) {
                        Text(
                            text = translatedText,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (subtitleText.isBlank() && translatedText.isBlank()) {
                        Text(
                            text = "Start a session to see live subtitles",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)
                        )
                    }
                }
            }

            // Control Buttons
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!isCapturing) {
                    // Start button - only enabled when all critical permissions granted
                    val canStart = audioPermissionGranted && mediaProjectionPermissionGranted
                    Button(
                        onClick = onStartCapture,
                        enabled = canStart,
                        modifier = Modifier.fillMaxWidth().width(300.dp).height(56.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            disabledContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(imageVector = Icons.Filled.PlayArrow, contentDescription = "Start")
                            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(8.dp))
                            Text("Start Translation", fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        }
                    }

                    if (!canStart) {
                        Text(
                            text = "Grant microphone and system audio permissions to start",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                        )
                    }
                } else {
                    // Stop button
                    Button(
                        onClick = onStopCapture,
                        modifier = Modifier.fillMaxWidth().width(300.dp).height(56.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(imageVector = Icons.Filled.Stop, contentDescription = "Stop")
                            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(8.dp))
                            Text("Stop Translation", fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        }
                    }

                    // Pause/Resume button
                    Button(
                        onClick = if (isPaused) onResumeCapture else onPauseCapture,
                        modifier = Modifier.fillMaxWidth().width(300.dp).height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isPaused) Icons.Filled.PlayArrow else Icons.Filled.MicOff,
                                contentDescription = if (isPaused) "Resume" else "Pause"
                            )
                            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(8.dp))
                            Text(if (isPaused) "Resume" else "Pause", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        }
                    }

                    // Recording indicator
                    if (!isPaused) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .background(
                                        color = animateColorAsState(
                                            targetValue = MaterialTheme.colorScheme.error,
                                            label = "recording"
                                        ).value,
                                        shape = RoundedCornerShape(6.dp)
                                    )
                            )
                            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(8.dp))
                            Text("Recording...", fontSize = 14.sp, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            // Version Update Dialog
            if (showVersionUpdateDialog && pendingUpdateVersion != null) {
                AlertDialog(
                    onDismissRequest = { if (!isForcedUpdate) onDismissVersionUpdate() },
                    title = {
                        Text(
                            text = if (isForcedUpdate) "Update Required" else "Update Available",
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        )
                    },
                    text = {
                        Column {
                            Text(
                                text = "Version ${pendingUpdateVersion!!.versionName} (${
                                    if (isForcedUpdate) "Required" else "Recommended"
                                })",
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = pendingUpdateVersion!!.releaseNotes,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Download: ${pendingUpdateVersion!!.downloadUrl}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                // Open download URL or trigger download
                                val downloadUrl = pendingUpdateVersion!!.downloadUrl
                                if (downloadUrl.startsWith("http")) {
                                    android.content.Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl)).let {
                                        context.startActivity(it)
                                    }
                                }
                                if (isForcedUpdate) {
                                    onDismissVersionUpdate()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isForcedUpdate) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Text("Download")
                        }
                    },
                    dismissButton = {
                        if (!isForcedUpdate) {
                            TextButton(onClick = onDismissVersionUpdate) {
                                Text("Later")
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun PermissionRow(
    title: String,
    description: String,
    granted: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .alpha(if (enabled) 1f else 0.5f),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(text = title, fontWeight = FontWeight.Medium, fontSize = 16.sp)
            Text(text = description, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (granted) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "Granted",
                tint = MaterialTheme.colorScheme.primary
            )
        } else {
            androidx.compose.material3.Text(
                text = "Grant",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(20.dp))
                    .fillMaxWidth()
                    .clickable { if (enabled) onClick() }
            )
        }
    }
}

