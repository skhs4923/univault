package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.DiscussionMessage
import com.example.util.OperationType
import com.example.util.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class DiscussionRepository(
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

    private fun messagesCollection() =
        db.collection("colleges")
            .document(collegeId)
            .collection("discussion_messages")

    private fun requireUserId(): String {
        require(collegeId.isNotBlank()) { "A college must be unlocked and selected first." }
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google to use discussions.")
    }

    fun observeMessages(channel: String): Flow<List<DiscussionMessage>> = flow {
        val uid = requireUserId()
        val path = "colleges/$collegeId/discussion_messages"
        emitAll(
            messagesCollection()
                .whereEqualTo("channel", channel)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull { doc ->
                        doc.toObject(
                            DiscussionMessage::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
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

    fun observeRecentMessages(limit: Long = 50): Flow<List<DiscussionMessage>> = flow {
        val uid = requireUserId()
        val path = "colleges/$collegeId/discussion_messages"
        emitAll(
            messagesCollection()
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(limit)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull { doc ->
                        doc.toObject(
                            DiscussionMessage::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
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

    suspend fun sendMessage(channel: String, text: String) {
        val uid = requireUserId()
        val trimmed = text.trim().take(MAX_MESSAGE_LENGTH)
        require(trimmed.isNotBlank()) { "Message cannot be empty." }
        val userName = (auth.currentUser?.displayName?.trim()?.ifBlank { null } ?: "Student").take(100)
        val docRef = messagesCollection().document()
        val payload = mapOf(
            "userId" to uid,
            "collegeId" to collegeId,
            "userName" to userName,
            "channel" to channel.trim().take(100),
            "text" to trimmed,
            "createdAt" to FieldValue.serverTimestamp()
        )
        try {
            docRef.set(payload).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            throw e
        }
    }

    suspend fun editMessage(messageId: String, newText: String): Result<Unit> {
        val trimmed = newText.trim().take(MAX_MESSAGE_LENGTH)
        try {
            requireUserId()
            require(messageId.isNotBlank()) { "Message ID must not be blank." }
            require(trimmed.isNotBlank()) { "Message text cannot be empty." }
        } catch (e: Exception) {
            return Result.failure(e)
        }

        val docRef = messagesCollection().document(messageId)
        val updates = mapOf<String, Any>(
            "text" to trimmed,
            "isEdited" to true,
            "editedAt" to FieldValue.serverTimestamp()
        )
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

    suspend fun deleteMessage(messageId: String): Result<Unit> {
        try {
            requireUserId()
            require(messageId.isNotBlank()) { "Message ID must not be blank." }
        } catch (e: Exception) {
            return Result.failure(e)
        }

        val docRef = messagesCollection().document(messageId)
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

    suspend fun migrateUserMessagesChannel(oldChannel: String, newChannel: String): Result<Int> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanOld = oldChannel.trim()
        val cleanNew = newChannel.trim().take(100)
        if (cleanOld.isBlank() || cleanNew.isBlank() || cleanOld == cleanNew) {
            return Result.success(0)
        }

        val path = "colleges/$collegeId/discussion_messages"
        return try {
            val snapshot = messagesCollection()
                .whereEqualTo("channel", cleanOld)
                .get()
                .await()

            val ownedDocs = snapshot.documents.filter { it.getString("userId") == uid }
            var migratedCount = 0
            val fallbackName = (auth.currentUser?.displayName?.trim()?.ifBlank { null } ?: "Student").take(100)

            for (doc in ownedDocs) {
                val text = doc.getString("text")?.trim().orEmpty().take(MAX_MESSAGE_LENGTH)
                if (text.isBlank()) continue
                val userName = doc.getString("userName")?.trim()?.ifBlank { fallbackName }?.take(100) ?: fallbackName
                val newDocRef = messagesCollection().document()
                val payload = mapOf(
                    "userId" to uid,
                    "collegeId" to collegeId,
                    "userName" to userName,
                    "channel" to cleanNew,
                    "text" to text,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                newDocRef.set(payload).await()
                doc.reference.delete().await()
                migratedCount++
            }
            Result.success(migratedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteUserMessagesInChannel(channel: String): Result<Int> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanChannel = channel.trim()
        if (cleanChannel.isBlank()) return Result.success(0)

        val path = "colleges/$collegeId/discussion_messages"
        return try {
            val snapshot = messagesCollection()
                .whereEqualTo("channel", cleanChannel)
                .get()
                .await()

            val ownedDocs = snapshot.documents.filter { it.getString("userId") == uid }
            var deletedCount = 0
            for (doc in ownedDocs) {
                doc.reference.delete().await()
                deletedCount++
            }
            Result.success(deletedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    companion object {
        const val MAX_MESSAGE_LENGTH = 5000
    }
}
