package com.universaltranslator

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.room.Room
import com.universaltranslator.data.SessionDatabase
import com.universaltranslator.data.SessionRepository
import com.universaltranslator.di.AppContainer
import com.universaltranslator.preferences.UserPreferences

class UniversalTranslatorApplication : Application() {

    private lateinit var appContainer: AppContainer

    override fun onCreate() {
        super.onCreate()

        // Initialize AppContainer with dependencies
        appContainer = AppContainer(this)

        // Observe lifecycle for background/foreground transitions if needed
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                // App moved to foreground
            }

            override fun onStop(owner: LifecycleOwner) {
                // App moved to background
            }
        })
    }

    // Provide access to the container for dependency injection
    fun getAppContainer(): AppContainer = appContainer
}