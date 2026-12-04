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
    private val collegeId: String,
    private val collegeOwnerId: String = ""
) {

    constructor(context: Context, collegeId: String, collegeOwnerId: String = "") : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        collegeId,
        collegeOwnerId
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

    private suspend fun requireCollegeOwner(): String {
        val uid = requireUserId()
        if (collegeOwnerId.isNotBlank() && collegeOwnerId != uid) {
            throw SecurityException(OWNER_ONLY_CHANNEL_ERROR)
        }
        val collegeDoc = db.collection("colleges").document(collegeId).get().await()
        val authoritativeOwnerId = collegeDoc.getString("ownerId").orEmpty()
        if (authoritativeOwnerId.isBlank() || authoritativeOwnerId != uid) {
            throw SecurityException(OWNER_ONLY_CHANNEL_ERROR)
        }
        return uid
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
        val cleanOld = oldChannel.trim()
        val cleanNew = newChannel.trim().take(100)
        if (isProtectedChannelName(cleanOld) || isProtectedChannelName(cleanNew)) {
            return Result.failure(IllegalArgumentException(PROTECTED_CHANNEL_ERROR))
        }
        if (cleanOld.isBlank() || cleanNew.isBlank() || cleanOld.equals(cleanNew, ignoreCase = true)) {
            return Result.success(0)
        }

        val path = "colleges/$collegeId/discussion_messages"
        return try {
            requireCollegeOwner()
            val snapshot = messagesCollection()
                .whereEqualTo("channel", cleanOld)
                .get()
                .await()

            var migratedCount = 0
            for (doc in snapshot.documents) {
                doc.reference.update(mapOf("channel" to cleanNew)).await()
                migratedCount++
            }
            Result.success(migratedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            Result.failure(e)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteUserMessagesInChannel(channel: String): Result<Int> {
        val cleanChannel = channel.trim()
        if (isProtectedChannelName(cleanChannel)) {
            return Result.failure(IllegalArgumentException(PROTECTED_CHANNEL_ERROR))
        }
        if (cleanChannel.isBlank()) return Result.success(0)

        val path = "colleges/$collegeId/discussion_messages"
        return try {
            requireCollegeOwner()
            val snapshot = messagesCollection()
                .whereEqualTo("channel", cleanChannel)
                .get()
                .await()

            var deletedCount = 0
            for (doc in snapshot.documents) {
                doc.reference.delete().await()
                deletedCount++
            }
            Result.success(deletedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            Result.failure(e)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    companion object {
        const val MAX_MESSAGE_LENGTH = 5000
        const val OWNER_ONLY_CHANNEL_ERROR =
            "Only the college creator/owner can rename or delete custom Discuss channels."
        const val PROTECTED_CHANNEL_ERROR =
            "Default Discuss channels (#General, #exam-prep, #notes-exchange) are protected and cannot be renamed or deleted."

        private val PROTECTED_CHANNEL_KEYS = setOf("general", "exam-prep", "notes-exchange")

        fun isProtectedChannelName(channel: String): Boolean {
            return channel.trim().removePrefix("#").lowercase() in PROTECTED_CHANNEL_KEYS
        }
    }
}
