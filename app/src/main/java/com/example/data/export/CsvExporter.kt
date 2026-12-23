package com.example.data.export

import com.example.data.model.HostParticipantDetail
import com.example.data.model.ViolationLogItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates RFC 4180 CSV with spreadsheet formula-injection neutralization.
 */
object CsvExporter {

    private fun dateFormat(): SimpleDateFormat =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun buildResultsCsv(
        testTitle: String,
        results: List<HostParticipantDetail>,
        violations: List<ViolationLogItem>,
    ): String {
        val formatter = dateFormat()
        val violationsByStudent = violations.groupBy { it.studentUserId }

        val sb = StringBuilder()
        sb.appendLine(
            listOf(
                "Test Title",
                "Student Name",
                "Username",
                "Status",
                "Score",
                "Total Questions",
                "Answered",
                "Joined At",
                "Submitted At",
                "Violation Count",
                "Violation Details",
            ).joinToString(",") { escapeCsvCell(it) },
        )

        results.forEach { row ->
            val studentViolations = violationsByStudent[row.studentUserId]
                .orEmpty()
                .joinToString(" | ") { item ->
                    "${formatter.format(Date(item.timestamp))}: ${item.reason.label}" +
                        if (item.detail.isNotBlank()) " (${item.detail})" else ""
                }

            val submittedText = row.submittedAt?.let { formatter.format(Date(it)) } ?: ""
            val joinedText = formatter.format(Date(row.joinedAt))

            sb.appendLine(
                listOf(
                    testTitle,
                    row.displayName,
                    row.username,
                    row.status.name,
                    row.score?.toString() ?: "",
                    row.totalQuestions.toString(),
                    row.answeredCount.toString(),
                    joinedText,
                    submittedText,
                    row.violationCount.toString(),
                    studentViolations,
                ).joinToString(",") { escapeCsvCell(it) },
            )
        }
        return sb.toString()
    }

    /**
     * Escapes quotes/newlines per RFC 4180 and prefixes leading formula characters
     * (=, +, -, @, tab, CR) with a single quote to prevent CSV formula injection.
     */
    fun escapeCsvCell(raw: String): String {
        val sanitized = if (raw.isNotEmpty() && raw[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) {
            "'$raw"
        } else {
            raw
        }
        val needsQuoting = sanitized.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuoting) {
            "\"${sanitized.replace("\"", "\"\"")}\""
        } else {
            sanitized
        }
    }
}
