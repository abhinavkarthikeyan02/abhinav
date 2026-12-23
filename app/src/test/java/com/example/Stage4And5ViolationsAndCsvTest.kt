package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.export.CsvExporter
import com.example.data.local.NexusDatabase
import com.example.data.model.AppResult
import com.example.data.model.ParticipantStatus
import com.example.data.model.UserRole
import com.example.data.model.ViolationReason
import com.example.data.repository.NexusRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage4And5ViolationsAndCsvTest {
    private lateinit var db: NexusDatabase
    private lateinit var repo: NexusRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, NexusDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = NexusRepository(db.nexusDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `violation alerts teacher logs incident and auto-submits exam`() = runTest {
        val admin = (repo.setupInitialAdmin("admin", "Admin", "AdminPass1!", "AdminPass1!") as AppResult.Success).value
        val student = (repo.createUserAccount(admin, "maya", "=SUM(1,1) Maya", UserRole.STUDENT, "maya1234") as AppResult.Success).value
        val q1 = (repo.saveQuestion(admin, prompt = "Fastest land animal?", options = listOf("Lion", "Cheetah", "Horse", "Wolf"), correctOptionIndex = 1) as AppResult.Success).value
        val test = (repo.createTest(admin, "Bio, Midterm", 20, listOf(q1.id)) as AppResult.Success).value
        repo.openTestLobby(admin, test.id)
        repo.startTest(admin, test.id)
        repo.authenticateStudentForTest(test.id, "maya", "maya1234")
        repo.saveStudentAnswer(test.id, student.id, q1.id, 1)

        var alertReceived = false
        val collectJob = launch {
            val alert = repo.violationAlerts.first()
            alertReceived = alert.studentUserId == student.id && alert.reason == ViolationReason.UNPINNED
        }

        val stateAfter = (repo.recordViolationAndAutoSubmit(
            testId = test.id,
            studentUserId = student.id,
            reason = ViolationReason.UNPINNED,
            detail = "Student exited screen pinning",
        ) as AppResult.Success).value

        collectJob.join()
        assertTrue("Teacher must receive real-time violation alert", alertReceived)
        assertEquals(ParticipantStatus.AUTO_SUBMITTED, stateAfter.participantStatus)
        assertEquals(1, stateAfter.score)
        assertEquals(1, stateAfter.violationCount)

        // Stage 5 CSV export check with RFC 4180 quoting and formula-injection protection
        val (results, violations) = repo.getResultsSnapshot(test.id)
        val csv = CsvExporter.buildResultsCsv("Bio, Midterm", results, violations)
        assertTrue("Commas in test title must be quoted", csv.contains("\"Bio, Midterm\""))
        assertTrue("Leading '=' in student name must be neutralized with leading quote", csv.contains("'=SUM(1,1) Maya"))
        assertTrue("Violation reason must be included in CSV", csv.contains("Screen unpinned"))
        assertTrue("Score must be exported", csv.contains(",1,1,1,"))
    }
}
