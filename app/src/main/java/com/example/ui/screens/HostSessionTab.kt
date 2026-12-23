package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.model.HostingMode
import com.example.data.model.NexusQrPayload
import com.example.data.model.ParticipantStatus
import com.example.data.model.TestStatus
import com.example.data.model.TestWithCount
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.MetricCard
import com.example.ui.components.MonoFieldRow
import com.example.ui.components.StatusPill
import com.example.ui.components.formatCountdown
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalNexusStatusColors
import com.example.ui.viewmodel.HostingUiState

@Composable
fun HostSessionTab(
    hosting: HostingUiState,
    tests: List<TestWithCount>,
    onHostTest: (testId: Long, mode: HostingMode, routerSsid: String, routerPassword: String, maxStudents: Int) -> Unit,
    onStartPortalOnly: (mode: HostingMode, routerSsid: String, routerPassword: String, maxStudents: Int) -> Unit,
    onStartTest: () -> Unit,
    onEndTest: () -> Unit,
    onStopHotspot: () -> Unit,
    onRegenerateToken: () -> Unit,
    onDismissError: () -> Unit,
    onDismissAlert: () -> Unit,
) {
    val context = LocalContext.current
    val statusColors = LocalNexusStatusColors.current
    var pendingHostTestId by remember { mutableStateOf<Long?>(null) }
    var permissionError by remember { mutableStateOf<String?>(null) }

    var selectedMode by remember { mutableStateOf(HostingMode.ROUTER) }
    var routerSsid by remember { mutableStateOf("") }
    var routerPassword by remember { mutableStateOf("") }
    var maxStudentsText by remember { mutableStateOf(NexusQrPayload.DEFAULT_MAX_STUDENTS.toString()) }

    val requiredPermissions = remember {
        buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
            }
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val criticalGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            results[Manifest.permission.NEARBY_WIFI_DEVICES] == true ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED
        } else {
            results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }

        val maxCap = (maxStudentsText.toIntOrNull() ?: NexusQrPayload.DEFAULT_MAX_STUDENTS).coerceIn(1, 200)
        if (criticalGranted) {
            permissionError = null
            pendingHostTestId?.let { id ->
                if (id > 0L) {
                    onHostTest(id, selectedMode, routerSsid, routerPassword, maxCap)
                } else {
                    onStartPortalOnly(selectedMode, routerSsid, routerPassword, maxCap)
                }
            }
        } else {
            permissionError = "Nearby Wi-Fi / Location permission is required to start Android's LocalOnlyHotspot."
        }
        pendingHostTestId = null
    }

    fun launchHost(testId: Long) {
        val maxCap = (maxStudentsText.toIntOrNull() ?: NexusQrPayload.DEFAULT_MAX_STUDENTS).coerceIn(1, 200)
        if (selectedMode == HostingMode.ROUTER) {
            permissionError = null
            onHostTest(testId, HostingMode.ROUTER, routerSsid, routerPassword, maxCap)
            return
        }
        val hasCritical = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
        if (hasCritical) {
            permissionError = null
            if (testId > 0L) {
                onHostTest(testId, HostingMode.HOTSPOT, "", "", maxCap)
            } else {
                onStartPortalOnly(HostingMode.HOTSPOT, "", "", maxCap)
            }
        } else {
            pendingHostTestId = testId
            permLauncher.launch(requiredPermissions)
        }
    }

    fun launchPortalOnly() {
        val maxCap = (maxStudentsText.toIntOrNull() ?: NexusQrPayload.DEFAULT_MAX_STUDENTS).coerceIn(1, 200)
        if (selectedMode == HostingMode.ROUTER) {
            permissionError = null
            onStartPortalOnly(HostingMode.ROUTER, routerSsid, routerPassword, maxCap)
            return
        }
        launchHost(-1L)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            ErrorBanner(
                message = permissionError ?: hosting.error,
                onDismiss = {
                    permissionError = null
                    onDismissError()
                },
            )
        }

        // Real-time violation alert banner
        hosting.latestAlert?.let { alert ->
            item {
                Surface(
                    color = statusColors.danger,
                    contentColor = Color.White,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("teacher_violation_alert_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "VIOLATION ALERT • ${alert.studentName}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "${alert.reason.label} at ${formatTimestamp(alert.timestamp)} — auto-submitted.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        IconButton(onClick = onDismissAlert) {
                            Text("OK", color = Color.White, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        if (hosting.isStarting) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = if (selectedMode == HostingMode.ROUTER) {
                                "Starting embedded exam server on offline Wi-Fi router..."
                            } else {
                                "Starting LocalOnlyHotspot & embedded exam server..."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        } else if (!hosting.serverRunning) {
            item {
                Text(
                    text = "Launch Offline Exam Server",
                    style = MaterialTheme.typography.titleLarge,
                )
            }

            // Network mode selector (Offline Wi-Fi Router for 61 students vs Phone Hotspot)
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
                        Text("Network Mode", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = selectedMode == HostingMode.ROUTER,
                                onClick = { selectedMode = HostingMode.ROUTER },
                                leadingIcon = { Icon(Icons.Outlined.Router, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Wi-Fi Router (61)", maxLines = 1) },
                                modifier = Modifier.testTag("mode_router_chip"),
                            )
                            FilterChip(
                                selected = selectedMode == HostingMode.HOTSPOT,
                                onClick = { selectedMode = HostingMode.HOTSPOT },
                                leadingIcon = { Icon(Icons.Rounded.WifiTethering, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Hotspot", maxLines = 1) },
                                modifier = Modifier.testTag("mode_hotspot_chip"),
                            )
                        }

                        if (selectedMode == HostingMode.ROUTER) {
                            Text(
                                text = "For 61 students simultaneously: connect this phone and all student phones to an offline Wi-Fi router (internet unplugged). Leave SSID/password blank if students already joined the router.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedTextField(
                                value = routerSsid,
                                onValueChange = { routerSsid = it },
                                label = { Text("Router Wi-Fi Name (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = routerPassword,
                                onValueChange = { routerPassword = it },
                                label = { Text("Router Password (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            Text(
                                text = "Phone Hotspot requires no router, but Android hardware typically limits simultaneous devices to ~8–10 phones.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        OutlinedTextField(
                            value = maxStudentsText,
                            onValueChange = { maxStudentsText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Max Students Allowed") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("max_students_input"),
                        )
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Start Teacher Wi-Fi Portal Now",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = "No test needed yet — start the Wi-Fi server so Teachers on another phone can sign in directly inside the Nexus app on the same Wi-Fi.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        )
                        Button(
                            onClick = { launchPortalOnly() },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("start_portal_only_button"),
                        ) {
                            Icon(Icons.Outlined.Router, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text("Start Wi-Fi Portal (Teacher Login)")
                        }
                    }
                }
            }

            if (tests.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Outlined.QrCode2,
                        title = "Create a test for students",
                        subtitle = "Add MCQ questions in Questions (or let Teachers add them via the Wi-Fi Portal), bundle them in Tests, then launch it here.",
                    )
                }
            } else {
                items(tests, key = { it.id }) { test ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(test.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${test.questionCount} Qs • ${test.durationMinutes} min • ${test.status.name}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Button(
                                onClick = { launchHost(test.id) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("launch_host_${test.id}"),
                            ) {
                                Icon(
                                    if (selectedMode == HostingMode.ROUTER) Icons.Outlined.Router else Icons.Rounded.WifiTethering,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.size(6.dp))
                                Text("Host")
                            }
                        }
                    }
                }
            }
        } else if (hosting.activeTest == null) {
            val info = hosting.hotspotInfo
            val isRouter = hosting.mode == HostingMode.ROUTER
            val port = com.example.network.NexusEmbeddedServer.DEFAULT_PORT
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Teacher Wi-Fi Portal Live",
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.weight(1f),
                            )
                            StatusPill(
                                text = "STANDBY",
                                containerColor = statusColors.successContainer,
                                contentColor = statusColors.onSuccessContainer,
                            )
                        }
                        Text(
                            text = "Teachers on the same Wi-Fi can open the Nexus app and sign in directly — it connects automatically (or enter the Host IP below if needed):",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (info != null) {
                            MonoFieldRow(label = "Host Wi-Fi IP", value = info.hostIp)
                            MonoFieldRow(label = "Wi-Fi Login URL", value = "http://${info.hostIp}:$port")
                            if (info.ssid.isNotBlank()) {
                                MonoFieldRow(label = "Wi-Fi Network", value = info.ssid)
                            }
                            if (info.password.isNotBlank()) {
                                MonoFieldRow(label = "Wi-Fi Password", value = info.password)
                            }
                        }
                        OutlinedButton(
                            onClick = onStopHotspot,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Text(if (isRouter) "Stop Wi-Fi Portal" else "Stop Hotspot")
                        }
                    }
                }
            }
            if (tests.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Outlined.QrCode2,
                        title = "Ready to add questions & tests",
                        subtitle = "Once questions are added from this phone or the Teacher browser, bundle them in Tests to launch a student exam.",
                    )
                }
            } else {
                items(tests, key = { it.id }) { test ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(test.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${test.questionCount} Qs • ${test.durationMinutes} min • ${test.status.name}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Button(
                                onClick = { launchHost(test.id) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("launch_host_${test.id}"),
                            ) {
                                Text("Host")
                            }
                        }
                    }
                }
            }
        } else {
            val activeTest = hosting.activeTest
            val status = TestStatus.fromName(activeTest.status)
            val info = hosting.hotspotInfo
            val isRouter = hosting.mode == HostingMode.ROUTER

            // Active status + timer + Start/End controls
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(activeTest.title, style = MaterialTheme.typography.titleLarge)
                                Text(
                                    text = "${activeTest.durationMinutes} min • ${if (isRouter) "Offline Router" else "Phone Hotspot"} • Cap ${hosting.maxStudents}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            StatusPill(
                                text = status.name,
                                containerColor = when (status) {
                                    TestStatus.ACTIVE -> statusColors.successContainer
                                    TestStatus.ENDED -> statusColors.warningContainer
                                    else -> MaterialTheme.colorScheme.primaryContainer
                                },
                                contentColor = when (status) {
                                    TestStatus.ACTIVE -> statusColors.onSuccessContainer
                                    TestStatus.ENDED -> statusColors.onWarningContainer
                                    else -> MaterialTheme.colorScheme.onPrimaryContainer
                                },
                            )
                        }

                        if (status == TestStatus.ACTIVE) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Time Remaining",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                    Text(
                                        text = formatCountdown(hosting.remainingSeconds),
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            when (status) {
                                TestStatus.LOBBY, TestStatus.DRAFT -> {
                                    Button(
                                        onClick = onStartTest,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("host_start_test_button"),
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                        Spacer(Modifier.size(6.dp))
                                        Text("Start Test")
                                    }
                                }
                                TestStatus.ACTIVE -> {
                                    Button(
                                        onClick = onEndTest,
                                        colors = ButtonDefaults.buttonColors(containerColor = statusColors.danger),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("host_end_test_button"),
                                    ) {
                                        Icon(Icons.Outlined.StopCircle, contentDescription = null)
                                        Spacer(Modifier.size(6.dp))
                                        Text("End Test Now")
                                    }
                                }
                                TestStatus.ENDED -> Unit
                            }
                            OutlinedButton(
                                onClick = onStopHotspot,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.height(48.dp),
                            ) {
                                Text(if (isRouter) "Stop Server" else "Stop Hotspot")
                            }
                        }
                    }
                }
            }

            // QR Code + Credentials
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Student Scan QR", style = MaterialTheme.typography.titleMedium)
                            IconButton(onClick = onRegenerateToken) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Regenerate session token",
                                )
                            }
                        }

                        hosting.qrBitmap?.let { bmp ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.72f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                                    .padding(12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = stringResource(R.string.cd_qr_code),
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }

                        HorizontalDivider()

                        if (info != null) {
                            val port = hosting.qrPayload?.port ?: 8765
                            MonoFieldRow("Mode", if (isRouter) "OFFLINE ROUTER" else "LOCAL HOTSPOT")
                            if (info.ssid.isNotBlank()) {
                                MonoFieldRow("Wi-Fi SSID", info.ssid)
                                MonoFieldRow("Password", info.password.ifEmpty { "(Open)" })
                            }
                            MonoFieldRow("Server Address", "${info.hostIp}:$port")
                            MonoFieldRow("Wi-Fi Login URL", "http://${info.hostIp}:$port")
                        }
                        MonoFieldRow("Session Token", activeTest.sessionToken)
                    }
                }
            }

            // Live metrics row with capacity (e.g. 12/61)
            item {
                val submitted = hosting.participants.count {
                    it.status == ParticipantStatus.SUBMITTED || it.status == ParticipantStatus.AUTO_SUBMITTED
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MetricCard(
                        label = "Joined / Max",
                        value = "${hosting.participants.size}/${hosting.maxStudents}",
                        accentColor = if (hosting.participants.size >= hosting.maxStudents) statusColors.warning else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1.1f),
                    )
                    MetricCard(
                        label = "Submitted",
                        value = submitted.toString(),
                        accentColor = statusColors.success,
                        modifier = Modifier.weight(0.9f),
                    )
                    MetricCard(
                        label = "Alerts",
                        value = hosting.violations.size.toString(),
                        accentColor = if (hosting.violations.isNotEmpty()) statusColors.danger else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(0.9f),
                    )
                }
            }

            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.Groups, contentDescription = null)
                    Text("Live Students (${hosting.participants.size}/${hosting.maxStudents})", style = MaterialTheme.typography.titleMedium)
                }
            }

            if (hosting.participants.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Outlined.Groups,
                        title = "Waiting for students to scan QR",
                        subtitle = if (isRouter) {
                            "Students on the offline Wi-Fi router scan this QR and sign in (up to ${hosting.maxStudents} simultaneous)."
                        } else {
                            "Students who connect to the hotspot and sign in appear here live."
                        },
                    )
                }
            } else {
                items(hosting.participants, key = { it.participantId }) { p ->
                    val (bg, fg) = when (p.status) {
                        ParticipantStatus.JOINED -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                        ParticipantStatus.IN_PROGRESS -> statusColors.warningContainer to statusColors.onWarningContainer
                        ParticipantStatus.SUBMITTED -> statusColors.successContainer to statusColors.onSuccessContainer
                        ParticipantStatus.AUTO_SUBMITTED -> statusColors.dangerContainer to statusColors.onDangerContainer
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.displayName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "@${p.username} • ${p.answeredCount}/${p.totalQuestions} answered" +
                                        if (p.score != null) " • Score ${p.score}/${p.totalQuestions}" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (p.violationCount > 0) {
                                StatusPill(
                                    text = "${p.violationCount} ALERT",
                                    containerColor = statusColors.dangerContainer,
                                    contentColor = statusColors.onDangerContainer,
                                )
                            }
                            StatusPill(
                                text = p.status.name.replace("_", " "),
                                containerColor = bg,
                                contentColor = fg,
                            )
                        }
                    }
                }
            }
        }
    }
}
