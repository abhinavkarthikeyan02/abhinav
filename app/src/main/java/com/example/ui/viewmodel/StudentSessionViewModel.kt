package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.NexusApplication
import com.example.data.model.AppResult
import com.example.data.model.HostAuthUser
import com.example.data.model.NexusQrPayload
import com.example.data.model.ParticipantStatus
import com.example.data.model.StudentExamState
import com.example.data.model.TestStatus
import com.example.data.model.ViolationReason
import com.example.network.NexusLanClient
import com.example.network.QrCodec
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class StudentStage {
    SCAN_QR,
    CONNECTING,
    LOGIN,
    LOBBY,
    PIN_GATE,
    TAKING_EXAM,
    RESULT,
}

enum class AnswerSyncState {
    SAVED,
    SAVING,
    ERROR,
}

data class StudentUiState(
    val stage: StudentStage = StudentStage.SCAN_QR,
    val qrPayload: NexusQrPayload? = null,
    val studentUser: HostAuthUser? = null,
    val bearerToken: String? = null,
    val connectingStep: String = "",
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
    val examState: StudentExamState? = null,
    val selectedAnswers: Map<Long, Int> = emptyMap(),
    val answerSyncStates: Map<Long, AnswerSyncState> = emptyMap(),
    val currentQuestionIndex: Int = 0,
    val remainingSeconds: Long = 0L,
    val pinConfirmed: Boolean = false,
    val autoSubmitReason: String? = null,
    val isSubmitting: Boolean = false,
)

class StudentSessionViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as NexusApplication
    private val clientManager = app.hotspotClientManager

    private val _uiState = MutableStateFlow(StudentUiState())
    val uiState: StateFlow<StudentUiState> = _uiState.asStateFlow()

    private var lanClient: NexusLanClient? = null
    private var pollJob: Job? = null
    private var localTimerJob: Job? = null
    private var violationSent = false

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun onQrStringScanned(rawJson: String) {
        if (_uiState.value.stage != StudentStage.SCAN_QR || _uiState.value.isBusy) return
        when (val decoded = QrCodec.decodePayload(rawJson)) {
            is AppResult.Error -> _uiState.update { it.copy(errorMessage = decoded.message) }
            is AppResult.Success -> connectWithPayload(decoded.value)
        }
    }

    fun connectWithManualDetails(
        ssid: String,
        password: String,
        hostIp: String,
        port: Int,
        token: String,
        skipWifiJoin: Boolean = false,
    ) {
        val raw = QrCodec.encodePayload(
            NexusQrPayload(
                ssid = ssid.trim(),
                password = password,
                host = hostIp.trim(),
                port = port,
                token = token.trim(),
                testTitle = "Hosted Test",
            ),
        )
        when (val decoded = QrCodec.decodePayload(raw)) {
            is AppResult.Error -> _uiState.update { it.copy(errorMessage = decoded.message) }
            is AppResult.Success -> {
                if (skipWifiJoin) {
                    verifyServerOnly(decoded.value)
                } else {
                    connectWithPayload(decoded.value)
                }
            }
        }
    }

    private fun connectWithPayload(payload: NexusQrPayload) {
        if (payload.mode == com.example.data.model.HostingMode.ROUTER && payload.ssid.isBlank()) {
            // Students are already on the offline classroom Wi-Fi router; connect directly!
            verifyServerOnly(payload)
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    stage = StudentStage.CONNECTING,
                    qrPayload = payload,
                    isBusy = true,
                    errorMessage = null,
                    connectingStep = "Connecting to ${if (payload.mode == com.example.data.model.HostingMode.ROUTER) "router Wi-Fi" else "hotspot"} \"${payload.ssid}\"...",
                )
            }
            val wifiResult = clientManager.connectToHotspot(payload)
            if (wifiResult.isFailure) {
                if (payload.mode == com.example.data.model.HostingMode.ROUTER) {
                    // Fallback: if student is already connected to the classroom router, try reaching host directly
                    verifyServerOnly(payload)
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        stage = StudentStage.SCAN_QR,
                        isBusy = false,
                        errorMessage = wifiResult.exceptionOrNull()?.message
                            ?: "Could not connect to the exam hotspot.",
                    )
                }
                return@launch
            }
            verifyServerOnly(payload)
        }
    }

    private fun verifyServerOnly(payload: NexusQrPayload) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    stage = StudentStage.CONNECTING,
                    qrPayload = payload,
                    isBusy = true,
                    errorMessage = null,
                    connectingStep = "Verifying Nexus host at ${payload.host}:${payload.port}...",
                )
            }
            val client = NexusLanClient(
                payload = payload,
                networkProvider = { clientManager.activeNetwork },
            )
            lanClient = client

            // Retry briefly while Android routes sockets over the new Wi-Fi interface
            var lastError = "Host server did not respond."
            repeat(4) {
                when (val ping = client.ping()) {
                    is AppResult.Success -> {
                        _uiState.update {
                            it.copy(
                                stage = StudentStage.LOGIN,
                                isBusy = false,
                                errorMessage = null,
                                connectingStep = "",
                            )
                        }
                        return@launch
                    }
                    is AppResult.Error -> {
                        lastError = ping.message
                        delay(700L)
                    }
                }
            }
            _uiState.update {
                it.copy(
                    stage = StudentStage.SCAN_QR,
                    isBusy = false,
                    errorMessage = lastError,
                )
            }
        }
    }

    fun loginToHost(username: String, password: String) {
        val client = lanClient ?: run {
            _uiState.update { it.copy(errorMessage = "Not connected to a host server.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            when (val res = client.login(username, password)) {
                is AppResult.Error -> _uiState.update {
                    it.copy(isBusy = false, errorMessage = res.message)
                }
                is AppResult.Success -> {
                    val (user, token) = res.value
                    violationSent = false
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            studentUser = user,
                            bearerToken = token,
                            errorMessage = null,
                            pinConfirmed = false,
                            autoSubmitReason = null,
                        )
                    }
                    fetchStateAndRoute()
                    startPolling()
                }
            }
        }
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            while (true) {
                val stage = _uiState.value.stage
                if (stage == StudentStage.RESULT || stage == StudentStage.SCAN_QR || stage == StudentStage.LOGIN) {
                    break
                }
                fetchStateAndRoute()
                val baseInterval = if (stage == StudentStage.LOBBY || stage == StudentStage.PIN_GATE) 2200L else 4500L
                val jitter = kotlin.random.Random.nextLong(0L, 1200L)
                delay(baseInterval + jitter)
            }
        }
    }

    private suspend fun fetchStateAndRoute() {
        val client = lanClient ?: return
        val token = _uiState.value.bearerToken ?: return
        when (val res = client.fetchState(token)) {
            is AppResult.Error -> {
                if (_uiState.value.stage == StudentStage.LOBBY || _uiState.value.stage == StudentStage.TAKING_EXAM) {
                    _uiState.update { it.copy(errorMessage = res.message) }
                }
            }
            is AppResult.Success -> {
                val remote = res.value
                val current = _uiState.value
                val isSubmitted = remote.participantStatus == ParticipantStatus.SUBMITTED ||
                    remote.participantStatus == ParticipantStatus.AUTO_SUBMITTED

                val nextStage = when {
                    isSubmitted || remote.status == TestStatus.ENDED -> StudentStage.RESULT
                    remote.status == TestStatus.ACTIVE -> {
                        if (current.pinConfirmed) StudentStage.TAKING_EXAM else StudentStage.PIN_GATE
                    }
                    else -> StudentStage.LOBBY
                }

                // Merge saved answers from host on reconnect (preserving any in-flight local taps)
                val mergedAnswers = current.selectedAnswers.toMutableMap().apply {
                    remote.savedAnswers.forEach { (qId, opt) ->
                        if (current.answerSyncStates[qId] != AnswerSyncState.SAVING) {
                            put(qId, opt)
                        }
                    }
                }

                _uiState.update {
                    it.copy(
                        stage = nextStage,
                        examState = remote,
                        selectedAnswers = mergedAnswers,
                        remainingSeconds = remote.remainingSeconds,
                        errorMessage = if (it.errorMessage?.startsWith("Cannot reach") == true) null else it.errorMessage,
                    )
                }

                if (nextStage == StudentStage.TAKING_EXAM) {
                    ensureLocalTimerRunning()
                } else if (nextStage == StudentStage.RESULT) {
                    localTimerJob?.cancel()
                    pollJob?.cancel()
                }
            }
        }
    }

    private fun ensureLocalTimerRunning() {
        if (localTimerJob?.isActive == true) return
        localTimerJob = viewModelScope.launch {
            while (_uiState.value.stage == StudentStage.TAKING_EXAM) {
                delay(1000L)
                val next = (_uiState.value.remainingSeconds - 1L).coerceAtLeast(0L)
                _uiState.update { it.copy(remainingSeconds = next) }
                if (next == 0L && !_uiState.value.isSubmitting) {
                    submitExam(autoSubmitted = true, reasonMessage = "Time limit expired.")
                    break
                }
            }
        }
    }

    fun onLockTaskConfirmed(isPinned: Boolean) {
        if (!isPinned || _uiState.value.stage != StudentStage.PIN_GATE) return
        _uiState.update { it.copy(pinConfirmed = true, stage = StudentStage.TAKING_EXAM, errorMessage = null) }
        ensureLocalTimerRunning()
    }

    fun onLockTaskStateLost() {
        val stage = _uiState.value.stage
        if (stage == StudentStage.TAKING_EXAM && !_uiState.value.isSubmitting && !violationSent) {
            triggerViolationAndAutoSubmit(
                reason = ViolationReason.UNPINNED,
                detail = "Screen pinning was exited during the exam.",
            )
        }
    }

    fun onAppLeftForeground() {
        val stage = _uiState.value.stage
        if (stage == StudentStage.TAKING_EXAM && !_uiState.value.isSubmitting && !violationSent) {
            triggerViolationAndAutoSubmit(
                reason = ViolationReason.APP_BACKGROUNDED,
                detail = "Student left Nexus while the exam was active.",
            )
        }
    }

    private fun triggerViolationAndAutoSubmit(reason: ViolationReason, detail: String) {
        if (violationSent) return
        violationSent = true
        val client = lanClient ?: return
        val token = _uiState.value.bearerToken ?: return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSubmitting = true,
                    autoSubmitReason = "${reason.label} — exam auto-submitted and teacher alerted.",
                )
            }
            localTimerJob?.cancel()
            pollJob?.cancel()
            when (val res = client.reportViolation(token, reason, detail)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        stage = StudentStage.RESULT,
                        examState = res.value,
                        isSubmitting = false,
                        pinConfirmed = false,
                    )
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(
                        stage = StudentStage.RESULT,
                        isSubmitting = false,
                        pinConfirmed = false,
                        errorMessage = res.message,
                    )
                }
            }
        }
    }

    fun selectAnswer(questionId: Long, optionIndex: Int) {
        if (_uiState.value.stage != StudentStage.TAKING_EXAM || _uiState.value.isSubmitting) return
        val client = lanClient ?: return
        val token = _uiState.value.bearerToken ?: return

        _uiState.update {
            it.copy(
                selectedAnswers = it.selectedAnswers + (questionId to optionIndex),
                answerSyncStates = it.answerSyncStates + (questionId to AnswerSyncState.SAVING),
                errorMessage = null,
            )
        }

        viewModelScope.launch {
            when (val res = client.saveAnswer(token, questionId, optionIndex)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(answerSyncStates = it.answerSyncStates + (questionId to AnswerSyncState.SAVED))
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(
                        answerSyncStates = it.answerSyncStates + (questionId to AnswerSyncState.ERROR),
                        errorMessage = res.message,
                    )
                }
            }
        }
    }

    fun navigateToQuestion(index: Int) {
        val max = (_uiState.value.examState?.questions?.size ?: 1) - 1
        _uiState.update { it.copy(currentQuestionIndex = index.coerceIn(0, max.coerceAtLeast(0))) }
    }

    fun submitExam(autoSubmitted: Boolean = false, reasonMessage: String? = null) {
        if (_uiState.value.isSubmitting) return
        val client = lanClient ?: return
        val token = _uiState.value.bearerToken ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }
            localTimerJob?.cancel()
            pollJob?.cancel()
            when (val res = client.submitTest(token, autoSubmitted = autoSubmitted)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        stage = StudentStage.RESULT,
                        examState = res.value,
                        isSubmitting = false,
                        pinConfirmed = false,
                        autoSubmitReason = reasonMessage ?: it.autoSubmitReason,
                    )
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(isSubmitting = false, errorMessage = res.message)
                    }
                    startPolling()
                }
            }
        }
    }

    fun disconnectAndExit() {
        pollJob?.cancel()
        localTimerJob?.cancel()
        clientManager.disconnect()
        lanClient = null
        violationSent = false
        _uiState.value = StudentUiState()
    }

    override fun onCleared() {
        disconnectAndExit()
        super.onCleared()
    }
}
