package com.universaltranslator.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_preferences")

class UserPreferences(private val dataStore: DataStore<Preferences>) {

    companion object {
        operator fun invoke(context: Context): UserPreferences = UserPreferences(context.dataStore)
    }

    // Keys
    private val backendUrlKey = stringPreferencesKey("backend_url")
    private val authTokenKey = stringPreferencesKey("auth_token")
    private val userIdKey = stringPreferencesKey("user_id")
    private val targetLanguageKey = stringPreferencesKey("target_language")
    private val fontSizeKey = stringPreferencesKey("font_size")
    private val overlayPositionKey = stringPreferencesKey("overlay_position")
    private val showOriginalTextKey = stringPreferencesKey("show_original_text")

    // Default values
    private val DEFAULT_BACKEND_URL = "ws://10.0.2.2:8000" // Android emulator localhost
    private val DEFAULT_TARGET_LANGUAGE = "en"
    private val DEFAULT_FONT_SIZE = "16"
    private val DEFAULT_OVERLAY_POSITION = "bottom"
    private val DEFAULT_SHOW_ORIGINAL_TEXT = "true"

    // Backend URL
    val backendUrl: Flow<String> = dataStore.data
        .map { preferences: Preferences -> preferences[backendUrlKey] ?: DEFAULT_BACKEND_URL }

    suspend fun setBackendUrl(url: String) = dataStore.edit { it[backendUrlKey] = url }

    // Auth token
    val authToken: Flow<String?> = dataStore.data
        .map { preferences: Preferences -> preferences[authTokenKey] }

    suspend fun setAuthToken(token: String?) = dataStore.edit {
        if (token != null) it[authTokenKey] = token else it.remove(authTokenKey)
    }

    // User ID
    val userId: Flow<String?> = dataStore.data
        .map { preferences: Preferences -> preferences[userIdKey] }

    suspend fun setUserId(id: String?) = dataStore.edit {
        if (id != null) it[userIdKey] = id else it.remove(userIdKey)
    }

    // Target language
    val targetLanguage: Flow<String> = dataStore.data
        .map { preferences: Preferences -> preferences[targetLanguageKey] ?: DEFAULT_TARGET_LANGUAGE }

    suspend fun setTargetLanguage(lang: String) = dataStore.edit { it[targetLanguageKey] = lang }

    // Font size
    val fontSize: Flow<Int> = dataStore.data
        .map { preferences: Preferences -> (preferences[fontSizeKey] ?: DEFAULT_FONT_SIZE).toIntOrNull() ?: 16 }

    suspend fun setFontSize(size: Int) = dataStore.edit { it[fontSizeKey] = size.toString() }

    // Overlay position
    val overlayPosition: Flow<String> = dataStore.data
        .map { preferences: Preferences -> preferences[overlayPositionKey] ?: DEFAULT_OVERLAY_POSITION }

    suspend fun setOverlayPosition(position: String) = dataStore.edit { it[overlayPositionKey] = position }

    // Show original text
    val showOriginalText: Flow<Boolean> = dataStore.data
        .map { preferences: Preferences -> (preferences[showOriginalTextKey] ?: DEFAULT_SHOW_ORIGINAL_TEXT).toBoolean() }

    suspend fun setShowOriginalText(show: Boolean) = dataStore.edit { it[showOriginalTextKey] = show.toString() }

    // Clear all (logout)
    suspend fun clearAll() = dataStore.edit { it.clear() }
}