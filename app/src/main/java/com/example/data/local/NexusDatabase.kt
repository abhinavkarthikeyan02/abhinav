package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        UserEntity::class,
        QuestionEntity::class,
        TestSessionEntity::class,
        TestQuestionEntity::class,
        ParticipantEntity::class,
        AnswerEntity::class,
        ViolationEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class NexusDatabase : RoomDatabase() {
    abstract fun nexusDao(): NexusDao

    companion object {
        private const val DB_NAME = "nexus_offline.db"

        @Volatile
        private var instance: NexusDatabase? = null

        fun getInstance(context: Context): NexusDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NexusDatabase::class.java,
                    DB_NAME,
                ).build().also { instance = it }
            }
        }
    }
}
