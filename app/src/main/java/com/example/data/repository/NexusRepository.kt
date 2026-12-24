package com.example.data.repository

import android.database.sqlite.SQLiteConstraintException
import com.example.data.local.AnswerEntity
import com.example.data.local.NexusDao
import com.example.data.local.ParticipantEntity
import com.example.data.local.QuestionEntity
import com.example.data.local.TestQuestionEntity
import com.example.data.local.TestSessionEntity
import com.example.data.local.UserEntity
import com.example.data.local.ViolationEntity
import com.example.data.model.AppResult
import com.example.data.model.HostAuthUser
import com.example.data.model.HostParticipantDetail
import com.example.data.model.ParticipantStatus
import com.example.data.model.QuestionWithCreator
import com.example.data.model.StaffFolderInfo
import com.example.data.model.StudentExamState
import com.example.data.model.StudentQuestion
import com.example.data.model.TestStatus
import com.example.data.model.TestWithCount
import com.example.data.model.UserRole
import com.example.data.model.ViolationLogItem
import com.example.data.model.ViolationReason
import com.example.security.PasswordHasher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class NexusRepository(
    private val dao: NexusDao,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val admissionMutex = Mutex()
    private val _violationAlerts = MutableSharedFlow<ViolationLogItem>(extraBufferCapacity = 32)
    val violationAlerts: SharedFlow<ViolationLogItem> = _violationAlerts.asSharedFlow()

    // --- Stage 1: Admin bootstrap & Auth ---

    val hasAdminAccountFlow: Flow<Boolean> =
        dao.observeCountByRole(UserRole.ADMIN.name).map { it > 0 }

    suspend fun hasAdminAccount(): Boolean =
        dao.countUsersByRole(UserRole.ADMIN.name) > 0

    suspend fun setupInitialAdmin(
        username: String,
        displayName: String,
        password: String,
        confirmPassword: String,
    ): AppResult<HostAuthUser> {
        if (hasAdminAccount()) {
            return AppResult.Error("Admin account is already initialized on this host device.")
        }
        val cleanUser = normalizeUsername(username)
        val cleanName = displayName.trim()
        if (cleanUser.length < 3 || !USERNAME_REGEX.matches(cleanUser)) {
            return AppResult.Error("Username must be at least 3 characters (letters, numbers, spaces, dots, dashes, underscores).")
        }
        if (cleanName.isBlank()) {
            return AppResult.Error("Display name is required.")
        }
        if (password.length < MIN_PASSWORD_LENGTH) {
            return AppResult.Error("Admin password must be at least $MIN_PASSWORD_LENGTH characters.")
        }
        if (password != confirmPassword) {
            return AppResult.Error("Passwords do not match.")
        }

        val hashed = PasswordHasher.hashPassword(password)
        val entity = UserEntity(
            username = cleanUser,
            displayName = cleanName,
            role = UserRole.ADMIN.name,
            passwordSalt = hashed.saltHex,
            passwordHash = hashed.hashHex,
            active = true,
            createdAt = clock(),
        )
        return try {
            val id = dao.insertUser(entity)
            AppResult.Success(HostAuthUser(id, cleanUser, cleanName, UserRole.ADMIN))
        } catch (_: SQLiteConstraintException) {
            AppResult.Error("That username already exists.")
        }
    }

    suspend fun ensureConfiguredAdmin(
        username: String = CONFIGURED_ADMIN_USERNAME,
        displayName: String = CONFIGURED_ADMIN_DISPLAY_NAME,
        passwordSaltHex: String = CONFIGURED_ADMIN_SALT_HEX,
        passwordHashHex: String = CONFIGURED_ADMIN_HASH_HEX,
    ): HostAuthUser {
        val cleanUser = normalizeUsername(username)
        val cleanName = displayName.trim().ifBlank { username.trim() }
        val existingByName = dao.getUserByUsername(cleanUser)
        val existingAdmin = dao.getFirstUserByRole(UserRole.ADMIN.name)

        val now = clock()
        val saved = when {
            existingByName != null -> {
                val updated = existingByName.copy(
                    displayName = cleanName,
                    role = UserRole.ADMIN.name,
                    passwordSalt = passwordSaltHex,
                    passwordHash = passwordHashHex,
                    active = true,
                )
                dao.updateUser(updated)
                updated
            }
            existingAdmin != null -> {
                val updated = existingAdmin.copy(
                    username = cleanUser,
                    displayName = cleanName,
                    role = UserRole.ADMIN.name,
                    passwordSalt = passwordSaltHex,
                    passwordHash = passwordHashHex,
                    active = true,
                )
                dao.updateUser(updated)
                updated
            }
            else -> {
                val entity = UserEntity(
                    username = cleanUser,
                    displayName = cleanName,
                    role = UserRole.ADMIN.name,
                    passwordSalt = passwordSaltHex,
                    passwordHash = passwordHashHex,
                    active = true,
                    createdAt = now,
                )
                val id = dao.insertUser(entity)
                entity.copy(id = id)
            }
        }
        return HostAuthUser(saved.id, saved.username, saved.displayName, UserRole.ADMIN)
    }

    suspend fun authenticateLocal(
        username: String,
        password: String,
    ): AppResult<HostAuthUser> {
        val cleanUser = normalizeUsername(username)
        if (cleanUser.isBlank() || password.isBlank()) {
            return AppResult.Error("Enter both username and password.")
        }
        val user = dao.getUserByUsername(cleanUser)
            ?: return AppResult.Error("Invalid username or password.")
        if (!user.active) {
            return AppResult.Error("This account has been deactivated by an Admin.")
        }
        val valid = PasswordHasher.verifyPassword(password, user.passwordSalt, user.passwordHash)
        if (!valid) {
            return AppResult.Error("Invalid username or password.")
        }
        val role = UserRole.fromNameOrNull(user.role)
            ?: return AppResult.Error("Account role is invalid.")
        return AppResult.Success(HostAuthUser(user.id, user.username, user.displayName, role))
    }

    fun observeUsers(): Flow<List<UserEntity>> = dao.observeAllUsers()

    fun observeStaffFolders(): Flow<List<StaffFolderInfo>> =
        dao.observeAllUsers().map { users ->
            users
                .filter { it.role == UserRole.TEACHER.name || it.role == UserRole.ADMIN.name }
                .map { u ->
                    StaffFolderInfo(
                        userId = u.id,
                        displayName = u.displayName,
                        username = u.username,
                        role = u.role,
                    )
                }
                .sortedWith(
                    compareBy<StaffFolderInfo>(
                        { if (it.role == UserRole.TEACHER.name) 0 else 1 },
                        { it.displayName.lowercase() },
                    ),
                )
        }

    suspend fun createUserAccount(
        actor: HostAuthUser,
        username: String,
        displayName: String,
        role: UserRole,
        password: String,
    ): AppResult<UserEntity> {
        if (actor.role != UserRole.ADMIN) {
            return AppResult.Error("Only Admin can create or manage accounts.")
        }
        val cleanUser = normalizeUsername(username)
        val cleanName = displayName.trim()
        if (cleanUser.length < 3 || !USERNAME_REGEX.matches(cleanUser)) {
            return AppResult.Error("Username must be at least 3 characters (letters, numbers, spaces, ., _, -).")
        }
        if (cleanName.isBlank()) {
            return AppResult.Error("Display name is required.")
        }
        if (password.length < MIN_STUDENT_PASSWORD_LENGTH) {
            return AppResult.Error("Password must be at least $MIN_STUDENT_PASSWORD_LENGTH characters.")
        }
        val hashed = PasswordHasher.hashPassword(password)
        val entity = UserEntity(
            username = cleanUser,
            displayName = cleanName,
            role = role.name,
            passwordSalt = hashed.saltHex,
            passwordHash = hashed.hashHex,
            active = true,
            createdAt = clock(),
        )
        return try {
            val id = dao.insertUser(entity)
            AppResult.Success(entity.copy(id = id))
        } catch (_: SQLiteConstraintException) {
            AppResult.Error("Username '$cleanUser' is already taken.")
        }
    }

    suspend fun resetUserPassword(
        actor: HostAuthUser,
        userId: Long,
        newPassword: String,
    ): AppResult<Unit> {
        if (actor.role != UserRole.ADMIN && actor.id != userId) {
            return AppResult.Error("Permission denied: only Admin can reset another user's password.")
        }
        if (newPassword.length < MIN_STUDENT_PASSWORD_LENGTH) {
            return AppResult.Error("Password must be at least $MIN_STUDENT_PASSWORD_LENGTH characters.")
        }
        val existing = dao.getUserById(userId) ?: return AppResult.Error("User not found.")
        val hashed = PasswordHasher.hashPassword(newPassword)
        dao.updateUser(existing.copy(passwordSalt = hashed.saltHex, passwordHash = hashed.hashHex))
        return AppResult.Success(Unit)
    }

    suspend fun setUserActive(
        actor: HostAuthUser,
        userId: Long,
        active: Boolean,
    ): AppResult<Unit> {
        if (actor.role != UserRole.ADMIN) {
            return AppResult.Error("Only Admin can enable or disable accounts.")
        }
        if (actor.id == userId && !active) {
            return AppResult.Error("You cannot deactivate your own Admin account.")
        }
        val existing = dao.getUserById(userId) ?: return AppResult.Error("User not found.")
        dao.updateUser(existing.copy(active = active))
        return AppResult.Success(Unit)
    }

    suspend fun deleteUser(actor: HostAuthUser, userId: Long): AppResult<Unit> {
        if (actor.role != UserRole.ADMIN) {
            return AppResult.Error("Only Admin can delete accounts.")
        }
        if (actor.id == userId) {
            return AppResult.Error("You cannot delete your own active Admin account.")
        }
        val existing = dao.getUserById(userId) ?: return AppResult.Error("User not found.")
        if (existing.role == UserRole.ADMIN.name && dao.countUsersByRole(UserRole.ADMIN.name) <= 1) {
            return AppResult.Error("Cannot delete the last Admin account.")
        }
        dao.deleteUserById(userId)
        return AppResult.Success(Unit)
    }

    // --- Stage 3: Questions (Admin & Teacher only) ---

    fun observeQuestions(): Flow<List<QuestionEntity>> = dao.observeAllQuestions()

    fun observeQuestionsWithCreators(): Flow<List<QuestionWithCreator>> =
        combine(
            dao.observeAllQuestions(),
            dao.observeAllUsers(),
        ) { questions, users ->
            val userMap = users.associateBy { it.id }
            questions.map { q ->
                val creator = userMap[q.createdByUserId]
                QuestionWithCreator(
                    id = q.id,
                    prompt = q.prompt,
                    optionA = q.optionA,
                    optionB = q.optionB,
                    optionC = q.optionC,
                    optionD = q.optionD,
                    correctOptionIndex = q.correctOptionIndex,
                    createdByUserId = q.createdByUserId,
                    createdAt = q.createdAt,
                    createdByName = creator?.displayName ?: "Deleted User",
                    createdByUsername = creator?.username.orEmpty(),
                    createdByRole = creator?.role.orEmpty(),
                )
            }
        }

    suspend fun saveQuestion(
        actor: HostAuthUser,
        id: Long = 0,
        prompt: String,
        options: List<String>,
        correctOptionIndex: Int,
    ): AppResult<QuestionEntity> {
        if (actor.role != UserRole.ADMIN && actor.role != UserRole.TEACHER) {
            return AppResult.Error("Only Admin and Teachers can create or edit questions.")
        }
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.length < 4) {
            return AppResult.Error("Question text must be at least 4 characters.")
        }
        if (options.size != 4 || options.any { it.trim().isEmpty() }) {
            return AppResult.Error("All 4 answer options (A, B, C, D) are required.")
        }
        if (correctOptionIndex !in 0..3) {
            return AppResult.Error("Select the correct option (A, B, C, or D).")
        }
        val existing = if (id != 0L) dao.getQuestionById(id) else null
        val entity = QuestionEntity(
            id = id,
            prompt = cleanPrompt,
            optionA = options[0].trim(),
            optionB = options[1].trim(),
            optionC = options[2].trim(),
            optionD = options[3].trim(),
            correctOptionIndex = correctOptionIndex,
            createdByUserId = existing?.createdByUserId ?: actor.id,
            createdAt = existing?.createdAt ?: clock(),
        )
        return if (id == 0L) {
            val inserted = dao.insertQuestion(entity)
            AppResult.Success(entity.copy(id = inserted))
        } else {
            dao.updateQuestion(entity)
            AppResult.Success(entity)
        }
    }

    suspend fun deleteQuestion(actor: HostAuthUser, questionId: Long): AppResult<Unit> {
        if (actor.role != UserRole.ADMIN && actor.role != UserRole.TEACHER) {
            return AppResult.Error("Only Admin and Teachers can delete questions.")
        }
        dao.deleteQuestionById(questionId)
        return AppResult.Success(Unit)
    }

    // --- Stage 3: Test Sessions ---

    fun observeTestsWithCounts(): Flow<List<TestWithCount>> =
        combine(
            dao.observeAllTests(),
            dao.observeAllUsers(),
        ) { tests, users ->
            val userMap = users.associateBy { it.id }
            tests.map { test ->
                val creator = userMap[test.createdByUserId]
                TestWithCount(
                    id = test.id,
                    title = test.title,
                    durationMinutes = test.durationMinutes,
                    status = TestStatus.fromName(test.status),
                    sessionToken = test.sessionToken,
                    createdByUserId = test.createdByUserId,
                    startedAt = test.startedAt,
                    endedAt = test.endedAt,
                    questionCount = dao.countQuestionsForTest(test.id),
                    createdAt = test.createdAt,
                    createdByName = creator?.displayName ?: "Deleted User",
                    createdByUsername = creator?.username.orEmpty(),
                    createdByRole = creator?.role.orEmpty(),
                )
            }
        }

    suspend fun getTestById(testId: Long): TestSessionEntity? = dao.getTestById(testId)

    suspend fun getTestQuestionIds(testId: Long): List<Long> =
        dao.getTestQuestionLinks(testId).map { it.questionId }

    suspend fun createTest(
        actor: HostAuthUser,
        title: String,
        durationMinutes: Int,
        questionIds: List<Long>,
    ): AppResult<TestSessionEntity> {
        if (actor.role != UserRole.ADMIN && actor.role != UserRole.TEACHER) {
            return AppResult.Error("Only Admin and Teachers can create tests.")
        }
        val cleanTitle = title.trim()
        if (cleanTitle.length < 3) {
            return AppResult.Error("Test title must be at least 3 characters.")
        }
        if (durationMinutes !in 1..300) {
            return AppResult.Error("Time limit must be between 1 and 300 minutes.")
        }
        if (questionIds.isEmpty()) {
            return AppResult.Error("Select at least 1 question for this test.")
        }

        val entity = TestSessionEntity(
            title = cleanTitle,
            durationMinutes = durationMinutes,
            status = TestStatus.DRAFT.name,
            sessionToken = PasswordHasher.generateShortSessionToken(),
            createdByUserId = actor.id,
            createdAt = clock(),
        )
        val testId = dao.insertTest(entity)
        val links = questionIds.distinct().mapIndexed { index, qId ->
            TestQuestionEntity(testId = testId, questionId = qId, sortOrder = index)
        }
        dao.insertTestQuestions(links)
        return AppResult.Success(entity.copy(id = testId))
    }

    suspend fun regenerateSessionToken(actor: HostAuthUser, testId: Long): AppResult<TestSessionEntity> {
        if (actor.role != UserRole.ADMIN && actor.role != UserRole.TEACHER) {
            return AppResult.Error("Permission denied.")
        }
        val test = dao.getTestById(testId) ?: return AppResult.Error("Test not found.")
        val updated = test.copy(sessionToken = PasswordHasher.generateShortSessionToken())
        dao.updateTest(updated)
        return AppResult.Success(updated)
    }

    suspend fun openTestLobby(actor: HostAuthUser, testId: Long): AppResult<TestSessionEntity> {
        if (actor.role != UserRole.ADMIN && actor.role != UserRole.TEACHER) {
            return AppResult.Error("Permission denied.")
        }
        val test = dao.getTestById(testId) ?: return AppResult.Error("Test not found.")
        val updated = test.copy(
            status = TestStatus.LOBBY.name,
            sessionToken = PasswordHasher.generateShortSessionToken(),
            startedAt = null,
            endedAt = null,
        )
        dao.updateTest(updated)
        return AppResult.Success(updated)
    }

    suspend fun startTest(actor: HostAuthUser, testId: Long): AppResult<TestSessionEntity> {
        if (actor.role != UserRole.ADMIN && actor.role != UserRole.TEACHER) {
            return AppResult.Error("Only Admin and Teachers can start tests.")
        }
        val test = dao.getTestById(testId) ?: return AppResult.Error("Test not found.")
        val questionCount = dao.countQuestionsForTest(testId)
        if (questionCount == 0) {
            return AppResult.Error("Cannot start a test with 0 questions.")
        }
        val updated = test.copy(
            status = TestStatus.ACTIVE.name,
            startedAt = clock(),
            endedAt = null,
        )
        dao.updateTest(updated)
        return AppResult.Success(updated)
    }

    suspend fun endTest(actor: HostAuthUser, testId: Long): AppResult<TestSessionEntity> {
        if (actor.role != UserRole.ADMIN && actor.role != UserRole.TEACHER) {
            return AppResult.Error("Only Admin and Teachers can end tests.")
        }
        val test = dao.getTestById(testId) ?: return AppResult.Error("Test not found.")
        val now = clock()
        val updated = test.copy(
            status = TestStatus.ENDED.name,
            endedAt = now,
        )
        dao.updateTest(updated)

        // Auto-grade and lock any unsubmitted participants
        val participants = dao.getParticipantsForTest(testId)
        val questions = dao.getQuestionsForTest(testId)
        for (p in participants) {
            val status = ParticipantStatus.fromName(p.status)
            if (status == ParticipantStatus.JOINED || status == ParticipantStatus.IN_PROGRESS) {
                finalizeParticipant(testId, p, questions, ParticipantStatus.AUTO_SUBMITTED, now)
            }
        }
        return AppResult.Success(updated)
    }

    suspend fun deleteTest(actor: HostAuthUser, testId: Long): AppResult<Unit> {
        if (actor.role != UserRole.ADMIN && actor.role != UserRole.TEACHER) {
            return AppResult.Error("Only Admin and Teachers can delete tests.")
        }
        dao.deleteTestById(testId)
        return AppResult.Success(Unit)
    }

    // --- Stage 2 & 3: Server-Side Student Operations (called by NexusEmbeddedServer) ---

    suspend fun getConnectedCount(testId: Long): Int =
        dao.getParticipantsForTest(testId).size

    suspend fun authenticateStudentForTest(
        testId: Long,
        username: String,
        password: String,
        maxStudents: Int = com.example.data.model.NexusQrPayload.DEFAULT_MAX_STUDENTS,
    ): AppResult<Pair<HostAuthUser, String>> {
        val authResult = authenticateLocal(username, password)
        if (authResult is AppResult.Error) return authResult
        val user = (authResult as AppResult.Success).value
        if (user.role != UserRole.STUDENT) {
            return AppResult.Error("Only Student accounts can join a hosted test.")
        }

        return admissionMutex.withLock {
            val test = dao.getTestById(testId) ?: return@withLock AppResult.Error("Hosted test session not found.")
            val status = TestStatus.fromName(test.status)
            if (status == TestStatus.DRAFT) {
                return@withLock AppResult.Error("This test lobby is not open yet.")
            }

            val now = clock()
            val existing = dao.getParticipant(testId, user.id)
            val bearerToken = PasswordHasher.generateToken(24)
            val totalQ = dao.countQuestionsForTest(testId)

            if (existing == null) {
                if (status == TestStatus.ENDED) {
                    return@withLock AppResult.Error("This test has already ended.")
                }
                val currentCount = dao.getParticipantsForTest(testId).size
                if (currentCount >= maxStudents) {
                    return@withLock AppResult.Error("Session is full ($maxStudents/$maxStudents students joined).")
                }
                dao.insertParticipant(
                    ParticipantEntity(
                        testId = testId,
                        studentUserId = user.id,
                        joinedAt = now,
                        lastSeenAt = now,
                        status = ParticipantStatus.JOINED.name,
                        totalQuestions = totalQ,
                        activeAuthToken = bearerToken,
                    ),
                )
            } else {
                // Reconnect allowed seamlessly even when session is at 61/61 capacity
                dao.updateParticipant(
                    existing.copy(
                        lastSeenAt = now,
                        totalQuestions = if (existing.totalQuestions == 0) totalQ else existing.totalQuestions,
                        activeAuthToken = bearerToken,
                    ),
                )
            }
            AppResult.Success(user to bearerToken)
        }
    }

    suspend fun resolveStudentByBearer(testId: Long, bearerToken: String): ParticipantEntity? {
        if (bearerToken.isBlank()) return null
        val participant = dao.getParticipantByAuthToken(testId, bearerToken) ?: return null
        dao.updateParticipant(participant.copy(lastSeenAt = clock()))
        return participant
    }

    suspend fun getStudentExamState(
        testId: Long,
        studentUserId: Long,
    ): AppResult<StudentExamState> {
        val test = dao.getTestById(testId) ?: return AppResult.Error("Test session not found.")
        val participant = dao.getParticipant(testId, studentUserId)
            ?: return AppResult.Error("Student is not registered in this test.")

        val now = clock()
        val testStatus = computeEffectiveTestStatus(test, now)
        val questions = dao.getQuestionsForTest(testId)
        val answers = dao.getAnswersForStudent(testId, studentUserId)
            .associate { it.questionId to it.selectedOptionIndex }

        var pStatus = ParticipantStatus.fromName(participant.status)
        var score = participant.score
        var submittedAt = participant.submittedAt

        // If time expired while student was still working, auto-submit on host now
        if (testStatus == TestStatus.ENDED &&
            (pStatus == ParticipantStatus.JOINED || pStatus == ParticipantStatus.IN_PROGRESS)
        ) {
            val finalized = finalizeParticipant(
                testId = testId,
                participant = participant,
                questions = questions,
                finalStatus = ParticipantStatus.AUTO_SUBMITTED,
                nowMs = now,
            )
            pStatus = ParticipantStatus.fromName(finalized.status)
            score = finalized.score
            submittedAt = finalized.submittedAt
        } else if (testStatus == TestStatus.ACTIVE && pStatus == ParticipantStatus.JOINED) {
            val inProgress = participant.copy(status = ParticipantStatus.IN_PROGRESS.name, lastSeenAt = now)
            dao.updateParticipant(inProgress)
            pStatus = ParticipantStatus.IN_PROGRESS
        }

        val remainingSeconds = computeRemainingSeconds(test, now)
        val isSubmitted = pStatus == ParticipantStatus.SUBMITTED || pStatus == ParticipantStatus.AUTO_SUBMITTED

        // NEVER include correctOptionIndex in student payloads!
        val safeQuestions = if (testStatus == TestStatus.ACTIVE && !isSubmitted) {
            questions.map { q ->
                StudentQuestion(
                    id = q.id,
                    prompt = q.prompt,
                    options = listOf(q.optionA, q.optionB, q.optionC, q.optionD),
                )
            }
        } else {
            emptyList()
        }

        return AppResult.Success(
            StudentExamState(
                testId = test.id,
                testTitle = test.title,
                status = testStatus,
                durationMinutes = test.durationMinutes,
                remainingSeconds = remainingSeconds,
                totalQuestions = questions.size,
                participantStatus = pStatus,
                questions = safeQuestions,
                savedAnswers = if (isSubmitted) emptyMap() else answers,
                score = if (isSubmitted) score else null,
                submittedAt = if (isSubmitted) submittedAt else null,
                violationCount = participant.violationCount,
            ),
        )
    }

    suspend fun saveStudentAnswer(
        testId: Long,
        studentUserId: Long,
        questionId: Long,
        selectedOptionIndex: Int,
    ): AppResult<Unit> {
        if (selectedOptionIndex !in 0..3) {
            return AppResult.Error("Invalid option index. Choose A, B, C, or D.")
        }
        val test = dao.getTestById(testId) ?: return AppResult.Error("Test session not found.")
        val now = clock()
        if (computeEffectiveTestStatus(test, now) != TestStatus.ACTIVE) {
            return AppResult.Error("Answers cannot be changed because the test is not active.")
        }
        val participant = dao.getParticipant(testId, studentUserId)
            ?: return AppResult.Error("Not enrolled in this test.")
        val pStatus = ParticipantStatus.fromName(participant.status)
        if (pStatus == ParticipantStatus.SUBMITTED || pStatus == ParticipantStatus.AUTO_SUBMITTED) {
            return AppResult.Error("Attempt already submitted. Only one attempt is allowed.")
        }

        val validQuestionIds = dao.getTestQuestionLinks(testId).map { it.questionId }.toSet()
        if (questionId !in validQuestionIds) {
            return AppResult.Error("Question does not belong to this test.")
        }

        dao.upsertAnswer(
            AnswerEntity(
                testId = testId,
                studentUserId = studentUserId,
                questionId = questionId,
                selectedOptionIndex = selectedOptionIndex,
                answeredAt = now,
            ),
        )
        dao.updateParticipant(
            participant.copy(
                status = ParticipantStatus.IN_PROGRESS.name,
                lastSeenAt = now,
            ),
        )
        return AppResult.Success(Unit)
    }

    suspend fun submitStudentTest(
        testId: Long,
        studentUserId: Long,
        autoSubmitted: Boolean = false,
    ): AppResult<StudentExamState> {
        val participant = dao.getParticipant(testId, studentUserId)
            ?: return AppResult.Error("Student not enrolled in this test.")
        val status = ParticipantStatus.fromName(participant.status)
        if (status == ParticipantStatus.SUBMITTED || status == ParticipantStatus.AUTO_SUBMITTED) {
            return getStudentExamState(testId, studentUserId)
        }
        val questions = dao.getQuestionsForTest(testId)
        val targetStatus = if (autoSubmitted) {
            ParticipantStatus.AUTO_SUBMITTED
        } else {
            ParticipantStatus.SUBMITTED
        }
        finalizeParticipant(testId, participant, questions, targetStatus, clock())
        return getStudentExamState(testId, studentUserId)
    }

    suspend fun recordViolationAndAutoSubmit(
        testId: Long,
        studentUserId: Long,
        reason: ViolationReason,
        detail: String,
    ): AppResult<StudentExamState> {
        val participant = dao.getParticipant(testId, studentUserId)
            ?: return AppResult.Error("Student not enrolled in this test.")
        val now = clock()
        val violationEntity = ViolationEntity(
            testId = testId,
            studentUserId = studentUserId,
            reason = reason.name,
            detail = detail.trim().take(200),
            timestamp = now,
        )
        val violationId = dao.insertViolation(violationEntity)
        val newViolationCount = dao.countViolationsForStudent(testId, studentUserId)
        val user = dao.getUserById(studentUserId)
        _violationAlerts.tryEmit(
            ViolationLogItem(
                id = violationId,
                testId = testId,
                studentUserId = studentUserId,
                studentName = user?.displayName ?: "Student #$studentUserId",
                username = user?.username ?: "",
                reason = reason,
                detail = violationEntity.detail,
                timestamp = now,
            ),
        )

        val updatedParticipant = participant.copy(
            violationCount = newViolationCount,
            lastSeenAt = now,
        )
        val pStatus = ParticipantStatus.fromName(participant.status)
        if (pStatus == ParticipantStatus.SUBMITTED || pStatus == ParticipantStatus.AUTO_SUBMITTED) {
            dao.updateParticipant(updatedParticipant)
        } else {
            val questions = dao.getQuestionsForTest(testId)
            finalizeParticipant(
                testId = testId,
                participant = updatedParticipant,
                questions = questions,
                finalStatus = ParticipantStatus.AUTO_SUBMITTED,
                nowMs = now,
            )
        }
        return getStudentExamState(testId, studentUserId)
    }

    private suspend fun finalizeParticipant(
        testId: Long,
        participant: ParticipantEntity,
        questions: List<QuestionEntity>,
        finalStatus: ParticipantStatus,
        nowMs: Long,
    ): ParticipantEntity {
        val answers = dao.getAnswersForStudent(testId, participant.studentUserId)
            .associate { it.questionId to it.selectedOptionIndex }

        // Host-side authoritative scoring (1 mark per correct MCQ)
        var score = 0
        for (q in questions) {
            if (answers[q.id] == q.correctOptionIndex) {
                score += 1
            }
        }
        val finalized = participant.copy(
            status = finalStatus.name,
            submittedAt = participant.submittedAt ?: nowMs,
            lastSeenAt = nowMs,
            score = score,
            totalQuestions = questions.size,
        )
        dao.updateParticipant(finalized)
        return finalized
    }

    // --- Stage 5: Host Live Monitoring & Results ---

    fun observeParticipantDetails(testId: Long): Flow<List<HostParticipantDetail>> =
        combine(
            dao.observeParticipantsForTest(testId),
            dao.observeAllUsers(),
            dao.observeAnswersForTest(testId),
            dao.observeViolationsForTest(testId),
        ) { participants, users, answers, violations ->
            val userMap = users.associateBy { it.id }
            val answeredCounts = answers.groupingBy { it.studentUserId }.eachCount()
            val violationCounts = violations.groupingBy { it.studentUserId }.eachCount()
            participants.map { p ->
                val user = userMap[p.studentUserId]
                HostParticipantDetail(
                    participantId = p.id,
                    studentUserId = p.studentUserId,
                    username = user?.username ?: "unknown",
                    displayName = user?.displayName ?: "Student #${p.studentUserId}",
                    status = ParticipantStatus.fromName(p.status),
                    joinedAt = p.joinedAt,
                    lastSeenAt = p.lastSeenAt,
                    submittedAt = p.submittedAt,
                    answeredCount = answeredCounts[p.studentUserId] ?: 0,
                    score = p.score,
                    totalQuestions = p.totalQuestions,
                    violationCount = violationCounts[p.studentUserId] ?: p.violationCount,
                )
            }
        }

    fun observeViolationsForTest(testId: Long): Flow<List<ViolationLogItem>> =
        combine(
            dao.observeViolationsForTest(testId),
            dao.observeAllUsers(),
        ) { violations, users ->
            val userMap = users.associateBy { it.id }
            violations.map { v ->
                val user = userMap[v.studentUserId]
                ViolationLogItem(
                    id = v.id,
                    testId = v.testId,
                    studentUserId = v.studentUserId,
                    studentName = user?.displayName ?: "Student #${v.studentUserId}",
                    username = user?.username ?: "",
                    reason = ViolationReason.fromName(v.reason),
                    detail = v.detail,
                    timestamp = v.timestamp,
                )
            }
        }

    suspend fun getResultsSnapshot(testId: Long): Pair<List<HostParticipantDetail>, List<ViolationLogItem>> {
        val participants = dao.getParticipantsForTest(testId)
        val violations = dao.getViolationsForTest(testId)
        val questionsCount = dao.countQuestionsForTest(testId)

        val participantDetails = participants.map { p ->
            val user = dao.getUserById(p.studentUserId)
            val answered = dao.countAnswersForStudent(testId, p.studentUserId)
            val vCount = dao.countViolationsForStudent(testId, p.studentUserId)
            HostParticipantDetail(
                participantId = p.id,
                studentUserId = p.studentUserId,
                username = user?.username ?: "unknown",
                displayName = user?.displayName ?: "Student #${p.studentUserId}",
                status = ParticipantStatus.fromName(p.status),
                joinedAt = p.joinedAt,
                lastSeenAt = p.lastSeenAt,
                submittedAt = p.submittedAt,
                answeredCount = answered,
                score = p.score,
                totalQuestions = if (p.totalQuestions > 0) p.totalQuestions else questionsCount,
                violationCount = vCount,
            )
        }

        val violationItems = violations.map { v ->
            val user = dao.getUserById(v.studentUserId)
            ViolationLogItem(
                id = v.id,
                testId = v.testId,
                studentUserId = v.studentUserId,
                studentName = user?.displayName ?: "Student #${v.studentUserId}",
                username = user?.username ?: "",
                reason = ViolationReason.fromName(v.reason),
                detail = v.detail,
                timestamp = v.timestamp,
            )
        }
        return participantDetails to violationItems
    }

    fun computeEffectiveTestStatus(test: TestSessionEntity, nowMs: Long = clock()): TestStatus {
        val status = TestStatus.fromName(test.status)
        if (status == TestStatus.ACTIVE && computeRemainingSeconds(test, nowMs) <= 0L) {
            return TestStatus.ENDED
        }
        return status
    }

    fun computeRemainingSeconds(test: TestSessionEntity, nowMs: Long = clock()): Long {
        val status = TestStatus.fromName(test.status)
        if (status != TestStatus.ACTIVE || test.startedAt == null) {
            return test.durationMinutes * 60L
        }
        val endsAt = test.startedAt + (test.durationMinutes * 60_000L)
        return ((endsAt - nowMs) / 1000L).coerceAtLeast(0L)
    }

    companion object {
        const val MIN_PASSWORD_LENGTH = 8
        const val MIN_STUDENT_PASSWORD_LENGTH = 4
        const val CONFIGURED_ADMIN_PRESET_VERSION = 1
        const val CONFIGURED_ADMIN_USERNAME = "ECE admin"
        const val CONFIGURED_ADMIN_DISPLAY_NAME = "ECE admin"
        const val CONFIGURED_ADMIN_SALT_HEX = "fc2991e50d80af0ff9fecce3537fbe50"
        const val CONFIGURED_ADMIN_HASH_HEX = "1d937095e7fd01ae2a44bf9e5ddb2e7db442400211c2e3140216fab27bc90765"

        private val USERNAME_REGEX = Regex("^[a-z0-9._ -]+$")

        fun normalizeUsername(raw: String): String =
            raw.trim().replace(Regex("\\s+"), " ").lowercase()
    }
}
