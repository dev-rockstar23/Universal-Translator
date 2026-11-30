package com.universaltranslator.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import java.util.UUID

@Database(
    entities = [TranslationSession::class, SubtitleEvent::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class SessionDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao
    abstract fun subtitleEventDao(): SubtitleEventDao
}