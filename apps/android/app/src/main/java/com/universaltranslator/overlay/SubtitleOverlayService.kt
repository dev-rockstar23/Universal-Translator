package com.universaltranslator.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import com.universaltranslator.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch

class SubtitleOverlayService : LifecycleService() {

    companion object {
        const val CHANNEL_ID = "subtitle_overlay_channel"
        const val NOTIFICATION_ID = 1003
        const val ACTION_SHOW = "com.universaltranslator.action.SHOW_OVERLAY"
        const val ACTION_HIDE = "com.universaltranslator.action.HIDE_OVERLAY"
        const val ACTION_UPDATE = "com.universaltranslator.action.UPDATE_SUBTITLE"
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_ORIGINAL_TEXT = "original_text"
        const val EXTRA_TRANSLATED_TEXT = "translated_text"
        const val EXTRA_IS_FINAL = "is_final"
        const val EXTRA_SEQUENCE = "sequence"
    }

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var composeView: ComposeView? = null
    private var notificationManager: NotificationManager? = null
    private var currentSessionId: String? = null

    // Subtitle state
    private var currentSubtitle: SubtitleData? = null
    private var pendingSubtitles: List<SubtitleData> = emptyList()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    data class SubtitleData(
        val originalText: String,
        val translatedText: String,
        val isFinal: Boolean,
        val sequence: Int
    )

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager?
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager?
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action

        when (action) {
            ACTION_SHOW -> {
                val sessionId = intent.getStringExtra(EXTRA_SESSION_ID) ?: return START_STICKY
                showOverlay(sessionId)
            }
            ACTION_HIDE -> {
                hideOverlay()
            }
            ACTION_UPDATE -> {
                val originalText = intent.getStringExtra(EXTRA_ORIGINAL_TEXT) ?: ""
                val translatedText = intent.getStringExtra(EXTRA_TRANSLATED_TEXT) ?: ""
                val isFinal = intent.getBooleanExtra(EXTRA_IS_FINAL, false)
                val sequence = intent.getIntExtra(EXTRA_SEQUENCE, 0)
                updateSubtitle(originalText, translatedText, isFinal, sequence)
            }
        }

        return START_STICKY
    }

    private fun showOverlay(sessionId: String) {
        if (overlayView != null) return

        currentSessionId = sessionId
        createOverlayView()
        addOverlayToWindow()

        // Start foreground with notification
        startForeground(NOTIFICATION_ID, createNotification("Displaying subtitles"))
    }

    private fun hideOverlay() {
        removeOverlayFromWindow()
        stopForeground(true)
        stopSelf()
    }

    private fun updateSubtitle(originalText: String, translatedText: String, isFinal: Boolean, sequence: Int) {
        val subtitle = SubtitleData(originalText, translatedText, isFinal, sequence)

        if (isFinal) {
            pendingSubtitles = (pendingSubtitles + subtitle).takeLast(10)
            currentSubtitle = subtitle
        } else {
            currentSubtitle = subtitle
        }

        scope.launch(Dispatchers.Main) {
            composeView?.invalidate()
        }
    }

    private fun createOverlayView() {
        composeView = ComposeView(this).apply {
            setViewCompositionStrategy(DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                OverlayComposeContent(
                    currentSubtitle = currentSubtitle,
                    pendingSubtitles = pendingSubtitles
                )
            }
        }
        overlayView = composeView
    }

    private fun addOverlayToWindow() {
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = 200 // Offset from bottom
        }

        windowManager?.addView(overlayView, params)
    }

    private fun removeOverlayFromWindow() {
        overlayView?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (e: Exception) {
                // Ignore
            }
        }
        overlayView = null
        composeView = null
        currentSessionId = null
        currentSubtitle = null
        pendingSubtitles = emptyList()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Subtitle Overlay",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Floating subtitle display"
                enableVibration(false)
                setShowBadge(false)
            }
            notificationManager?.createNotificationChannel(channel)
        }
    }

    private fun createNotification(text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("UniversalTranslator")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .build()
    }

    override fun onBind(intent: Intent): IBinder? = null

    override fun onDestroy() {
        hideOverlay()
        scope.coroutineContext.cancelChildren()
        super.onDestroy()
    }
}

// Compose content for overlay (same as in OverlayManager)
@Composable
fun OverlayComposeContent(
    currentSubtitle: SubtitleOverlayService.SubtitleData?,
    pendingSubtitles: List<SubtitleOverlayService.SubtitleData>
) {
    val showOriginal by remember { mutableStateOf(true) }

    Box(
        modifier = Modifier.padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .background(
                    Color.Black.copy(alpha = 0.85f),
                    RoundedCornerShape(16.dp)
                )
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            currentSubtitle?.let { subtitle ->
                Text(
                    text = subtitle.translatedText,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )

                if (showOriginal && subtitle.originalText.isNotBlank()) {
                    Text(
                        text = subtitle.originalText,
                        fontSize = 14.sp,
                        color = Color.White.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (subtitle.isFinal) {
                    Text(
                        text = "● Final",
                        fontSize = 10.sp,
                        color = Color.Green,
                        textAlign = TextAlign.Center
                    )
                }
            }

            pendingSubtitles.filter { it.isFinal }.reversed().take(3).forEach { subtitle ->
                Text(
                    text = subtitle.translatedText,
                    fontSize = 14.sp,
                    color = Color.White.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}