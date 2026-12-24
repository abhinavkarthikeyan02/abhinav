package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.NexusApplication
import com.example.data.export.CsvExporter
import com.example.data.local.QuestionEntity
import com.example.data.local.TestSessionEntity
import com.example.data.local.UserEntity
import com.example.data.model.AppResult
import com.example.data.model.HostAuthUser
import com.example.data.model.HostParticipantDetail
import com.example.data.model.HostingMode
import com.example.data.model.NexusQrPayload
import com.example.data.model.QuestionWithCreator
import com.example.data.model.StaffFolderInfo
import com.example.data.model.TestStatus
import com.example.data.model.TestWithCount
import com.example.data.model.UserRole
import com.example.data.model.ViolationLogItem
import com.example.data.repository.NexusRepository
import com.example.network.HotspotInfo
import com.example.network.HotspotServerService
import com.example.network.HotspotState
import com.example.network.LanHostDiscovery
import com.example.network.NetworkUtils
import com.example.network.NexusEmbeddedServer
import com.example.network.QrCodec
import com.example.network.RemoteQuestionItem
import com.example.network.RemoteTeacherClient
import com.example.network.RemoteTeacherOverview
import com.example.network.RemoteTeacherSession
import com.example.network.RemoteTestItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HostingUiState(
    val activeTest: TestSessionEntity? = null,
    val mode: HostingMode = HostingMode.ROUTER,
    val maxStudents: Int = NexusQrPayload.DEFAULT_MAX_STUDENTS,
    val hotspotInfo: HotspotInfo? = null,
    val qrPayload: NexusQrPayload? = null,
    val qrBitmap: Bitmap? = null,
    val qrRawString: String = "",
    val serverRunning: Boolean = false,
    val isStarting: Boolean = false,
    val remainingSeconds: Long = 0L,
    val participants: List<HostParticipantDetail> = emptyList(),
    val violations: List<ViolationLogItem> = emptyList(),
    val latestAlert: ViolationLogItem? = null,
    val error: String? = null,
)

data class RemoteTeacherUiState(
    val session: RemoteTeacherSession? = null,
    val overview: RemoteTeacherOverview? = null,
    val tests: List<RemoteTestItem> = emptyList(),
    val questions: List<RemoteQuestionItem> = emptyList(),
    val staffFolders: List<StaffFolderInfo> = emptyList(),
    val qrBitmap: Bitmap? = null,
    val qrRawString: String = "",
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
)

data class HostUiState(
    val initialized: Boolean = false,
    val hasAdmin: Boolean = false,
    val currentUser: HostAuthUser? = null,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val selectedResultsTestId: Long? = null,
    val resultsParticipants: List<HostParticipantDetail> = emptyList(),
    val resultsViolations: List<ViolationLogItem> = emptyList(),
    val hosting: HostingUiState = HostingUiState(),
    val remoteTeacher: RemoteTeacherUiState = RemoteTeacherUiState(),
)

class NexusHostViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as NexusApplication
    private val repository = app.repository
    private val hotspotManager = app.hotspotManager

    private val _uiState = MutableStateFlow(HostUiState())
    val uiState: StateFlow<HostUiState> = _uiState.asStateFlow()

    val users: StateFlow<List<UserEntity>> = repository.observeUsers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val staffFolders: StateFlow<List<StaffFolderInfo>> = repository.observeStaffFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val questions: StateFlow<List<QuestionEntity>> = repository.observeQuestions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val questionsWithCreators: StateFlow<List<QuestionWithCreator>> = repository.observeQuestionsWithCreators()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tests: StateFlow<List<TestWithCount>> = repository.observeTestsWithCounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val hotspotState: StateFlow<HotspotState> = hotspotManager.state

    private var embeddedServer: NexusEmbeddedServer? = null
    private var participantWatchJob: Job? = null
    private var violationWatchJob: Job? = null
    private var resultsWatchJob: Job? = null
    private var countdownJob: Job? = null
    private var testWatchJob: Job? = null
    private var remoteTeacherClient: RemoteTeacherClient? = null
    private var remotePollJob: Job? = null

    init {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                applyConfiguredAdminPresetIfNeeded()
            }
            val hasAdmin = repository.hasAdminAccount()
            _uiState.update { it.copy(initialized = true, hasAdmin = hasAdmin) }
        }
        viewModelScope.launch {
            repository.hasAdminAccountFlow.collect { exists ->
                _uiState.update { it.copy(hasAdmin = exists) }
            }
        }
        viewModelScope.launch {
            repository.violationAlerts.collect { alert ->
                val hostingTestId = _uiState.value.hosting.activeTest?.id
                if (hostingTestId == null || alert.testId == hostingTestId) {
                    _uiState.update {
                        it.copy(hosting = it.hosting.copy(latestAlert = alert))
                    }
                    vibrateAlert()
                }
            }
        }
    }

    private suspend fun applyConfiguredAdminPresetIfNeeded() {
        val prefs = app.getSharedPreferences("nexus_admin_preset", Context.MODE_PRIVATE)
        val appliedVersion = prefs.getInt("applied_preset_version", 0)
        if (appliedVersion < NexusRepository.CONFIGURED_ADMIN_PRESET_VERSION) {
            repository.ensureConfiguredAdmin()
            prefs.edit()
                .putInt("applied_preset_version", NexusRepository.CONFIGURED_ADMIN_PRESET_VERSION)
                .apply()
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
    }

    fun dismissHostingError() {
        _uiState.update { it.copy(hosting = it.hosting.copy(error = null)) }
    }

    fun dismissViolationAlert() {
        _uiState.update { it.copy(hosting = it.hosting.copy(latestAlert = null)) }
    }

    // --- Stage 1: Auth ---

    fun setupInitialAdmin(
        username: String,
        displayName: String,
        password: String,
        confirmPassword: String,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            when (val res = repository.setupInitialAdmin(username, displayName, password, confirmPassword)) {
                is AppResult.Error -> _uiState.update {
                    it.copy(isBusy = false, errorMessage = res.message)
                }
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isBusy = false,
                        hasAdmin = true,
                        currentUser = res.value,
                        statusMessage = "Admin account created. Welcome to Nexus.",
                    )
                }
            }
        }
    }

    fun loginLocal(username: String, password: String, manualHostIp: String = "") {
        val cleanUser = username.trim()
        val cleanManual = manualHostIp.trim()
        if (cleanUser.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Enter both username and password.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }

            // 1) If user explicitly typed a Host IP, connect straight to that Host phone first
            if (cleanManual.isNotBlank()) {
                val (host, port) = parseHostAndPort(cleanManual)
                val remoteErr = tryRemoteTeacherLogin(host, port, cleanUser, password)
                if (remoteErr == null) return@launch
                // Fall back to local auth only if it wasn't a clear auth rejection
                if (remoteErr.httpCode == 401 || remoteErr.httpCode == 403) {
                    _uiState.update { it.copy(isBusy = false, errorMessage = remoteErr.message) }
                    return@launch
                }
                _uiState.update { it.copy(isBusy = false, errorMessage = remoteErr.message) }
                return@launch
            }

            // 2) Try local Room DB first (Admin and accounts stored on this phone)
            when (val res = repository.authenticateLocal(cleanUser, password)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(isBusy = false, currentUser = res.value, statusMessage = null)
                    }
                    return@launch
                }
                is AppResult.Error -> {
                    val localErr = res.message
                    // 3) Not found on this phone — auto-discover Host phone on the same Wi-Fi!
                    val hosts = LanHostDiscovery.discoverHosts(timeoutMs = 1_100)
                    if (hosts.isEmpty()) {
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                errorMessage = if (localErr == "Invalid username or password.") {
                                    "Invalid username or password (no Host phone found on this Wi-Fi)."
                                } else {
                                    localErr
                                },
                            )
                        }
                        return@launch
                    }

                    var bestError: String = localErr
                    for (candidate in hosts) {
                        val remoteErr = tryRemoteTeacherLogin(candidate.hostIp, candidate.port, cleanUser, password)
                        if (remoteErr == null) return@launch
                        if (remoteErr.httpCode == 403 || remoteErr.httpCode == 401) {
                            bestError = remoteErr.message
                        }
                    }
                    _uiState.update { it.copy(isBusy = false, errorMessage = bestError) }
                }
            }
        }
    }

    private data class RemoteLoginError(val httpCode: Int, val message: String)

    private suspend fun tryRemoteTeacherLogin(
        hostIp: String,
        port: Int,
        username: String,
        password: String,
    ): RemoteLoginError? {
        val client = RemoteTeacherClient(
            hostIp = hostIp,
            port = port,
            networkProvider = { LanHostDiscovery.findWifiNetwork(app) },
        )
        val (code, res) = client.loginWithCode(username, password)
        return when (res) {
            is AppResult.Error -> RemoteLoginError(code, res.message)
            is AppResult.Success -> {
                remoteTeacherClient = client
                val session = res.value
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = null,
                        statusMessage = null,
                        remoteTeacher = RemoteTeacherUiState(session = session),
                    )
                }
                startRemoteTeacherPolling(session)
                null
            }
        }
    }

    private fun startRemoteTeacherPolling(session: RemoteTeacherSession) {
        remotePollJob?.cancel()
        remotePollJob = viewModelScope.launch {
            loadRemoteQuestions()
            loadRemoteTests()
            while (true) {
                refreshRemoteTeacherOverview()
                delay(2_500L)
            }
        }
    }

    fun refreshRemoteTeacherOverview() {
        val client = remoteTeacherClient ?: return
        val token = _uiState.value.remoteTeacher.session?.authToken ?: return
        viewModelScope.launch {
            when (val res = client.fetchOverview(token)) {
                is AppResult.Error -> _uiState.update {
                    it.copy(remoteTeacher = it.remoteTeacher.copy(errorMessage = res.message))
                }
                is AppResult.Success -> {
                    val ov = res.value
                    val currentRaw = _uiState.value.remoteTeacher.qrRawString
                    val newRaw = if (!ov.standby && ov.sessionToken.isNotBlank()) {
                        QrCodec.encodePayload(
                            NexusQrPayload(
                                ssid = "",
                                password = "",
                                host = ov.hostIp,
                                port = ov.port,
                                token = ov.sessionToken,
                                testTitle = ov.testTitle,
                                mode = HostingMode.ROUTER,
                                maxStudents = ov.maxStudents,
                            ),
                        )
                    } else {
                        ""
                    }
                    val bmp = if (newRaw.isNotBlank() && newRaw != currentRaw) {
                        withContext(Dispatchers.Default) { QrCodec.generateQrBitmap(newRaw, 560) }
                    } else if (newRaw.isBlank()) {
                        null
                    } else {
                        _uiState.value.remoteTeacher.qrBitmap
                    }
                    _uiState.update {
                        it.copy(
                            remoteTeacher = it.remoteTeacher.copy(
                                overview = ov,
                                qrRawString = newRaw,
                                qrBitmap = bmp,
                                errorMessage = null,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun loadRemoteTests() {
        val client = remoteTeacherClient ?: return
        val token = _uiState.value.remoteTeacher.session?.authToken ?: return
        viewModelScope.launch {
            when (val res = client.fetchTestsWithFolders(token)) {
                is AppResult.Error -> _uiState.update {
                    it.copy(remoteTeacher = it.remoteTeacher.copy(errorMessage = res.message))
                }
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        remoteTeacher = it.remoteTeacher.copy(
                            tests = res.value.first,
                            staffFolders = if (res.value.second.isNotEmpty()) res.value.second else it.remoteTeacher.staffFolders,
                            errorMessage = null,
                        ),
                    )
                }
            }
        }
    }

    fun createRemoteTest(
        title: String,
        durationMinutes: Int,
        questionIds: List<Long>,
        onSuccess: () -> Unit = {},
    ) {
        val client = remoteTeacherClient ?: return
        val token = _uiState.value.remoteTeacher.session?.authToken ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(remoteTeacher = it.remoteTeacher.copy(isRefreshing = true, errorMessage = null)) }
            when (val res = client.createTest(token, title, durationMinutes, questionIds)) {
                is AppResult.Error -> _uiState.update {
                    it.copy(remoteTeacher = it.remoteTeacher.copy(isRefreshing = false, errorMessage = res.message))
                }
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(remoteTeacher = it.remoteTeacher.copy(isRefreshing = false, errorMessage = null, statusMessage = "Test created on host phone."))
                    }
                    loadRemoteTests()
                    onSuccess()
                }
            }
        }
    }

    fun hostRemoteTest(testId: Long, onSuccess: () -> Unit = {}) {
        val client = remoteTeacherClient ?: return
        val token = _uiState.value.remoteTeacher.session?.authToken ?: return
        viewModelScope.launch {
            when (val res = client.hostTest(token, testId)) {
                is AppResult.Error -> _uiState.update {
                    it.copy(remoteTeacher = it.remoteTeacher.copy(errorMessage = res.message))
                }
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(remoteTeacher = it.remoteTeacher.copy(errorMessage = null, statusMessage = "Test lobby opened! Students can scan QR now."))
                    }
                    loadRemoteTests()
                    refreshRemoteTeacherOverview()
                    onSuccess()
                }
            }
        }
    }

    fun loadRemoteQuestions() {
        val client = remoteTeacherClient ?: return
        val token = _uiState.value.remoteTeacher.session?.authToken ?: return
        viewModelScope.launch {
            when (val res = client.fetchQuestionsWithFolders(token)) {
                is AppResult.Error -> _uiState.update {
                    it.copy(remoteTeacher = it.remoteTeacher.copy(errorMessage = res.message))
                }
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        remoteTeacher = it.remoteTeacher.copy(
                            questions = res.value.first,
                            staffFolders = if (res.value.second.isNotEmpty()) res.value.second else it.remoteTeacher.staffFolders,
                            errorMessage = null,
                        ),
                    )
                }
            }
        }
    }

    fun addRemoteQuestion(
        prompt: String,
        options: List<String>,
        correctOptionIndex: Int,
        onSuccess: () -> Unit = {},
    ) {
        val client = remoteTeacherClient ?: return
        val token = _uiState.value.remoteTeacher.session?.authToken ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(remoteTeacher = it.remoteTeacher.copy(isRefreshing = true, errorMessage = null)) }
            when (val res = client.addQuestion(token, prompt, options, correctOptionIndex)) {
                is AppResult.Error -> _uiState.update {
                    it.copy(remoteTeacher = it.remoteTeacher.copy(isRefreshing = false, errorMessage = res.message))
                }
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(remoteTeacher = it.remoteTeacher.copy(isRefreshing = false, errorMessage = null, statusMessage = "Question saved to host phone."))
                    }
                    loadRemoteQuestions()
                    onSuccess()
                }
            }
        }
    }

    fun startRemoteTest() {
        val client = remoteTeacherClient ?: return
        val token = _uiState.value.remoteTeacher.session?.authToken ?: return
        viewModelScope.launch {
            when (val res = client.startTest(token)) {
                is AppResult.Error -> _uiState.update {
                    it.copy(remoteTeacher = it.remoteTeacher.copy(errorMessage = res.message))
                }
                is AppResult.Success -> refreshRemoteTeacherOverview()
            }
        }
    }

    fun endRemoteTest() {
        val client = remoteTeacherClient ?: return
        val token = _uiState.value.remoteTeacher.session?.authToken ?: return
        viewModelScope.launch {
            when (val res = client.endTest(token)) {
                is AppResult.Error -> _uiState.update {
                    it.copy(remoteTeacher = it.remoteTeacher.copy(errorMessage = res.message))
                }
                is AppResult.Success -> refreshRemoteTeacherOverview()
            }
        }
    }

    suspend fun downloadRemoteCsv(): AppResult<Pair<String, String>> {
        val client = remoteTeacherClient ?: return AppResult.Error("Not connected to a Host phone.")
        val token = _uiState.value.remoteTeacher.session?.authToken
            ?: return AppResult.Error("Session expired. Sign in again.")
        return client.downloadResultsCsv(token)
    }

    fun clearRemoteTeacherMessages() {
        _uiState.update {
            it.copy(remoteTeacher = it.remoteTeacher.copy(errorMessage = null, statusMessage = null))
        }
    }

    fun logoutRemoteTeacher() {
        remotePollJob?.cancel()
        remotePollJob = null
        remoteTeacherClient = null
        _uiState.update {
            it.copy(
                remoteTeacher = RemoteTeacherUiState(),
                errorMessage = null,
                statusMessage = null,
            )
        }
    }

    private fun parseHostAndPort(raw: String): Pair<String, Int> {
        val cleaned = raw.trim().removePrefix("http://").removePrefix("https://").substringBefore("/")
        val colon = cleaned.lastIndexOf(':')
        return if (colon > 0) {
            val ip = cleaned.substring(0, colon)
            val port = cleaned.substring(colon + 1).toIntOrNull() ?: NexusEmbeddedServer.DEFAULT_PORT
            ip to port
        } else {
            cleaned to NexusEmbeddedServer.DEFAULT_PORT
        }
    }

    fun logout() {
        logoutRemoteTeacher()
        stopHosting()
        _uiState.update {
            it.copy(
                currentUser = null,
                errorMessage = null,
                statusMessage = null,
                selectedResultsTestId = null,
            )
        }
    }

    fun createUser(
        username: String,
        displayName: String,
        role: UserRole,
        password: String,
        onSuccess: () -> Unit = {},
    ) {
        val actor = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            when (val res = repository.createUserAccount(actor, username, displayName, role, password)) {
                is AppResult.Error -> _uiState.update { it.copy(errorMessage = res.message) }
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            errorMessage = null,
                            statusMessage = "Created ${role.name.lowercase()} account '${res.value.username}'.",
                        )
                    }
                    onSuccess()
                }
            }
        }
    }

    fun resetPassword(userId: Long, newPassword: String, onSuccess: () -> Unit = {}) {
        val actor = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            when (val res = repository.resetUserPassword(actor, userId, newPassword)) {
                is AppResult.Error -> _uiState.update { it.copy(errorMessage = res.message) }
                is AppResult.Success -> {
                    _uiState.update { it.copy(errorMessage = null, statusMessage = "Password updated.") }
                    onSuccess()
                }
            }
        }
    }

    fun toggleUserActive(userId: Long, active: Boolean) {
        val actor = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            when (val res = repository.setUserActive(actor, userId, active)) {
                is AppResult.Error -> _uiState.update { it.copy(errorMessage = res.message) }
                is AppResult.Success -> Unit
            }
        }
    }

    fun deleteUser(userId: Long) {
        val actor = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            when (val res = repository.deleteUser(actor, userId)) {
                is AppResult.Error -> _uiState.update { it.copy(errorMessage = res.message) }
                is AppResult.Success -> _uiState.update { it.copy(statusMessage = "Account removed.") }
            }
        }
    }

    // --- Stage 3: Questions & Tests ---

    fun saveQuestion(
        id: Long = 0,
        prompt: String,
        options: List<String>,
        correctOptionIndex: Int,
        onSuccess: () -> Unit = {},
    ) {
        val actor = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            when (val res = repository.saveQuestion(actor, id, prompt, options, correctOptionIndex)) {
                is AppResult.Error -> _uiState.update { it.copy(errorMessage = res.message) }
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            errorMessage = null,
                            statusMessage = if (id == 0L) "Question added." else "Question updated.",
                        )
                    }
                    onSuccess()
                }
            }
        }
    }

    fun deleteQuestion(questionId: Long) {
        val actor = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            when (val res = repository.deleteQuestion(actor, questionId)) {
                is AppResult.Error -> _uiState.update { it.copy(errorMessage = res.message) }
                is AppResult.Success -> _uiState.update { it.copy(statusMessage = "Question deleted.") }
            }
        }
    }

    fun createTest(
        title: String,
        durationMinutes: Int,
        questionIds: List<Long>,
        onSuccess: (Long) -> Unit = {},
    ) {
        val actor = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            when (val res = repository.createTest(actor, title, durationMinutes, questionIds)) {
                is AppResult.Error -> _uiState.update { it.copy(errorMessage = res.message) }
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(errorMessage = null, statusMessage = "Test '${res.value.title}' created.")
                    }
                    onSuccess(res.value.id)
                }
            }
        }
    }

    fun deleteTest(testId: Long) {
        val actor = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            if (_uiState.value.hosting.activeTest?.id == testId) {
                stopHosting()
            }
            when (val res = repository.deleteTest(actor, testId)) {
                is AppResult.Error -> _uiState.update { it.copy(errorMessage = res.message) }
                is AppResult.Success -> _uiState.update { it.copy(statusMessage = "Test deleted.") }
            }
        }
    }

    // --- Stage 2: Hotspot + Embedded Server + QR ---

    fun hostPortalOnly(
        mode: HostingMode = HostingMode.ROUTER,
        routerSsid: String = "",
        routerPassword: String = "",
        maxStudents: Int = NexusQrPayload.DEFAULT_MAX_STUDENTS,
    ) {
        if (_uiState.value.currentUser == null || _uiState.value.hosting.isStarting) return
        val safeMax = maxStudents.coerceIn(1, 200)

        viewModelScope.launch {
            _uiState.update {
                it.copy(hosting = it.hosting.copy(isStarting = true, mode = mode, maxStudents = safeMax, error = null))
            }

            val info: HotspotInfo = if (mode == HostingMode.ROUTER) {
                val wifiInfo = NetworkUtils.findActiveWifiIp()
                if (wifiInfo == null) {
                    _uiState.update {
                        it.copy(
                            hosting = it.hosting.copy(
                                isStarting = false,
                                error = "Connect this host phone to your Wi-Fi router first (internet can stay unplugged).",
                            ),
                        )
                    }
                    return@launch
                }
                HotspotInfo(
                    ssid = routerSsid.trim(),
                    password = routerPassword,
                    hostIp = wifiInfo.ipAddress,
                    subnetPrefixLength = wifiInfo.prefixLength,
                    interfaceName = wifiInfo.interfaceName,
                )
            } else {
                val hotspotResult = hotspotManager.startHotspot()
                if (hotspotResult.isFailure) {
                    _uiState.update {
                        it.copy(
                            hosting = it.hosting.copy(
                                isStarting = false,
                                error = hotspotResult.exceptionOrNull()?.message
                                    ?: "Failed to start local hotspot.",
                            ),
                        )
                    }
                    return@launch
                }
                hotspotResult.getOrThrow()
            }

            embeddedServer?.stop()
            val server = NexusEmbeddedServer(
                repository = repository,
                testId = -1L,
                expectedSessionToken = com.example.security.PasswordHasher.generateShortSessionToken(),
                hostIp = info.hostIp,
                subnetPrefixLength = info.subnetPrefixLength,
                port = NexusEmbeddedServer.DEFAULT_PORT,
                maxStudents = safeMax,
                onActiveTestChanged = { updated -> syncHostFromRemoteTest(updated) },
            )
            try {
                withContext(Dispatchers.IO) { server.start() }
            } catch (e: Exception) {
                if (mode == HostingMode.HOTSPOT) hotspotManager.stopHotspot()
                _uiState.update {
                    it.copy(
                        hosting = it.hosting.copy(
                            isStarting = false,
                            error = "Could not start Wi-Fi portal server: ${e.message ?: "port unavailable"}",
                        ),
                    )
                }
                return@launch
            }
            embeddedServer = server
            try {
                HotspotServerService.start(app, "Teacher Wi-Fi Portal")
            } catch (_: Exception) {
            }

            _uiState.update {
                it.copy(
                    hosting = HostingUiState(
                        activeTest = null,
                        mode = mode,
                        maxStudents = safeMax,
                        hotspotInfo = info,
                        serverRunning = true,
                        isStarting = false,
                    ),
                )
            }
        }
    }

    fun hostTest(
        testId: Long,
        mode: HostingMode = HostingMode.ROUTER,
        routerSsid: String = "",
        routerPassword: String = "",
        maxStudents: Int = NexusQrPayload.DEFAULT_MAX_STUDENTS,
    ) {
        val actor = _uiState.value.currentUser ?: return
        if (_uiState.value.hosting.isStarting) return
        val safeMax = maxStudents.coerceIn(1, 200)

        viewModelScope.launch {
            _uiState.update {
                it.copy(hosting = it.hosting.copy(isStarting = true, mode = mode, maxStudents = safeMax, error = null))
            }

            // Open lobby with fresh one-time session token
            val lobbyRes = repository.openTestLobby(actor, testId)
            if (lobbyRes is AppResult.Error) {
                _uiState.update {
                    it.copy(hosting = it.hosting.copy(isStarting = false, error = lobbyRes.message))
                }
                return@launch
            }
            val test = (lobbyRes as AppResult.Success).value

            val info: HotspotInfo = if (mode == HostingMode.ROUTER) {
                val wifiInfo = NetworkUtils.findActiveWifiIp()
                if (wifiInfo == null) {
                    _uiState.update {
                        it.copy(
                            hosting = it.hosting.copy(
                                isStarting = false,
                                error = "Connect this host phone to your offline classroom Wi-Fi router first (internet can stay unplugged).",
                            ),
                        )
                    }
                    return@launch
                }
                HotspotInfo(
                    ssid = routerSsid.trim(),
                    password = routerPassword,
                    hostIp = wifiInfo.ipAddress,
                    subnetPrefixLength = wifiInfo.prefixLength,
                    interfaceName = wifiInfo.interfaceName,
                )
            } else {
                // Start Android LocalOnlyHotspot (limited by phone hardware ~8-10 devices)
                val hotspotResult = hotspotManager.startHotspot()
                if (hotspotResult.isFailure) {
                    _uiState.update {
                        it.copy(
                            hosting = it.hosting.copy(
                                isStarting = false,
                                error = hotspotResult.exceptionOrNull()?.message
                                    ?: "Failed to start local hotspot.",
                            ),
                        )
                    }
                    return@launch
                }
                hotspotResult.getOrThrow()
            }

            // Start embedded server bound to host subnet + session token + maxStudents cap
            embeddedServer?.stop()
            val server = NexusEmbeddedServer(
                repository = repository,
                testId = test.id,
                expectedSessionToken = test.sessionToken,
                hostIp = info.hostIp,
                subnetPrefixLength = info.subnetPrefixLength,
                port = NexusEmbeddedServer.DEFAULT_PORT,
                maxStudents = safeMax,
                onActiveTestChanged = { updated -> syncHostFromRemoteTest(updated) },
            )
            try {
                withContext(Dispatchers.IO) { server.start() }
            } catch (e: Exception) {
                if (mode == HostingMode.HOTSPOT) hotspotManager.stopHotspot()
                _uiState.update {
                    it.copy(
                        hosting = it.hosting.copy(
                            isStarting = false,
                            error = "Could not start embedded exam server: ${e.message ?: "port unavailable"}",
                        ),
                    )
                }
                return@launch
            }
            embeddedServer = server

            // Keep alive via foreground service
            try {
                HotspotServerService.start(app, test.title)
            } catch (_: Exception) {
                // Non-fatal if notification/service restriction triggers on unusual OEMs
            }

            val payload = NexusQrPayload(
                ssid = info.ssid,
                password = info.password,
                host = info.hostIp,
                port = server.boundPort,
                token = test.sessionToken,
                testTitle = test.title,
                mode = mode,
                maxStudents = safeMax,
            )
            val qrRaw = QrCodec.encodePayload(payload)
            val qrBitmap = withContext(Dispatchers.Default) {
                QrCodec.generateQrBitmap(qrRaw, 640)
            }

            _uiState.update {
                it.copy(
                    selectedResultsTestId = test.id,
                    hosting = HostingUiState(
                        activeTest = test,
                        mode = mode,
                        maxStudents = safeMax,
                        hotspotInfo = info,
                        qrPayload = payload,
                        qrBitmap = qrBitmap,
                        qrRawString = qrRaw,
                        serverRunning = true,
                        isStarting = false,
                        remainingSeconds = test.durationMinutes * 60L,
                    ),
                )
            }
            attachHostingWatchers(test.id)
        }
    }

    fun startHostedTest() {
        val actor = _uiState.value.currentUser ?: return
        val active = _uiState.value.hosting.activeTest ?: return
        viewModelScope.launch {
            when (val res = repository.startTest(actor, active.id)) {
                is AppResult.Error -> _uiState.update {
                    it.copy(hosting = it.hosting.copy(error = res.message))
                }
                is AppResult.Success -> {
                    val updated = res.value
                    _uiState.update {
                        it.copy(
                            hosting = it.hosting.copy(
                                activeTest = updated,
                                remainingSeconds = repository.computeRemainingSeconds(updated),
                                error = null,
                            ),
                        )
                    }
                    startCountdownLoop(updated)
                }
            }
        }
    }

    fun endHostedTest() {
        val actor = _uiState.value.currentUser ?: return
        val active = _uiState.value.hosting.activeTest ?: return
        viewModelScope.launch {
            countdownJob?.cancel()
            when (val res = repository.endTest(actor, active.id)) {
                is AppResult.Error -> _uiState.update {
                    it.copy(hosting = it.hosting.copy(error = res.message))
                }
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            hosting = it.hosting.copy(
                                activeTest = res.value,
                                remainingSeconds = 0L,
                                error = null,
                            ),
                            statusMessage = "Test ended. All unsubmitted attempts were auto-graded.",
                        )
                    }
                }
            }
        }
    }

    fun regenerateTokenForHostedTest() {
        val actor = _uiState.value.currentUser ?: return
        val hosting = _uiState.value.hosting
        val active = hosting.activeTest ?: return
        val info = hosting.hotspotInfo ?: return
        val server = embeddedServer ?: return

        viewModelScope.launch {
            when (val res = repository.regenerateSessionToken(actor, active.id)) {
                is AppResult.Error -> _uiState.update {
                    it.copy(hosting = it.hosting.copy(error = res.message))
                }
                is AppResult.Success -> {
                    val updated = res.value
                    server.updateSessionToken(updated.sessionToken)
                    val newPayload = NexusQrPayload(
                        ssid = info.ssid,
                        password = info.password,
                        host = info.hostIp,
                        port = server.boundPort,
                        token = updated.sessionToken,
                        testTitle = updated.title,
                        mode = hosting.mode,
                        maxStudents = hosting.maxStudents,
                    )
                    val qrRaw = QrCodec.encodePayload(newPayload)
                    val qrBitmap = withContext(Dispatchers.Default) {
                        QrCodec.generateQrBitmap(qrRaw, 640)
                    }
                    _uiState.update {
                        it.copy(
                            hosting = it.hosting.copy(
                                activeTest = updated,
                                qrPayload = newPayload,
                                qrRawString = qrRaw,
                                qrBitmap = qrBitmap,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun stopHosting() {
        participantWatchJob?.cancel()
        violationWatchJob?.cancel()
        countdownJob?.cancel()
        testWatchJob?.cancel()
        embeddedServer?.stop()
        embeddedServer = null
        hotspotManager.stopHotspot()
        try {
            HotspotServerService.stop(app)
        } catch (_: Exception) {
        }
        _uiState.update { it.copy(hosting = HostingUiState()) }
    }

    private fun attachHostingWatchers(testId: Long) {
        participantWatchJob?.cancel()
        violationWatchJob?.cancel()
        testWatchJob?.cancel()

        participantWatchJob = viewModelScope.launch {
            repository.observeParticipantDetails(testId).collect { list ->
                _uiState.update { it.copy(hosting = it.hosting.copy(participants = list)) }
            }
        }
        violationWatchJob = viewModelScope.launch {
            repository.observeViolationsForTest(testId).collect { list ->
                _uiState.update { it.copy(hosting = it.hosting.copy(violations = list)) }
            }
        }
        testWatchJob = viewModelScope.launch {
            repository.getTestById(testId)?.let { initial ->
                if (TestStatus.fromName(initial.status) == TestStatus.ACTIVE) {
                    startCountdownLoop(initial)
                }
            }
        }
    }

    private fun startCountdownLoop(test: TestSessionEntity) {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            while (true) {
                val rem = repository.computeRemainingSeconds(test)
                _uiState.update { it.copy(hosting = it.hosting.copy(remainingSeconds = rem)) }
                if (rem <= 0L) {
                    endHostedTest()
                    break
                }
                delay(1000L)
            }
        }
    }

    // --- Stage 5: Results & CSV Export ---

    fun selectResultsTest(testId: Long) {
        _uiState.update { it.copy(selectedResultsTestId = testId) }
        resultsWatchJob?.cancel()
        resultsWatchJob = viewModelScope.launch {
            launch {
                repository.observeParticipantDetails(testId).collect { rows ->
                    _uiState.update { it.copy(resultsParticipants = rows) }
                }
            }
            launch {
                repository.observeViolationsForTest(testId).collect { vList ->
                    _uiState.update { it.copy(resultsViolations = vList) }
                }
            }
        }
    }

    suspend fun generateCsvForTest(testId: Long): Pair<String, String> {
        val test = repository.getTestById(testId)
        val title = test?.title ?: "nexus_results"
        val (participants, violations) = repository.getResultsSnapshot(testId)
        val csv = CsvExporter.buildResultsCsv(title, participants, violations)
        val safeName = title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "results" }
        return "${safeName}_results.csv" to csv
    }

    private fun vibrateAlert() {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(260L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(260L)
            }
        } catch (_: Exception) {
        }
    }

    private fun syncHostFromRemoteTest(updated: TestSessionEntity) {
        viewModelScope.launch {
            val hosting = _uiState.value.hosting
            val info = hosting.hotspotInfo ?: return@launch
            val server = embeddedServer ?: return@launch
            val payload = NexusQrPayload(
                ssid = info.ssid,
                password = info.password,
                host = info.hostIp,
                port = server.boundPort,
                token = updated.sessionToken,
                testTitle = updated.title,
                mode = hosting.mode,
                maxStudents = hosting.maxStudents,
            )
            val qrRaw = QrCodec.encodePayload(payload)
            val qrBitmap = withContext(Dispatchers.Default) {
                QrCodec.generateQrBitmap(qrRaw, 640)
            }
            _uiState.update {
                it.copy(
                    selectedResultsTestId = updated.id,
                    hosting = it.hosting.copy(
                        activeTest = updated,
                        qrPayload = payload,
                        qrRawString = qrRaw,
                        qrBitmap = qrBitmap,
                        remainingSeconds = repository.computeRemainingSeconds(updated),
                    ),
                )
            }
            attachHostingWatchers(updated.id)
        }
    }

    override fun onCleared() {
        remotePollJob?.cancel()
        stopHosting()
        super.onCleared()
    }
}
