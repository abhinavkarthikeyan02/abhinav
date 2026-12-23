package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NexusDatabase
import com.example.data.model.AppResult
import com.example.data.model.HostingMode
import com.example.data.model.NexusQrPayload
import com.example.data.model.UserRole
import com.example.data.repository.NexusRepository
import com.example.network.NexusEmbeddedServer
import com.example.network.NexusLanClient
import com.example.network.QrCodec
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
class Stage6Capacity61Test {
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
    fun `router qr payload allows optional ssid and preserves max 61 cap`() {
        val payload = NexusQrPayload(
            ssid = "",
            password = "",
            host = "192.168.1.42",
            port = 8765,
            token = "ROUTER61TKN1",
            testTitle = "Batch A Exam",
            mode = HostingMode.ROUTER,
            maxStudents = 61,
        )
        val raw = QrCodec.encodePayload(payload)
        val decoded = QrCodec.decodePayload(raw)
        assertTrue(decoded is AppResult.Success)
        val value = (decoded as AppResult.Success).value
        assertEquals(HostingMode.ROUTER, value.mode)
        assertEquals(61, value.maxStudents)
        assertEquals("", value.ssid)
    }

    @Test
    fun `embedded server accepts 61 unique students rejects 62nd and allows reconnect`() = runTest {
        val admin = (repo.setupInitialAdmin("admin", "Admin", "AdminPass1!", "AdminPass1!") as AppResult.Success).value
        val q = (repo.saveQuestion(admin, prompt = "1 + 1?", options = listOf("1", "2", "3", "4"), correctOptionIndex = 1) as AppResult.Success).value
        val test = (repo.createTest(admin, "61 Student Hall Exam", 30, listOf(q.id)) as AppResult.Success).value
        val lobby = (repo.openTestLobby(admin, test.id) as AppResult.Success).value

        // Insert 62 student accounts directly using one computed hash for fast deterministic test execution
        val hashed = com.example.security.PasswordHasher.hashPassword("pass1234")
        val dao = db.nexusDao()
        for (i in 1..62) {
            dao.insertUser(
                com.example.data.local.UserEntity(
                    username = "student$i",
                    displayName = "Student $i",
                    role = UserRole.STUDENT.name,
                    passwordSalt = hashed.saltHex,
                    passwordHash = hashed.hashHex,
                    active = true,
                ),
            )
        }

        val srv = NexusEmbeddedServer(
            repository = repo,
            testId = lobby.id,
            expectedSessionToken = lobby.sessionToken,
            hostIp = "192.168.1.10",
            subnetPrefixLength = 24,
            port = 0,
            maxStudents = 61,
            allowLoopbackForTesting = true,
        )
        srv.start()
        server = srv

        val client = NexusLanClient(
            payload = NexusQrPayload(
                ssid = "",
                password = "",
                host = "127.0.0.1",
                port = srv.boundPort,
                token = lobby.sessionToken,
                testTitle = lobby.title,
                mode = HostingMode.ROUTER,
                maxStudents = 61,
            ),
            allowLoopbackForTesting = true,
        )

        // All 61 students MUST connect successfully
        for (i in 1..61) {
            val res = client.login("student$i", "pass1234")
            assertTrue("Student $i should be accepted (got $res)", res is AppResult.Success)
        }
        assertEquals(61, repo.getConnectedCount(lobby.id))

        // 62nd student MUST be rejected with clear session-full error
        val extra = client.login("student62", "pass1234")
        assertTrue("Student 62 must be rejected when full", extra is AppResult.Error)
        assertTrue((extra as AppResult.Error).message.contains("61/61"))

        // Already-joined student #15 MUST still be allowed to reconnect at 61/61
        val reconnect = client.login("student15", "pass1234")
        assertTrue("Existing student #15 must be allowed to reconnect at capacity", reconnect is AppResult.Success)
    }
}
