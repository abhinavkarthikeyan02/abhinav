package com.example.network

import android.net.Network
import com.example.data.model.AppResult
import com.example.data.model.StaffFolderInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class RemoteTeacherSession(
    val hostIp: String,
    val port: Int,
    val authToken: String,
    val userId: Long,
    val username: String,
    val displayName: String,
)

data class RemoteParticipantItem(
    val studentUserId: Long,
    val username: String,
    val displayName: String,
    val status: String,
    val answeredCount: Int,
    val totalQuestions: Int,
    val score: Int?,
    val submittedAt: Long?,
    val violationCount: Int,
)

data class RemoteViolationItem(
    val id: Long,
    val studentName: String,
    val reason: String,
    val detail: String,
    val timestamp: Long,
)

data class RemoteTeacherOverview(
    val standby: Boolean,
    val testId: Long,
    val testTitle: String,
    val status: String,
    val durationMinutes: Int,
    val remainingSeconds: Long,
    val sessionToken: String,
    val hostIp: String,
    val port: Int,
    val connectedCount: Int,
    val maxStudents: Int,
    val participants: List<RemoteParticipantItem>,
    val violations: List<RemoteViolationItem>,
)

data class RemoteTestItem(
    val id: Long,
    val title: String,
    val durationMinutes: Int,
    val status: String,
    val questionCount: Int,
    val isHosted: Boolean,
    val createdByUserId: Long = 0L,
    val createdByName: String = "Unknown",
    val createdByUsername: String = "",
    val createdByRole: String = "",
)

data class RemoteQuestionItem(
    val id: Long,
    val prompt: String,
    val options: List<String>,
    val correctOptionIndex: Int,
    val createdByUserId: Long = 0L,
    val createdByName: String = "Unknown",
    val createdByUsername: String = "",
    val createdByRole: String = "",
)

/**
 * Pure-Android HTTP client allowing Teachers to sign in and manage questions, monitor live
 * exams, and export CSV results directly inside the Nexus app over local Wi-Fi.
 * Admin login stays blocked server-side (403) so Admin only runs on the host phone.
 */
class RemoteTeacherClient(
    private val hostIp: String,
    private val port: Int = NexusEmbeddedServer.DEFAULT_PORT,
    private val networkProvider: () -> Network? = { null },
    private val allowLoopbackForTesting: Boolean = false,
) {
    private val cleanHost = NetworkUtils.normalizeIpAddress(hostIp)
    private val baseUrl = "http://$cleanHost:$port"

    suspend fun login(username: String, password: String): AppResult<RemoteTeacherSession> {
        if (!NetworkUtils.isPrivateLanIp(cleanHost, allowLoopback = allowLoopbackForTesting)) {
            return AppResult.Error("Host IP must be a local Wi-Fi address (e.g. 192.168.x.x).")
        }
        val body = JSONObject().apply {
            put("username", username.trim())
            put("password", password)
        }
        return when (val res = requestJson("POST", "/api/staff/login", body, null)) {
            is HttpOutcome.Err -> AppResult.Error(res.message)
            is HttpOutcome.Ok -> {
                val obj = res.json
                AppResult.Success(
                    RemoteTeacherSession(
                        hostIp = cleanHost,
                        port = port,
                        authToken = obj.getString("authToken"),
                        userId = obj.getLong("userId"),
                        username = obj.getString("username"),
                        displayName = obj.getString("displayName"),
                    ),
                )
            }
        }
    }

    suspend fun loginWithCode(username: String, password: String): Pair<Int, AppResult<RemoteTeacherSession>> {
        if (!NetworkUtils.isPrivateLanIp(cleanHost, allowLoopback = allowLoopbackForTesting)) {
            return 0 to AppResult.Error("Host IP must be a local Wi-Fi address (e.g. 192.168.x.x).")
        }
        val body = JSONObject().apply {
            put("username", username.trim())
            put("password", password)
        }
        return when (val res = requestJson("POST", "/api/staff/login", body, null)) {
            is HttpOutcome.Err -> res.httpCode to AppResult.Error(res.message)
            is HttpOutcome.Ok -> {
                val obj = res.json
                200 to AppResult.Success(
                    RemoteTeacherSession(
                        hostIp = cleanHost,
                        port = port,
                        authToken = obj.getString("authToken"),
                        userId = obj.getLong("userId"),
                        username = obj.getString("username"),
                        displayName = obj.getString("displayName"),
                    ),
                )
            }
        }
    }

    suspend fun fetchOverview(authToken: String): AppResult<RemoteTeacherOverview> {
        return when (val res = requestJson("GET", "/api/staff/overview", null, authToken)) {
            is HttpOutcome.Err -> AppResult.Error(res.message)
            is HttpOutcome.Ok -> {
                val obj = res.json
                val pArr = obj.optJSONArray("participants") ?: JSONArray()
                val participants = buildList {
                    for (i in 0 until pArr.length()) {
                        val p = pArr.optJSONObject(i) ?: continue
                        add(
                            RemoteParticipantItem(
                                studentUserId = p.optLong("studentUserId"),
                                username = p.optString("username"),
                                displayName = p.optString("displayName"),
                                status = p.optString("status"),
                                answeredCount = p.optInt("answeredCount"),
                                totalQuestions = p.optInt("totalQuestions"),
                                score = if (p.isNull("score")) null else p.optInt("score"),
                                submittedAt = if (p.isNull("submittedAt")) null else p.optLong("submittedAt"),
                                violationCount = p.optInt("violationCount"),
                            ),
                        )
                    }
                }
                val vArr = obj.optJSONArray("violations") ?: JSONArray()
                val violations = buildList {
                    for (i in 0 until vArr.length()) {
                        val v = vArr.optJSONObject(i) ?: continue
                        add(
                            RemoteViolationItem(
                                id = v.optLong("id"),
                                studentName = v.optString("studentName"),
                                reason = v.optString("reason"),
                                detail = v.optString("detail"),
                                timestamp = v.optLong("timestamp"),
                            ),
                        )
                    }
                }
                val status = obj.optString("status", "STANDBY")
                AppResult.Success(
                    RemoteTeacherOverview(
                        standby = obj.optBoolean("standby", status == "STANDBY"),
                        testId = obj.optLong("testId", -1L),
                        testTitle = obj.optString("testTitle", "Teacher Portal"),
                        status = status,
                        durationMinutes = obj.optInt("durationMinutes", 0),
                        remainingSeconds = obj.optLong("remainingSeconds", 0L),
                        sessionToken = obj.optString("sessionToken", ""),
                        hostIp = obj.optString("hostIp", cleanHost),
                        port = obj.optInt("port", port),
                        connectedCount = obj.optInt("connectedCount", 0),
                        maxStudents = obj.optInt("maxStudents", 61),
                        participants = participants,
                        violations = violations,
                    ),
                )
            }
        }
    }

    suspend fun fetchTests(authToken: String): AppResult<List<RemoteTestItem>> =
        when (val res = fetchTestsWithFolders(authToken)) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(res.value.first)
        }

    suspend fun fetchTestsWithFolders(authToken: String): AppResult<Pair<List<RemoteTestItem>, List<StaffFolderInfo>>> {
        return when (val res = requestJson("GET", "/api/staff/tests", null, authToken)) {
            is HttpOutcome.Err -> AppResult.Error(res.message)
            is HttpOutcome.Ok -> {
                val arr = res.json.optJSONArray("tests") ?: JSONArray()
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val t = arr.optJSONObject(i) ?: continue
                        add(
                            RemoteTestItem(
                                id = t.optLong("id"),
                                title = t.optString("title"),
                                durationMinutes = t.optInt("durationMinutes", 15),
                                status = t.optString("status", "DRAFT"),
                                questionCount = t.optInt("questionCount", 0),
                                isHosted = t.optBoolean("isHosted", false),
                                createdByUserId = t.optLong("createdByUserId", 0L),
                                createdByName = t.optString("createdByName", "Unknown"),
                                createdByUsername = t.optString("createdByUsername", ""),
                                createdByRole = t.optString("createdByRole", ""),
                            ),
                        )
                    }
                }
                val folders = parseStaffFolders(res.json.optJSONArray("folders"))
                AppResult.Success(list to folders)
            }
        }
    }

    suspend fun createTest(
        authToken: String,
        title: String,
        durationMinutes: Int,
        questionIds: List<Long>,
    ): AppResult<Long> {
        val body = JSONObject().apply {
            put("title", title.trim())
            put("durationMinutes", durationMinutes)
            put("questionIds", JSONArray(questionIds))
        }
        return when (val res = requestJson("POST", "/api/staff/tests", body, authToken)) {
            is HttpOutcome.Err -> AppResult.Error(res.message)
            is HttpOutcome.Ok -> AppResult.Success(res.json.optLong("id", 0L))
        }
    }

    suspend fun hostTest(authToken: String, testId: Long): AppResult<Unit> {
        val body = JSONObject().put("testId", testId)
        return when (val res = requestJson("POST", "/api/staff/host", body, authToken)) {
            is HttpOutcome.Err -> AppResult.Error(res.message)
            is HttpOutcome.Ok -> AppResult.Success(Unit)
        }
    }

    suspend fun fetchQuestions(authToken: String): AppResult<List<RemoteQuestionItem>> =
        when (val res = fetchQuestionsWithFolders(authToken)) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(res.value.first)
        }

    suspend fun fetchQuestionsWithFolders(authToken: String): AppResult<Pair<List<RemoteQuestionItem>, List<StaffFolderInfo>>> {
        return when (val res = requestJson("GET", "/api/staff/questions", null, authToken)) {
            is HttpOutcome.Err -> AppResult.Error(res.message)
            is HttpOutcome.Ok -> {
                val arr = res.json.optJSONArray("questions") ?: JSONArray()
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val q = arr.optJSONObject(i) ?: continue
                        val optsArr = q.optJSONArray("options") ?: JSONArray()
                        val opts = List(optsArr.length()) { idx -> optsArr.optString(idx, "") }
                        add(
                            RemoteQuestionItem(
                                id = q.optLong("id"),
                                prompt = q.optString("prompt"),
                                options = opts,
                                correctOptionIndex = q.optInt("correctOptionIndex", 0),
                                createdByUserId = q.optLong("createdByUserId", 0L),
                                createdByName = q.optString("createdByName", "Unknown"),
                                createdByUsername = q.optString("createdByUsername", ""),
                                createdByRole = q.optString("createdByRole", ""),
                            ),
                        )
                    }
                }
                val folders = parseStaffFolders(res.json.optJSONArray("folders"))
                AppResult.Success(list to folders)
            }
        }
    }

    private fun parseStaffFolders(arr: JSONArray?): List<StaffFolderInfo> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                add(
                    StaffFolderInfo(
                        userId = f.optLong("userId", 0L),
                        displayName = f.optString("displayName", "Unknown"),
                        username = f.optString("username", ""),
                        role = f.optString("role", ""),
                    ),
                )
            }
        }
    }

    suspend fun addQuestion(
        authToken: String,
        prompt: String,
        options: List<String>,
        correctOptionIndex: Int,
    ): AppResult<Long> {
        val body = JSONObject().apply {
            put("prompt", prompt.trim())
            put("options", JSONArray(options.map { it.trim() }))
            put("correctOptionIndex", correctOptionIndex)
        }
        return when (val res = requestJson("POST", "/api/staff/questions", body, authToken)) {
            is HttpOutcome.Err -> AppResult.Error(res.message)
            is HttpOutcome.Ok -> AppResult.Success(res.json.optLong("id", 0L))
        }
    }

    suspend fun startTest(authToken: String): AppResult<Unit> =
        when (val res = requestJson("POST", "/api/staff/start", JSONObject(), authToken)) {
            is HttpOutcome.Err -> AppResult.Error(res.message)
            is HttpOutcome.Ok -> AppResult.Success(Unit)
        }

    suspend fun endTest(authToken: String): AppResult<Unit> =
        when (val res = requestJson("POST", "/api/staff/end", JSONObject(), authToken)) {
            is HttpOutcome.Err -> AppResult.Error(res.message)
            is HttpOutcome.Ok -> AppResult.Success(Unit)
        }

    suspend fun downloadResultsCsv(authToken: String): AppResult<Pair<String, String>> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL("$baseUrl/api/staff/results.csv")
            val wifi = networkProvider()
            conn = (if (wifi != null) wifi.openConnection(url) else url.openConnection()) as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 5_000
            conn.readTimeout = 8_000
            conn.useCaches = false
            conn.setRequestProperty("Authorization", "Bearer $authToken")
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
            if (code in 200..299) {
                val disposition = conn.getHeaderField("Content-Disposition").orEmpty()
                val fileName = Regex("filename=\"([^\"]+)\"").find(disposition)?.groupValues?.get(1)
                    ?: "nexus_results.csv"
                AppResult.Success(fileName to text)
            } else {
                val errMsg = try {
                    JSONObject(text).optString("error", "Export failed (HTTP $code).")
                } catch (_: Exception) {
                    "Export failed (HTTP $code)."
                }
                AppResult.Error(errMsg)
            }
        } catch (e: Exception) {
            AppResult.Error("Cannot reach host phone ($cleanHost:$port): ${e.message ?: "connection failed"}")
        } finally {
            conn?.disconnect()
        }
    }

    private sealed interface HttpOutcome {
        data class Ok(val json: JSONObject) : HttpOutcome
        data class Err(val httpCode: Int, val message: String) : HttpOutcome
    }

    private suspend fun requestJson(
        method: String,
        path: String,
        body: JSONObject?,
        bearerToken: String?,
    ): HttpOutcome = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL("$baseUrl$path")
            val wifi = networkProvider()
            conn = (if (wifi != null) wifi.openConnection(url) else url.openConnection()) as HttpURLConnection
            conn.requestMethod = method
            conn.connectTimeout = 4_500
            conn.readTimeout = 8_000
            conn.useCaches = false
            conn.setRequestProperty("Accept", "application/json")
            if (!bearerToken.isNullOrBlank()) {
                conn.setRequestProperty("Authorization", "Bearer $bearerToken")
            }
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { out ->
                    out.write(body.toString().toByteArray(Charsets.UTF_8))
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
            val json = try {
                JSONObject(text)
            } catch (_: Exception) {
                JSONObject()
            }
            if (code in 200..299) {
                HttpOutcome.Ok(json)
            } else {
                HttpOutcome.Err(code, json.optString("error", "Request failed (HTTP $code)."))
            }
        } catch (_: Exception) {
            HttpOutcome.Err(0, "Cannot reach host phone at $cleanHost:$port.")
        } finally {
            conn?.disconnect()
        }
    }
}
