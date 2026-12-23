package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ParticipantStatus
import com.example.ui.components.ErrorBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.formatCountdown
import com.example.ui.components.formatDateTime
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalNexusStatusColors
import com.example.ui.viewmodel.AnswerSyncState
import com.example.ui.viewmodel.StudentUiState

private val CHOICE_LABELS = listOf("A", "B", "C", "D")

@Composable
fun StudentConnectingScreen(
    stepText: String,
    onCancel: () -> Unit,
) {
    BackHandler { onCancel() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(18.dp))
        Text("Connecting to Host...", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            text = stepText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        OutlinedButton(onClick = onCancel) { Text("Cancel") }
    }
}

@Composable
fun StudentLoginScreen(
    state: StudentUiState,
    onClearError: () -> Unit,
    onLogin: (String, String) -> Unit,
    onDisconnect: () -> Unit,
) {
    BackHandler { onDisconnect() }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val statusColors = LocalNexusStatusColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDisconnect) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
            }
            Text("Student Sign In", style = MaterialTheme.typography.headlineSmall)
        }

        Surface(
            color = statusColors.successContainer,
            contentColor = statusColors.onSuccessContainer,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Outlined.Wifi, contentDescription = null)
                Column {
                    Text(
                        text = state.qrPayload?.testTitle ?: "Connected to Host",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Hotspot: ${state.qrPayload?.ssid.orEmpty()} (${state.qrPayload?.host.orEmpty()})",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        ErrorBanner(message = state.errorMessage, onDismiss = onClearError)

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(20.dp),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Log in with your Student account", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("student_login_username"),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("student_login_password"),
                )
                Button(
                    onClick = { onLogin(username, password) },
                    enabled = !state.isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("student_login_submit"),
                ) {
                    if (state.isBusy) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
                    } else {
                        Text("Join Test Lobby")
                    }
                }
            }
        }
    }
}

@Composable
fun StudentLobbyScreen(
    state: StudentUiState,
    onLeave: () -> Unit,
) {
    BackHandler { onLeave() }
    val exam = state.examState
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        StatusPill(
            text = "CONNECTED • ${state.studentUser?.displayName.orEmpty()}",
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = exam?.testTitle ?: state.qrPayload?.testTitle ?: "Exam Lobby",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "${exam?.totalQuestions ?: 0} questions • ${exam?.durationMinutes ?: 0} minute limit • 1 mark each",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        CircularProgressIndicator(modifier = Modifier.size(36.dp))
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Waiting for the teacher to start the test...",
            style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Keep Nexus open. When the test begins, Android will ask you to pin the screen.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        OutlinedButton(onClick = onLeave) { Text("Leave Lobby") }
    }
}

@Composable
fun StudentPinGateScreen(
    state: StudentUiState,
    isPinned: Boolean,
    onRequestPin: () -> Unit,
    onLeave: () -> Unit,
) {
    BackHandler { onLeave() }
    val statusColors = LocalNexusStatusColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.PushPin,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
            )
        }
        Spacer(Modifier.height(18.dp))
        Text("Pin Screen to Begin", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text(
            text = "The test has started! Tap below and tap \"Got it / OK\" on Android's Screen Pinning prompt. Questions unlock only after pinning is confirmed.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = statusColors.warningContainer),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Outlined.Security, contentDescription = null, tint = statusColors.onWarningContainer)
                Text(
                    text = "Unpinning or leaving Nexus during the test alerts the teacher, logs a violation, and auto-submits your answers immediately.",
                    style = MaterialTheme.typography.bodySmall,
                    color = statusColors.onWarningContainer,
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        Button(
            onClick = onRequestPin,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("start_pin_screen_button"),
        ) {
            Icon(Icons.Outlined.PushPin, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text(if (isPinned) "Entering Exam..." else "Pin Screen & Start Test")
        }

        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onLeave) { Text("Cancel & Disconnect") }
    }
}

@Composable
fun StudentExamScreen(
    state: StudentUiState,
    onSelectAnswer: (questionId: Long, optionIndex: Int) -> Unit,
    onNavigateQuestion: (Int) -> Unit,
    onSubmit: () -> Unit,
    onClearError: () -> Unit,
) {
    // Prevent casual accidental back exit while exam is active
    BackHandler { }

    val exam = state.examState ?: return
    val questions = exam.questions
    val statusColors = LocalNexusStatusColors.current
    var showSubmitConfirm by remember { mutableStateOf(false) }

    val timerBg = when {
        state.remainingSeconds <= 30 -> statusColors.dangerContainer
        state.remainingSeconds <= 120 -> statusColors.warningContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val timerFg = when {
        state.remainingSeconds <= 30 -> statusColors.onDangerContainer
        state.remainingSeconds <= 120 -> statusColors.onWarningContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    val safeIndex = state.currentQuestionIndex.coerceIn(0, (questions.size - 1).coerceAtLeast(0))
    val currentQuestion = questions.getOrNull(safeIndex)
    val answeredCount = questions.count { state.selectedAnswers.containsKey(it.id) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Top locked bar with timer
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusPill(
                text = "PINNED",
                containerColor = statusColors.successContainer,
                contentColor = statusColors.onSuccessContainer,
                icon = Icons.Outlined.PushPin,
            )
            Surface(
                color = timerBg,
                contentColor = timerFg,
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(
                    text = formatCountdown(state.remainingSeconds),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        // Question jump strip
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
        ) {
            itemsIndexed(questions) { idx, q ->
                val isCurrent = idx == safeIndex
                val isAnswered = state.selectedAnswers.containsKey(q.id)
                val bg = when {
                    isCurrent -> MaterialTheme.colorScheme.primary
                    isAnswered -> statusColors.successContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }
                val fg = when {
                    isCurrent -> Color.White
                    isAnswered -> statusColors.onSuccessContainer
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(
                    color = bg,
                    contentColor = fg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .size(48.dp)
                        .clickable { onNavigateQuestion(idx) },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "${idx + 1}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        ErrorBanner(message = state.errorMessage, onDismiss = onClearError)

        if (currentQuestion != null) {
            val selectedOpt = state.selectedAnswers[currentQuestion.id]
            val syncState = state.answerSyncStates[currentQuestion.id]

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Question ${safeIndex + 1} of ${questions.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            when (syncState) {
                                AnswerSyncState.SAVING -> Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Text("Saving...", style = MaterialTheme.typography.labelSmall)
                                }
                                AnswerSyncState.SAVED -> Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(Icons.Rounded.CloudDone, contentDescription = null, tint = statusColors.success, modifier = Modifier.size(14.dp))
                                    Text("Saved", style = MaterialTheme.typography.labelSmall, color = statusColors.success)
                                }
                                AnswerSyncState.ERROR -> Text("Save failed", style = MaterialTheme.typography.labelSmall, color = statusColors.danger)
                                null -> Unit
                            }
                        }
                        Text(
                            text = currentQuestion.prompt,
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                }

                currentQuestion.options.forEachIndexed { optIdx, text ->
                    val chosen = selectedOpt == optIdx
                    Surface(
                        color = if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (chosen) 2.dp else 1.dp,
                                color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                shape = RoundedCornerShape(16.dp),
                            )
                            .clickable { onSelectAnswer(currentQuestion.id, optIdx) }
                            .testTag("exam_option_${CHOICE_LABELS[optIdx]}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = CHOICE_LABELS.getOrElse(optIdx) { "?" },
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = if (chosen) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = text,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        // Bottom Prev / Next / Submit bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = { onNavigateQuestion(safeIndex - 1) },
                enabled = safeIndex > 0,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
            ) {
                Text("Previous")
            }
            if (safeIndex < questions.lastIndex) {
                Button(
                    onClick = { onNavigateQuestion(safeIndex + 1) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                ) {
                    Text("Next")
                }
            } else {
                Button(
                    onClick = { showSubmitConfirm = true },
                    enabled = !state.isSubmitting,
                    colors = ButtonDefaults.buttonColors(containerColor = statusColors.success),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("exam_submit_button"),
                ) {
                    Text("Submit ($answeredCount/${questions.size})")
                }
            }
        }
    }

    if (showSubmitConfirm) {
        val unanswered = questions.size - answeredCount
        AlertDialog(
            onDismissRequest = { showSubmitConfirm = false },
            title = { Text("Submit Test?") },
            text = {
                Text(
                    if (unanswered > 0) {
                        "You have $unanswered unanswered question(s). Only one attempt is allowed."
                    } else {
                        "All questions answered! Submit now to view your final score. Only one attempt is allowed."
                    },
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSubmitConfirm = false
                        onSubmit()
                    },
                ) { Text("Submit Now") }
            },
            dismissButton = {
                TextButton(onClick = { showSubmitConfirm = false }) { Text("Keep Working") }
            },
        )
    }
}

@Composable
fun StudentResultScreen(
    state: StudentUiState,
    onDone: () -> Unit,
) {
    val exam = state.examState
    val statusColors = LocalNexusStatusColors.current
    val wasAuto = exam?.participantStatus == ParticipantStatus.AUTO_SUBMITTED || state.autoSubmitReason != null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(if (wasAuto) statusColors.warningContainer else statusColors.successContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (wasAuto) Icons.Rounded.Warning else Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = if (wasAuto) statusColors.onWarningContainer else statusColors.onSuccessContainer,
                modifier = Modifier.size(40.dp),
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = if (wasAuto) "Test Auto-Submitted" else "Test Submitted",
            style = MaterialTheme.typography.headlineSmall,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = exam?.testTitle ?: state.qrPayload?.testTitle.orEmpty(),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (!state.autoSubmitReason.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            Surface(
                color = statusColors.dangerContainer,
                contentColor = statusColors.onDangerContainer,
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(
                    text = state.autoSubmitReason,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        Spacer(Modifier.height(24.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("YOUR SCORE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = if (exam?.score != null) "${exam.score} / ${exam.totalQuestions}" else "Recorded",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Submitted: ${formatDateTime(exam?.submittedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onDone,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("student_done_button"),
        ) {
            Text("Done & Disconnect")
        }
    }
}
