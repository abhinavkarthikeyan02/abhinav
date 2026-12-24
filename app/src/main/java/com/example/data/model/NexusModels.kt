package com.example.data.model

enum class UserRole {
    ADMIN,
    TEACHER,
    STUDENT;

    companion object {
        fun fromNameOrNull(value: String?): UserRole? =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) }
    }
}

enum class TestStatus {
    DRAFT,
    LOBBY,
    ACTIVE,
    ENDED;

    companion object {
        fun fromName(value: String?): TestStatus =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: DRAFT
    }
}

enum class ParticipantStatus {
    JOINED,
    IN_PROGRESS,
    SUBMITTED,
    AUTO_SUBMITTED;

    companion object {
        fun fromName(value: String?): ParticipantStatus =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: JOINED
    }
}

enum class ViolationReason(val label: String) {
    UNPINNED("Screen unpinned"),
    APP_BACKGROUNDED("Left the app"),
    FOCUS_LOST("Switched window/app");

    companion object {
        fun fromName(value: String?): ViolationReason =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: APP_BACKGROUNDED
    }
}

/**
 * Student-facing question representation.
 * Deliberately excludes correctOptionIndex so answers NEVER leave the host phone.
 */
data class StudentQuestion(
    val id: Long,
    val prompt: String,
    val options: List<String>,
)

enum class HostingMode {
    HOTSPOT,
    ROUTER;

    companion object {
        fun fromName(value: String?): HostingMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: HOTSPOT
    }
}

data class NexusQrPayload(
    val version: Int = 1,
    val ssid: String,
    val password: String,
    val host: String,
    val port: Int,
    val token: String,
    val testTitle: String,
    val mode: HostingMode = HostingMode.HOTSPOT,
    val maxStudents: Int = DEFAULT_MAX_STUDENTS,
) {
    companion object {
        const val DEFAULT_MAX_STUDENTS = 61
    }
}

data class StudentExamState(
    val testId: Long,
    val testTitle: String,
    val status: TestStatus,
    val durationMinutes: Int,
    val remainingSeconds: Long,
    val totalQuestions: Int,
    val participantStatus: ParticipantStatus,
    val questions: List<StudentQuestion>,
    val savedAnswers: Map<Long, Int>,
    val score: Int?,
    val submittedAt: Long?,
    val violationCount: Int,
)

data class HostParticipantDetail(
    val participantId: Long,
    val studentUserId: Long,
    val username: String,
    val displayName: String,
    val status: ParticipantStatus,
    val joinedAt: Long,
    val lastSeenAt: Long,
    val submittedAt: Long?,
    val answeredCount: Int,
    val score: Int?,
    val totalQuestions: Int,
    val violationCount: Int,
)

data class ViolationLogItem(
    val id: Long,
    val testId: Long,
    val studentUserId: Long,
    val studentName: String,
    val username: String,
    val reason: ViolationReason,
    val detail: String,
    val timestamp: Long,
)

data class TestWithCount(
    val id: Long,
    val title: String,
    val durationMinutes: Int,
    val status: TestStatus,
    val sessionToken: String,
    val createdByUserId: Long,
    val startedAt: Long?,
    val endedAt: Long?,
    val questionCount: Int,
    val createdAt: Long,
    val createdByName: String = "Unknown",
    val createdByUsername: String = "",
    val createdByRole: String = "",
)

data class QuestionWithCreator(
    val id: Long,
    val prompt: String,
    val optionA: String,
    val optionB: String,
    val optionC: String,
    val optionD: String,
    val correctOptionIndex: Int,
    val createdByUserId: Long,
    val createdAt: Long,
    val createdByName: String = "Unknown",
    val createdByUsername: String = "",
    val createdByRole: String = "",
)

data class StaffFolderInfo(
    val userId: Long,
    val displayName: String,
    val username: String,
    val role: String,
)

data class HostAuthUser(
    val id: Long,
    val username: String,
    val displayName: String,
    val role: UserRole,
)

sealed interface AppResult<out T> {
    data class Success<T>(val value: T) : AppResult<T>
    data class Error(val message: String) : AppResult<Nothing>
}
