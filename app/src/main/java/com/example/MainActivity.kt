package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.HostAuthUser
import com.example.data.model.UserRole
import com.example.security.LockTaskHelper
import com.example.ui.components.ErrorBanner
import com.example.ui.components.InfoBanner
import com.example.ui.components.StatusPill
import com.example.ui.screens.AdminSetupScreen
import com.example.ui.screens.AdminUsersTab
import com.example.ui.screens.HostSessionTab
import com.example.ui.screens.LandingLoginScreen
import com.example.ui.screens.QuestionsTab
import com.example.ui.screens.RemoteTeacherConsoleScreen
import com.example.ui.screens.ResultsTab
import com.example.ui.screens.StudentConnectingScreen
import com.example.ui.screens.StudentExamScreen
import com.example.ui.screens.StudentLobbyScreen
import com.example.ui.screens.StudentLoginScreen
import com.example.ui.screens.StudentPinGateScreen
import com.example.ui.screens.StudentQrScannerScreen
import com.example.ui.screens.StudentResultScreen
import com.example.ui.screens.TestsTab
import com.example.ui.theme.NexusTheme
import com.example.ui.viewmodel.NexusHostViewModel
import com.example.ui.viewmodel.StudentSessionViewModel
import com.example.ui.viewmodel.StudentStage
import kotlinx.coroutines.delay

private enum class HostTab(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
    val adminOnly: Boolean = false,
) {
    HOST("Host", Icons.Rounded.WifiTethering, Icons.Rounded.WifiTethering),
    TESTS("Tests", Icons.Outlined.Timer, Icons.Rounded.Timer),
    QUESTIONS("Questions", Icons.Outlined.Quiz, Icons.Rounded.Quiz),
    RESULTS("Results", Icons.Outlined.Assessment, Icons.Rounded.Assessment),
    USERS("Users", Icons.Outlined.PeopleOutline, Icons.Rounded.People, adminOnly = true),
}

class MainActivity : ComponentActivity() {

    private val hostVm: NexusHostViewModel by viewModels()
    private val studentVm: StudentSessionViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Block screenshots and screen recording globally
        LockTaskHelper.applyFlagSecure(window)
        enableEdgeToEdge()

        setContent {
            NexusTheme {
                NexusRootApp(
                    activity = this,
                    hostVm = hostVm,
                    studentVm = studentVm,
                )
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        studentVm.onAppLeftForeground()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            studentVm.onAppLeftForeground()
        }
    }
}

@Composable
private fun NexusRootApp(
    activity: ComponentActivity,
    hostVm: NexusHostViewModel,
    studentVm: StudentSessionViewModel,
) {
    val hostState by hostVm.uiState.collectAsStateWithLifecycle()
    val studentState by studentVm.uiState.collectAsStateWithLifecycle()
    var inStudentFlow by rememberSaveable { mutableStateOf(false) }
    var pinCurrentlyActive by remember { mutableStateOf(false) }

    // Stage 4: Monitor screen pinning state strictly during PIN_GATE and TAKING_EXAM
    LaunchedEffect(studentState.stage, inStudentFlow) {
        if (!inStudentFlow) {
            LockTaskHelper.safeStopLockTask(activity)
            pinCurrentlyActive = false
            return@LaunchedEffect
        }
        when (studentState.stage) {
            StudentStage.PIN_GATE -> {
                while (true) {
                    val pinned = LockTaskHelper.isAppPinned(activity)
                    pinCurrentlyActive = pinned
                    if (pinned) {
                        studentVm.onLockTaskConfirmed(true)
                        break
                    }
                    delay(350L)
                }
            }
            StudentStage.TAKING_EXAM -> {
                while (true) {
                    val pinned = LockTaskHelper.isAppPinned(activity)
                    pinCurrentlyActive = pinned
                    if (!pinned) {
                        studentVm.onLockTaskStateLost()
                        break
                    }
                    delay(450L)
                }
            }
            StudentStage.RESULT, StudentStage.SCAN_QR, StudentStage.LOGIN -> {
                LockTaskHelper.safeStopLockTask(activity)
                pinCurrentlyActive = false
            }
            else -> Unit
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        when {
            inStudentFlow -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(modifier = Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                        when (studentState.stage) {
                            StudentStage.SCAN_QR -> StudentQrScannerScreen(
                                errorMessage = studentState.errorMessage,
                                onClearError = studentVm::clearError,
                                onQrScanned = studentVm::onQrStringScanned,
                                onManualConnect = { ssid, pass, host, port, token ->
                                    studentVm.connectWithManualDetails(ssid, pass, host, port, token)
                                },
                                onBack = {
                                    studentVm.disconnectAndExit()
                                    inStudentFlow = false
                                },
                            )
                            StudentStage.CONNECTING -> StudentConnectingScreen(
                                stepText = studentState.connectingStep,
                                onCancel = {
                                    studentVm.disconnectAndExit()
                                    inStudentFlow = false
                                },
                            )
                            StudentStage.LOGIN -> StudentLoginScreen(
                                state = studentState,
                                onClearError = studentVm::clearError,
                                onLogin = studentVm::loginToHost,
                                onDisconnect = {
                                    studentVm.disconnectAndExit()
                                    inStudentFlow = false
                                },
                            )
                            StudentStage.LOBBY -> StudentLobbyScreen(
                                state = studentState,
                                onLeave = {
                                    studentVm.disconnectAndExit()
                                    inStudentFlow = false
                                },
                            )
                            StudentStage.PIN_GATE -> StudentPinGateScreen(
                                state = studentState,
                                isPinned = pinCurrentlyActive,
                                onRequestPin = {
                                    LockTaskHelper.safeStartLockTask(activity)
                                },
                                onLeave = {
                                    LockTaskHelper.safeStopLockTask(activity)
                                    studentVm.disconnectAndExit()
                                    inStudentFlow = false
                                },
                            )
                            StudentStage.TAKING_EXAM -> StudentExamScreen(
                                state = studentState,
                                onSelectAnswer = studentVm::selectAnswer,
                                onNavigateQuestion = studentVm::navigateToQuestion,
                                onSubmit = { studentVm.submitExam() },
                                onClearError = studentVm::clearError,
                            )
                            StudentStage.RESULT -> StudentResultScreen(
                                state = studentState,
                                onDone = {
                                    LockTaskHelper.safeStopLockTask(activity)
                                    studentVm.disconnectAndExit()
                                    inStudentFlow = false
                                },
                            )
                        }
                    }
                }
            }

            !hostState.initialized -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Starting Nexus...", style = MaterialTheme.typography.titleMedium)
                }
            }

            !hostState.hasAdmin -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing),
                ) {
                    AdminSetupScreen(
                        isBusy = hostState.isBusy,
                        errorMessage = hostState.errorMessage,
                        onClearError = hostVm::clearMessages,
                        onCreateAdmin = hostVm::setupInitialAdmin,
                    )
                }
            }

            hostState.remoteTeacher.session != null -> {
                RemoteTeacherConsoleScreen(
                    state = hostState.remoteTeacher,
                    onRefresh = hostVm::refreshRemoteTeacherOverview,
                    onLoadTests = hostVm::loadRemoteTests,
                    onLoadQuestions = hostVm::loadRemoteQuestions,
                    onCreateTest = hostVm::createRemoteTest,
                    onHostTest = hostVm::hostRemoteTest,
                    onAddQuestion = hostVm::addRemoteQuestion,
                    onStartTest = hostVm::startRemoteTest,
                    onEndTest = hostVm::endRemoteTest,
                    onDownloadCsv = hostVm::downloadRemoteCsv,
                    onClearMessages = hostVm::clearRemoteTeacherMessages,
                    onLogout = hostVm::logoutRemoteTeacher,
                )
            }

            hostState.currentUser == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing),
                ) {
                    LandingLoginScreen(
                        isBusy = hostState.isBusy,
                        errorMessage = hostState.errorMessage,
                        onClearError = hostVm::clearMessages,
                        onHostLogin = { u, p, ip -> hostVm.loginLocal(u, p, ip) },
                        onJoinAsStudent = {
                            hostVm.clearMessages()
                            inStudentFlow = true
                        },
                    )
                }
            }

            hostState.currentUser?.role == UserRole.STUDENT -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing),
                ) {
                    StudentLocalNoticeScreen(
                        user = hostState.currentUser!!,
                        onScanQr = {
                            hostVm.logout()
                            inStudentFlow = true
                        },
                        onLogout = hostVm::logout,
                    )
                }
            }

            else -> {
                HostConsoleScaffold(
                    user = hostState.currentUser!!,
                    hostVm = hostVm,
                )
            }
        }
    }
}

@Composable
private fun StudentLocalNoticeScreen(
    user: HostAuthUser,
    onScanQr: () -> Unit,
    onLogout: () -> Unit,
) {
    BackHandler { onLogout() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Rounded.QrCodeScanner,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text("Signed in as ${user.displayName}", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Student accounts cannot create questions or host exams. To take a test, scan the QR code displayed on the teacher's host phone.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onScanQr, modifier = Modifier.fillMaxWidth().height(50.dp)) {
            Text("Scan Exam QR Code")
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().height(50.dp)) {
            Text("Log Out")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HostConsoleScaffold(
    user: HostAuthUser,
    hostVm: NexusHostViewModel,
) {
    val hostState by hostVm.uiState.collectAsStateWithLifecycle()
    val users by hostVm.users.collectAsStateWithLifecycle()
    val staffFolders by hostVm.staffFolders.collectAsStateWithLifecycle()
    val questions by hostVm.questions.collectAsStateWithLifecycle()
    val questionsWithCreators by hostVm.questionsWithCreators.collectAsStateWithLifecycle()
    val tests by hostVm.tests.collectAsStateWithLifecycle()

    val tabs = remember(user.role) {
        HostTab.entries.filter { !it.adminOnly || user.role == UserRole.ADMIN }
    }
    var selectedTab by rememberSaveable { mutableStateOf(HostTab.TESTS) }
    if (selectedTab !in tabs) {
        selectedTab = HostTab.HOST
    }

    // Back from secondary tabs returns to Tests tab
    BackHandler(enabled = selectedTab != HostTab.TESTS) {
        selectedTab = HostTab.TESTS
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                title = {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Nexus", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            StatusPill(
                                text = user.role.name,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Text(
                            text = user.displayName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = hostVm::logout,
                        modifier = Modifier.testTag("logout_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = stringResource(R.string.cd_logout),
                        )
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEach { tab ->
                    val selected = tab == selectedTab
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            hostVm.clearMessages()
                            selectedTab = tab
                        },
                        icon = {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.icon,
                                contentDescription = tab.label,
                            )
                        },
                        label = { Text(tab.label, maxLines = 1) },
                        modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .fillMaxSize(),
            ) {
                if (!hostState.errorMessage.isNullOrBlank() || !hostState.statusMessage.isNullOrBlank()) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ErrorBanner(
                            message = hostState.errorMessage,
                            onDismiss = hostVm::clearMessages,
                        )
                        InfoBanner(
                            message = hostState.statusMessage,
                            onDismiss = hostVm::clearMessages,
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (selectedTab) {
                        HostTab.HOST -> HostSessionTab(
                            hosting = hostState.hosting,
                            tests = tests,
                            onHostTest = { testId, mode, ssid, pass, maxCap ->
                                hostVm.hostTest(testId, mode, ssid, pass, maxCap)
                            },
                            onStartPortalOnly = { mode, ssid, pass, maxCap ->
                                hostVm.hostPortalOnly(mode, ssid, pass, maxCap)
                            },
                            onStartTest = hostVm::startHostedTest,
                            onEndTest = hostVm::endHostedTest,
                            onStopHotspot = hostVm::stopHosting,
                            onRegenerateToken = hostVm::regenerateTokenForHostedTest,
                            onDismissError = hostVm::dismissHostingError,
                            onDismissAlert = hostVm::dismissViolationAlert,
                        )
                        HostTab.TESTS -> TestsTab(
                            tests = tests,
                            questions = questions,
                            staffFolders = staffFolders,
                            activeHostedTestId = hostState.hosting.activeTest?.id,
                            errorMessage = hostState.errorMessage,
                            onClearError = hostVm::clearMessages,
                            onCreateTest = { title, mins, qIds, onDone ->
                                hostVm.createTest(title, mins, qIds) { onDone() }
                            },
                            onHostTest = { _ ->
                                selectedTab = HostTab.HOST
                            },
                            onViewResults = { testId ->
                                hostVm.selectResultsTest(testId)
                                selectedTab = HostTab.RESULTS
                            },
                            onDeleteTest = hostVm::deleteTest,
                        )
                        HostTab.QUESTIONS -> QuestionsTab(
                            questions = questionsWithCreators,
                            staffFolders = staffFolders,
                            errorMessage = hostState.errorMessage,
                            onClearError = hostVm::clearMessages,
                            onSaveQuestion = hostVm::saveQuestion,
                            onDeleteQuestion = hostVm::deleteQuestion,
                        )
                        HostTab.RESULTS -> ResultsTab(
                            tests = tests,
                            selectedTestId = hostState.selectedResultsTestId,
                            participants = hostState.resultsParticipants,
                            violations = hostState.resultsViolations,
                            onSelectTest = hostVm::selectResultsTest,
                            onGenerateCsv = hostVm::generateCsvForTest,
                        )
                        HostTab.USERS -> AdminUsersTab(
                            currentUserId = user.id,
                            users = users,
                            onCreateUser = hostVm::createUser,
                            onResetPassword = hostVm::resetPassword,
                            onToggleActive = hostVm::toggleUserActive,
                            onDeleteUser = hostVm::deleteUser,
                        )
                    }
                }
            }
        }
    }
}
