package com.example.core.database

import androidx.annotation.Keep
import com.example.core.common.GroundingSource
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val photoUrl: String? = null,
    val preferredVoice: String = "Bodi",
    val preferredModel: String = "gemini-4-hydrogen",
    val systemInstruction: String = "",
    val themeMode: String = "DARK",
    val liveCaptionsEnabled: Boolean = true,
    val groundingEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "New Conversation",
    val summary: String? = null,
    val lastMessagePreview: String = "",
    val archived: Boolean = false,
    val pinned: Boolean = false,
    val messageCount: Long = 0L,
    val modelUsed: String = "gemini-4-hydrogen",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val conversationId: String = "",
    val role: String = "user",
    val text: String = "",
    val modality: String = "TEXT",
    val modelName: String? = null,
    val latencyMs: Long? = null,
    val toolCallName: String? = null,
    val toolCallArgs: String? = null,
    val toolCallResult: String? = null,
    val sources: List<Map<String, String>> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun parsedSources(): List<GroundingSource> = sources.mapNotNull { map ->
        val url = map["url"] ?: return@mapNotNull null
        val title = map["title"] ?: url
        GroundingSource(title = title, url = url)
    }
}

@Keep
@IgnoreExtraProperties
data class UserMemory(
    @DocumentId val id: String = "",
    val userId: String = "",
    val key: String = "",
    val content: String = "",
    val category: String = "GENERAL",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class NoteItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val content: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ReminderItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val notes: String? = null,
    val dueTimeText: String? = null,
    val completed: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ToolExecutionLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val conversationId: String? = null,
    val toolName: String = "",
    val argumentsText: String = "{}",
    val resultText: String = "",
    val status: String = "SUCCESS",
    val durationMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
)
