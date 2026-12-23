package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.QuestionEntity
import com.example.data.model.TestStatus
import com.example.data.model.TestWithCount
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalNexusStatusColors

private val OPTION_LETTERS = listOf("A", "B", "C", "D")

@Composable
fun QuestionsTab(
    questions: List<QuestionEntity>,
    errorMessage: String? = null,
    onClearError: () -> Unit = {},
    onSaveQuestion: (id: Long, prompt: String, options: List<String>, correctIndex: Int, onDone: () -> Unit) -> Unit,
    onDeleteQuestion: (Long) -> Unit,
) {
    var editing by remember { mutableStateOf<QuestionEntity?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<QuestionEntity?>(null) }
    val statusColors = LocalNexusStatusColors.current

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreate = true },
                modifier = Modifier.testTag("add_question_fab"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add question")
            }
        },
    ) { padding ->
        if (questions.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Outlined.Quiz,
                title = "Question bank is empty",
                subtitle = "Create 1-mark multiple-choice questions here. Correct answers stay strictly on this host phone.",
                modifier = Modifier
                    .padding(padding)
                    .padding(16.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(questions, key = { it.id }) { q ->
                    val opts = listOf(q.optionA, q.optionB, q.optionC, q.optionD)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = q.prompt,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                StatusPill(
                                    text = "1 MARK",
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                            opts.forEachIndexed { idx, opt ->
                                val isCorrect = idx == q.correctOptionIndex
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "${OPTION_LETTERS[idx]}.",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (isCorrect) statusColors.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = opt,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (isCorrect) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isCorrect) statusColors.success else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (isCorrect) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Correct option",
                                            tint = statusColors.success,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                IconButton(onClick = { editing = q }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Edit,
                                        contentDescription = "Edit question",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                IconButton(onClick = { deleteTarget = q }) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete question",
                                        tint = statusColors.danger,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate || editing != null) {
        QuestionEditorDialog(
            initial = editing,
            serverError = errorMessage,
            onDismiss = {
                onClearError()
                showCreate = false
                editing = null
            },
            onSave = { prompt, options, correct ->
                onClearError()
                onSaveQuestion(editing?.id ?: 0L, prompt, options, correct) {
                    showCreate = false
                    editing = null
                }
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Question?") },
            text = { Text("Remove this question from the bank and any linked draft tests?") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = statusColors.danger),
                    onClick = {
                        onDeleteQuestion(target.id)
                        deleteTarget = null
                    },
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun QuestionEditorDialog(
    initial: QuestionEntity?,
    serverError: String? = null,
    onDismiss: () -> Unit,
    onSave: (prompt: String, options: List<String>, correctIndex: Int) -> Unit,
) {
    var prompt by remember { mutableStateOf(initial?.prompt.orEmpty()) }
    var optA by remember { mutableStateOf(initial?.optionA.orEmpty()) }
    var optB by remember { mutableStateOf(initial?.optionB.orEmpty()) }
    var optC by remember { mutableStateOf(initial?.optionC.orEmpty()) }
    var optD by remember { mutableStateOf(initial?.optionD.orEmpty()) }
    var correctIndex by remember { mutableIntStateOf(initial?.correctOptionIndex ?: 0) }
    var localError by remember { mutableStateOf<String?>(null) }
    val displayError = localError ?: serverError

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New MCQ Question" else "Edit Question") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("Question Prompt") },
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("question_prompt_input"),
                )
                OutlinedTextField(
                    value = optA,
                    onValueChange = { optA = it },
                    label = { Text("Option A") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = optB,
                    onValueChange = { optB = it },
                    label = { Text("Option B") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = optC,
                    onValueChange = { optC = it },
                    label = { Text("Option C") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = optD,
                    onValueChange = { optD = it },
                    label = { Text("Option D") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Correct Answer", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OPTION_LETTERS.forEachIndexed { idx, letter ->
                        FilterChip(
                            selected = correctIndex == idx,
                            onClick = { correctIndex = idx },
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
                onClick = {
                    val opts = listOf(optA, optB, optC, optD)
                    when {
                        prompt.trim().length < 4 -> localError = "Question text must be at least 4 characters."
                        opts.any { it.trim().isEmpty() } -> localError = "All 4 options (A, B, C, D) are required."
                        else -> {
                            localError = null
                            onSave(prompt, opts, correctIndex)
                        }
                    }
                },
                modifier = Modifier.testTag("question_save_button"),
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun TestsTab(
    tests: List<TestWithCount>,
    questions: List<QuestionEntity>,
    activeHostedTestId: Long?,
    errorMessage: String? = null,
    onClearError: () -> Unit = {},
    onCreateTest: (title: String, durationMinutes: Int, questionIds: List<Long>, onDone: () -> Unit) -> Unit,
    onHostTest: (Long) -> Unit,
    onViewResults: (Long) -> Unit,
    onDeleteTest: (Long) -> Unit,
) {
    var showCreate by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<TestWithCount?>(null) }
    val statusColors = LocalNexusStatusColors.current

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreate = true },
                modifier = Modifier.testTag("add_test_fab"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Create test")
            }
        },
    ) { padding ->
        if (tests.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Outlined.Timer,
                title = "No tests created yet",
                subtitle = "Bundle questions from your bank into a timed test session, then host it over your offline hotspot.",
                modifier = Modifier
                    .padding(padding)
                    .padding(16.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(tests, key = { it.id }) { test ->
                    val isCurrentlyHosted = test.id == activeHostedTestId
                    val (pillBg, pillFg) = when (test.status) {
                        TestStatus.DRAFT -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                        TestStatus.LOBBY -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                        TestStatus.ACTIVE -> statusColors.successContainer to statusColors.onSuccessContainer
                        TestStatus.ENDED -> statusColors.warningContainer to statusColors.onWarningContainer
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (isCurrentlyHosted) 2.dp else 1.dp,
                                color = if (isCurrentlyHosted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                shape = RoundedCornerShape(18.dp),
                            ),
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
                                    text = test.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                StatusPill(
                                    text = if (isCurrentlyHosted) "HOSTING" else test.status.name,
                                    containerColor = pillBg,
                                    contentColor = pillFg,
                                )
                            }
                            Text(
                                text = "${test.questionCount} questions • ${test.durationMinutes} min limit • ${test.questionCount} marks",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(
                                    onClick = { onHostTest(test.id) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("host_test_${test.id}"),
                                ) {
                                    Icon(Icons.Rounded.WifiTethering, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text(if (isCurrentlyHosted) "Open Host" else "Host")
                                }
                                OutlinedButton(
                                    onClick = { onViewResults(test.id) },
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Icon(Icons.Outlined.Assessment, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text("Results")
                                }
                                IconButton(onClick = { deleteTarget = test }) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete test",
                                        tint = statusColors.danger,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        CreateTestDialog(
            questions = questions,
            serverError = errorMessage,
            onDismiss = {
                onClearError()
                showCreate = false
            },
            onCreate = { title, mins, qIds ->
                onClearError()
                onCreateTest(title, mins, qIds) { showCreate = false }
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Test?") },
            text = { Text("Delete \"${target.title}\" and all associated results and violation logs?") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = statusColors.danger),
                    onClick = {
                        onDeleteTest(target.id)
                        deleteTarget = null
                    },
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun CreateTestDialog(
    questions: List<QuestionEntity>,
    serverError: String? = null,
    onDismiss: () -> Unit,
    onCreate: (title: String, durationMinutes: Int, questionIds: List<Long>) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var durationText by remember { mutableStateOf("15") }
    val selectedIds = remember { mutableStateListOf<Long>() }
    var localError by remember { mutableStateOf<String?>(null) }
    val displayError = localError ?: serverError

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Timed Test") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Test Title") },
                    placeholder = { Text("e.g. Midterm Physics Quiz") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_test_title"),
                )
                OutlinedTextField(
                    value = durationText,
                    onValueChange = { durationText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Time Limit (minutes)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_test_duration"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Questions (${selectedIds.size} selected)",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    if (questions.isNotEmpty()) {
                        TextButton(onClick = {
                            if (selectedIds.size == questions.size) {
                                selectedIds.clear()
                            } else {
                                selectedIds.clear()
                                selectedIds.addAll(questions.map { it.id })
                            }
                        }) {
                            Text(if (selectedIds.size == questions.size) "Clear" else "Select All")
                        }
                    }
                }
                if (questions.isEmpty()) {
                    Text(
                        text = "Add at least one question in the Questions tab first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp),
                    ) {
                        items(questions, key = { it.id }) { q ->
                            val checked = q.id in selectedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (checked) selectedIds.remove(q.id) else selectedIds.add(q.id)
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        if (it) {
                                            if (q.id !in selectedIds) selectedIds.add(q.id)
                                        } else {
                                            selectedIds.remove(q.id)
                                        }
                                    },
                                )
                                Text(
                                    text = q.prompt,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                            }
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
                onClick = {
                    val mins = durationText.toIntOrNull() ?: 0
                    when {
                        questions.isEmpty() -> localError = "Add at least 1 question in the Questions tab first."
                        title.trim().length < 3 -> localError = "Test title must be at least 3 characters."
                        mins !in 1..300 -> localError = "Time limit must be between 1 and 300 minutes."
                        selectedIds.isEmpty() -> localError = "Select at least 1 question for this test."
                        else -> {
                            localError = null
                            onCreate(title, mins, selectedIds.toList())
                        }
                    }
                },
                modifier = Modifier.testTag("create_test_confirm"),
            ) { Text("Create Test") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
