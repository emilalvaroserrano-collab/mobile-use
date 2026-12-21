package com.example.core.database

import android.content.Context
import com.example.R
import com.example.core.common.GroundingSource
import com.example.core.common.MemoryCategory
import com.example.core.common.MessageModality
import com.example.core.common.ThemeMode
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
import java.util.UUID

class NovaRepository(
    private val db: FirebaseFirestore,
    private val roomDb: NovaRoomDatabase? = null,
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        roomDb = NovaRoomDatabase.getInstance(context.applicationContext)
    )

    private val auth = Firebase.auth

    fun currentUserIdOrNull(): String? = auth.currentUser?.uid?.takeIf { it.isNotBlank() }

    private fun requireUserId(): String =
        currentUserIdOrNull()
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    private fun safeId(): String = UUID.randomUUID().toString().replace("-", "")

    private fun <T> Flow<T>.handleFirestoreErrors(
        uid: String,
        op: OperationType,
        path: String
    ): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
        throw error
    }

    // ---- USER PROFILE ----

    suspend fun ensureUserProfile(defaultSystemInstruction: String): Result<Unit> {
        val uid = currentUserIdOrNull() ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            val docRef = userDoc(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val user = auth.currentUser
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to (user?.displayName?.take(100)?.ifBlank { "Nova User" } ?: "Nova User"),
                    "email" to user?.email?.take(200),
                    "photoUrl" to user?.photoUrl?.toString()?.take(1000),
                    "preferredVoice" to "Bodi",
                    "preferredModel" to "gemini-4-hydrogen",
                    "systemInstruction" to defaultSystemInstruction.take(4000),
                    "themeMode" to ThemeMode.DARK.name,
                    "liveCaptionsEnabled" to true,
                    "groundingEnabled" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeUserProfile(): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        emitAll(
            userDoc(uid).snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .handleFirestoreErrors(uid, OperationType.GET, "users/$uid")
        )
    }

    suspend fun updateUserProfile(
        preferredVoice: String? = null,
        preferredModel: String? = null,
        systemInstruction: String? = null,
        themeMode: ThemeMode? = null,
        liveCaptionsEnabled: Boolean? = null,
        groundingEnabled: Boolean? = null,
    ): Result<Unit> {
        val uid = currentUserIdOrNull() ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            preferredVoice?.let { updates["preferredVoice"] = it.take(40) }
            preferredModel?.let { updates["preferredModel"] = it.take(80) }
            systemInstruction?.let { updates["systemInstruction"] = it.take(4000) }
            themeMode?.let { updates["themeMode"] = it.name }
            liveCaptionsEnabled?.let { updates["liveCaptionsEnabled"] = it }
            groundingEnabled?.let { updates["groundingEnabled"] = it }
            userDoc(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // ---- CONVERSATIONS ----

    fun observeConversations(): Flow<List<Conversation>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/conversations"
        emitAll(
            userDoc(uid).collection("conversations")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    val list = snap.toObjects(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    roomDb?.cacheDao()?.upsertConversations(
                        list.map {
                            CachedConversationEntity(
                                id = it.id,
                                userId = uid,
                                title = it.title,
                                lastMessagePreview = it.lastMessagePreview,
                                archived = it.archived,
                                pinned = it.pinned,
                                messageCount = it.messageCount,
                                modelUsed = it.modelUsed,
                                updatedAtMillis = it.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                            )
                        }
                    )
                    list.sortedWith(compareByDescending<Conversation> { it.pinned }.thenByDescending { it.updatedAt?.seconds ?: 0L })
                }
                .handleFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun createConversation(
        title: String = "New conversation",
        modelUsed: String = "gemini-4-hydrogen"
    ): Result<String> {
        val uid = currentUserIdOrNull() ?: return Result.failure(IllegalStateException("Not signed in"))
        val convId = "conv_${safeId()}"
        val path = "users/$uid/conversations/$convId"
        return try {
            val payload = mapOf(
                "userId" to uid,
                "title" to title.trim().ifBlank { "New conversation" }.take(200),
                "lastMessagePreview" to "",
                "archived" to false,
                "pinned" to false,
                "messageCount" to 0L,
                "modelUsed" to modelUsed.take(80),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            userDoc(uid).collection("conversations").document(convId).set(payload).await()
            Result.success(convId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateConversation(
        conversationId: String,
        title: String? = null,
        summary: String? = null,
        archived: Boolean? = null,
        pinned: Boolean? = null,
        lastMessagePreview: String? = null,
        modelUsed: String? = null,
        incrementMessageCount: Boolean = false,
    ): Result<Unit> {
        val uid = currentUserIdOrNull() ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid/conversations/$conversationId"
        return try {
            require(conversationId.isNotBlank()) { "Conversation ID cannot be blank" }
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            title?.let { updates["title"] = it.trim().ifBlank { "Untitled" }.take(200) }
            summary?.let { updates["summary"] = it.take(1000) }
            archived?.let { updates["archived"] = it }
            pinned?.let { updates["pinned"] = it }
            lastMessagePreview?.let { updates["lastMessagePreview"] = it.take(400) }
            modelUsed?.let { updates["modelUsed"] = it.take(80) }
            if (incrementMessageCount) {
                updates["messageCount"] = FieldValue.increment(1L)
            }
            userDoc(uid).collection("conversations").document(conversationId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteConversation(conversationId: String): Result<Unit> {
        val uid = currentUserIdOrNull() ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid/conversations/$conversationId"
        return try {
            userDoc(uid).collection("conversations").document(conversationId).delete().await()
            roomDb?.cacheDao()?.deleteConversation(conversationId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // ---- MESSAGES ----

    fun observeMessages(conversationId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/conversations/$conversationId/messages"
        emitAll(
            userDoc(uid).collection("conversations").document(conversationId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    val list = snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    roomDb?.cacheDao()?.upsertMessages(
                        list.map {
                            CachedMessageEntity(
                                id = it.id,
                                userId = uid,
                                conversationId = conversationId,
                                role = it.role,
                                text = it.text,
                                modality = it.modality,
                                modelName = it.modelName,
                                createdAtMillis = it.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                            )
                        }
                    )
                    list
                }
                .handleFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun addMessage(
        conversationId: String,
        role: String,
        text: String,
        modality: MessageModality = MessageModality.TEXT,
        modelName: String? = null,
        latencyMs: Long? = null,
        toolCallName: String? = null,
        toolCallArgs: String? = null,
        toolCallResult: String? = null,
        sources: List<GroundingSource> = emptyList(),
    ): Result<String> {
        val uid = currentUserIdOrNull() ?: return Result.failure(IllegalStateException("Not signed in"))
        val msgId = "msg_${safeId()}"
        val path = "users/$uid/conversations/$conversationId/messages/$msgId"
        return try {
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "conversationId" to conversationId,
                "role" to role,
                "text" to text.take(50000),
                "modality" to modality.name,
                "modelName" to modelName?.take(80),
                "latencyMs" to latencyMs?.coerceIn(0L, 600000L),
                "toolCallName" to toolCallName?.take(120),
                "toolCallArgs" to toolCallArgs?.take(4000),
                "toolCallResult" to toolCallResult?.take(8000),
                "createdAt" to FieldValue.serverTimestamp(),
            )
            if (sources.isNotEmpty()) {
                payload["sources"] = sources.take(20).map {
                    mapOf("title" to it.title.take(150), "url" to it.url.take(500))
                }
            }
            userDoc(uid).collection("conversations").document(conversationId)
                .collection("messages").document(msgId)
                .set(payload.filterValues { it != null })
                .await()

            val preview = text.replace("\n", " ").trim().take(120)
            updateConversation(
                conversationId = conversationId,
                lastMessagePreview = preview,
                modelUsed = modelName,
                incrementMessageCount = true
            )
            Result.success(msgId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun searchLocalHistory(query: String): List<CachedMessageEntity> {
        val uid = currentUserIdOrNull() ?: return emptyList()
        return roomDb?.cacheDao()?.searchMessages(uid, query.trim()) ?: emptyList()
    }

    // ---- MEMORIES ----

    fun observeMemories(): Flow<List<UserMemory>> = flow {
        val uid = requireUserId()
        emitAll(
            userDoc(uid).collection("memories")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { it.toObjects(UserMemory::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .handleFirestoreErrors(uid, OperationType.LIST, "users/$uid/memories")
        )
    }

    suspend fun getMemoriesOnce(): List<UserMemory> {
        val uid = currentUserIdOrNull() ?: return emptyList()
        return try {
            userDoc(uid).collection("memories").limit(50).get().await()
                .toObjects(UserMemory::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "users/$uid/memories")
            emptyList()
        }
    }

    suspend fun saveMemory(key: String, content: String, category: MemoryCategory = MemoryCategory.GENERAL): Result<String> {
        val uid = currentUserIdOrNull() ?: return Result.failure(IllegalStateException("Not signed in"))
        val id = "mem_${safeId()}"
        val path = "users/$uid/memories/$id"
        return try {
            val payload = mapOf(
                "userId" to uid,
                "key" to key.trim().ifBlank { "memory" }.take(120),
                "content" to content.trim().take(2000),
                "category" to category.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            userDoc(uid).collection("memories").document(id).set(payload).await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMemory(memoryId: String): Result<Unit> {
        val uid = currentUserIdOrNull() ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            userDoc(uid).collection("memories").document(memoryId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid/memories/$memoryId")
            Result.failure(e)
        }
    }

    // ---- NOTES ----

    fun observeNotes(): Flow<List<NoteItem>> = flow {
        val uid = requireUserId()
        emitAll(
            userDoc(uid).collection("notes")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { it.toObjects(NoteItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .handleFirestoreErrors(uid, OperationType.LIST, "users/$uid/notes")
        )
    }

    suspend fun createNote(title: String, content: String): Result<String> {
        val uid = currentUserIdOrNull() ?: return Result.failure(IllegalStateException("Not signed in"))
        val id = "note_${safeId()}"
        return try {
            val payload = mapOf(
                "userId" to uid,
                "title" to title.trim().ifBlank { "Quick Note" }.take(200),
                "content" to content.take(10000),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            userDoc(uid).collection("notes").document(id).set(payload).await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$uid/notes/$id")
            Result.failure(e)
        }
    }

    suspend fun deleteNote(noteId: String): Result<Unit> {
        val uid = currentUserIdOrNull() ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            userDoc(uid).collection("notes").document(noteId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid/notes/$noteId")
            Result.failure(e)
        }
    }

    // ---- REMINDERS ----

    fun observeReminders(): Flow<List<ReminderItem>> = flow {
        val uid = requireUserId()
        emitAll(
            userDoc(uid).collection("reminders")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { it.toObjects(ReminderItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .handleFirestoreErrors(uid, OperationType.LIST, "users/$uid/reminders")
        )
    }

    suspend fun createReminder(title: String, notes: String? = null, dueTimeText: String? = null): Result<String> {
        val uid = currentUserIdOrNull() ?: return Result.failure(IllegalStateException("Not signed in"))
        val id = "rem_${safeId()}"
        return try {
            val payload = mapOf(
                "userId" to uid,
                "title" to title.trim().ifBlank { "Reminder" }.take(200),
                "notes" to notes?.take(2000),
                "dueTimeText" to dueTimeText?.take(120),
                "completed" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            userDoc(uid).collection("reminders").document(id).set(payload).await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$uid/reminders/$id")
            Result.failure(e)
        }
    }

    suspend fun toggleReminder(reminderId: String, completed: Boolean): Result<Unit> {
        val uid = currentUserIdOrNull() ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            userDoc(uid).collection("reminders").document(reminderId)
                .update(mapOf("completed" to completed, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid/reminders/$reminderId")
            Result.failure(e)
        }
    }

    suspend fun deleteReminder(reminderId: String): Result<Unit> {
        val uid = currentUserIdOrNull() ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            userDoc(uid).collection("reminders").document(reminderId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid/reminders/$reminderId")
            Result.failure(e)
        }
    }

    // ---- TOOL EXECUTION LOGS ----

    fun observeToolLogs(): Flow<List<ToolExecutionLog>> = flow {
        val uid = requireUserId()
        emitAll(
            userDoc(uid).collection("tool_logs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(100)
                .snapshots()
                .map { it.toObjects(ToolExecutionLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .handleFirestoreErrors(uid, OperationType.LIST, "users/$uid/tool_logs")
        )
    }

    suspend fun logToolExecution(
        conversationId: String?,
        toolName: String,
        argumentsText: String,
        resultText: String,
        status: String,
        durationMs: Long
    ): Result<Unit> {
        val uid = currentUserIdOrNull() ?: return Result.failure(IllegalStateException("Not signed in"))
        val id = "log_${safeId()}"
        return try {
            val payload = mapOf(
                "userId" to uid,
                "conversationId" to conversationId?.take(128),
                "toolName" to toolName.take(120),
                "argumentsText" to argumentsText.take(4000),
                "resultText" to resultText.take(8000),
                "status" to status.take(20),
                "durationMs" to durationMs.coerceIn(0L, 600000L),
                "createdAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            userDoc(uid).collection("tool_logs").document(id).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$uid/tool_logs/$id")
            Result.failure(e)
        }
    }
}
