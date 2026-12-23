package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface NexusDao {
    // --- Users ---
    @Query("SELECT COUNT(*) FROM users WHERE role = :role")
    suspend fun countUsersByRole(role: String): Int

    @Query("SELECT COUNT(*) FROM users WHERE role = :role")
    fun observeCountByRole(role: String): Flow<Int>

    @Query("SELECT * FROM users ORDER BY CASE role WHEN 'ADMIN' THEN 0 WHEN 'TEACHER' THEN 1 ELSE 2 END, displayName ASC")
    fun observeAllUsers(): Flow<List<UserEntity>>

    @Query("SELECT * FROM users WHERE username = :username LIMIT 1")
    suspend fun getUserByUsername(username: String): UserEntity?

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    suspend fun getUserById(id: Long): UserEntity?

    @Query("SELECT * FROM users WHERE role = :role ORDER BY id ASC LIMIT 1")
    suspend fun getFirstUserByRole(role: String): UserEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertUser(user: UserEntity): Long

    @Update
    suspend fun updateUser(user: UserEntity)

    @Query("DELETE FROM users WHERE id = :id")
    suspend fun deleteUserById(id: Long)

    // --- Questions ---
    @Query("SELECT * FROM questions ORDER BY createdAt DESC")
    fun observeAllQuestions(): Flow<List<QuestionEntity>>

    @Query("SELECT * FROM questions WHERE id = :id LIMIT 1")
    suspend fun getQuestionById(id: Long): QuestionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuestion(question: QuestionEntity): Long

    @Update
    suspend fun updateQuestion(question: QuestionEntity)

    @Query("DELETE FROM questions WHERE id = :id")
    suspend fun deleteQuestionById(id: Long)

    // --- Tests ---
    @Query("SELECT * FROM test_sessions ORDER BY createdAt DESC")
    fun observeAllTests(): Flow<List<TestSessionEntity>>

    @Query("SELECT * FROM test_sessions WHERE id = :testId LIMIT 1")
    suspend fun getTestById(testId: Long): TestSessionEntity?

    @Query("SELECT * FROM test_sessions WHERE id = :testId LIMIT 1")
    fun observeTestById(testId: Long): Flow<TestSessionEntity?>

    @Query("SELECT * FROM test_sessions WHERE sessionToken = :token LIMIT 1")
    suspend fun getTestByToken(token: String): TestSessionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTest(test: TestSessionEntity): Long

    @Update
    suspend fun updateTest(test: TestSessionEntity)

    @Query("DELETE FROM test_sessions WHERE id = :testId")
    suspend fun deleteTestById(testId: Long)

    // --- Test Questions ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTestQuestions(items: List<TestQuestionEntity>)

    @Query("DELETE FROM test_questions WHERE testId = :testId")
    suspend fun clearTestQuestions(testId: Long)

    @Query("SELECT COUNT(*) FROM test_questions WHERE testId = :testId")
    suspend fun countQuestionsForTest(testId: Long): Int

    @Query("SELECT * FROM test_questions WHERE testId = :testId ORDER BY sortOrder ASC")
    suspend fun getTestQuestionLinks(testId: Long): List<TestQuestionEntity>

    @Query(
        """
        SELECT q.* FROM questions q
        INNER JOIN test_questions tq ON q.id = tq.questionId
        WHERE tq.testId = :testId
        ORDER BY tq.sortOrder ASC
        """,
    )
    suspend fun getQuestionsForTest(testId: Long): List<QuestionEntity>

    // --- Participants ---
    @Query("SELECT * FROM participants WHERE testId = :testId ORDER BY joinedAt ASC")
    fun observeParticipantsForTest(testId: Long): Flow<List<ParticipantEntity>>

    @Query("SELECT * FROM participants WHERE testId = :testId ORDER BY joinedAt ASC")
    suspend fun getParticipantsForTest(testId: Long): List<ParticipantEntity>

    @Query("SELECT * FROM participants WHERE testId = :testId AND studentUserId = :studentUserId LIMIT 1")
    suspend fun getParticipant(testId: Long, studentUserId: Long): ParticipantEntity?

    @Query("SELECT * FROM participants WHERE testId = :testId AND activeAuthToken = :token LIMIT 1")
    suspend fun getParticipantByAuthToken(testId: Long, token: String): ParticipantEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertParticipant(participant: ParticipantEntity): Long

    @Update
    suspend fun updateParticipant(participant: ParticipantEntity)

    // --- Answers ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAnswer(answer: AnswerEntity)

    @Query("SELECT * FROM answers WHERE testId = :testId AND studentUserId = :studentUserId")
    suspend fun getAnswersForStudent(testId: Long, studentUserId: Long): List<AnswerEntity>

    @Query("SELECT * FROM answers WHERE testId = :testId")
    fun observeAnswersForTest(testId: Long): Flow<List<AnswerEntity>>

    @Query("SELECT COUNT(*) FROM answers WHERE testId = :testId AND studentUserId = :studentUserId")
    suspend fun countAnswersForStudent(testId: Long, studentUserId: Long): Int

    // --- Violations ---
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertViolation(violation: ViolationEntity): Long

    @Query("SELECT * FROM violations WHERE testId = :testId ORDER BY timestamp DESC")
    fun observeViolationsForTest(testId: Long): Flow<List<ViolationEntity>>

    @Query("SELECT * FROM violations WHERE testId = :testId ORDER BY timestamp DESC")
    suspend fun getViolationsForTest(testId: Long): List<ViolationEntity>

    @Query("SELECT COUNT(*) FROM violations WHERE testId = :testId AND studentUserId = :studentUserId")
    suspend fun countViolationsForStudent(testId: Long, studentUserId: Long): Int
}
