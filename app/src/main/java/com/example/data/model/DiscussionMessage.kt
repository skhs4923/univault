package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class DiscussionMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val collegeId: String = "",
    val userName: String = "",
    val channel: String = "General",
    val text: String = "",
    val isEdited: Boolean = false,
    @ServerTimestamp val editedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)
