package com.example.network

import com.example.data.export.CsvExporter
import com.example.data.model.AppResult
import com.example.data.model.HostAuthUser
import com.example.data.model.StudentExamState
import com.example.data.model.UserRole
import com.example.data.model.ViolationReason
import com.example.data.repository.NexusRepository
import com.example.security.PasswordHasher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

/**
 * Embedded HTTP/1.1 server bound on the host device's hotspot or offline classroom Wi-Fi router.
 * Also serves self-contained, 100% offline HTML web portals so laptops & browsers on the local
 * network can join tests (/) or manage them (/admin) without installing an APK.
 */
class NexusEmbeddedServer(
    private val repository: NexusRepository,
    testId: Long,
    @Volatile private var expectedSessionToken: String,
    private val hostIp: String,
    private val subnetPrefixLength: Int,
    private val port: Int = DEFAULT_PORT,
    private val maxStudents: Int = com.example.data.model.NexusQrPayload.DEFAULT_MAX_STUDENTS,
    private val allowLoopbackForTesting: Boolean = false,
    private val onActiveTestChanged: ((com.example.data.local.TestSessionEntity) -> Unit)? = null,
) {
    @Volatile private var activeTestId: Long = testId
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var scope: CoroutineScope? = null
    private val concurrencyGate = Semaphore(MAX_CONCURRENT_REQUESTS)
    private val staffSessions = ConcurrentHashMap<String, StaffSession>()
    private var discoveryResponder: LanHostDiscovery.Responder? = null

    val boundPort: Int
        get() = serverSocket?.localPort ?: port

    val isRunning: Boolean
        get() = serverSocket?.let { !it.isClosed } == true

    fun updateSessionToken(newToken: String) {
        expectedSessionToken = newToken
    }

    fun switchHostedTest(newTestId: Long, newSessionToken: String) {
        activeTestId = newTestId
        expectedSessionToken = newSessionToken
    }

    fun start() {
        if (isRunning) return
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = newScope
        val socket = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(port), SOCKET_BACKLOG)
        }
        serverSocket = socket
        if (!allowLoopbackForTesting) {
            discoveryResponder?.stop()
            discoveryResponder = LanHostDiscovery.Responder(
                hostIp = hostIp,
                httpPort = socket.localPort,
                subnetPrefixLength = subnetPrefixLength,
                label = if (activeTestId > 0L) "Nexus Exam Host" else "Nexus Teacher Portal",
            ).also { it.start() }
        }
        acceptJob = newScope.launch {
            while (isActive && !socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: Exception) {
                    break
                }
                launch {
                    concurrencyGate.withPermit {
                        handleClient(client)
                    }
                }
            }
        }
    }

    fun stop() {
        discoveryResponder?.stop()
        discoveryResponder = null
        staffSessions.clear()
        acceptJob?.cancel()
        acceptJob = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        scope?.cancel()
        scope = null
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { s ->
            try {
                s.soTimeout = READ_TIMEOUT_MS
                val remoteIp = s.inetAddress?.hostAddress.orEmpty()
                val out = s.getOutputStream()

                // 1) Enforce local subnet check on ALL routes (web pages + APIs)
                if (!NetworkUtils.isIpInSubnet(
                        clientIp = remoteIp,
                        hostIp = hostIp,
                        prefixLength = subnetPrefixLength,
                        allowLoopback = allowLoopbackForTesting,
                    )
                ) {
                    writeJson(out, 403, "Forbidden", errorJson("Client is not on the Nexus local network."))
                    return
                }

                // 2) Parse HTTP request safely
                val request = parseHttpRequest(BufferedInputStream(s.getInputStream()))
                    ?: run {
                        writeJson(out, 400, "Bad Request", errorJson("Malformed HTTP request."))
                        return
                    }

                // 3) Serve unified offline Student & Teacher login page (NO /admin page on Wi-Fi)
                val normalizedPath = request.path.trimEnd('/').ifEmpty { "/" }
                if (request.method == "GET" || request.method == "HEAD") {
                    val headOnly = request.method == "HEAD"
                    when (normalizedPath) {
                        "/", "/student", "/teacher" -> {
                            writeText(out, 200, "OK", "text/html; charset=utf-8", WebPortalAssets.PORTAL_HTML, HTML_CSP, headOnly)
                            return
                        }
                        "/favicon.ico" -> {
                            writeText(out, 204, "No Content", "text/plain", "", null, headOnly)
                            return
                        }
                    }
                }

                // 4) Laptop Admin/Teacher staff API (authenticated via salted PBKDF2 login + bearer token)
                if (request.path.startsWith("/api/staff/")) {
                    val staffRes = routeStaff(request)
                    when (staffRes) {
                        is RawResponse.Json -> writeJson(out, staffRes.code, staffRes.reason, staffRes.body)
                        is RawResponse.Csv -> writeCsv(out, staffRes.fileName, staffRes.content)
                    }
                    return
                }

                // 5) Enforce one-time session token on all student API routes
                val sessionToken = request.headers["x-nexus-token"].orEmpty()
                if (sessionToken.isBlank() || !PasswordHasher.constantTimeEquals(sessionToken, expectedSessionToken)) {
                    writeJson(out, 401, "Unauthorized", errorJson("Invalid or expired exam session token."))
                    return
                }

                // 6) Route student API strictly
                val response = routeStudent(request)
                writeJson(out, response.code, response.reason, response.body)
            } catch (_: Exception) {
                // Swallow broken pipe / client disconnect cleanly
            }
        }
    }

    private suspend fun routeStaff(req: ParsedRequest): RawResponse {
        if ("${req.method} ${req.path}" == "POST /api/staff/login") {
            val json = parseJsonBody(req.body)
                ?: return RawResponse.Json(400, "Bad Request", errorJson("Invalid JSON body."))
            val username = json.optString("username", "")
            val password = json.optString("password", "")
            return when (val res = repository.authenticateLocal(username, password)) {
                is AppResult.Error -> RawResponse.Json(401, "Unauthorized", errorJson(res.message))
                is AppResult.Success -> {
                    val user = res.value
                    if (user.role != UserRole.TEACHER) {
                        RawResponse.Json(
                            403,
                            "Forbidden",
                            errorJson(
                                if (user.role == UserRole.ADMIN) {
                                    "Admin login is disabled over Wi-Fi. Use the host phone directly."
                                } else {
                                    "Use the Student Login tab to join this test."
                                },
                            ),
                        )
                    } else {
                        val token = PasswordHasher.generateToken(24)
                        staffSessions[token] = StaffSession(user, System.currentTimeMillis() + STAFF_SESSION_TTL_MS)
                        RawResponse.Json(
                            200,
                            "OK",
                            JSONObject().apply {
                                put("ok", true)
                                put("authToken", token)
                                put("userId", user.id)
                                put("username", user.username)
                                put("displayName", user.displayName)
                                put("role", user.role.name)
                            },
                        )
                    }
                }
            }
        }

        val actor = authenticateStaff(req)
            ?: return RawResponse.Json(401, "Unauthorized", errorJson("Staff sign-in required."))

        return when ("${req.method} ${req.path}") {
            "GET /api/staff/overview" -> {
                val currentTestId = activeTestId
                if (currentTestId <= 0L) {
                    return RawResponse.Json(
                        200,
                        "OK",
                        JSONObject().apply {
                            put("ok", true)
                            put("standby", true)
                            put("testId", -1L)
                            put("testTitle", "Teacher Portal (No active test)")
                            put("status", "STANDBY")
                            put("durationMinutes", 0)
                            put("remainingSeconds", 0)
                            put("sessionToken", "")
                            put("hostIp", hostIp)
                            put("port", boundPort)
                            put("connectedCount", 0)
                            put("maxStudents", maxStudents)
                            put("participants", JSONArray())
                            put("violations", JSONArray())
                        },
                    )
                }
                val test = repository.getTestById(currentTestId)
                    ?: return RawResponse.Json(404, "Not Found", errorJson("Test session not found."))
                val (participants, violations) = repository.getResultsSnapshot(currentTestId)
                val pArray = JSONArray()
                participants.forEach { p ->
                    pArray.put(
                        JSONObject().apply {
                            put("studentUserId", p.studentUserId)
                            put("username", p.username)
                            put("displayName", p.displayName)
                            put("status", p.status.name)
                            put("answeredCount", p.answeredCount)
                            put("totalQuestions", p.totalQuestions)
                            if (p.score != null) put("score", p.score) else put("score", JSONObject.NULL)
                            if (p.submittedAt != null) put("submittedAt", p.submittedAt) else put("submittedAt", JSONObject.NULL)
                            put("violationCount", p.violationCount)
                        },
                    )
                }
                val vArray = JSONArray()
                violations.forEach { v ->
                    vArray.put(
                        JSONObject().apply {
                            put("id", v.id)
                            put("studentName", v.studentName)
                            put("reason", v.reason.label)
                            put("detail", v.detail)
                            put("timestamp", v.timestamp)
                        },
                    )
                }
                RawResponse.Json(
                    200,
                    "OK",
                    JSONObject().apply {
                        put("ok", true)
                        put("testId", test.id)
                        put("testTitle", test.title)
                        put("status", repository.computeEffectiveTestStatus(test).name)
                        put("durationMinutes", test.durationMinutes)
                        put("remainingSeconds", repository.computeRemainingSeconds(test))
                        put("sessionToken", expectedSessionToken)
                        put("hostIp", hostIp)
                        put("port", boundPort)
                        put("connectedCount", participants.size)
                        put("maxStudents", maxStudents)
                        put("participants", pArray)
                        put("violations", vArray)
                    },
                )
            }

            "GET /api/staff/tests" -> {
                val list = repository.observeTestsWithCounts().first()
                val folders = repository.observeStaffFolders().first()
                val currentTestId = activeTestId
                val arr = JSONArray()
                list.forEach { t ->
                    arr.put(
                        JSONObject().apply {
                            put("id", t.id)
                            put("title", t.title)
                            put("durationMinutes", t.durationMinutes)
                            put("status", t.status.name)
                            put("questionCount", t.questionCount)
                            put("isHosted", t.id == currentTestId)
                            put("createdByUserId", t.createdByUserId)
                            put("createdByName", t.createdByName)
                            put("createdByUsername", t.createdByUsername)
                            put("createdByRole", t.createdByRole)
                        },
                    )
                }
                RawResponse.Json(
                    200,
                    "OK",
                    JSONObject()
                        .put("ok", true)
                        .put("tests", arr)
                        .put("folders", encodeStaffFolders(folders)),
                )
            }

            "POST /api/staff/tests" -> {
                val json = parseJsonBody(req.body)
                    ?: return RawResponse.Json(400, "Bad Request", errorJson("Invalid JSON body."))
                val qArr = json.optJSONArray("questionIds")
                val questionIds = if (qArr != null) List(qArr.length()) { qArr.optLong(it, -1L) }.filter { it > 0L } else emptyList()
                when (
                    val res = repository.createTest(
                        actor = actor,
                        title = json.optString("title", ""),
                        durationMinutes = json.optInt("durationMinutes", 15),
                        questionIds = questionIds,
                    )
                ) {
                    is AppResult.Error -> RawResponse.Json(400, "Bad Request", errorJson(res.message))
                    is AppResult.Success -> RawResponse.Json(
                        200,
                        "OK",
                        JSONObject().apply {
                            put("ok", true)
                            put("id", res.value.id)
                            put("title", res.value.title)
                            put("durationMinutes", res.value.durationMinutes)
                            put("status", res.value.status)
                        },
                    )
                }
            }

            "POST /api/staff/host" -> {
                val json = parseJsonBody(req.body)
                    ?: return RawResponse.Json(400, "Bad Request", errorJson("Invalid JSON body."))
                val requestedTestId = json.optLong("testId", -1L)
                if (requestedTestId <= 0L) {
                    return RawResponse.Json(400, "Bad Request", errorJson("Select a valid test to host."))
                }
                when (val res = repository.openTestLobby(actor, requestedTestId)) {
                    is AppResult.Error -> RawResponse.Json(400, "Bad Request", errorJson(res.message))
                    is AppResult.Success -> {
                        val test = res.value
                        switchHostedTest(test.id, test.sessionToken)
                        onActiveTestChanged?.invoke(test)
                        RawResponse.Json(
                            200,
                            "OK",
                            JSONObject().apply {
                                put("ok", true)
                                put("testId", test.id)
                                put("testTitle", test.title)
                                put("status", test.status)
                                put("sessionToken", test.sessionToken)
                                put("hostIp", hostIp)
                                put("port", boundPort)
                                put("maxStudents", maxStudents)
                            },
                        )
                    }
                }
            }

            "POST /api/staff/start" -> {
                val currentTestId = activeTestId
                if (currentTestId <= 0L) {
                    RawResponse.Json(409, "Conflict", errorJson("No test is being hosted yet. Host a test first."))
                } else {
                    when (val res = repository.startTest(actor, currentTestId)) {
                        is AppResult.Error -> RawResponse.Json(400, "Bad Request", errorJson(res.message))
                        is AppResult.Success -> {
                            onActiveTestChanged?.invoke(res.value)
                            RawResponse.Json(200, "OK", JSONObject().put("ok", true).put("status", res.value.status))
                        }
                    }
                }
            }

            "POST /api/staff/end" -> {
                val currentTestId = activeTestId
                if (currentTestId <= 0L) {
                    RawResponse.Json(409, "Conflict", errorJson("No test is being hosted yet. Host a test first."))
                } else {
                    when (val res = repository.endTest(actor, currentTestId)) {
                        is AppResult.Error -> RawResponse.Json(400, "Bad Request", errorJson(res.message))
                        is AppResult.Success -> {
                            onActiveTestChanged?.invoke(res.value)
                            RawResponse.Json(200, "OK", JSONObject().put("ok", true).put("status", res.value.status))
                        }
                    }
                }
            }

            "GET /api/staff/questions" -> {
                val list = repository.observeQuestionsWithCreators().first()
                val folders = repository.observeStaffFolders().first()
                val arr = JSONArray()
                list.forEach { q ->
                    arr.put(
                        JSONObject().apply {
                            put("id", q.id)
                            put("prompt", q.prompt)
                            put("options", JSONArray(listOf(q.optionA, q.optionB, q.optionC, q.optionD)))
                            put("correctOptionIndex", q.correctOptionIndex)
                            put("createdByUserId", q.createdByUserId)
                            put("createdByName", q.createdByName)
                            put("createdByUsername", q.createdByUsername)
                            put("createdByRole", q.createdByRole)
                        },
                    )
                }
                RawResponse.Json(
                    200,
                    "OK",
                    JSONObject()
                        .put("ok", true)
                        .put("questions", arr)
                        .put("folders", encodeStaffFolders(folders)),
                )
            }

            "POST /api/staff/questions" -> {
                val json = parseJsonBody(req.body)
                    ?: return RawResponse.Json(400, "Bad Request", errorJson("Invalid JSON body."))
                val optsJson = json.optJSONArray("options")
                val opts = if (optsJson != null) List(optsJson.length()) { optsJson.optString(it, "") } else emptyList()
                when (
                    val res = repository.saveQuestion(
                        actor = actor,
                        prompt = json.optString("prompt", ""),
                        options = opts,
                        correctOptionIndex = json.optInt("correctOptionIndex", -1),
                    )
                ) {
                    is AppResult.Error -> RawResponse.Json(400, "Bad Request", errorJson(res.message))
                    is AppResult.Success -> RawResponse.Json(200, "OK", JSONObject().put("ok", true).put("id", res.value.id))
                }
            }

            "GET /api/staff/results.csv" -> {
                val currentTestId = activeTestId
                if (currentTestId <= 0L) {
                    return RawResponse.Json(409, "Conflict", errorJson("No test is being hosted yet. Host a test first."))
                }
                val test = repository.getTestById(currentTestId)
                val title = test?.title ?: "nexus_results"
                val (participants, violations) = repository.getResultsSnapshot(currentTestId)
                val csv = CsvExporter.buildResultsCsv(title, participants, violations)
                val safeName = title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "results" }
                RawResponse.Csv("${safeName}_results.csv", csv)
            }

            else -> RawResponse.Json(404, "Not Found", errorJson("Endpoint not found."))
        }
    }

    private suspend fun routeStudent(req: ParsedRequest): HttpResponse {
        val currentTestId = activeTestId
        if (currentTestId <= 0L) {
            return HttpResponse(409, "Conflict", errorJson("No test is being hosted yet. Wait for the host phone to launch a test."))
        }
        return when ("${req.method} ${req.path}") {
            "GET /api/ping" -> {
                val test = repository.getTestById(currentTestId)
                    ?: return HttpResponse(404, "Not Found", errorJson("Test session not found."))
                val effectiveStatus = repository.computeEffectiveTestStatus(test)
                val body = JSONObject().apply {
                    put("ok", true)
                    put("testId", test.id)
                    put("testTitle", test.title)
                    put("status", effectiveStatus.name)
                    put("durationMinutes", test.durationMinutes)
                    put("remainingSeconds", repository.computeRemainingSeconds(test))
                    put("connectedCount", repository.getConnectedCount(currentTestId))
                    put("maxStudents", maxStudents)
                }
                HttpResponse(200, "OK", body)
            }

            "POST /api/login" -> {
                val json = parseJsonBody(req.body)
                    ?: return HttpResponse(400, "Bad Request", errorJson("Invalid JSON body."))
                val username = json.optString("username", "")
                val password = json.optString("password", "")
                when (val result = repository.authenticateStudentForTest(currentTestId, username, password, maxStudents = maxStudents)) {
                    is AppResult.Error -> {
                        val code = if (result.message.startsWith("Session is full")) 429 else 401
                        val reason = if (code == 429) "Too Many Requests" else "Unauthorized"
                        HttpResponse(code, reason, errorJson(result.message))
                    }
                    is AppResult.Success -> {
                        val (user, bearer) = result.value
                        val body = JSONObject().apply {
                            put("ok", true)
                            put("authToken", bearer)
                            put("userId", user.id)
                            put("username", user.username)
                            put("displayName", user.displayName)
                        }
                        HttpResponse(200, "OK", body)
                    }
                }
            }

            "GET /api/state" -> {
                val participant = authenticateBearer(req)
                    ?: return HttpResponse(401, "Unauthorized", errorJson("Student sign-in required."))
                when (val result = repository.getStudentExamState(activeTestId, participant.studentUserId)) {
                    is AppResult.Error -> HttpResponse(400, "Bad Request", errorJson(result.message))
                    is AppResult.Success -> HttpResponse(200, "OK", encodeExamState(result.value))
                }
            }

            "POST /api/answer" -> {
                val participant = authenticateBearer(req)
                    ?: return HttpResponse(401, "Unauthorized", errorJson("Student sign-in required."))
                val json = parseJsonBody(req.body)
                    ?: return HttpResponse(400, "Bad Request", errorJson("Invalid JSON body."))
                val questionId = json.optLong("questionId", -1L)
                val selectedOption = json.optInt("selectedOptionIndex", -1)
                when (val result = repository.saveStudentAnswer(activeTestId, participant.studentUserId, questionId, selectedOption)) {
                    is AppResult.Error -> HttpResponse(409, "Conflict", errorJson(result.message))
                    is AppResult.Success -> HttpResponse(
                        200,
                        "OK",
                        JSONObject().apply {
                            put("ok", true)
                            put("savedAt", System.currentTimeMillis())
                        },
                    )
                }
            }

            "POST /api/submit" -> {
                val participant = authenticateBearer(req)
                    ?: return HttpResponse(401, "Unauthorized", errorJson("Student sign-in required."))
                val json = parseJsonBody(req.body)
                val autoSubmitted = json?.optBoolean("autoSubmitted", false) ?: false
                when (val result = repository.submitStudentTest(activeTestId, participant.studentUserId, autoSubmitted)) {
                    is AppResult.Error -> HttpResponse(400, "Bad Request", errorJson(result.message))
                    is AppResult.Success -> HttpResponse(200, "OK", encodeExamState(result.value))
                }
            }

            "POST /api/violation" -> {
                val participant = authenticateBearer(req)
                    ?: return HttpResponse(401, "Unauthorized", errorJson("Student sign-in required."))
                val json = parseJsonBody(req.body)
                val reason = ViolationReason.fromName(json?.optString("reason", "APP_BACKGROUNDED"))
                val detail = json?.optString("detail", "") ?: ""
                when (
                    val result = repository.recordViolationAndAutoSubmit(
                        testId = activeTestId,
                        studentUserId = participant.studentUserId,
                        reason = reason,
                        detail = detail,
                    )
                ) {
                    is AppResult.Error -> HttpResponse(400, "Bad Request", errorJson(result.message))
                    is AppResult.Success -> HttpResponse(200, "OK", encodeExamState(result.value))
                }
            }

            else -> HttpResponse(404, "Not Found", errorJson("Endpoint not found."))
        }
    }

    private fun authenticateStaff(req: ParsedRequest): HostAuthUser? {
        val token = req.headers["authorization"]
            ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
            ?.substring(7)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        val session = staffSessions[token] ?: return null
        if (System.currentTimeMillis() > session.expiresAtMs) {
            staffSessions.remove(token)
            return null
        }
        return session.user
    }

    private suspend fun authenticateBearer(req: ParsedRequest) =
        req.headers["authorization"]
            ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
            ?.substring(7)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { repository.resolveStudentByBearer(activeTestId, it) }

    private fun encodeExamState(state: StudentExamState): JSONObject {
        val questionsArray = JSONArray()
        for (q in state.questions) {
            questionsArray.put(
                JSONObject().apply {
                    put("id", q.id)
                    put("prompt", q.prompt)
                    put("options", JSONArray(q.options))
                    // NEVER send correctOptionIndex to students
                },
            )
        }
        val answersObj = JSONObject()
        state.savedAnswers.forEach { (qId, opt) ->
            answersObj.put(qId.toString(), opt)
        }
        return JSONObject().apply {
            put("ok", true)
            put("testId", state.testId)
            put("testTitle", state.testTitle)
            put("status", state.status.name)
            put("durationMinutes", state.durationMinutes)
            put("remainingSeconds", state.remainingSeconds)
            put("totalQuestions", state.totalQuestions)
            put("participantStatus", state.participantStatus.name)
            put("questions", questionsArray)
            put("savedAnswers", answersObj)
            if (state.score != null) put("score", state.score)
            if (state.submittedAt != null) put("submittedAt", state.submittedAt)
            put("violationCount", state.violationCount)
        }
    }

    private fun encodeStaffFolders(folders: List<com.example.data.model.StaffFolderInfo>): JSONArray {
        val arr = JSONArray()
        folders.forEach { f ->
            arr.put(
                JSONObject().apply {
                    put("userId", f.userId)
                    put("displayName", f.displayName)
                    put("username", f.username)
                    put("role", f.role)
                },
            )
        }
        return arr
    }

    private fun errorJson(message: String): JSONObject =
        JSONObject().apply {
            put("ok", false)
            put("error", message)
        }

    private fun parseJsonBody(body: String): JSONObject? {
        if (body.isBlank()) return null
        return try {
            JSONObject(body)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseHttpRequest(input: BufferedInputStream): ParsedRequest? {
        val requestLine = readAsciiLine(input) ?: return null
        val parts = requestLine.trim().split(" ")
        if (parts.size < 2) return null
        val method = parts[0].uppercase()
        val rawPath = parts[1].substringBefore("?")
        if (method !in ALLOWED_METHODS) return null

        val headers = mutableMapOf<String, String>()
        var headerCount = 0
        while (true) {
            val line = readAsciiLine(input) ?: return null
            if (line.isEmpty()) break
            headerCount++
            if (headerCount > MAX_HEADER_COUNT) return null
            val colon = line.indexOf(':')
            if (colon > 0) {
                val key = line.substring(0, colon).trim().lowercase()
                val value = line.substring(colon + 1).trim()
                headers[key] = value
            }
        }

        val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
        if (contentLength < 0 || contentLength > MAX_BODY_BYTES) return null

        val bodyBytes = ByteArray(contentLength)
        var offset = 0
        while (offset < contentLength) {
            val read = input.read(bodyBytes, offset, contentLength - offset)
            if (read <= 0) break
            offset += read
        }
        return ParsedRequest(
            method = method,
            path = rawPath,
            headers = headers,
            body = String(bodyBytes, 0, offset, Charsets.UTF_8),
        )
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream()
        var prev = -1
        while (out.size() < MAX_LINE_BYTES) {
            val b = input.read()
            if (b == -1) return if (out.size() == 0) null else out.toString("UTF-8")
            if (b == '\n'.code) {
                val raw = out.toByteArray()
                val end = if (prev == '\r'.code && raw.isNotEmpty()) raw.size - 1 else raw.size
                return String(raw, 0, end, Charsets.UTF_8)
            }
            out.write(b)
            prev = b
        }
        return null
    }

    private fun writeJson(out: OutputStream, statusCode: Int, reason: String, json: JSONObject) {
        writeText(out, statusCode, reason, "application/json; charset=utf-8", json.toString(), null)
    }

    private fun writeCsv(out: OutputStream, fileName: String, content: String) {
        val bodyBytes = content.toByteArray(Charsets.UTF_8)
        val safeFile = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val headers = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: text/csv; charset=utf-8\r\n")
            append("Content-Disposition: attachment; filename=\"$safeFile\"\r\n")
            append("Content-Length: ${bodyBytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.US_ASCII)
        out.write(headers)
        out.write(bodyBytes)
        out.flush()
    }

    private fun writeText(
        out: OutputStream,
        statusCode: Int,
        reason: String,
        contentType: String,
        text: String,
        csp: String?,
        headOnly: Boolean = false,
    ) {
        val bodyBytes = text.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 $statusCode $reason\r\n")
            if (contentType.isNotEmpty()) {
                append("Content-Type: $contentType\r\n")
            }
            append("Content-Length: ${bodyBytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Referrer-Policy: no-referrer\r\n")
            if (csp != null) {
                append("Content-Security-Policy: $csp\r\n")
            }
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.US_ASCII)
        out.write(headers)
        if (!headOnly && bodyBytes.isNotEmpty()) out.write(bodyBytes)
        out.flush()
    }

    private data class StaffSession(
        val user: HostAuthUser,
        val expiresAtMs: Long,
    )

    private data class ParsedRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: String,
    )

    private data class HttpResponse(
        val code: Int,
        val reason: String,
        val body: JSONObject,
    )

    private sealed interface RawResponse {
        data class Json(val code: Int, val reason: String, val body: JSONObject) : RawResponse
        data class Csv(val fileName: String, val content: String) : RawResponse
    }

    companion object {
        const val DEFAULT_PORT = 8765
        private const val SOCKET_BACKLOG = 128
        private const val MAX_CONCURRENT_REQUESTS = 64
        private const val READ_TIMEOUT_MS = 8_000
        private const val MAX_BODY_BYTES = 64 * 1024
        private const val MAX_LINE_BYTES = 4 * 1024
        private const val MAX_HEADER_COUNT = 64
        private const val STAFF_SESSION_TTL_MS = 12 * 60 * 60 * 1000L
        private const val HTML_CSP =
            "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; img-src 'self' data:; form-action 'self'; frame-ancestors 'none'"
        private val ALLOWED_METHODS = setOf("GET", "POST", "HEAD")
    }
}
