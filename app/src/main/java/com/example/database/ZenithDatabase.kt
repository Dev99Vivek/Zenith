package com.example.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object ZenithDatabaseMigrations {
    /**
     * Explicit migration template ensuring user focus history is never overwritten
     * or dropped during schema upgrades. Add future migrations (e.g. MIGRATION_1_2) here.
     */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // Reserved for future additive schema changes; never drops existing user tables.
        }
    }

    val ALL_MIGRATIONS: Array<Migration> = emptyArray()
}

@Database(
    entities = [
        FocusSessionEntity::class,
        FocusSessionSegmentEntity::class,
        LegacyFocusRecordEntity::class,
        TaskEntity::class,
        MoodEntryEntity::class,
        BlockedAppEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class ZenithDatabase : RoomDatabase() {
    abstract fun focusSessionDao(): FocusSessionDao
    abstract fun taskDao(): TaskDao
    abstract fun moodDao(): MoodDao
    abstract fun blockedAppDao(): BlockedAppDao

    companion object {
        private const val DATABASE_NAME = "zenith_focus.db"

        @Volatile
        private var INSTANCE: ZenithDatabase? = null

        fun getInstance(context: Context): ZenithDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ZenithDatabase::class.java,
                    DATABASE_NAME
                )
                    // Never use fallbackToDestructiveMigration() so focus history survives updates
                    .addMigrations(*ZenithDatabaseMigrations.ALL_MIGRATIONS)
                    .build()
                    .also { INSTANCE = it }
            }
        }

        fun createInMemory(context: Context): ZenithDatabase {
            return Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                ZenithDatabase::class.java
            )
                .allowMainThreadQueries()
                .build()
        }
    }
}
