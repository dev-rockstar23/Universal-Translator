package com.universaltranslator.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Index
import java.util.UUID

@Entity(
    tableName = "translation_sessions",
    indices = [Index(value = ["user_id", "created_at"])]
)
data class TranslationSession(
    @PrimaryKey val id: UUID = UUID.randomUUID(),
    val user_id: UUID,
    val source_language: String,
    val target_language: String,
    val status: String, // CREATED, ACTIVE, PAUSED, STOPPED, ERROR
    val created_at: Long = System.currentTimeMillis(),
    val updated_at: Long = System.currentTimeMillis(),
    val ended_at: Long? = null,
    val backend_session_id: String? = null
)

@Entity(
    tableName = "subtitle_events",
    indices = [Index(value = ["session_id", "sequence"])]
)
data class SubtitleEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val session_id: UUID,
    val sequence: Int,
    val segment_id: String,
    val original_text: String,
    val translated_text: String,
    val source_language: String,
    val target_language: String,
    val is_final: Boolean,
    val start_time_ms: Long,
    val end_time_ms: Long,
    val confidence: Float,
    val created_at: Long = System.currentTimeMillis()
)