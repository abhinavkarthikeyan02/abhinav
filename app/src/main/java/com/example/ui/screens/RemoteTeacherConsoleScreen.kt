package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AppResult
import com.example.network.RemoteQuestionItem
import com.example.network.RemoteTestItem
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.MetricCard
import com.example.ui.components.MonoFieldRow
import com.example.ui.components.StatusPill
import com.example.ui.components.formatCountdown
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalNexusStatusColors
import com.example.ui.viewmodel.RemoteTeacherUiState
import kotlinx.coroutines.launch

private enum class RemoteTeacherTab(val label: String) {
    LIVE("Live"),
    TESTS("Tests"),
    QUESTIONS("Questions"),
    RESULTS("Results"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteTeacherConsoleScreen(
    state: RemoteTeacherUiState,
    onRefresh: () -> Unit,
    onLoadTests: () -> Unit,
    onLoadQuestions: () -> Unit,
    onCreateTest: (title: String, durationMinutes: Int, questionIds: List<Long>, onDone: () -> Unit) -> Unit,
    onHostTest: (testId: Long, onDone: () -> Unit) -> Unit,
    onAddQuestion: (prompt: String, options: List<String>, correctIdx: Int, onDone: () -> Unit) -> Unit,
    onStartTest: () -> Unit,
    onEndTest: () -> Unit,
    onDownloadCsv: suspend () -> AppResult<Pair<String, String>>,
    onClearMessages: () -> Unit,
    onLogout: () -> Unit,
) {
    val session = state.session ?: return
    val statusColors = LocalNexusStatusColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(RemoteTeacherTab.LIVE) }
    var showAddQuestion by remember { mutableStateOf(false) }
    var showCreateTest by remember { mutableStateOf(false) }
    var pendingCsv by remember { mutableStateOf<String?>(null) }

    val saveCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        val csv = pendingCsv
        pendingCsv = null
        if (uri != null && csv != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(csv.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(context, "Results CSV saved.", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Could not save CSV: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Nexus", style = MaterialTheme.typography.titleLarge)
                            StatusPill(
                                text = "TEACHER",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Text(
                            text = "${session.displayName} • Wi-Fi ${session.hostIp}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            onRefresh()
                            when (activeTab) {
                                RemoteTeacherTab.TESTS -> onLoadTests()
                                RemoteTeacherTab.QUESTIONS -> onLoadQuestions()
                                else -> Unit
                            }
                        },
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh")
                    }
                    IconButton(onClick = onLogout, modifier = Modifier.testTag("remote_teacher_logout")) {
                        Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = "Sign out")
                    }
                },
            )
        },
        floatingActionButton = {
            when (activeTab) {
                RemoteTeacherTab.QUESTIONS -> {
                    FloatingActionButton(
                        onClick = { showAddQuestion = true },
                        modifier = Modifier.testTag("remote_add_question_fab"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add question")
                    }
                }
                RemoteTeacherTab.TESTS -> {
                    FloatingActionButton(
                        onClick = {
                            onLoadQuestions()
                            showCreateTest = true
                        },
                        modifier = Modifier.testTag("remote_create_test_fab"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Create test")
                    }
                }
                else -> Unit
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = activeTab == RemoteTeacherTab.LIVE,
                    onClick = { activeTab = RemoteTeacherTab.LIVE },
                    icon = { Icon(Icons.Outlined.Wifi, contentDescription = null) },
                    label = { Text(RemoteTeacherTab.LIVE.label) },
                )
                NavigationBarItem(
                    selected = activeTab == RemoteTeacherTab.TESTS,
                    onClick = {
                        activeTab = RemoteTeacherTab.TESTS
                        onLoadTests()
                        onLoadQuestions()
                    },
                    icon = { Icon(Icons.Outlined.Timer, contentDescription = null) },
                    label = { Text(RemoteTeacherTab.TESTS.label) },
                )
                NavigationBarItem(
                    selected = activeTab == RemoteTeacherTab.QUESTIONS,
                    onClick = {
                        activeTab = RemoteTeacherTab.QUESTIONS
                        onLoadQuestions()
                    },
                    icon = { Icon(Icons.Outlined.Quiz, contentDescription = null) },
                    label = { Text(RemoteTeacherTab.QUESTIONS.label) },
                )
                NavigationBarItem(
                    selected = activeTab == RemoteTeacherTab.RESULTS,
                    onClick = {
                        activeTab = RemoteTeacherTab.RESULTS
                        onRefresh()
                    },
                    icon = { Icon(Icons.Outlined.Assessment, contentDescription = null) },
                    label = { Text(RemoteTeacherTab.RESULTS.label) },
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            state.errorMessage?.let { msg ->
                ErrorBanner(
                    message = msg,
                    onDismiss = onClearMessages,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            state.statusMessage?.let { msg ->
                Surface(
                    color = statusColors.successContainer,
                    contentColor = statusColors.onSuccessContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = onClearMessages) { Text("OK") }
                    }
                }
            }

            when (activeTab) {
                RemoteTeacherTab.LIVE -> RemoteLiveContent(
                    state = state,
                    onStartTest = onStartTest,
                    onEndTest = onEndTest,
                    onOpenTests = {
                        activeTab = RemoteTeacherTab.TESTS
                        onLoadTests()
                        onLoadQuestions()
                    },
                )
                RemoteTeacherTab.TESTS -> RemoteTestsContent(
                    state = state,
                    onHostTest = { id ->
                        onHostTest(id) { activeTab = RemoteTeacherTab.LIVE }
                    },
                )
                RemoteTeacherTab.QUESTIONS -> RemoteQuestionsContent(state)
                RemoteTeacherTab.RESULTS -> RemoteResultsContent(
                    state = state,
                    onExportCsv = {
                        scope.launch {
                            when (val res = onDownloadCsv()) {
                                is AppResult.Error -> Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                                is AppResult.Success -> {
                                    pendingCsv = res.value.second
                                    saveCsvLauncher.launch(res.value.first)
                                }
                            }
                        }
                    },
                )
            }
        }
    }

    if (showAddQuestion) {
        RemoteAddQuestionDialog(
            isSaving = state.isRefreshing,
            serverError = state.errorMessage,
            onDismiss = {
                onClearMessages()
                showAddQuestion = false
            },
            onSave = { prompt, opts, correctIdx ->
                onClearMessages()
                onAddQuestion(prompt, opts, correctIdx) { showAddQuestion = false }
            },
        )
    }

    if (showCreateTest) {
        RemoteCreateTestDialog(
            state = state,
            onDismiss = {
                onClearMessages()
                showCreateTest = false
            },
            onSave = { title, duration, qIds ->
                onClearMessages()
                onCreateTest(title, duration, qIds) { showCreateTest = false }
            },
        )
    }
}

@Composable
private fun RemoteLiveContent(
    state: RemoteTeacherUiState,
    onStartTest: () -> Unit,
    onEndTest: () -> Unit,
    onOpenTests: () -> Unit,
) {
    val overview = state.overview
    val statusColors = LocalNexusStatusColors.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (overview == null) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.Wifi,
                    title = "Connected to Host Phone",
                    subtitle = "Loading live exam status over local Wi-Fi...",
                )
            }
        } else {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = overview.testTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            StatusPill(
                                text = overview.status,
                                containerColor = when (overview.status) {
                                    "ACTIVE" -> statusColors.successContainer
                                    "ENDED" -> statusColors.warningContainer
                                    else -> MaterialTheme.colorScheme.primaryContainer
                                },
                                contentColor = when (overview.status) {
                                    "ACTIVE" -> statusColors.onSuccessContainer
                                    "ENDED" -> statusColors.onWarningContainer
                                    else -> MaterialTheme.colorScheme.onPrimaryContainer
                                },
                            )
                        }

                        if (overview.standby) {
                            Text(
                                text = "Ready to conduct an exam. Add questions in Questions, create a test in Tests, and tap Host to show the student QR code right on your phone.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = onOpenTests,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Icon(Icons.Outlined.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(8.dp))
                                Text("Go to Tests to Conduct Exam")
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                MetricCard("Joined", "${overview.connectedCount}/${overview.maxStudents}", modifier = Modifier.weight(1f))
                                MetricCard(
                                    label = "Timer",
                                    value = if (overview.status == "ACTIVE") formatCountdown(overview.remainingSeconds) else "${overview.durationMinutes}m",
                                    modifier = Modifier.weight(1f),
                                )
                                MetricCard("Alerts", "${overview.violations.size}", modifier = Modifier.weight(1f))
                            }
                            if (overview.status == "LOBBY" || overview.status == "DRAFT") {
                                Button(
                                    onClick = onStartTest,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("remote_start_test_button"),
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.size(6.dp))
                                    Text("Start Test")
                                }
                            } else if (overview.status == "ACTIVE") {
                                Button(
                                    onClick = onEndTest,
                                    colors = ButtonDefaults.buttonColors(containerColor = statusColors.danger),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("remote_end_test_button"),
                                ) {
                                    Icon(Icons.Outlined.StopCircle, contentDescription = null)
                                    Spacer(Modifier.size(6.dp))
                                    Text("End Test Now")
                                }
                            }
                        }
                    }
                }
            }

            // Show Student Scan QR Code right on the Teacher's phone!
            if (!overview.standby && overview.sessionToken.isNotBlank()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text("Student Scan QR", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
                            state.qrBitmap?.let { bmp ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.68f)
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Color.White)
                                        .padding(10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Student exam QR code",
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            MonoFieldRow(label = "Session Token", value = overview.sessionToken)
                            MonoFieldRow(label = "Wi-Fi Login URL", value = "http://${overview.hostIp}:${overview.port}")
                        }
                    }
                }
            }

            if (overview.violations.isNotEmpty()) {
                val latest = overview.violations.first()
                item {
                    Surface(
                        color = statusColors.danger,
                        contentColor = Color.White,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.Warning, contentDescription = null)
                            Text(
                                text = "VIOLATION: ${latest.studentName} — ${latest.reason}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            if (overview.participants.isNotEmpty()) {
                item {
                    Text("Live Students", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                items(overview.participants, key = { it.studentUserId }) { p ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.displayName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "@${p.username} • ${p.answeredCount}/${p.totalQuestions} answered",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            StatusPill(
                                text = p.status,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class RemoteTeacherFolder(
    val creatorUserId: Long,
    val creatorName: String,
    val creatorUsername: String,
    val creatorRole: String,
    val tests: List<RemoteTestItem>,
)

@Composable
private fun RemoteTestsContent(
    state: RemoteTeacherUiState,
    onHostTest: (Long) -> Unit,
) {
    val statusColors = LocalNexusStatusColors.current
    var selectedCreatorId by remember { mutableStateOf<Long?>(null) }

    val folders = remember(state.tests, state.staffFolders) {
        val grouped = state.tests.groupBy { it.createdByUserId }
        val knownIds = state.staffFolders.map { it.userId }.toSet()
        val staffEntries = state.staffFolders.map { staff ->
            RemoteTeacherFolder(
                creatorUserId = staff.userId,
                creatorName = staff.displayName.ifBlank { "Unknown" },
                creatorUsername = staff.username,
                creatorRole = staff.role,
                tests = grouped[staff.userId].orEmpty(),
            )
        }
        val orphanedEntries = grouped
            .filterKeys { it !in knownIds }
            .map { (creatorId, creatorTests) ->
                val sample = creatorTests.first()
                RemoteTeacherFolder(
                    creatorUserId = creatorId,
                    creatorName = sample.createdByName.ifBlank { "Unknown" },
                    creatorUsername = sample.createdByUsername,
                    creatorRole = sample.createdByRole,
                    tests = creatorTests,
                )
            }
        (staffEntries + orphanedEntries).sortedWith(
            compareBy<RemoteTeacherFolder>(
                { if (it.creatorRole == "TEACHER") 0 else 1 },
                { it.creatorName.lowercase() },
            ),
        )
    }

    val selectedFolder = remember(folders, selectedCreatorId) {
        selectedCreatorId?.let { id -> folders.firstOrNull { it.creatorUserId == id } }
    }

    LaunchedEffect(folders, selectedCreatorId) {
        if (selectedCreatorId != null && folders.none { it.creatorUserId == selectedCreatorId }) {
            selectedCreatorId = null
        }
    }

    if (selectedFolder != null) {
        BackHandler { selectedCreatorId = null }
    }

    if (folders.isEmpty()) {
        EmptyStateCard(
            icon = Icons.Outlined.Timer,
            title = "No tests yet",
            subtitle = "Add MCQ questions in Questions, then tap + here to create a test and host it for students.",
            modifier = Modifier.padding(16.dp),
        )
    } else if (selectedFolder == null) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(
                    modifier = Modifier.padding(bottom = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Folders by Teacher (${folders.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Tap a teacher folder to see which tests they created and conducted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(folders, key = { it.creatorUserId }) { folder ->
                val hasHosted = folder.tests.any { it.isHosted }
                val testCountLabel = if (folder.tests.size == 1) "1 test" else "${folder.tests.size} tests"
                val summaryParts = buildList {
                    val activeCount = folder.tests.count { it.status == "ACTIVE" }
                    val lobbyCount = folder.tests.count { it.status == "LOBBY" }
                    val endedCount = folder.tests.count { it.status == "ENDED" }
                    val draftCount = folder.tests.count { it.status == "DRAFT" }
                    if (activeCount > 0) add("$activeCount active")
                    if (lobbyCount > 0) add("$lobbyCount lobby")
                    if (endedCount > 0) add("$endedCount ended")
                    if (draftCount > 0) add("$draftCount draft")
                }.joinToString(" • ")

                Card(
                    onClick = { selectedCreatorId = folder.creatorUserId },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = if (hasHosted) 2.dp else 1.dp,
                            color = if (hasHosted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(16.dp),
                        )
                        .testTag("remote_teacher_folder_${folder.creatorUserId}"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (hasHosted) statusColors.successContainer
                                    else MaterialTheme.colorScheme.primaryContainer,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = "Teacher folder",
                                tint = if (hasHosted) statusColors.onSuccessContainer
                                else MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = folder.creatorName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (folder.creatorRole.isNotBlank()) {
                                    StatusPill(
                                        text = folder.creatorRole,
                                        containerColor = if (folder.creatorRole == "TEACHER") {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        },
                                        contentColor = if (folder.creatorRole == "TEACHER") {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                            Text(
                                text = buildString {
                                    if (folder.creatorUsername.isNotBlank()) {
                                        append("@${folder.creatorUsername} • ")
                                    }
                                    append(testCountLabel)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (summaryParts.isNotEmpty() || hasHosted) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (hasHosted) {
                                        StatusPill(
                                            text = "HOSTED",
                                            containerColor = statusColors.successContainer,
                                            contentColor = statusColors.onSuccessContainer,
                                        )
                                    }
                                    if (summaryParts.isNotEmpty()) {
                                        Text(
                                            text = summaryParts,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Open folder",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(
                            onClick = { selectedCreatorId = null },
                            modifier = Modifier.testTag("remote_folder_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back to teacher folders",
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedFolder.creatorName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = buildString {
                                    if (selectedFolder.creatorUsername.isNotBlank()) {
                                        append("@${selectedFolder.creatorUsername} • ")
                                    }
                                    append(
                                        if (selectedFolder.tests.size == 1) "1 test"
                                        else "${selectedFolder.tests.size} tests",
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (selectedFolder.creatorRole.isNotBlank()) {
                            StatusPill(
                                text = selectedFolder.creatorRole,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Spacer(Modifier.size(8.dp))
                        }
                    }
                }
            }
            if (selectedFolder.tests.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Outlined.Timer,
                        title = "No tests in this folder yet",
                        subtitle = "Tests created and conducted by ${selectedFolder.creatorName} will appear here automatically.",
                    )
                }
            }
            items(selectedFolder.tests, key = { it.id }) { test ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = if (test.isHosted) 2.dp else 1.dp,
                            color = if (test.isHosted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(16.dp),
                        ),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = test.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (test.isHosted) {
                                    StatusPill(
                                        text = "HOSTED",
                                        containerColor = statusColors.successContainer,
                                        contentColor = statusColors.onSuccessContainer,
                                    )
                                }
                            }
                            Text(
                                text = "${test.questionCount} Qs • ${test.durationMinutes} min • ${test.status}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "Conducted by: ${test.createdByName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Button(
                            onClick = { onHostTest(test.id) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("remote_host_test_${test.id}"),
                        ) {
                            Icon(Icons.Outlined.Router, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(if (test.isHosted) "Open" else "Host")
                        }
                    }
                }
            }
        }
    }
}

private data class RemoteQuestionFolder(
    val creatorUserId: Long,
    val creatorName: String,
    val creatorUsername: String,
    val creatorRole: String,
    val questions: List<RemoteQuestionItem>,
)

@Composable
private fun RemoteQuestionsContent(state: RemoteTeacherUiState) {
    val letters = listOf("A", "B", "C", "D")
    val statusColors = LocalNexusStatusColors.current
    var selectedCreatorId by remember { mutableStateOf<Long?>(null) }

    val folders = remember(state.questions, state.staffFolders) {
        val grouped = state.questions.groupBy { it.createdByUserId }
        val knownIds = state.staffFolders.map { it.userId }.toSet()
        val staffEntries = state.staffFolders.map { staff ->
            RemoteQuestionFolder(
                creatorUserId = staff.userId,
                creatorName = staff.displayName.ifBlank { "Unknown" },
                creatorUsername = staff.username,
                creatorRole = staff.role,
                questions = grouped[staff.userId].orEmpty(),
            )
        }
        val orphanedEntries = grouped
            .filterKeys { it !in knownIds }
            .map { (creatorId, creatorQuestions) ->
                val sample = creatorQuestions.first()
                RemoteQuestionFolder(
                    creatorUserId = creatorId,
                    creatorName = sample.createdByName.ifBlank { "Unknown" },
                    creatorUsername = sample.createdByUsername,
                    creatorRole = sample.createdByRole,
                    questions = creatorQuestions,
                )
            }
        (staffEntries + orphanedEntries).sortedWith(
            compareBy<RemoteQuestionFolder>(
                { if (it.creatorRole == "TEACHER") 0 else 1 },
                { it.creatorName.lowercase() },
            ),
        )
    }

    val selectedFolder = remember(folders, selectedCreatorId) {
        selectedCreatorId?.let { id -> folders.firstOrNull { it.creatorUserId == id } }
    }

    LaunchedEffect(folders, selectedCreatorId) {
        if (selectedCreatorId != null && folders.none { it.creatorUserId == selectedCreatorId }) {
            selectedCreatorId = null
        }
    }

    if (selectedFolder != null) {
        BackHandler { selectedCreatorId = null }
    }

    if (folders.isEmpty()) {
        EmptyStateCard(
            icon = Icons.Outlined.Quiz,
            title = "No questions on Host yet",
            subtitle = "Tap + to add 1-mark MCQ questions straight into the Host phone's database.",
            modifier = Modifier.padding(16.dp),
        )
    } else if (selectedFolder == null) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(
                    modifier = Modifier.padding(bottom = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Folders by Teacher (${folders.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Tap a teacher folder to view the questions they added.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(folders, key = { it.creatorUserId }) { folder ->
                val countLabel = if (folder.questions.size == 1) "1 question" else "${folder.questions.size} questions"
                Card(
                    onClick = { selectedCreatorId = folder.creatorUserId },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                        .testTag("remote_question_folder_${folder.creatorUserId}"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = "Teacher question folder",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = folder.creatorName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (folder.creatorRole.isNotBlank()) {
                                    StatusPill(
                                        text = folder.creatorRole,
                                        containerColor = if (folder.creatorRole == "TEACHER") {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        },
                                        contentColor = if (folder.creatorRole == "TEACHER") {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                            Text(
                                text = buildString {
                                    if (folder.creatorUsername.isNotBlank()) {
                                        append("@${folder.creatorUsername} • ")
                                    }
                                    append(countLabel)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Open folder",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(
                            onClick = { selectedCreatorId = null },
                            modifier = Modifier.testTag("remote_question_folder_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back to teacher folders",
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedFolder.creatorName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = buildString {
                                    if (selectedFolder.creatorUsername.isNotBlank()) {
                                        append("@${selectedFolder.creatorUsername} • ")
                                    }
                                    append(
                                        if (selectedFolder.questions.size == 1) "1 question"
                                        else "${selectedFolder.questions.size} questions",
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (selectedFolder.creatorRole.isNotBlank()) {
                            StatusPill(
                                text = selectedFolder.creatorRole,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Spacer(Modifier.size(8.dp))
                        }
                    }
                }
            }
            if (selectedFolder.questions.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Outlined.Quiz,
                        title = "No questions in this folder yet",
                        subtitle = "Questions added by ${selectedFolder.creatorName} will appear here automatically.",
                    )
                }
            }
            items(selectedFolder.questions, key = { it.id }) { q ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(q.prompt, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "Added by: ${q.createdByName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        q.options.forEachIndexed { idx, text ->
                            val isCorrect = idx == q.correctOptionIndex
                            Text(
                                text = "${letters.getOrElse(idx) { "?" }}. $text${if (isCorrect) "  ✓" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isCorrect) statusColors.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (isCorrect) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteResultsContent(
    state: RemoteTeacherUiState,
    onExportCsv: () -> Unit,
) {
    val overview = state.overview
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (overview == null || overview.standby) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.Assessment,
                    title = "No results yet",
                    subtitle = "Results appear here once a test is hosted and students join.",
                )
            }
        } else {
            item {
                OutlinedButton(
                    onClick = onExportCsv,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(Icons.Outlined.FileDownload, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("Export Results CSV")
                }
            }
            if (overview.participants.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Outlined.Assessment,
                        title = "No student attempts yet",
                        subtitle = "Submitted and auto-submitted student scores will appear here.",
                    )
                }
            } else {
                items(overview.participants, key = { it.studentUserId }) { p ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.displayName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "@${p.username} • ${p.status} • Violations: ${p.violationCount}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = p.score?.let { "$it/${p.totalQuestions}" } ?: "—",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteAddQuestionDialog(
    isSaving: Boolean = false,
    serverError: String? = null,
    onDismiss: () -> Unit,
    onSave: (prompt: String, options: List<String>, correctIdx: Int) -> Unit,
) {
    var prompt by remember { mutableStateOf("") }
    var optA by remember { mutableStateOf("") }
    var optB by remember { mutableStateOf("") }
    var optC by remember { mutableStateOf("") }
    var optD by remember { mutableStateOf("") }
    var correctIdx by remember { mutableIntStateOf(0) }
    var localError by remember { mutableStateOf<String?>(null) }
    val letters = listOf("A", "B", "C", "D")
    val displayError = localError ?: serverError

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add MCQ Question (1 Mark)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(value = prompt, onValueChange = { prompt = it; localError = null }, label = { Text("Question Prompt") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = optA, onValueChange = { optA = it; localError = null }, label = { Text("Option A") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = optB, onValueChange = { optB = it; localError = null }, label = { Text("Option B") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = optC, onValueChange = { optC = it; localError = null }, label = { Text("Option C") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = optD, onValueChange = { optD = it; localError = null }, label = { Text("Option D") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Correct Answer", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    letters.forEachIndexed { idx, letter ->
                        FilterChip(
                            selected = correctIdx == idx,
                            onClick = { correctIdx = idx },
                            label = { Text(letter) },
                        )
                    }
                }
                displayError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving,
                onClick = {
                    val opts = listOf(optA, optB, optC, optD)
                    when {
                        prompt.trim().length < 4 -> localError = "Question text must be at least 4 characters."
                        opts.any { it.trim().isEmpty() } -> localError = "All 4 options (A, B, C, D) are required."
                        else -> {
                            localError = null
                            onSave(prompt, opts, correctIdx)
                        }
                    }
                },
            ) {
                if (isSaving) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                    Text("Save")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun RemoteCreateTestDialog(
    state: RemoteTeacherUiState,
    onDismiss: () -> Unit,
    onSave: (title: String, durationMinutes: Int, questionIds: List<Long>) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var minutesText by remember { mutableStateOf("15") }
    var selectedIds by remember { mutableStateOf(state.questions.map { it.id }.toSet()) }
    var localError by remember { mutableStateOf<String?>(null) }
    val displayError = localError ?: state.errorMessage

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Test") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        localError = null
                    },
                    label = { Text("Test Title") },
                    placeholder = { Text("e.g. ECE Quiz 1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("remote_test_title_input"),
                )
                OutlinedTextField(
                    value = minutesText,
                    onValueChange = {
                        minutesText = it.filter { ch -> ch.isDigit() }
                        localError = null
                    },
                    label = { Text("Time Limit (minutes)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Questions (${selectedIds.size}/${state.questions.size})",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    if (state.questions.isNotEmpty()) {
                        TextButton(onClick = {
                            selectedIds = if (selectedIds.size == state.questions.size) {
                                emptySet()
                            } else {
                                state.questions.map { it.id }.toSet()
                            }
                            localError = null
                        }) {
                            Text(if (selectedIds.size == state.questions.size) "Clear" else "Select All")
                        }
                    }
                }
                if (state.questions.isEmpty()) {
                    Text(
                        "Add at least 1 question in the Questions tab first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    state.questions.forEach { q ->
                        val checked = q.id in selectedIds
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedIds = if (checked) selectedIds - q.id else selectedIds + q.id
                                    localError = null
                                }
                                .padding(vertical = 2.dp),
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    selectedIds = if (it) selectedIds + q.id else selectedIds - q.id
                                    localError = null
                                },
                            )
                            Text(
                                text = q.prompt,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                displayError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !state.isRefreshing,
                onClick = {
                    val mins = minutesText.toIntOrNull() ?: 0
                    when {
                        state.questions.isEmpty() -> localError = "Add at least 1 question in the Questions tab first."
                        title.trim().length < 3 -> localError = "Test title must be at least 3 characters."
                        mins !in 1..300 -> localError = "Time limit must be between 1 and 300 minutes."
                        selectedIds.isEmpty() -> localError = "Select at least 1 question for this test."
                        else -> {
                            localError = null
                            onSave(title, mins, selectedIds.toList())
                        }
                    }
                },
                modifier = Modifier.testTag("remote_create_test_confirm"),
            ) {
                if (state.isRefreshing) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                    Text("Create Test")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
