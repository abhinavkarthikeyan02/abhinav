package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NexusDatabase
import com.example.data.model.AppResult
import com.example.data.model.NexusQrPayload
import com.example.data.model.UserRole
import com.example.data.repository.NexusRepository
import com.example.network.NetworkUtils
import com.example.network.NexusEmbeddedServer
import com.example.network.NexusLanClient
import com.example.network.QrCodec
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage2QrAndServerTest {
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
    fun `network utils allow only private lan addresses and matching subnet`() {
        assertTrue(NetworkUtils.isPrivateLanIp("192.168.43.1"))
        assertTrue(NetworkUtils.isPrivateLanIp("10.0.0.5"))
        assertTrue(NetworkUtils.isPrivateLanIp("172.16.12.1"))
        assertFalse(NetworkUtils.isPrivateLanIp("8.8.8.8"))
        assertFalse(NetworkUtils.isPrivateLanIp("1.1.1.1"))
        assertFalse(NetworkUtils.isPrivateLanIp("127.0.0.1", allowLoopback = false))

        assertTrue(NetworkUtils.isIpInSubnet("192.168.43.108", "192.168.43.1", 24))
        assertFalse(NetworkUtils.isIpInSubnet("192.168.44.108", "192.168.43.1", 24))
        assertFalse(NetworkUtils.isIpInSubnet("8.8.8.8", "192.168.43.1", 24))
    }

    @Test
    fun `qr payload encodes decodes and rejects public hosts`() {
        val payload = NexusQrPayload(
            ssid = "AndroidShare_4821",
            password = "pass-word-123",
            host = "192.168.43.1",
            port = 8765,
            token = "ABCD1234EFGH",
            testTitle = "Algebra Quiz",
        )
        val raw = QrCodec.encodePayload(payload)
        val decoded = QrCodec.decodePayload(raw)
        assertTrue(decoded is AppResult.Success)
        assertEquals(payload, (decoded as AppResult.Success).value)

        val badHostRaw = QrCodec.encodePayload(payload.copy(host = "8.8.8.8"))
        assertTrue(QrCodec.decodePayload(badHostRaw) is AppResult.Error)

        val bmp = QrCodec.generateQrBitmap(raw, 256)
        assertEquals(256, bmp.width)
        assertEquals(256, bmp.height)
    }

    @Test
    fun `embedded server enforces session token and authenticates student`() = runTest {
        val admin = (repo.setupInitialAdmin("admin", "Admin", "AdminPass1!", "AdminPass1!") as AppResult.Success).value
        repo.createUserAccount(admin, "alice", "Alice", UserRole.STUDENT, "alice123")
        val q = (repo.saveQuestion(admin, prompt = "Capital of France?", options = listOf("Rome", "Paris", "Berlin", "Madrid"), correctOptionIndex = 1) as AppResult.Success).value
        val test = (repo.createTest(admin, "Geo Test", 10, listOf(q.id)) as AppResult.Success).value
        val lobby = (repo.openTestLobby(admin, test.id) as AppResult.Success).value

        val srv = NexusEmbeddedServer(
            repository = repo,
            testId = lobby.id,
            expectedSessionToken = lobby.sessionToken,
            hostIp = "192.168.43.1",
            subnetPrefixLength = 24,
            port = 0, // ephemeral test port
            allowLoopbackForTesting = true,
        )
        srv.start()
        server = srv

        val validPayload = NexusQrPayload(
            ssid = "NexusTest",
            password = "secret",
            host = "127.0.0.1",
            port = srv.boundPort,
            token = lobby.sessionToken,
            testTitle = lobby.title,
        )
        val badTokenClient = NexusLanClient(validPayload.copy(token = "WRONGTKN1234"), allowLoopbackForTesting = true)
        assertTrue(badTokenClient.ping() is AppResult.Error)

        val goodClient = NexusLanClient(validPayload, allowLoopbackForTesting = true)
        val ping = goodClient.ping()
        assertTrue(ping is AppResult.Success)
        assertEquals("Geo Test", (ping as AppResult.Success).value.testTitle)

        val badLogin = goodClient.login("alice", "wrong")
        assertTrue(badLogin is AppResult.Error)

        val goodLogin = goodClient.login("alice", "alice123")
        assertTrue(goodLogin is AppResult.Success)
        assertTrue((goodLogin as AppResult.Success).value.second.isNotBlank())
    }
}
