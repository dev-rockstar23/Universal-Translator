package com.universaltranslator.websocket

import android.util.Log
import com.universaltranslator.preferences.UserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@Serializable
data class AudioStartMessage(
    val type: String = "audio.start",
    val sample_rate: Int,
    val channels: Int,
    val encoding: String,
    val target_language: String
)

@Serializable
data class AudioStopMessage(
    val type: String = "audio.stop",
    val last_sequence: Int? = null
)

@Serializable
data class AudioPauseMessage(
    val type: String = "audio.pause"
)

@Serializable
data class AudioResumeMessage(
    val type: String = "audio.resume"
)

@Serializable
data class ReconnectMessage(
    val type: String = "session.reconnect",
    val session_id: String,
    val last_sequence: Int
)

@Serializable
sealed class ServerMessage {
    @Serializable data class SessionReady(
        val type: String = "session.ready",
        val session_id: String,
        val target_language: String,
        val source_language: String,
        val sequence: Int
    ) : ServerMessage()

    @Serializable data class LanguageDetected(
        val type: String = "language.detected",
        val language: String,
        val confidence: Float,
        val sequence: Int
    ) : ServerMessage()

    @Serializable data class SubtitleUpdate(
        val type: String = "subtitle.update",
        val segment_id: String,
        val original_text: String,
        val translated_text: String,
        val source_language: String,
        val target_language: String,
        val is_final: Boolean,
        val start_time_ms: Long,
        val end_time_ms: Long,
        val confidence: Float,
        val sequence: Int
    ) : ServerMessage()

    @Serializable data class SessionReplay(
        val type: String = "session.replay",
        val events: List<SubtitleUpdate>,
        val last_sequence: Int
    ) : ServerMessage()

    @Serializable data class SessionPaused(
        val type: String = "session.paused",
        val sequence: Int
    ) : ServerMessage()

    @Serializable data class SessionResumed(
        val type: String = "session.resumed",
        val sequence: Int
    ) : ServerMessage()

    @Serializable data class SessionStopped(
        val type: String = "session.stopped",
        val sequence: Int
    ) : ServerMessage()

    @Serializable data class SessionError(
        val type: String = "session.error",
        val code: String,
        val message: String,
        val sequence: Int
    ) : ServerMessage()

    @Serializable data class Backpressure(
        val type: String = "backpressure",
        val buffered_bytes: Long,
        val max_bytes: Long,
        val sequence: Int
    ) : ServerMessage()

    @Serializable data class UsageUpdated(
        val type: String = "usage.updated",
        val characters_used: Long,
        val characters_limit: Long
    ) : ServerMessage()

    @Serializable data class Unknown(
        val type: String,
        val raw: String
    ) : ServerMessage()
}

class WebSocketClient(
    private val userPreferences: UserPreferences
) {

    private val TAG = "WebSocketClient"
    private val json = Json { ignoreUnknownKeys = true }

    // OkHttp client
    private val okHttpClient = OkHttpClient.Builder()
        .pingInterval(30, TimeUnit.SECONDS)
        .build()

    // WebSocket state
    private var webSocket: WebSocket? = null
    private var isConnected = false
    private var isConnecting = false
    private var currentSessionId: String? = null
    private var currentTargetLanguage: String = "en"
    private var lastSequence = 0
    private var reconnectAttempts = 0
    private val maxReconnectAttempts = 10
    private var reconnectJob: Job? = null

    // Coroutine scope for background work
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Event channel for incoming messages
    private val eventChannel = Channel<ServerMessage>(128)

    // Connection state
    private val _connectionState: MutableStateFlow<ConnectionState> = MutableStateFlow(ConnectionState.Disconnected)
    val connectionState = _connectionState.asStateFlow()

    // Last error
    private val _lastError = MutableStateFlow<String?>(null)
    val lastError = _lastError.asStateFlow()

    // Outgoing message queue (for sending when connected)
    private val sendQueue = Channel<Any>(64)

    // Start WebSocket listener
    private val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            Log.i(TAG, "WebSocket connected")
            isConnected = true
            isConnecting = false
            reconnectAttempts = 0
            _connectionState.value = ConnectionState.Connected
            _lastError.value = null

            // Send any queued messages
            scope.launch {
                drainSendQueue()
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            try {
                val message = json.decodeFromString<ServerMessage>(text)
                eventChannel.trySend(message)
                Log.d(TAG, "Received: ${message::class.simpleName}")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to parse message: $text", e)
                eventChannel.trySend(ServerMessage.Unknown(type = "parse_error", raw = text))
            }
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            // Binary messages not expected from server in this protocol
            Log.w(TAG, "Received unexpected binary message: ${bytes.size} bytes")
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            Log.i(TAG, "WebSocket closing: $code - $reason")
            webSocket.close(1000, "Client closing")
            isConnected = false
            _connectionState.value = ConnectionState.Disconnected
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            Log.i(TAG, "WebSocket closed: $code - $reason")
            isConnected = false
            isConnecting = false
            _connectionState.value = ConnectionState.Disconnected

            // Attempt reconnection if we have a session
            if (currentSessionId != null && reconnectAttempts < maxReconnectAttempts) {
                scheduleReconnect()
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            Log.e(TAG, "WebSocket failure", t)
            isConnected = false
            isConnecting = false
            _connectionState.value = ConnectionState.Disconnected
            _lastError.value = t.message

            if (currentSessionId != null && reconnectAttempts < maxReconnectAttempts) {
                scheduleReconnect()
            }
        }
    }

    // Connect to WebSocket server
    suspend fun connect(sessionId: String, targetLanguage: String, authToken: String? = null, lastSequence: Int = 0) {
        if (isConnected || isConnecting) {
            Log.w(TAG, "Already connected or connecting")
            return
        }

        isConnecting = true
        this.currentSessionId = sessionId
        this.currentTargetLanguage = targetLanguage
        this.lastSequence = lastSequence
        _connectionState.value = ConnectionState.Connecting

        val backendUrl = userPreferences.backendUrl.first() ?: "ws://10.0.2.2:8000"
        val wsUrl = "$backendUrl/v1/translation/sessions/$sessionId/stream${authToken?.let { "?token=$it" } ?: ""}"

        Log.i(TAG, "Connecting to $wsUrl")

        val request = Request.Builder()
            .url(wsUrl)
            .build()

        webSocket = okHttpClient.newWebSocket(request, listener)
    }

    // Send audio.start
    fun sendAudioStart(sessionId: String, sampleRate: Int, channels: Int, encoding: String, targetLanguage: String) {
        val msg = AudioStartMessage(
            sample_rate = sampleRate,
            channels = channels,
            encoding = encoding,
            target_language = targetLanguage
        )
        queueMessage(msg)
    }

    // Send audio frame (binary)
    fun sendAudioFrame(sessionId: String, data: ByteArray, sequence: Int) {
        if (!isConnected) return
        webSocket?.send(ByteString.of(*data))
        lastSequence = sequence
    }

    // Send audio.stop
    fun sendAudioStop(sessionId: String, lastSequence: Int) {
        val msg = AudioStopMessage(last_sequence = lastSequence)
        queueMessage(msg)
    }

    // Send audio.pause
    fun sendAudioPause(sessionId: String) {
        queueMessage(AudioPauseMessage())
    }

    // Send audio.resume
    fun sendAudioResume(sessionId: String) {
        queueMessage(AudioResumeMessage())
    }

    // Send reconnect message
    fun sendReconnect(sessionId: String, lastSequence: Int) {
        val msg = ReconnectMessage(session_id = sessionId, last_sequence = lastSequence)
        queueMessage(msg)
    }

    private fun queueMessage(msg: Any) {
        if (isConnected) {
            sendQueue.trySend(msg)
        } else {
            // Queue for when connected
            sendQueue.trySend(msg)
        }
    }

    private suspend fun drainSendQueue() {
        for (msg in sendQueue) {
            if (!isConnected) break
            try {
                when (msg) {
                    is AudioStartMessage -> webSocket?.send(json.encodeToString(AudioStartMessage.serializer(), msg))
                    is AudioStopMessage -> webSocket?.send(json.encodeToString(AudioStopMessage.serializer(), msg))
                    is AudioPauseMessage -> webSocket?.send(json.encodeToString(AudioPauseMessage.serializer(), msg))
                    is AudioResumeMessage -> webSocket?.send(json.encodeToString(AudioResumeMessage.serializer(), msg))
                    is ReconnectMessage -> webSocket?.send(json.encodeToString(ReconnectMessage.serializer(), msg))
                    else -> Log.w(TAG, "Unknown message type: ${msg::class.simpleName}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to send message", e)
            }
        }
    }

    private fun scheduleReconnect() {
        reconnectJob?.cancel()
        reconnectAttempts++
        val delayMs = calculateBackoff(reconnectAttempts)

        Log.i(TAG, "Scheduling reconnect attempt $reconnectAttempts in ${delayMs}ms")

        reconnectJob = scope.launch {
            delay(delayMs)
            if (currentSessionId != null) {
                scope.launch {
                    userPreferences.authToken.first()?.let { token ->
                        connect(currentSessionId!!, currentTargetLanguage, token, lastSequence)
                    } ?: run {
                        Log.e(TAG, "No auth token for reconnect")
                    }
                }
            }
        }
    }

    private fun calculateBackoff(attempt: Int): Long {
        // Exponential backoff: 1s, 2s, 4s, 8s, 16s, 30s (capped)
        val baseDelay = 1000L
        val maxDelay = 30000L
        val delay = baseDelay * (2L shl (attempt - 1))
        return minOf(delay, maxDelay)
    }

    // Disconnect cleanly
    fun disconnect() {
        reconnectJob?.cancel()
        reconnectJob = null
        reconnectAttempts = maxReconnectAttempts // Prevent reconnection
        webSocket?.close(1000, "Client disconnect")
        webSocket = null
        isConnected = false
        isConnecting = false
        currentSessionId = null
        lastSequence = 0
        _connectionState.value = ConnectionState.Disconnected
    }

    // Get events flow
    fun getEvents(): kotlinx.coroutines.flow.Flow<ServerMessage> = eventChannel.receiveAsFlow()

    // Get last sequence
    fun getLastSequence(): Int = lastSequence

    // Connection state enum
    sealed interface ConnectionState {
        object Disconnected : ConnectionState
        object Connecting : ConnectionState
        object Connected : ConnectionState
        data class Error(val message: String) : ConnectionState
    }

    // Cleanup
    fun shutdown() {
        disconnect()
        scope.coroutineContext.cancelChildren()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }
}