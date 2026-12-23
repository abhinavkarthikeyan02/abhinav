package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NexusDatabase
import com.example.data.model.AppResult
import com.example.data.model.NexusQrPayload
import com.example.data.model.ParticipantStatus
import com.example.data.model.UserRole
import com.example.data.repository.NexusRepository
import com.example.network.NexusEmbeddedServer
import com.example.network.NexusLanClient
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.URL

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage3TestFlowAndScoringTest {
    private lateinit var db: NexusDatabase
    private lateinit var repo: NexusRepository
    private var server: NexusEmbeddedServer? = null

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
        server?.stop()
        db.close()
    }

    @Test
    fun `never sends correct answers, saves immediately for reconnect, scores on host, locks one attempt`() = runTest {
        val admin = (repo.setupInitialAdmin("admin", "Admin", "AdminPass1!", "AdminPass1!") as AppResult.Success).value
        repo.createUserAccount(admin, "bob", "Bob Lee", UserRole.STUDENT, "bob12345")
        val q1 = (repo.saveQuestion(admin, prompt = "SI unit of force?", options = listOf("Joule", "Newton", "Watt", "Pascal"), correctOptionIndex = 1) as AppResult.Success).value
        val q2 = (repo.saveQuestion(admin, prompt = "Water formula?", options = listOf("CO2", "H2O", "NaCl", "O2"), correctOptionIndex = 1) as AppResult.Success).value
        val test = (repo.createTest(admin, "Science Quiz", 15, listOf(q1.id, q2.id)) as AppResult.Success).value
        val lobby = (repo.openTestLobby(admin, test.id) as AppResult.Success).value
        repo.startTest(admin, test.id)

        val srv = NexusEmbeddedServer(
            repository = repo,
            testId = lobby.id,
            expectedSessionToken = lobby.sessionToken,
            hostIp = "192.168.43.1",
            subnetPrefixLength = 24,
            port = 0,
            allowLoopbackForTesting = true,
        )
        srv.start()
        server = srv

        val client = NexusLanClient(
            payload = NexusQrPayload(
                ssid = "Nexus",
                password = "pw",
                host = "127.0.0.1",
                port = srv.boundPort,
                token = lobby.sessionToken,
                testTitle = lobby.title,
            ),
            allowLoopbackForTesting = true,
        )

        val (_, bearer) = (client.login("bob", "bob12345") as AppResult.Success).value

        // Raw JSON check: correctOptionIndex must NEVER appear on wire
        val conn = URL("http://127.0.0.1:${srv.boundPort}/api/state").openConnection() as HttpURLConnection
        conn.setRequestProperty("X-Nexus-Token", lobby.sessionToken)
        conn.setRequestProperty("Authorization", "Bearer $bearer")
        val rawBody = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        assertFalse("Answer key must never leak to student phones", rawBody.contains("correctOptionIndex"))
        assertFalse("Answer key field must never leak", rawBody.contains("correctOption"))

        // Save Q1 correctly and Q2 wrongly
        assertTrue(client.saveAnswer(bearer, q1.id, 1) is AppResult.Success)
        assertTrue(client.saveAnswer(bearer, q2.id, 0) is AppResult.Success)

        // Simulate disconnect & reconnect login -> saved answers must be restored!
        val (_, newBearer) = (client.login("bob", "bob12345") as AppResult.Success).value
        val restored = (client.fetchState(newBearer) as AppResult.Success).value
        assertEquals(1, restored.savedAnswers[q1.id])
        assertEquals(0, restored.savedAnswers[q2.id])

        // Submit -> host scores 1/2
        val submitted = (client.submitTest(newBearer) as AppResult.Success).value
        assertEquals(ParticipantStatus.SUBMITTED, submitted.participantStatus)
        assertEquals(1, submitted.score)
        assertEquals(2, submitted.totalQuestions)

        // One-attempt rule: cannot modify answer after submit
        val postSubmitEdit = client.saveAnswer(newBearer, q2.id, 1)
        assertTrue(postSubmitEdit is AppResult.Error)
    }
}
