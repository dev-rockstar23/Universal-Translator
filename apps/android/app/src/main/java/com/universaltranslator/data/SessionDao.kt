package com.universaltranslator.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Dao
interface SessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: TranslationSession)

    @Update
    suspend fun update(session: TranslationSession)

    @Query("SELECT * FROM translation_sessions WHERE id = :id")
    suspend fun getById(id: UUID): TranslationSession?

    @Query("SELECT * FROM translation_sessions WHERE user_id = :userId ORDER BY created_at DESC")
    fun getAllByUserId(userId: UUID): Flow<List<TranslationSession>>

    @Query("SELECT * FROM translation_sessions WHERE user_id = :userId AND status IN ('CREATED', 'ACTIVE', 'PAUSED') ORDER BY created_at DESC")
    fun getActiveSessions(userId: UUID): Flow<List<TranslationSession>>

    @Query("SELECT * FROM translation_sessions WHERE backend_session_id = :backendSessionId")
    suspend fun getByBackendSessionId(backendSessionId: String): TranslationSession?

    @Query("DELETE FROM translation_sessions WHERE id = :id")
    suspend fun delete(id: UUID)
}