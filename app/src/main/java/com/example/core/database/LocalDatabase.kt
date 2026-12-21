package com.example.core.database

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "cached_conversations")
data class CachedConversationEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val title: String,
    val lastMessagePreview: String,
    val archived: Boolean,
    val pinned: Boolean,
    val messageCount: Long,
    val modelUsed: String,
    val updatedAtMillis: Long,
)

@Entity(tableName = "cached_messages")
data class CachedMessageEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val conversationId: String,
    val role: String,
    val text: String,
    val modality: String,
    val modelName: String?,
    val createdAtMillis: Long,
)

@Dao
interface NovaCacheDao {
    @Query("SELECT * FROM cached_conversations WHERE userId = :uid ORDER BY pinned DESC, updatedAtMillis DESC")
    fun observeConversations(uid: String): Flow<List<CachedConversationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversations(items: List<CachedConversationEntity>)

    @Query("DELETE FROM cached_conversations WHERE id = :id")
    suspend fun deleteConversation(id: String)

    @Query("SELECT * FROM cached_messages WHERE userId = :uid AND conversationId = :convId ORDER BY createdAtMillis ASC")
    fun observeMessages(uid: String, convId: String): Flow<List<CachedMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessages(items: List<CachedMessageEntity>)

    @Query("SELECT * FROM cached_messages WHERE userId = :uid AND text LIKE '%' || :query || '%' ORDER BY createdAtMillis DESC LIMIT 20")
    suspend fun searchMessages(uid: String, query: String): List<CachedMessageEntity>

    @Query("DELETE FROM cached_conversations WHERE userId = :uid")
    suspend fun clearUserConversations(uid: String)

    @Query("DELETE FROM cached_messages WHERE userId = :uid")
    suspend fun clearUserMessages(uid: String)
}

@Entity(tableName = "app_profiles")
data class AppProfileEntity(
    @PrimaryKey val packageName: String,
    val appName: String,
    val category: String,
    val versionSeen: String,
    val knownDeepLinks: String,
    val navigationHints: String,
    val reliabilityScore: Float,
    val updatedAtMillis: Long,
)

@Entity(tableName = "workflow_knowledge")
data class WorkflowKnowledgeEntity(
    @PrimaryKey val id: String,
    val title: String,
    val targetApp: String,
    val goalKeywords: String,
    val stepsSummary: String,
    val successCount: Int,
    val failureCount: Int,
    val confidence: Float,
    val updatedAtMillis: Long,
)

@Entity(tableName = "android_knowledge")
data class AndroidKnowledgeEntity(
    @PrimaryKey val id: String,
    val topic: String,
    val keywords: String,
    val content: String,
    val minApiLevel: Int,
    val priority: Int,
)

@Entity(tableName = "agent_tasks")
data class AgentTaskEntity(
    @PrimaryKey val taskId: String,
    val objective: String,
    val workerRole: String,
    val status: String,
    val priority: Int,
    val progressPercent: Int,
    val currentStep: String,
    val resultSummary: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
)

@Entity(tableName = "activity_logs")
data class ActivityLogEntity(
    @PrimaryKey val id: String,
    val timestampMillis: Long,
    val taskId: String?,
    val workerRole: String,
    val action: String,
    val target: String,
    val status: String,
    val redactedDetails: String,
    val durationMs: Long,
)

@Dao
interface KnowledgeDao {
    @Query("SELECT * FROM app_profiles WHERE appName LIKE '%' || :query || '%' OR packageName LIKE '%' || :query || '%' OR navigationHints LIKE '%' || :query || '%' LIMIT 10")
    suspend fun searchAppProfiles(query: String): List<AppProfileEntity>

    @Query("SELECT * FROM app_profiles ORDER BY appName ASC")
    fun observeAppProfiles(): Flow<List<AppProfileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAppProfiles(items: List<AppProfileEntity>)

    @Query("SELECT * FROM workflow_knowledge WHERE title LIKE '%' || :query || '%' OR goalKeywords LIKE '%' || :query || '%' OR targetApp LIKE '%' || :query || '%' ORDER BY confidence DESC, successCount DESC LIMIT 10")
    suspend fun searchWorkflows(query: String): List<WorkflowKnowledgeEntity>

    @Query("SELECT * FROM workflow_knowledge ORDER BY confidence DESC, updatedAtMillis DESC LIMIT 50")
    fun observeWorkflows(): Flow<List<WorkflowKnowledgeEntity>>

    @Query("SELECT * FROM workflow_knowledge WHERE id = :id LIMIT 1")
    suspend fun getWorkflowById(id: String): WorkflowKnowledgeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorkflow(item: WorkflowKnowledgeEntity)

    @Query("SELECT * FROM android_knowledge WHERE topic LIKE '%' || :query || '%' OR keywords LIKE '%' || :query || '%' OR content LIKE '%' || :query || '%' ORDER BY priority DESC LIMIT 10")
    suspend fun searchAndroidKnowledge(query: String): List<AndroidKnowledgeEntity>

    @Query("SELECT COUNT(*) FROM android_knowledge")
    suspend fun countAndroidKnowledge(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAndroidKnowledge(items: List<AndroidKnowledgeEntity>)
}

@Dao
interface AgentOpsDao {
    @Query("SELECT * FROM agent_tasks ORDER BY updatedAtMillis DESC LIMIT 50")
    fun observeTasks(): Flow<List<AgentTaskEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: AgentTaskEntity)

    @Query("SELECT * FROM activity_logs ORDER BY timestampMillis DESC LIMIT 200")
    fun observeLogs(): Flow<List<ActivityLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: ActivityLogEntity)

    @Query("DELETE FROM activity_logs WHERE timestampMillis < :cutoffMs")
    suspend fun pruneLogsOlderThan(cutoffMs: Long)
}

@Database(
    entities = [
        CachedConversationEntity::class,
        CachedMessageEntity::class,
        AppProfileEntity::class,
        WorkflowKnowledgeEntity::class,
        AndroidKnowledgeEntity::class,
        AgentTaskEntity::class,
        ActivityLogEntity::class,
    ],
    version = 2,
    exportSchema = false
)
abstract class NovaRoomDatabase : RoomDatabase() {
    abstract fun cacheDao(): NovaCacheDao
    abstract fun knowledgeDao(): KnowledgeDao
    abstract fun agentOpsDao(): AgentOpsDao

    companion object {
        @Volatile
        private var INSTANCE: NovaRoomDatabase? = null

        fun getInstance(context: Context): NovaRoomDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NovaRoomDatabase::class.java,
                    "nova_live_cache.db"
                ).fallbackToDestructiveMigration(dropAllTables = true).build().also {
                    INSTANCE = it
                }
            }
        }
    }
}
