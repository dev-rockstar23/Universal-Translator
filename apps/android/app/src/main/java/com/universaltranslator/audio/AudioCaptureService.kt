package com.universaltranslator.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import com.universaltranslator.R
import kotlinx.coroutines.cancelChildren

class AudioCaptureService : LifecycleService() {

    companion object {
        const val CHANNEL_ID = "audio_capture_channel"
        const val NOTIFICATION_ID = 1002
        const val ACTION_START = "com.universaltranslator.action.START_AUDIO_CAPTURE"
        const val ACTION_STOP = "com.universaltranslator.action.STOP_AUDIO_CAPTURE"
        const val ACTION_PAUSE = "com.universaltranslator.action.PAUSE_AUDIO_CAPTURE"
        const val ACTION_RESUME = "com.universaltranslator.action.RESUME_AUDIO_CAPTURE"
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_TARGET_LANGUAGE = "target_language"
    }

    private var notificationManager: NotificationManager? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager?

        // Acquire partial wake lock to keep CPU running during capture
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "UniversalTranslator::AudioCapture")
        // isReferenceCounted is deprecated, use acquire() without reference counting
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action

        when (action) {
            ACTION_START -> {
                val sessionId = intent.getStringExtra(EXTRA_SESSION_ID) ?: return START_STICKY
                val targetLanguage = intent.getStringExtra(EXTRA_TARGET_LANGUAGE) ?: "en"
                startCapture(sessionId, targetLanguage)
            }
            ACTION_STOP -> {
                stopCapture()
            }
            ACTION_PAUSE -> {
                pauseCapture()
            }
            ACTION_RESUME -> {
                resumeCapture()
            }
        }

        return START_STICKY
    }

    private fun startCapture(sessionId: String, targetLanguage: String) {
        wakeLock?.acquire()
        startForeground(NOTIFICATION_ID, createNotification("Capturing audio for translation"))
        // Actual capture is handled by AudioCaptureManager via MediaProjection
        // This service just keeps the process alive and shows notification
    }

    private fun stopCapture() {
        wakeLock?.release()
        stopForeground(true)
        stopSelf()
    }

    private fun pauseCapture() {
        // Update notification to show paused state
        notificationManager?.notify(NOTIFICATION_ID, createNotification("Audio capture paused"))
    }

    private fun resumeCapture() {
        notificationManager?.notify(NOTIFICATION_ID, createNotification("Capturing audio for translation"))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Audio Capture",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Microphone audio capture for translation"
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
        wakeLock?.release()
        stopForeground(true)
        super.onDestroy()
    }
}