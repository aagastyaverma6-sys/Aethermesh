package com.example.ai

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @androidx.room.PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val role: String,
    val content: String,
    val modelLabel: String,
    val viaVoice: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages ORDER BY timestampMs ASC, id ASC")
    fun observeAll(): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: ChatMessageEntity): Long

    @Query("DELETE FROM chat_messages")
    suspend fun clearAll()
}

@Database(entities = [ChatMessageEntity::class], version = 1, exportSchema = false)
abstract class AetherDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao

    companion object {
        @Volatile
        private var instance: AetherDatabase? = null

        fun getInstance(context: Context): AetherDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AetherDatabase::class.java,
                    "aether_local.db"
                ).build().also { instance = it }
            }
        }
    }
}

class ChatHistoryRepository(private val chatDao: ChatDao) {
    val messages: Flow<List<ChatMessageEntity>> = chatDao.observeAll()

    suspend fun saveMessage(
        role: String,
        content: String,
        modelLabel: String,
        viaVoice: Boolean = false
    ) {
        chatDao.insert(
            ChatMessageEntity(
                role = role,
                content = content,
                modelLabel = modelLabel,
                viaVoice = viaVoice
            )
        )
    }

    suspend fun clearHistory() {
        chatDao.clearAll()
    }
}
