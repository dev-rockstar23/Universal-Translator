package com.universaltranslator.core

import kotlinx.serialization.Serializable

/**
 * Represents version information from the backend API.
 * The backend exposes this via GET /api/version
 */
@Serializable
data class VersionInfo(
    val versionName: String = "1.0.0",
    val versionCode: Int = 1,
    val downloadUrl: String = "/app-debug.apk",
    val releaseNotes: String = "Initial release",
    val forceUpdate: Boolean = false,
    val minSupportedVersionCode: Int = 1,
    val updatedAt: String = ""
) {
    /**
     * Check if this version requires mandatory update
     */
    fun requiresUpdate(currentVersionCode: Int): Boolean {
        return forceUpdate && versionCode > currentVersionCode
    }

    /**
     * Check if the current app version is supported
     */
    fun isVersionSupported(currentVersionCode: Int): Boolean {
        return currentVersionCode >= minSupportedVersionCode
    }
}