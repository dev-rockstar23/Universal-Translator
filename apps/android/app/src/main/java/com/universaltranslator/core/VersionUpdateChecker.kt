package com.universaltranslator.core

import android.util.Log
import com.universaltranslator.preferences.UserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Checks for app version updates by polling the backend /api/version endpoint.
 * Runs on a background thread and notifies via callback when updates are available.
 */
class VersionUpdateChecker(
    private val userPreferences: UserPreferences
) {
    private val TAG = "VersionUpdateChecker"
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var checkJob: kotlinx.coroutines.Job? = null
    private var checkIntervalMs: Long = 30_000L // 30 seconds by default
    private var currentVersionCode: Int = 1 // Should be provided from app version

    private var callback: VersionUpdateCallback? = null

    interface VersionUpdateCallback {
        fun onUpdateAvailable(versionInfo: VersionInfo, isForced: Boolean)
        fun onVersionCheckError(error: String)
    }

    /**
     * Set the current app version code (from BuildConfig.VERSION_CODE)
     */
    fun setCurrentVersionCode(versionCode: Int) {
        this.currentVersionCode = versionCode
    }

    /**
     * Set the check interval in milliseconds
     */
    fun setCheckInterval(intervalMs: Long) {
        this.checkIntervalMs = intervalMs
    }

    /**
     * Start checking for updates
     */
    fun startChecking(callback: VersionUpdateCallback) {
        this.callback = callback
        stopChecking() // Stop any existing checks

        checkJob = scope.launch {
            while (true) {
                try {
                    checkForUpdateInternal()
                } catch (e: Exception) {
                    Log.e(TAG, "Error checking for updates", e)
                    callback?.onVersionCheckError(e.message ?: "Unknown error")
                }
                kotlinx.coroutines.delay(checkIntervalMs)
            }
        }
    }

    /**
     * Stop checking for updates
     */
    fun stopChecking() {
        checkJob?.cancel()
        checkJob = null
    }

    /**
     * Internal implementation - runs in coroutine context
     */
    private suspend fun checkForUpdateInternal() {
        val backendUrl = userPreferences.backendUrl.first()
        if (backendUrl.isBlank()) {
            Log.w(TAG, "Backend URL not configured")
            return
        }

        try {
            val connectionUrl = backendUrl
                .replace("ws://", "http://")
                .replace("wss://", "https://")
                .trimEnd('/') + "/api/version"

            Log.d(TAG, "Checking version at: $connectionUrl")

            val url = URL(connectionUrl)
            val connection = url.openConnection() as HttpsURLConnection

            connection.requestMethod = "GET"
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("Accept", "application/json")

            val responseCode = connection.responseCode

            if (responseCode == HttpsURLConnection.HTTP_OK) {
                val inputStream = connection.inputStream
                val response = inputStream.bufferedReader().use { it.readText() }
                inputStream.close()

                val versionInfo = json.decodeFromString(VersionInfo.serializer(), response)

                Log.i(TAG, "Version check: local=${currentVersionCode}, available=${versionInfo.versionCode}")

                // Check if update is required (force update)
                if (versionInfo.requiresUpdate(currentVersionCode)) {
                    Log.i(TAG, "Force update required to v${versionInfo.versionCode}")
                    callback?.onUpdateAvailable(versionInfo, true)
                } else if (versionInfo.versionCode > currentVersionCode) {
                    // Optional update available
                    Log.i(TAG, "Optional update available to v${versionInfo.versionCode}")
                    callback?.onUpdateAvailable(versionInfo, false)
                } else {
                    Log.d(TAG, "App is up to date")
                }
            } else {
                Log.w(TAG, "Version check failed with HTTP $responseCode")
                callback?.onVersionCheckError("HTTP $responseCode")
            }

            connection.disconnect()
        } catch (e: Exception) {
            Log.e(TAG, "Version check failed", e)
            callback?.onVersionCheckError(e.message ?: "Network error")
        }
    }

    /**
     * Manually trigger a version check (public API)
     */
    fun checkForUpdate() {
        scope.launch {
            checkForUpdateInternal()
        }
    }

    /**
     * Cleanup resources
     */
    fun shutdown() {
        stopChecking()
        scope.cancel()
    }
}