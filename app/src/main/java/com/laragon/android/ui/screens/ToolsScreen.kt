package com.laragon.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.laragon.android.core.LaragonConfig
import com.laragon.android.core.LogCategory
import com.laragon.android.server.CaughtEmail
import com.laragon.android.ui.LaragonViewModel
import com.laragon.android.ui.i18n.AppStrings
import com.laragon.android.ui.theme.MonoTextStyle

@Composable
fun ToolsScreen(
    vm: LaragonViewModel,
    strings: AppStrings
) {
    val requestedSubTab by vm.requestedToolsSubTab.collectAsState()
    var selectedTab by remember { mutableIntStateOf(requestedSubTab) }
    LaunchedEffect(requestedSubTab) {
        selectedTab = requestedSubTab
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 8.dp) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0; vm.requestToolsSubTab(0) },
                text = { Text(strings.toolsTerminal) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1; vm.requestToolsSubTab(1) },
                text = { Text(strings.toolsMail) }
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2; vm.requestToolsSubTab(2) },
                text = { Text(strings.toolsLogs) }
            )
            Tab(
                selected = selectedTab == 3,
                onClick = { selectedTab = 3; vm.requestToolsSubTab(3) },
                text = { Text(strings.toolsConfig) }
            )
        }

        when (selectedTab) {
            0 -> TerminalTab(vm)
            1 -> MailCatcherTab(vm, strings)
            2 -> LogsTab(vm, strings)
            else -> ConfigTab(vm, strings)
        }
    }
}

@Composable
private fun TerminalTab(vm: LaragonViewModel) {
    val lines by vm.terminalLines.collectAsState()
    val cwd by vm.terminalCwd.collectAsState()
    var cmdInput by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) {
            listState.animateScrollToItem(lines.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(
                onClick = { vm.runTerminalCommand("laragon status") },
                modifier = Modifier.weight(1f)
            ) {
                Text("laragon status", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = { vm.runTerminalCommand("laragon root") },
                modifier = Modifier.weight(1f)
            ) {
                Text("laragon root", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color(0xFF0F172A), RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(lines) { line ->
                val color = when {
                    line.isError -> Color(0xFFF87171)
                    line.isCommand -> Color(0xFF22D3EE)
                    else -> Color(0xFFE2E8F0)
                }
                Text(text = line.text, style = MonoTextStyle, color = color)
            }
        }

        Text(
            text = "cwd: ${cwd.absolutePath}",
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = cmdInput,
                onValueChange = { cmdInput = it },
                placeholder = { Text("laragon help | ls -la") },
                textStyle = MonoTextStyle,
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    val toRun = cmdInput
                    cmdInput = ""
                    vm.runTerminalCommand(toRun)
                }
            ) {
                Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Run")
            }
        }
    }
}

@Composable
private fun MailCatcherTab(vm: LaragonViewModel, strings: AppStrings) {
    val emails by vm.emails.collectAsState()
    val runtime by vm.runtimeState.collectAsState()
    var viewingEmail by remember { mutableStateOf<CaughtEmail?>(null) }
    var showSendDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { showSendDialog = true },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Outlined.Email, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(strings.sendTestEmail)
            }
            OutlinedButton(onClick = { vm.clearAllEmails() }) {
                Text(strings.clearAll)
            }
        }

        Text(
            text = "SMTP: 127.0.0.1:${runtime.smtpPort} (${if (runtime.smtpRunning) strings.running else strings.stopped})",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (emails.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("No caught emails yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(emails, key = { it.id }) { email ->
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewingEmail = email }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(email.subject, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("From: ${email.from} -> ${email.to}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(email.date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { vm.deleteEmail(email.id) }) {
                                Icon(Icons.Outlined.Delete, contentDescription = strings.delete)
                            }
                        }
                    }
                }
            }
        }
    }

    viewingEmail?.let { email ->
        AlertDialog(
            onDismissRequest = { viewingEmail = null },
            title = { Text(email.subject) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("From: ${email.from}", style = MaterialTheme.typography.bodySmall)
                    Text("To: ${email.to}", style = MaterialTheme.typography.bodySmall)
                    Text("Date: ${email.date}", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(6.dp))
                    Text(email.body, style = MonoTextStyle)
                }
            },
            confirmButton = {
                TextButton(onClick = { viewingEmail = null }) { Text("OK") }
            }
        )
    }

    if (showSendDialog) {
        var from by remember { mutableStateOf("app@laragon.localhost") }
        var to by remember { mutableStateOf("developer@localhost") }
        var subject by remember { mutableStateOf("Laragon Android Test Email") }
        var body by remember { mutableStateOf("Hello from Laragon Mail Catcher on Android!") }

        AlertDialog(
            onDismissRequest = { showSendDialog = false },
            title = { Text(strings.sendTestEmail) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = from, onValueChange = { from = it }, label = { Text("From") }, singleLine = true)
                    OutlinedTextField(value = to, onValueChange = { to = it }, label = { Text("To") }, singleLine = true)
                    OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("Subject") }, singleLine = true)
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Body") }, minLines = 3)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.sendTestEmail(from, to, subject, body)
                    showSendDialog = false
                }) { Text("Send") }
            },
            dismissButton = {
                TextButton(onClick = { showSendDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LogsTab(vm: LaragonViewModel, strings: AppStrings) {
    val logs by vm.logs.collectAsState()
    var filter by remember { mutableStateOf<LogCategory?>(null) }
    val filtered = if (filter == null) logs else logs.filter { it.category == filter }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("All") })
            FilterChip(selected = filter == LogCategory.HTTP, onClick = { filter = LogCategory.HTTP }, label = { Text("HTTP") })
            FilterChip(selected = filter == LogCategory.PHP, onClick = { filter = LogCategory.PHP }, label = { Text("PHP") })
            FilterChip(selected = filter == LogCategory.SMTP, onClick = { filter = LogCategory.SMTP }, label = { Text("SMTP") })
            FilterChip(selected = filter == LogCategory.DATABASE, onClick = { filter = LogCategory.DATABASE }, label = { Text("DB") })
            FilterChip(selected = filter == LogCategory.ERROR, onClick = { filter = LogCategory.ERROR }, label = { Text("Err") })
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    val txt = filtered.joinToString("\n") { "[${it.timestamp}] [${it.category.label}] ${it.message}" }
                    vm.copyToClipboard("Laragon Logs", txt)
                }
            ) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Copy")
            }
            OutlinedButton(onClick = { vm.clearLogs() }) {
                Text(strings.clearAll)
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color(0xFF0F172A), RoundedCornerShape(12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            items(filtered.reversed(), key = { it.id }) { entry ->
                val color = when (entry.category) {
                    LogCategory.ERROR -> Color(0xFFF87171)
                    LogCategory.HTTP -> Color(0xFF38BDF8)
                    LogCategory.PHP -> Color(0xFFA78BFA)
                    LogCategory.SMTP -> Color(0xFF34D399)
                    LogCategory.DATABASE -> Color(0xFFFBBF24)
                    else -> Color(0xFFE2E8F0)
                }
                Text(
                    text = "[${entry.timestamp}] [${entry.category.label}] ${entry.message}",
                    style = MonoTextStyle,
                    color = color
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfigTab(vm: LaragonViewModel, strings: AppStrings) {
    val runtime by vm.runtimeState.collectAsState()
    val files = remember(runtime.documentRootPath) { vm.workspace.editableConfigFiles() }
    var selectedFile by remember(files) { mutableStateOf(files.first()) }
    var expanded by remember { mutableStateOf(false) }
    var content by remember(selectedFile) { mutableStateOf(vm.workspace.readFileSafely(selectedFile)) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = !expanded }
        ) {
            OutlinedTextField(
                value = selectedFile.name,
                onValueChange = {},
                readOnly = true,
                label = { Text(strings.toolsConfig) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth()
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                files.forEach { file ->
                    DropdownMenuItem(
                        text = { Text("${file.parentFile?.name}/${file.name}") },
                        onClick = {
                            selectedFile = file
                            expanded = false
                        }
                    )
                }
            }
        }

        OutlinedTextField(
            value = content,
            onValueChange = { content = it },
            textStyle = MonoTextStyle,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        )

        Button(
            onClick = {
                vm.saveEditedFile(selectedFile, content)
                if (selectedFile == vm.workspace.iniFile) {
                    vm.saveAndRestart(LaragonConfig.parseIni(content))
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Outlined.Save, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(strings.save)
        }
    }
}
