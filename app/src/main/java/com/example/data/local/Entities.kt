package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "users",
    indices = [Index(value = ["username"], unique = true)],
)
data class UserEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val username: String,
    val displayName: String,
    val role: String,
    val passwordSalt: String,
    val passwordHash: String,
    val active: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "questions")
data class QuestionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val prompt: String,
    val optionA: String,
    val optionB: String,
    val optionC: String,
    val optionD: String,
    val correctOptionIndex: Int,
    val createdByUserId: Long,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "test_sessions",
    indices = [Index(value = ["sessionToken"], unique = true)],
)
data class TestSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val durationMinutes: Int,
    val status: String,
    val sessionToken: String,
    val createdByUserId: Long,
    val startedAt: Long? = null,
    val endedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "test_questions",
    primaryKeys = ["testId", "questionId"],
    foreignKeys = [
        ForeignKey(
            entity = TestSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["testId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = QuestionEntity::class,
            parentColumns = ["id"],
            childColumns = ["questionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("questionId")],
)
data class TestQuestionEntity(
    val testId: Long,
    val questionId: Long,
    val sortOrder: Int,
)

@Entity(
    tableName = "participants",
    indices = [
        Index(value = ["testId", "studentUserId"], unique = true),
        Index(value = ["studentUserId"]),
        Index(value = ["activeAuthToken"]),
    ],
    foreignKeys = [
        ForeignKey(
            entity = TestSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["testId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["studentUserId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class ParticipantEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val testId: Long,
    val studentUserId: Long,
    val joinedAt: Long = System.currentTimeMillis(),
    val lastSeenAt: Long = System.currentTimeMillis(),
    val status: String,
    val submittedAt: Long? = null,
    val score: Int? = null,
    val totalQuestions: Int = 0,
    val violationCount: Int = 0,
    val activeAuthToken: String = "",
)

@Entity(
    tableName = "answers",
    primaryKeys = ["testId", "studentUserId", "questionId"],
    foreignKeys = [
        ForeignKey(
            entity = TestSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["testId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["testId", "studentUserId"])],
)
data class AnswerEntity(
    val testId: Long,
    val studentUserId: Long,
    val questionId: Long,
    val selectedOptionIndex: Int,
    val answeredAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "violations",
    foreignKeys = [
        ForeignKey(
            entity = TestSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["testId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["testId", "timestamp"])],
)
data class ViolationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val testId: Long,
    val studentUserId: Long,
    val reason: String,
    val detail: String,
    val timestamp: Long = System.currentTimeMillis(),
)
