package com.laragon.android.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.laragon.android.core.AppTemplate
import com.laragon.android.core.SiteInfo
import com.laragon.android.ui.LaragonViewModel
import com.laragon.android.ui.i18n.AppStrings
import com.laragon.android.ui.theme.MonoTextStyle
import java.io.File

@Composable
fun SitesScreen(
    vm: LaragonViewModel,
    strings: AppStrings
) {
    val requestedSubTab by vm.requestedSitesSubTab.collectAsState()
    var selectedTab by remember { mutableIntStateOf(requestedSubTab) }
    LaunchedEffect(requestedSubTab) {
        selectedTab = requestedSubTab
    }

    var showQuickAppDialog by remember { mutableStateOf(false) }
    var showNewEntryDialog by remember { mutableStateOf<Boolean?>(null) } // true=folder, false=file
    var editingFile by remember { mutableStateOf<File?>(null) }

    Scaffold(
        floatingActionButton = {
            if (selectedTab == 0) {
                FloatingActionButton(onClick = { showQuickAppDialog = true }) {
                    Icon(Icons.Outlined.Add, contentDescription = strings.quickApp)
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0; vm.requestSitesSubTab(0) },
                    text = { Text(strings.sitesTab) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1; vm.requestSitesSubTab(1) },
                    text = { Text(strings.filesTab) }
                )
            }

            if (selectedTab == 0) {
                SitesListTab(vm = vm, strings = strings, onOpenQuickApp = { showQuickAppDialog = true })
            } else {
                DocumentRootTab(
                    vm = vm,
                    strings = strings,
                    onNewFile = { showNewEntryDialog = false },
                    onNewFolder = { showNewEntryDialog = true },
                    onEditFile = { editingFile = it }
                )
            }
        }
    }

    if (showQuickAppDialog) {
        QuickAppDialog(
            strings = strings,
            isIndonesian = vm.settings.collectAsState().value.language == "id",
            onDismiss = { showQuickAppDialog = false },
            onCreate = { name, template ->
                vm.createQuickApp(name, template) { ok ->
                    if (ok) showQuickAppDialog = false
                }
            }
        )
    }

    showNewEntryDialog?.let { isFolder ->
        var entryName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewEntryDialog = null },
            title = { Text(if (isFolder) strings.newFolder else strings.newFile) },
            text = {
                OutlinedTextField(
                    value = entryName,
                    onValueChange = { entryName = it },
                    label = { Text(if (isFolder) "folder-name" else "index.html") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.createFileInCurrentDir(entryName, isFolder)
                    showNewEntryDialog = null
                }) { Text(strings.create) }
            },
            dismissButton = {
                TextButton(onClick = { showNewEntryDialog = null }) { Text(strings.cancel) }
            }
        )
    }

    editingFile?.let { file ->
        var textContent by remember(file) { mutableStateOf(vm.workspace.readFileSafely(file)) }
        AlertDialog(
            onDismissRequest = { editingFile = null },
            title = { Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                OutlinedTextField(
                    value = textContent,
                    onValueChange = { textContent = it },
                    textStyle = MonoTextStyle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.saveEditedFile(file, textContent)
                    editingFile = null
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { editingFile = null }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun SitesListTab(
    vm: LaragonViewModel,
    strings: AppStrings,
    onOpenQuickApp: () -> Unit
) {
    val sites by vm.sites.collectAsState()
    var confirmDelete by remember { mutableStateOf<SiteInfo?>(null) }

    if (sites.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("www/ is empty", style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = onOpenQuickApp) {
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(strings.quickApp)
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(sites, key = { it.name }) { site ->
                val prettyUrl = vm.buildPrettyUrl(site.name)
                val pathUrl = vm.buildLocalhostSiteUrl(site.name)
                Card(shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(site.name, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "${site.fileCount} item(s)" + if (site.hasPhp) " • PHP" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { vm.copyToClipboard("Site URL", prettyUrl) }) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = strings.copyUrl)
                            }
                            IconButton(onClick = { vm.openInBrowser(pathUrl) }) {
                                Icon(Icons.Outlined.OpenInBrowser, contentDescription = strings.open)
                            }
                            IconButton(onClick = { confirmDelete = site }) {
                                Icon(Icons.Outlined.Delete, contentDescription = strings.delete)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Pretty URL: $prettyUrl",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Localhost: $pathUrl",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    confirmDelete?.let { site ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("${strings.delete} ${site.name}?") },
            text = { Text("Folder ${site.directory.absolutePath} will be deleted permanently.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteSite(site)
                    confirmDelete = null
                }) { Text(strings.delete) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun DocumentRootTab(
    vm: LaragonViewModel,
    strings: AppStrings,
    onNewFile: () -> Unit,
    onNewFolder: () -> Unit,
    onEditFile: (File) -> Unit
) {
    val currentDir by vm.currentDir.collectAsState()
    val entries by vm.dirEntries.collectAsState()
    val canGoUp = currentDir.canonicalPath != vm.workspace.laragonRoot.canonicalPath

    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            IconButton(onClick = { vm.navigateUp() }, enabled = canGoUp) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Up")
            }
            Text(
                text = currentDir.absolutePath.removePrefix(vm.workspace.laragonRoot.absolutePath).ifEmpty { "/" },
                style = MonoTextStyle,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            IconButton(onClick = onNewFolder) {
                Icon(Icons.Outlined.CreateNewFolder, contentDescription = strings.newFolder)
            }
            IconButton(onClick = onNewFile) {
                Icon(Icons.Outlined.NoteAdd, contentDescription = strings.newFile)
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(entries, key = { it.absolutePath }) { entry ->
                Card(
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (entry.isDirectory) vm.navigateToDir(entry) else onEditFile(entry)
                        }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = if (entry.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Description,
                            contentDescription = null,
                            tint = if (entry.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.name, fontWeight = FontWeight.Medium)
                            if (!entry.isDirectory) {
                                Text("${entry.length()} B", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        IconButton(onClick = { vm.deleteEntry(entry) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Outlined.Delete, contentDescription = strings.delete, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickAppDialog(
    strings: AppStrings,
    isIndonesian: Boolean,
    onDismiss: () -> Unit,
    onCreate: (String, AppTemplate) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedTemplate by remember { mutableStateOf(AppTemplate.PHP_STARTER) }
    var expanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${strings.quickApp} • ${strings.createProject}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.projectName) },
                    placeholder = { Text("my-app") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                ExposedDropdownMenuBox(
                    expanded = expanded,
                    onExpandedChange = { expanded = !expanded }
                ) {
                    OutlinedTextField(
                        value = if (isIndonesian) selectedTemplate.labelId else selectedTemplate.labelEn,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(strings.template) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        AppTemplate.entries.forEach { tpl ->
                            DropdownMenuItem(
                                text = { Text(if (isIndonesian) tpl.labelId else tpl.labelEn) },
                                onClick = {
                                    selectedTemplate = tpl
                                    expanded = false
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name, selectedTemplate) }) {
                Text(strings.create)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancel)
            }
        }
    )
}
