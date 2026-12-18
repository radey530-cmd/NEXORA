package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CachedConversationEntity::class,
        CachedMessageEntity::class,
        MediaTransferEntity::class,
        NetGuardLogEntity::class,
        NearbyTransferEntity::class,
        CallHistoryEntity::class,
        VerifiedSafetyNumberEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class NexoraDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun mediaTransferDao(): MediaTransferDao
    abstract fun netGuardDao(): NetGuardDao
    abstract fun nearbyDao(): NearbyDao
    abstract fun callHistoryDao(): CallHistoryDao
    abstract fun safetyNumberDao(): SafetyNumberDao

    companion object {
        @Volatile
        private var INSTANCE: NexoraDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cached_conversations ADD COLUMN lastSyncedAtMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE cached_messages ADD COLUMN deletedAtMs INTEGER")
                db.execSQL("ALTER TABLE cached_messages ADD COLUMN retryCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE cached_messages ADD COLUMN nextRetryAtMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE cached_messages ADD COLUMN lastError TEXT")
                db.execSQL("ALTER TABLE cached_messages ADD COLUMN updatedAtMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE cached_messages SET updatedAtMs = createdAtMs WHERE updatedAtMs = 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_cached_messages_conversationId_createdAtMs ON cached_messages (conversationId, createdAtMs)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_cached_messages_clientUuid ON cached_messages (clientUuid)")
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_cached_messages_status_retry ON cached_messages (deliveryStatus, nextRetryAtMs)")
            }
        }

        fun getInstance(context: Context): NexoraDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NexoraDatabase::class.java,
                    "nexora_local.db"
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
        }
    }
}
