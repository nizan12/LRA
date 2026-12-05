package com.laragon.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.laragon.android.ui.LaragonViewModel
import com.laragon.android.ui.i18n.AppStrings
import com.laragon.android.ui.theme.MonoTextStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DatabaseScreen(
    vm: LaragonViewModel,
    strings: AppStrings
) {
    val databases by vm.databases.collectAsState()
    val selectedDb by vm.selectedDb.collectAsState()
    val tables by vm.tables.collectAsState()
    val queryResult by vm.queryResult.collectAsState()
    val runtime by vm.runtimeState.collectAsState()

    var dbDropdownExpanded by remember { mutableStateOf(false) }
    var showCreateDbDialog by remember { mutableStateOf(false) }
    var sqlText by remember { mutableStateOf("SELECT * FROM projects;") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // phpMyAdmin + MariaDB Banner
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${strings.phpMyAdmin} • MariaDB :${runtime.mariaDbPort}",
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "PHP: ${if (runtime.phpRunning) "ONLINE" else if (runtime.phpBinaryFound) "OFFLINE" else "Perlu libphp.so"} • " +
                        "MariaDB: ${if (runtime.mariaDbRunning) "ONLINE" else if (runtime.mariaDbBinaryFound) "OFFLINE" else "Perlu libmariadbd.so"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { vm.openPhpMyAdmin() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.OpenInBrowser, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(strings.openPhpMyAdmin)
                    }
                    if (!runtime.mariaDbRunning) {
                        FilledTonalButton(onClick = { vm.toggleMariaDb() }) {
                            Text("Start DB")
                        }
                    }
                }
            }
        }

        Text(strings.databaseTitle, style = MaterialTheme.typography.titleMedium)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            ExposedDropdownMenuBox(
                expanded = dbDropdownExpanded,
                onExpandedChange = { dbDropdownExpanded = !dbDropdownExpanded },
                modifier = Modifier.weight(1f)
            ) {
                OutlinedTextField(
                    value = selectedDb,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(strings.dbName) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dbDropdownExpanded) },
                    modifier = Modifier
                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        .fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded = dbDropdownExpanded,
                    onDismissRequest = { dbDropdownExpanded = false }
                ) {
                    databases.forEach { db ->
                        DropdownMenuItem(
                            text = { Text("${db.name} (${db.tableCount} tables)") },
                            onClick = {
                                vm.selectDatabase(db.name)
                                dbDropdownExpanded = false
                            }
                        )
                    }
                }
            }

            IconButton(onClick = { showCreateDbDialog = true }) {
                Icon(Icons.Outlined.Add, contentDescription = strings.createDb)
            }
            IconButton(onClick = { vm.exportSelectedDatabase() }) {
                Icon(Icons.Outlined.Download, contentDescription = strings.exportSql)
            }
            if (selectedDb != "laragon") {
                IconButton(onClick = { vm.deleteDatabase(selectedDb) }) {
                    Icon(Icons.Outlined.Delete, contentDescription = strings.delete)
                }
            }
        }

        if (tables.isNotEmpty()) {
            Text("${strings.tables}:", style = MaterialTheme.typography.labelMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                tables.forEach { tbl ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            sqlText = "SELECT * FROM \"$tbl\" LIMIT 50;"
                            vm.runSql(sqlText)
                        },
                        label = { Text(tbl) }
                    )
                }
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AssistChip(
                onClick = { sqlText = "CREATE TABLE IF NOT EXISTS items (\n  id INTEGER PRIMARY KEY AUTOINCREMENT,\n  title TEXT NOT NULL\n);" },
                label = { Text("CREATE TABLE") }
            )
            AssistChip(
                onClick = { sqlText = "INSERT INTO projects (name, stack) VALUES ('demo', 'PHP 8');" },
                label = { Text("INSERT") }
            )
            AssistChip(
                onClick = { sqlText = "SELECT name FROM sqlite_master WHERE type='table';" },
                label = { Text("SHOW TABLES") }
            )
        }

        OutlinedTextField(
            value = sqlText,
            onValueChange = { sqlText = it },
            label = { Text("SQL") },
            textStyle = MonoTextStyle,
            modifier = Modifier
                .fillMaxWidth()
                .height(130.dp)
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { vm.runSql(sqlText) },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(strings.runSql)
            }
            OutlinedButton(onClick = { vm.exportSelectedDatabase() }) {
                Text(strings.exportSql)
            }
        }

        queryResult?.let { res ->
            Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    if (res.error != null) {
                        Text(
                            text = "Error: ${res.error}",
                            color = MaterialTheme.colorScheme.error,
                            style = MonoTextStyle
                        )
                    } else {
                        Text(
                            text = "${res.affectedMessage} • ${res.durationMs} ms",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (res.isSelect && res.columns.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                Row(
                                    modifier = Modifier
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .padding(vertical = 6.dp)
                                ) {
                                    res.columns.forEach { col ->
                                        Text(
                                            text = col,
                                            style = MonoTextStyle,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.width(120.dp).padding(horizontal = 6.dp)
                                        )
                                    }
                                }
                                res.rows.forEach { row ->
                                    Row(modifier = Modifier.padding(vertical = 5.dp)) {
                                        row.forEach { cell ->
                                            Text(
                                                text = cell,
                                                style = MonoTextStyle,
                                                modifier = Modifier.width(120.dp).padding(horizontal = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDbDialog) {
        var newDbName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDbDialog = false },
            title = { Text(strings.createDb) },
            text = {
                OutlinedTextField(
                    value = newDbName,
                    onValueChange = { newDbName = it },
                    label = { Text(strings.dbName) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.createDatabase(newDbName)
                    showCreateDbDialog = false
                }) { Text(strings.create) }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDbDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}
