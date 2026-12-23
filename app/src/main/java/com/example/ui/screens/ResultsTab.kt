package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.HostParticipantDetail
import com.example.data.model.ParticipantStatus
import com.example.data.model.TestWithCount
import com.example.data.model.ViolationLogItem
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.InfoBanner
import com.example.ui.components.MetricCard
import com.example.ui.components.StatusPill
import com.example.ui.components.formatDateTime
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalNexusStatusColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ResultFilter(val label: String) {
    ALL("All"),
    SUBMITTED("Submitted"),
    VIOLATIONS("Violations"),
    ACTIVE("In Progress"),
}

@Composable
fun ResultsTab(
    tests: List<TestWithCount>,
    selectedTestId: Long?,
    participants: List<HostParticipantDetail>,
    violations: List<ViolationLogItem>,
    onSelectTest: (Long) -> Unit,
    onGenerateCsv: suspend (Long) -> Pair<String, String>,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val statusColors = LocalNexusStatusColors.current

    var filter by remember { mutableStateOf(ResultFilter.ALL) }
    var expandedStudentId by remember { mutableStateOf<Long?>(null) }
    var pendingCsvContent by remember { mutableStateOf<String?>(null) }
    var exportMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(tests, selectedTestId) {
        if (selectedTestId == null && tests.isNotEmpty()) {
            onSelectTest(tests.first().id)
        }
    }

    val saveCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        val content = pendingCsvContent
        pendingCsvContent = null
        if (uri != null && content != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.openOutputStream(uri)?.use { os ->
                            os.write(content.toByteArray(Charsets.UTF_8))
                            os.flush()
                        }
                        true
                    } catch (_: Exception) {
                        false
                    }
                }
                exportMessage = if (ok) {
                    "CSV results exported successfully."
                } else {
                    "Failed to save CSV file to the selected location."
                }
            }
        }
    }

    val filtered = remember(participants, filter) {
        when (filter) {
            ResultFilter.ALL -> participants
            ResultFilter.SUBMITTED -> participants.filter {
                it.status == ParticipantStatus.SUBMITTED || it.status == ParticipantStatus.AUTO_SUBMITTED
            }
            ResultFilter.VIOLATIONS -> participants.filter { it.violationCount > 0 }
            ResultFilter.ACTIVE -> participants.filter {
                it.status == ParticipantStatus.JOINED || it.status == ParticipantStatus.IN_PROGRESS
            }
        }
    }

    val gradedScores = remember(participants) { participants.mapNotNull { it.score } }
    val avgScore = remember(gradedScores) {
        if (gradedScores.isEmpty()) "—" else "%.1f".format(gradedScores.average())
    }
    val highScore = remember(gradedScores) {
        if (gradedScores.isEmpty()) "—" else gradedScores.max().toString()
    }

    val violationsByStudent = remember(violations) { violations.groupBy { it.studentUserId } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            InfoBanner(
                message = exportMessage,
                isWarning = exportMessage?.startsWith("Failed") == true,
                onDismiss = { exportMessage = null },
            )
        }

        if (tests.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.Assessment,
                    title = "No tests yet",
                    subtitle = "Results, submission times, violation logs, and CSV export appear here after you host a test.",
                )
            }
            return@LazyColumn
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(tests, key = { it.id }) { t ->
                    FilterChip(
                        selected = t.id == selectedTestId,
                        onClick = { onSelectTest(t.id) },
                        label = { Text(t.title) },
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricCard("Students", participants.size.toString(), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                MetricCard("Avg", avgScore, statusColors.success, Modifier.weight(1f))
                MetricCard("Top", highScore, MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                MetricCard(
                    "Alerts",
                    violations.size.toString(),
                    if (violations.isNotEmpty()) statusColors.danger else MaterialTheme.colorScheme.onSurfaceVariant,
                    Modifier.weight(1f),
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(ResultFilter.entries) { item ->
                        FilterChip(
                            selected = filter == item,
                            onClick = { filter = item },
                            label = { Text(item.label) },
                        )
                    }
                }
                Spacer(Modifier.size(8.dp))
                Button(
                    onClick = {
                        val tid = selectedTestId ?: return@Button
                        scope.launch {
                            val (fileName, csv) = onGenerateCsv(tid)
                            pendingCsvContent = csv
                            saveCsvLauncher.launch(fileName)
                        }
                    },
                    enabled = selectedTestId != null && participants.isNotEmpty(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("export_csv_button"),
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("CSV")
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.Assessment,
                    title = "No matching student records",
                    subtitle = "Students who join or submit this test will appear here with marks, times, and violations.",
                )
            }
        } else {
            items(filtered, key = { it.participantId }) { row ->
                val studentViolations = violationsByStudent[row.studentUserId].orEmpty()
                val expanded = expandedStudentId == row.studentUserId

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                        .clickable {
                            expandedStudentId = if (expanded) null else row.studentUserId
                        },
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(row.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "@${row.username}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = if (row.score != null) "${row.score}/${row.totalQuestions}" else "—/${row.totalQuestions}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Submitted: ${formatDateTime(row.submittedAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (row.violationCount > 0) {
                                    StatusPill(
                                        text = "${row.violationCount} VIOLATION${if (row.violationCount > 1) "S" else ""}",
                                        containerColor = statusColors.dangerContainer,
                                        contentColor = statusColors.onDangerContainer,
                                        icon = Icons.Rounded.Warning,
                                    )
                                }
                                StatusPill(
                                    text = row.status.name.replace("_", " "),
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        if (expanded) {
                            HorizontalDivider()
                            Text(
                                text = "Joined: ${formatDateTime(row.joinedAt)} • Answered: ${row.answeredCount}/${row.totalQuestions}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (studentViolations.isNotEmpty()) {
                                studentViolations.forEach { v ->
                                    Text(
                                        text = "• ${formatTimestamp(v.timestamp)} — ${v.reason.label}: ${v.detail}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = statusColors.danger,
                                    )
                                }
                            } else {
                                Text(
                                    text = "No screen lock violations recorded.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = statusColors.success,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
