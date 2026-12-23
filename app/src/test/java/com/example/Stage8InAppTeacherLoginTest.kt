package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NexusDatabase
import com.example.data.model.AppResult
import com.example.data.model.UserRole
import com.example.data.repository.NexusRepository
import com.example.network.LanHostDiscovery
import com.example.network.NexusEmbeddedServer
import com.example.network.RemoteTeacherClient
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
class Stage8InAppTeacherLoginTest {
    private lateinit var db: NexusDatabase
    private lateinit var repo: NexusRepository
    private var server: NexusEmbeddedServer? = null
    private var responder: LanHostDiscovery.Responder? = null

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
        responder?.stop()
        server?.stop()
        db.close()
    }

    @Test
    fun `in-app teacher discovers host on lan, logs in, adds questions, and admin stays blocked`() = runTest {
        val admin = repo.ensureConfiguredAdmin()
        repo.createUserAccount(admin, "test", "Test Teacher", UserRole.TEACHER, "test")

        val srv = NexusEmbeddedServer(
            repository = repo,
            testId = -1L,
            expectedSessionToken = "STANDBYTOKEN",
            hostIp = "127.0.0.1",
            subnetPrefixLength = 24,
            port = 0,
            maxStudents = 61,
            allowLoopbackForTesting = true,
        )
        srv.start()
        server = srv

        val testDiscoveryPort = 18766
        val resp = LanHostDiscovery.Responder(
            hostIp = "127.0.0.1",
            httpPort = srv.boundPort,
            subnetPrefixLength = 24,
            label = "Nexus Teacher Portal",
            discoveryPort = testDiscoveryPort,
            allowLoopbackForTesting = true,
        )
        resp.start()
        responder = resp

        // 1) Auto-discovery finds the Host phone without typing an IP
        val discovered = LanHostDiscovery.discoverHosts(
            timeoutMs = 700,
            discoveryPort = testDiscoveryPort,
            allowLoopbackForTesting = true,
        )
        assertTrue("Host must respond to UDP discovery probe", discovered.isNotEmpty())
        val host = discovered.first()
        assertEquals(srv.boundPort, host.port)

        // 2) Admin login via RemoteTeacherClient MUST be rejected (403)
        val client = RemoteTeacherClient(
            hostIp = host.hostIp,
            port = host.port,
            allowLoopbackForTesting = true,
        )
        val (adminCode, adminRes) = client.loginWithCode("ECE admin", "1234567890")
        assertEquals(403, adminCode)
        assertTrue(adminRes is AppResult.Error)

        // 3) Teacher logs in with test / test directly via in-app client
        val (tCode, tRes) = client.loginWithCode("test", "test")
        assertEquals(200, tCode)
        assertTrue(tRes is AppResult.Success)
        val session = (tRes as AppResult.Success).value
        assertEquals("test", session.username)

        // 4) Overview returns STANDBY cleanly
        val ov = client.fetchOverview(session.authToken)
        assertTrue(ov is AppResult.Success)
        assertEquals("STANDBY", (ov as AppResult.Success).value.status)

        // 5) Teacher adds a question straight into the Host database and reads it back
        val addRes = client.addQuestion(
            authToken = session.authToken,
            prompt = "Unit of electrical resistance?",
            options = listOf("Volt", "Ampere", "Ohm", "Watt"),
            correctOptionIndex = 2,
        )
        assertTrue(addRes is AppResult.Success)

        val listRes = client.fetchQuestions(session.authToken)
        assertTrue(listRes is AppResult.Success)
        val list = (listRes as AppResult.Success).value
        assertEquals(1, list.size)
        assertEquals("Unit of electrical resistance?", list.first().prompt)
        assertEquals(2, list.first().correctOptionIndex)

        // 6) Teacher creates a test, hosts the lobby, starts, and ends the exam from Phone 2
        val qId = list.first().id
        val createTestRes = client.createTest(session.authToken, "ECE Quiz 1", 20, listOf(qId))
        assertTrue(createTestRes is AppResult.Success)
        val createdTestId = (createTestRes as AppResult.Success).value

        val testsRes = client.fetchTests(session.authToken)
        assertTrue(testsRes is AppResult.Success)
        val tests = (testsRes as AppResult.Success).value
        assertEquals(1, tests.size)
        assertEquals("ECE Quiz 1", tests.first().title)

        val hostRes = client.hostTest(session.authToken, createdTestId)
        assertTrue(hostRes is AppResult.Success)

        val lobbyOv = (client.fetchOverview(session.authToken) as AppResult.Success).value
        assertEquals("LOBBY", lobbyOv.status)
        assertEquals("ECE Quiz 1", lobbyOv.testTitle)
        assertTrue("Session token must be issued for QR", lobbyOv.sessionToken.isNotBlank())
        assertEquals(srv.boundPort, lobbyOv.port)

        assertTrue(client.startTest(session.authToken) is AppResult.Success)
        val activeOv = (client.fetchOverview(session.authToken) as AppResult.Success).value
        assertEquals("ACTIVE", activeOv.status)

        assertTrue(client.endTest(session.authToken) is AppResult.Success)
        val endedOv = (client.fetchOverview(session.authToken) as AppResult.Success).value
        assertEquals("ENDED", endedOv.status)
    }
}
