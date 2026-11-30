package com.universaltranslator.audio

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleObserver
import androidx.lifecycle.OnLifecycleEvent
import com.universaltranslator.websocket.WebSocketClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AudioCaptureManager(
    private val context: Context,
    private val webSocketClient: WebSocketClient
) : LifecycleObserver {

    private val TAG = "AudioCaptureManager"

    // Audio configuration (exposed via companion object)
    companion object {
        const val SAMPLE_RATE = 16000
        const val CHANNELS = 1
        const val ENCODING = "pcm_s16le"
    }

    private val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
    private val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
    private val FRAME_DURATION_MS = 100
    private val BUFFER_SIZE_FACTOR = 2 // 2x min buffer for safety

    // MediaProjection
    private var mediaProjectionManager: MediaProjectionManager? = null
    private var mediaProjection: MediaProjection? = null
    private var mediaProjectionCallback: MediaProjection.Callback? = null

    // AudioRecord
    private var audioRecord: AudioRecord? = null
    private var isRecording = false
    private var captureJob: Job? = null
    private val coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // State
    private val _captureState = MutableStateFlow<CaptureState>(CaptureState.Idle)
    val captureState = _captureState.asStateFlow()

    private val _audioLevel = MutableStateFlow(0.0f)
    val audioLevel = _audioLevel.asStateFlow()

    // Audio data channel for sending to WebSocket
    private val audioChannel = Channel<ByteArray>(64)

    // Session info
    private var currentSessionId: String? = null
    private var sequenceNumber = 0

    // Min buffer size
    private val minBufferSize: Int by lazy {
        AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT) * BUFFER_SIZE_FACTOR
    }

    // Frame size in bytes (100ms at 16kHz mono 16-bit = 3200 bytes)
    private val frameSizeBytes = SAMPLE_RATE * FRAME_DURATION_MS / 1000 * 2 // 2 bytes per sample

    init {
        mediaProjectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager?
    }

    // Request MediaProjection permission
    fun requestMediaProjectionPermission(activity: android.app.Activity, requestCode: Int) {
        val intent = mediaProjectionManager?.createScreenCaptureIntent()
        intent?.let {
            activity.startActivityForResult(it, requestCode)
        }
    }

    // Handle MediaProjection result
    fun onMediaProjectionResult(resultCode: Int, data: Intent?) {
        if (resultCode == android.app.Activity.RESULT_OK && data != null) {
            mediaProjection = mediaProjectionManager?.getMediaProjection(resultCode, data)
            setupMediaProjectionCallback()
            _captureState.value = CaptureState.Ready
        } else {
            _captureState.value = CaptureState.Error("MediaProjection permission denied")
        }
    }

    private fun setupMediaProjectionCallback() {
        mediaProjectionCallback = object : MediaProjection.Callback() {
            override fun onStop() {
                super.onStop()
                Log.w(TAG, "MediaProjection stopped by system")
                stopCapture()
                _captureState.value = CaptureState.Error("MediaProjection stopped by system")
            }
        }
        mediaProjection?.registerCallback(mediaProjectionCallback!!, null)
    }

    // Start audio capture for a session
    fun startCapture(sessionId: String, targetLanguage: String) {
        if (isRecording) {
            Log.w(TAG, "Already recording, ignoring start request")
            return
        }

        if (mediaProjection == null) {
            _captureState.value = CaptureState.Error("MediaProjection not available")
            return
        }

        currentSessionId = sessionId
        sequenceNumber = 0

        // Initialize AudioRecord
        audioRecord = AudioRecord.Builder()
            .setAudioSource(MediaRecorder.AudioSource.MIC) // Use MIC for device audio; for system audio need different approach
            .setAudioFormat(
                android.media.AudioFormat.Builder()
                    .setEncoding(AUDIO_FORMAT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(CHANNEL_CONFIG)
                    .build()
            )
            .setBufferSizeInBytes(minBufferSize)
            .build()

        // Check initialization
        if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
            _captureState.value = CaptureState.Error("AudioRecord initialization failed")
            audioRecord?.release()
            audioRecord = null
            return
        }

        // Start recording
        audioRecord?.startRecording()
        isRecording = true
        _captureState.value = CaptureState.Capturing

        // Send audio.start to backend
        webSocketClient.sendAudioStart(
            sessionId = sessionId,
            sampleRate = SAMPLE_RATE,
            channels = 1,
            encoding = "pcm_s16le",
            targetLanguage = targetLanguage
        )

        // Start capture loop
        captureJob = coroutineScope.launch {
            captureLoop()
        }

        // Start WebSocket sender loop
        coroutineScope.launch {
            webSocketSenderLoop()
        }

        Log.i(TAG, "Audio capture started for session $sessionId")
    }

    private suspend fun captureLoop() {
        val buffer = ByteArray(frameSizeBytes)

        while (isRecording && !(coroutineScope.coroutineContext[Job]?.isCancelled == true)) {
            val readResult = audioRecord?.read(buffer, 0, frameSizeBytes, AudioRecord.READ_BLOCKING)

            if (readResult != null && readResult > 0) {
                // Calculate audio level for UI feedback
                var sum = 0L
                for (i in 0 until readResult step 2) {
                    val sample = (buffer[i + 1].toInt() shl 8) or (buffer[i].toInt() and 0xFF)
                    sum += (sample * sample).toLong()
                }
                val rms = if (readResult > 0) Math.sqrt(sum.toDouble() / (readResult / 2)) else 0.0
                _audioLevel.value = (rms / 32768.0).toFloat() // Normalize to 0-1

                // Send to channel (non-blocking)
                val frameData = buffer.copyOf(readResult)
                audioChannel.trySend(frameData)
            } else if (readResult == AudioRecord.ERROR_INVALID_OPERATION || readResult == AudioRecord.ERROR_BAD_VALUE) {
                Log.e(TAG, "AudioRecord read error: $readResult")
                break
            }
        }

        Log.i(TAG, "Capture loop ended")
    }

    private suspend fun webSocketSenderLoop() {
        var localSequence = 0

        for (frame in audioChannel) {
            if (!isRecording) break

            // Send binary frame with sequence number
            val sessionId = currentSessionId ?: continue
            webSocketClient.sendAudioFrame(sessionId, frame, localSequence)
            localSequence++
            sequenceNumber = localSequence
        }

        Log.i(TAG, "WebSocket sender loop ended, last sequence: $sequenceNumber")
    }

    // Pause capture (keep MediaProjection alive)
    fun pauseCapture() {
        if (isRecording) {
            isRecording = false
            audioRecord?.stop()
            _captureState.value = CaptureState.Paused
            webSocketClient.sendAudioPause(currentSessionId!!)
            Log.i(TAG, "Audio capture paused")
        }
    }

    // Resume capture
    fun resumeCapture() {
        if (!isRecording && audioRecord != null) {
            audioRecord?.startRecording()
            isRecording = true
            _captureState.value = CaptureState.Capturing
            webSocketClient.sendAudioResume(currentSessionId!!)
            Log.i(TAG, "Audio capture resumed")
        }
    }

    // Stop capture completely
    fun stopCapture() {
        isRecording = false

        // Stop capture job
        captureJob?.cancel()
        captureJob = null

        // Stop and release AudioRecord
        audioRecord?.stop()
        audioRecord?.release()
        audioRecord = null

        // Close audio channel
        audioChannel.close()

        // Send audio.stop to backend
        currentSessionId?.let { sessionId ->
            webSocketClient.sendAudioStop(sessionId, sequenceNumber)
        }

        currentSessionId = null
        sequenceNumber = 0
        _captureState.value = CaptureState.Idle
        _audioLevel.value = 0.0f

        Log.i(TAG, "Audio capture stopped")
    }

    // Release MediaProjection (call when app is destroyed)
    fun releaseMediaProjection() {
        stopCapture()
        mediaProjectionCallback?.let { mediaProjection?.unregisterCallback(it) }
        mediaProjection?.stop()
        mediaProjection = null
        _captureState.value = CaptureState.Idle
    }

    // Get last sequence number for reconnection
    fun getLastSequence(): Int = sequenceNumber

    // State enum
    sealed interface CaptureState {
        object Idle : CaptureState
        object Ready : CaptureState
        object Capturing : CaptureState
        object Paused : CaptureState
        data class Error(val message: String) : CaptureState
    }

    @OnLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    fun onDestroy() {
        releaseMediaProjection()
        coroutineScope.coroutineContext.cancelChildren()
    }

    fun shutdown() {
        releaseMediaProjection()
        coroutineScope.coroutineContext.cancelChildren()
    }
}