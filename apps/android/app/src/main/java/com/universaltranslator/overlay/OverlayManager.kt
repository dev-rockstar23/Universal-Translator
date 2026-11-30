package com.universaltranslator.overlay

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.util.Log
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import com.universaltranslator.data.SubtitleEvent
import com.universaltranslator.preferences.UserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch

class OverlayManager(private val context: Context) {

    private val TAG = "OverlayManager"
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var composeView: ComposeView? = null
    private var isOverlayShowing = false
    private var currentSessionId: String? = null

    // Coroutine scope
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // Current subtitle text
    private var currentSubtitle: SubtitleData? = null
    private var pendingSubtitles: List<SubtitleData> = emptyList()

    data class SubtitleData(
        val originalText: String,
        val translatedText: String,
        val isFinal: Boolean,
        val sequence: Int
    )

    init {
        windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager?
    }

    // Check if overlay permission is granted
    fun isOverlayPermissionGranted(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return android.provider.Settings.canDrawOverlays(context)
        }
        return true // Pre-M doesn't need permission
    }

    // Request overlay permission
    fun requestOverlayPermission(activity: android.app.Activity, requestCode: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !isOverlayPermissionGranted()) {
            val intent = Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:${context.packageName}"))
            activity.startActivityForResult(intent, requestCode)
        }
    }

    // Show overlay for a session
    fun showOverlay(sessionId: String) {
        if (isOverlayShowing) {
            Log.w(TAG, "Overlay already showing")
            return
        }

        if (!isOverlayPermissionGranted()) {
            Log.e(TAG, "Overlay permission not granted")
            return
        }

        currentSessionId = sessionId
        createOverlayView()
        addOverlayToWindow()
        isOverlayShowing = true
        Log.i(TAG, "Overlay shown for session $sessionId")
    }

    // Hide overlay
    fun hideOverlay() {
        if (!isOverlayShowing) return

        removeOverlayFromWindow()
        isOverlayShowing = false
        currentSessionId = null
        currentSubtitle = null
        pendingSubtitles = emptyList()
        Log.i(TAG, "Overlay hidden")
    }

    // Update subtitle text
    fun updateSubtitle(originalText: String, translatedText: String, isFinal: Boolean, sequence: Int) {
        val subtitle = SubtitleData(originalText, translatedText, isFinal, sequence)

        if (isFinal) {
            // Final subtitle - add to history and show
            pendingSubtitles = (pendingSubtitles + subtitle).takeLast(10)
            currentSubtitle = subtitle
        } else {
            // Interim subtitle - just update current
            currentSubtitle = subtitle
        }

        // Update UI on main thread
        scope.launch(Dispatchers.Main) {
            composeView?.invalidate()
        }
    }

    // Clear current subtitle (when session pauses/stops)
    fun clearSubtitle() {
        currentSubtitle = null
        scope.launch(Dispatchers.Main) {
            composeView?.invalidate()
        }
    }

    private fun createOverlayView() {
        composeView = ComposeView(context).apply {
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
                Log.w(TAG, "Error removing overlay view", e)
            }
        }
        overlayView = null
        composeView = null
    }

    // Get overlay service intent
    fun getOverlayServiceIntent(): Intent = Intent(context, SubtitleOverlayService::class.java)

    fun shutdown() {
        hideOverlay()
        scope.coroutineContext.cancelChildren()
    }
}

// Compose content for overlay
@Composable
fun OverlayComposeContent(
    currentSubtitle: OverlayManager.SubtitleData?,
    pendingSubtitles: List<OverlayManager.SubtitleData>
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
            // Current/interim subtitle (translated)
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

                // Original text (optional, smaller)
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

                // Final indicator
                if (subtitle.isFinal) {
                    Text(
                        text = "● Final",
                        fontSize = 10.sp,
                        color = Color.Green,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Recent history (final subtitles only)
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