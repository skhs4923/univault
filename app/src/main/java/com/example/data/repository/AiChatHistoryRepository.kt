package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.AiChatSession
import com.example.util.OperationType
import com.example.util.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class AiChatHistoryRepository(
    private val db: FirebaseFirestore,
    private val collegeId: String
) {
    constructor(context: Context, collegeId: String) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        collegeId
    )

    private val auth = Firebase.auth

    private fun sessionsCollection() =
        db.collection("colleges")
            .document(collegeId)
            .collection("ai_chat_sessions")

    private fun requireUserId(): String {
        require(collegeId.isNotBlank()) { "A college must be unlocked and selected first." }
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google to access AI chat history.")
    }

    fun observeSessions(): Flow<List<AiChatSession>> = flow {
        val uid = requireUserId()
        val path = "colleges/$collegeId/ai_chat_sessions"
        emitAll(
            sessionsCollection()
                .whereEqualTo("userId", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents
                        .mapNotNull { doc ->
                            doc.toObject(
                                AiChatSession::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )
                        }
                        .sortedByDescending { session ->
                            (session.updatedAt ?: session.createdAt)?.toDate()?.time ?: Long.MAX_VALUE
                        }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (firestoreError != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(firestoreError, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createSession(session: AiChatSession): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val docRef = sessionsCollection().document()
        val safeTitle = session.title.trim().ifBlank { AiChatSession.DEFAULT_TITLE }
            .take(AiChatSession.MAX_TITLE_LENGTH)
        val safePreview = session.lastMessagePreview.trim()
            .take(AiChatSession.MAX_PREVIEW_LENGTH)
        val safeCount = session.messageCount.coerceIn(0, AiChatSession.MAX_MESSAGE_COUNT)
        val safeJson = session.messagesJson.take(AiChatSession.MAX_MESSAGES_JSON_LENGTH)

        val payload = mapOf<String, Any?>(
            "userId" to uid,
            "collegeId" to collegeId,
            "title" to safeTitle,
            "lastMessagePreview" to safePreview,
            "messageCount" to safeCount,
            "messagesJson" to safeJson,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }

        return try {
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateSession(session: AiChatSession): Result<Unit> {
        try {
            requireUserId()
            require(session.id.isNotBlank()) { "Session ID must not be blank for update." }
        } catch (e: Exception) {
            return Result.failure(e)
        }

        val docRef = sessionsCollection().document(session.id)
        val safeTitle = session.title.trim().ifBlank { AiChatSession.DEFAULT_TITLE }
            .take(AiChatSession.MAX_TITLE_LENGTH)
        val safePreview = session.lastMessagePreview.trim()
            .take(AiChatSession.MAX_PREVIEW_LENGTH)
        val safeCount = session.messageCount.coerceIn(0, AiChatSession.MAX_MESSAGE_COUNT)
        val safeJson = session.messagesJson.take(AiChatSession.MAX_MESSAGES_JSON_LENGTH)

        val updates = mapOf<String, Any?>(
            "title" to safeTitle,
            "lastMessagePreview" to safePreview,
            "messageCount" to safeCount,
            "messagesJson" to safeJson,
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }

        return try {
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteSession(sessionId: String): Result<Unit> {
        try {
            requireUserId()
            require(sessionId.isNotBlank()) { "Session ID must not be blank for delete." }
        } catch (e: Exception) {
            return Result.failure(e)
        }

        val docRef = sessionsCollection().document(sessionId)
        return try {
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }
}
