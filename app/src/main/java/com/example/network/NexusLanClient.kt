package com.example.network

import android.net.Network
import com.example.data.model.AppResult
import com.example.data.model.HostAuthUser
import com.example.data.model.NexusQrPayload
import com.example.data.model.ParticipantStatus
import com.example.data.model.StudentExamState
import com.example.data.model.StudentQuestion
import com.example.data.model.TestStatus
import com.example.data.model.UserRole
import com.example.data.model.ViolationReason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class PingInfo(
    val testId: Long,
    val testTitle: String,
    val status: TestStatus,
    val durationMinutes: Int,
    val remainingSeconds: Long,
)

/**
 * Pure-Android HttpURLConnection client bound strictly to the hotspot Network object
 * and restricted to private LAN IPv4 addresses. Zero external dependencies, zero internet.
 */
class NexusLanClient(
    private val payload: NexusQrPayload,
    private val networkProvider: () -> Network? = { null },
    private val allowLoopbackForTesting: Boolean = false,
) {
    private val baseUrl: String = "http://${payload.host}:${payload.port}"

    suspend fun ping(): AppResult<PingInfo> {
        if (!NetworkUtils.isPrivateLanIp(payload.host, allowLoopback = allowLoopbackForTesting)) {
            return AppResult.Error("Refusing to connect to non-local address: ${payload.host}")
        }
        return requestJson("GET", "/api/ping", body = null, bearerToken = null) { obj ->
            PingInfo(
                testId = obj.getLong("testId"),
                testTitle = obj.optString("testTitle", payload.testTitle),
                status = TestStatus.fromName(obj.optString("status")),
                durationMinutes = obj.optInt("durationMinutes", 15),
                remainingSeconds = obj.optLong("remainingSeconds", 0L),
            )
        }
    }

    suspend fun login(username: String, password: String): AppResult<Pair<HostAuthUser, String>> {
        val body = JSONObject().apply {
            put("username", username.trim())
            put("password", password)
        }
        return requestJson("POST", "/api/login", body = body, bearerToken = null) { obj ->
            val user = HostAuthUser(
                id = obj.getLong("userId"),
                username = obj.getString("username"),
                displayName = obj.getString("displayName"),
                role = UserRole.STUDENT,
            )
            user to obj.getString("authToken")
        }
    }

    suspend fun fetchState(bearerToken: String): AppResult<StudentExamState> {
        return requestJson("GET", "/api/state", body = null, bearerToken = bearerToken) { obj ->
            decodeExamState(obj)
        }
    }

    suspend fun saveAnswer(
        bearerToken: String,
        questionId: Long,
        selectedOptionIndex: Int,
    ): AppResult<Unit> {
        val body = JSONObject().apply {
            put("questionId", questionId)
            put("selectedOptionIndex", selectedOptionIndex)
        }
        return requestJson("POST", "/api/answer", body = body, bearerToken = bearerToken) { Unit }
    }

    suspend fun submitTest(
        bearerToken: String,
        autoSubmitted: Boolean = false,
    ): AppResult<StudentExamState> {
        val body = JSONObject().apply {
            put("autoSubmitted", autoSubmitted)
        }
        return requestJson("POST", "/api/submit", body = body, bearerToken = bearerToken) { obj ->
            decodeExamState(obj)
        }
    }

    suspend fun reportViolation(
        bearerToken: String,
        reason: ViolationReason,
        detail: String,
    ): AppResult<StudentExamState> {
        val body = JSONObject().apply {
            put("reason", reason.name)
            put("detail", detail)
        }
        return requestJson("POST", "/api/violation", body = body, bearerToken = bearerToken) { obj ->
            decodeExamState(obj)
        }
    }

    private suspend fun <T> requestJson(
        method: String,
        path: String,
        body: JSONObject?,
        bearerToken: String?,
        parser: (JSONObject) -> T,
    ): AppResult<T> = withContext(Dispatchers.IO) {
        if (!NetworkUtils.isPrivateLanIp(payload.host, allowLoopback = allowLoopbackForTesting)) {
            return@withContext AppResult.Error("Blocked non-local host address.")
        }
        var conn: HttpURLConnection? = null
        try {
            val url = URL("$baseUrl$path")
            val boundNetwork = networkProvider()
            conn = (boundNetwork?.openConnection(url) ?: url.openConnection()) as HttpURLConnection
            conn.requestMethod = method
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.useCaches = false
            conn.setRequestProperty("X-Nexus-Token", payload.token)
            conn.setRequestProperty("Accept", "application/json")
            if (!bearerToken.isNullOrBlank()) {
                conn.setRequestProperty("Authorization", "Bearer $bearerToken")
            }

            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { os ->
                    os.write(body.toString().toByteArray(Charsets.UTF_8))
                    os.flush()
                }
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }
                .orEmpty()
            val json = if (text.isNotBlank()) JSONObject(text) else JSONObject()

            if (code in 200..299) {
                AppResult.Success(parser(json))
            } else {
                AppResult.Error(json.optString("error", "Host returned error HTTP $code."))
            }
        } catch (e: Exception) {
            AppResult.Error("Cannot reach host server (${e.javaClass.simpleName}). Check hotspot connection.")
        } finally {
            conn?.disconnect()
        }
    }

    private fun decodeExamState(obj: JSONObject): StudentExamState {
        val questionsJson = obj.optJSONArray("questions")
        val questions = buildList {
            if (questionsJson != null) {
                for (i in 0 until questionsJson.length()) {
                    val q = questionsJson.getJSONObject(i)
                    val optsJson = q.getJSONArray("options")
                    val opts = List(optsJson.length()) { idx -> optsJson.getString(idx) }
                    add(StudentQuestion(q.getLong("id"), q.getString("prompt"), opts))
                }
            }
        }
        val answersObj = obj.optJSONObject("savedAnswers")
        val answers = mutableMapOf<Long, Int>()
        if (answersObj != null) {
            val keys = answersObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                k.toLongOrNull()?.let { qId -> answers[qId] = answersObj.getInt(k) }
            }
        }
        return StudentExamState(
            testId = obj.getLong("testId"),
            testTitle = obj.optString("testTitle", payload.testTitle),
            status = TestStatus.fromName(obj.optString("status")),
            durationMinutes = obj.optInt("durationMinutes", 15),
            remainingSeconds = obj.optLong("remainingSeconds", 0L),
            totalQuestions = obj.optInt("totalQuestions", questions.size),
            participantStatus = ParticipantStatus.fromName(obj.optString("participantStatus")),
            questions = questions,
            savedAnswers = answers,
            score = if (obj.has("score")) obj.getInt("score") else null,
            submittedAt = if (obj.has("submittedAt")) obj.getLong("submittedAt") else null,
            violationCount = obj.optInt("violationCount", 0),
        )
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 6_000
        private const val READ_TIMEOUT_MS = 8_000
    }
}
