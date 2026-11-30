package com.universaltranslator.data

import androidx.lifecycle.LiveData
import androidx.lifecycle.asLiveData
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class SessionRepository(
    private val sessionDao: SessionDao,
    private val subtitleEventDao: SubtitleEventDao
) {

    suspend fun insertSession(sessionId: String, targetLanguage: String): TranslationSession {
        val session = TranslationSession(
            user_id = java.util.UUID.randomUUID(),
            source_language = "auto",
            target_language = targetLanguage,
            status = "CREATED",
            backend_session_id = sessionId
        )
        sessionDao.insert(session)
        return session
    }

    suspend fun createSession(
        userId: UUID,
        sourceLanguage: String,
        targetLanguage: String,
        backendSessionId: String? = null
    ): TranslationSession {
        val session = TranslationSession(
            user_id = userId,
            source_language = sourceLanguage,
            target_language = targetLanguage,
            status = "CREATED",
            backend_session_id = backendSessionId
        )
        sessionDao.insert(session)
        return session
    }

    suspend fun updateSession(session: TranslationSession) {
        sessionDao.update(session.copy(updated_at = System.currentTimeMillis()))
    }

    suspend fun setSessionStatus(sessionId: UUID, status: String) {
        sessionDao.getById(sessionId)?.let { session ->
            sessionDao.update(session.copy(status = status, updated_at = System.currentTimeMillis()))
        }
    }

    suspend fun endSession(sessionId: UUID) {
        sessionDao.getById(sessionId)?.let { session ->
            sessionDao.update(
                session.copy(
                    status = "STOPPED",
                    updated_at = System.currentTimeMillis(),
                    ended_at = System.currentTimeMillis()
                )
            )
        }
    }

    fun getAllSessions(userId: UUID): LiveData<List<TranslationSession>> =
        sessionDao.getAllByUserId(userId).asLiveData()

    fun getActiveSessions(userId: UUID): LiveData<List<TranslationSession>> =
        sessionDao.getActiveSessions(userId).asLiveData()

    suspend fun getSession(sessionId: UUID): TranslationSession? = sessionDao.getById(sessionId)

    suspend fun getSessionByBackendId(backendSessionId: String): TranslationSession? =
        sessionDao.getByBackendSessionId(backendSessionId)

    suspend fun saveSubtitleEvents(events: List<SubtitleEvent>) {
        subtitleEventDao.insertAll(events)
    }

    suspend fun saveSubtitleEvent(event: SubtitleEvent) {
        subtitleEventDao.insert(event)
    }

    fun getSubtitleEvents(sessionId: UUID): LiveData<List<SubtitleEvent>> =
        subtitleEventDao.getBySessionId(sessionId).asLiveData()

    suspend fun getSubtitleEventsAfterSequence(sessionId: UUID, lastSequence: Int): List<SubtitleEvent> =
        subtitleEventDao.getAfterSequence(sessionId, lastSequence)

    suspend fun getMaxSequence(sessionId: UUID): Int? = subtitleEventDao.getMaxSequence(sessionId)
}