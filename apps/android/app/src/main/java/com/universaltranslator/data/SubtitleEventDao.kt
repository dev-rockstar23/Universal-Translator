package com.universaltranslator.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Dao
interface SubtitleEventDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(events: List<SubtitleEvent>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: SubtitleEvent)

    @Query("SELECT * FROM subtitle_events WHERE session_id = :sessionId ORDER BY sequence ASC")
    fun getBySessionId(sessionId: UUID): Flow<List<SubtitleEvent>>

    @Query("SELECT * FROM subtitle_events WHERE session_id = :sessionId AND sequence > :lastSequence ORDER BY sequence ASC")
    suspend fun getAfterSequence(sessionId: UUID, lastSequence: Int): List<SubtitleEvent>

    @Query("SELECT MAX(sequence) FROM subtitle_events WHERE session_id = :sessionId")
    suspend fun getMaxSequence(sessionId: UUID): Int?

    @Query("DELETE FROM subtitle_events WHERE session_id = :sessionId")
    suspend fun deleteBySessionId(sessionId: UUID)
}