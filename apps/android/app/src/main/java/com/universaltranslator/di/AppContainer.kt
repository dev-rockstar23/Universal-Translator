package com.universaltranslator.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import com.universaltranslator.data.SessionDatabase
import com.universaltranslator.data.SessionRepository
import com.universaltranslator.data.SubtitleEventDao
import com.universaltranslator.preferences.UserPreferences
import com.universaltranslator.websocket.WebSocketClient
import com.universaltranslator.audio.AudioCaptureManager
import com.universaltranslator.overlay.OverlayManager

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_preferences")

class AppContainer(private val context: Context) {

    // DataStore for user preferences
    val dataStore: DataStore<Preferences> = context.dataStore

    // UserPreferences wrapper
    val userPreferences = UserPreferences(dataStore)

    // Room database
    val database = Room.databaseBuilder(
        context,
        SessionDatabase::class.java,
        "session_database"
    ).fallbackToDestructiveMigration().build()

    // Repository
    val sessionRepository = SessionRepository(
        database.sessionDao(),
        database.subtitleEventDao()
    )

    // WebSocket client
    val webSocketClient = WebSocketClient(userPreferences)

    // Audio capture manager
    val audioCaptureManager = AudioCaptureManager(context, webSocketClient)

    // Overlay manager
    val overlayManager = OverlayManager(context)
}