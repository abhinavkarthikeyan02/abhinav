package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NexusDatabase
import com.example.data.model.AppResult
import com.example.data.model.UserRole
import com.example.data.repository.NexusRepository
import com.example.network.NexusEmbeddedServer
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
class Stage7LocalWebPortalTest {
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
    fun `wifi portal exposes only student and teacher login and blocks admin completely`() = runTest {
        val admin = (repo.setupInitialAdmin("admin", "Admin", "AdminPass1!", "AdminPass1!") as AppResult.Success).value
        repo.createUserAccount(admin, "teacher1", "Teacher", UserRole.TEACHER, "teach123")
        repo.createUserAccount(admin, "student1", "Student", UserRole.STUDENT, "stud1234")
        val q = (repo.saveQuestion(admin, prompt = "Capital of Japan?", options = listOf("Osaka", "Tokyo", "Kyoto", "Nara"), correctOptionIndex = 1) as AppResult.Success).value
        val test = (repo.createTest(admin, "World Quiz", 15, listOf(q.id)) as AppResult.Success).value
        val lobby = (repo.openTestLobby(admin, test.id) as AppResult.Success).value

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
        val base = "http://127.0.0.1:${srv.boundPort}"

        // 1) Root URL serves unified Student & Teacher login with strict CSP and NO Admin UI/links
        val rootConn = URL("$base/").openConnection() as HttpURLConnection
        val html = rootConn.inputStream.bufferedReader().use { it.readText() }
        val csp = rootConn.getHeaderField("Content-Security-Policy")
        assertEquals(200, rootConn.responseCode)
        assertNotNull("Strict CSP header must be present", csp)
        assertTrue(csp.contains("default-src 'none'"))
        assertFalse("Must never load external URLs/CDN", html.contains("https://"))
        assertTrue(html.contains("Student Login"))
        assertTrue(html.contains("Teacher Login"))
        assertFalse("Admin login must not appear on Wi-Fi portal", html.contains("Admin Login"))
        assertFalse("No /admin link allowed on Wi-Fi portal", html.contains("href=\"/admin\""))
        rootConn.disconnect()

        // 2) /admin page MUST NOT be served on Wi-Fi
        val adminPageConn = URL("$base/admin").openConnection() as HttpURLConnection
        adminPageConn.setRequestProperty("X-Nexus-Token", lobby.sessionToken)
        assertEquals(404, adminPageConn.responseCode)
        adminPageConn.disconnect()

        // 3) Unauthenticated /api/staff/overview rejected with 401
        val unauthConn = URL("$base/api/staff/overview").openConnection() as HttpURLConnection
        assertEquals(401, unauthConn.responseCode)
        unauthConn.disconnect()

        // 4) Admin login over Wi-Fi MUST be rejected (403)
        val (adminLoginCode, adminLoginBody) = postJson("$base/api/staff/login", null, JSONObject().put("username", "admin").put("password", "AdminPass1!"))
        assertEquals(403, adminLoginCode)
        assertTrue(adminLoginBody.contains("Admin login is disabled over Wi-Fi"))

        // 5) Student cannot log into /api/staff/login (403)
        val studLoginCode = postJson("$base/api/staff/login", null, JSONObject().put("username", "student1").put("password", "stud1234")).first
        assertEquals(403, studLoginCode)

        // 6) Teacher CAN log in, inspect overview, and download CSV; /api/staff/users does NOT exist (404)
        val (tCode, tBody) = postJson("$base/api/staff/login", null, JSONObject().put("username", "teacher1").put("password", "teach123"))
        assertEquals(200, tCode)
        val teacherToken = JSONObject(tBody).getString("authToken")

        val overviewConn = URL("$base/api/staff/overview").openConnection() as HttpURLConnection
        overviewConn.setRequestProperty("Authorization", "Bearer $teacherToken")
        assertEquals(200, overviewConn.responseCode)
        overviewConn.disconnect()

        val usersConn = URL("$base/api/staff/users").openConnection() as HttpURLConnection
        usersConn.setRequestProperty("Authorization", "Bearer $teacherToken")
        assertEquals(404, usersConn.responseCode)
        usersConn.disconnect()

        val csvConn = URL("$base/api/staff/results.csv").openConnection() as HttpURLConnection
        csvConn.setRequestProperty("Authorization", "Bearer $teacherToken")
        val csvText = csvConn.inputStream.bufferedReader().use { it.readText() }
        assertEquals(200, csvConn.responseCode)
        assertTrue(csvText.contains("Test Title,Student Name,Username"))
        csvConn.disconnect()
    }

    @Test
    fun `standby portal lets teacher log in and add questions before any test exists`() = runTest {
        val admin = repo.ensureConfiguredAdmin()
        repo.createUserAccount(admin, "teacher1", "Teacher One", UserRole.TEACHER, "teach123")

        val srv = NexusEmbeddedServer(
            repository = repo,
            testId = -1L,
            expectedSessionToken = "STANDBYTOKEN",
            hostIp = "192.168.1.10",
            subnetPrefixLength = 24,
            port = 0,
            maxStudents = 61,
            allowLoopbackForTesting = true,
        )
        srv.start()
        server = srv
        val base = "http://127.0.0.1:${srv.boundPort}"

        // Admin still blocked over Wi-Fi
        val adminCode = postJson("$base/api/staff/login", null, JSONObject().put("username", "ECE admin").put("password", "1234567890")).first
        assertEquals(403, adminCode)

        // Teacher signs in on standby portal
        val (tCode, tBody) = postJson("$base/api/staff/login", null, JSONObject().put("username", "teacher1").put("password", "teach123"))
        assertEquals(200, tCode)
        val token = JSONObject(tBody).getString("authToken")

        // Overview reports STANDBY cleanly
        val overviewConn = URL("$base/api/staff/overview").openConnection() as HttpURLConnection
        overviewConn.setRequestProperty("Authorization", "Bearer $token")
        val overviewJson = JSONObject(overviewConn.inputStream.bufferedReader().use { it.readText() })
        assertEquals(200, overviewConn.responseCode)
        assertEquals("STANDBY", overviewJson.getString("status"))
        assertTrue(overviewJson.getBoolean("standby"))
        overviewConn.disconnect()

        // Teacher can add a question before any test exists
        val qPayload = JSONObject()
            .put("prompt", "What is Ohm's Law?")
            .put("options", org.json.JSONArray(listOf("V=IR", "P=VI", "F=ma", "E=mc2")))
            .put("correctOptionIndex", 0)
        val (qCode, _) = postJson("$base/api/staff/questions", token, qPayload)
        assertEquals(200, qCode)

        // Starting a test in standby returns 409 Conflict cleanly
        val (startCode, _) = postJson("$base/api/staff/start", token, JSONObject())
        assertEquals(409, startCode)

        // Trailing slash /teacher/ and HEAD / both return 200 OK
        val teacherSlashConn = URL("$base/teacher/").openConnection() as HttpURLConnection
        assertEquals(200, teacherSlashConn.responseCode)
        teacherSlashConn.disconnect()

        val headConn = URL("$base/").openConnection() as HttpURLConnection
        headConn.requestMethod = "HEAD"
        assertEquals(200, headConn.responseCode)
        headConn.disconnect()

        // IPv4-mapped IPv6 addresses from Android dual-stack ServerSocket must match subnet
        assertTrue(com.example.network.NetworkUtils.isIpInSubnet("::ffff:192.168.1.42", "192.168.1.10", 24))
        assertTrue(com.example.network.NetworkUtils.isIpInSubnet("::ffff:192.168.1.42%wlan0", "192.168.1.10", 24))
        assertTrue(com.example.network.NetworkUtils.isIpInSubnet("0:0:0:0:0:ffff:192.168.1.42", "192.168.1.10", 24))
        assertFalse(com.example.network.NetworkUtils.isIpInSubnet("::ffff:8.8.8.8", "192.168.1.10", 24))
        assertFalse(com.example.network.NetworkUtils.isIpInSubnet("10.0.0.5", "192.168.1.10", 24))
    }

    private fun postJson(url: String, bearer: String?, json: JSONObject): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        if (bearer != null) conn.setRequestProperty("Authorization", "Bearer $bearer")
        conn.outputStream.use { it.write(json.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()
        return code to text
    }
}
