package com.laragon.android.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.laragon.android.ui.LaragonViewModel
import com.laragon.android.ui.i18n.AppStrings
import com.laragon.android.ui.theme.MonoTextStyle

@Composable
fun SettingsScreen(
    vm: LaragonViewModel,
    strings: AppStrings,
    onRequestPublicStorage: () -> Unit
) {
    val saved by vm.settings.collectAsState()
    val runtime by vm.runtimeState.collectAsState()
    var language by remember(saved) { mutableStateOf(saved.language) }
    var autoStartAll by remember(saved) { mutableStateOf(saved.autoStartAll) }
    var autoVirtualHosts by remember(saved) { mutableStateOf(saved.autoVirtualHosts) }
    var autoCreateDatabase by remember(saved) { mutableStateOf(saved.autoCreateDatabase) }
    var httpEnabled by remember(saved) { mutableStateOf(saved.httpEnabled) }
    var httpPortText by remember(saved) { mutableStateOf(saved.httpPort.toString()) }
    var bindLan by remember(saved) { mutableStateOf(saved.bindLan) }
    var smtpEnabled by remember(saved) { mutableStateOf(saved.smtpEnabled) }
    var smtpPortText by remember(saved) { mutableStateOf(saved.smtpPort.toString()) }
    var phpProxyEnabled by remember(saved) { mutableStateOf(saved.phpProxyEnabled) }
    var phpPortText by remember(saved) { mutableStateOf(saved.phpProxyPort.toString()) }
    var mysqlEnabled by remember(saved) { mutableStateOf(saved.mysqlEnabled) }
    var mysqlPortText by remember(saved) { mutableStateOf(saved.mysqlPort.toString()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(strings.preferencesTitle, style = MaterialTheme.typography.headlineSmall)

        Card(shape = RoundedCornerShape(14.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(strings.documentRootLabel, fontWeight = FontWeight.SemiBold)
                Text(runtime.documentRootPath, style = MonoTextStyle)
                if (!runtime.isPublicStorage) {
                    FilledTonalButton(
                        onClick = onRequestPublicStorage,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(strings.grantPublicStorage)
                    }
                }
            }
        }

        Card(shape = RoundedCornerShape(14.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(strings.language, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = language == "id",
                        onClick = { language = "id" },
                        label = { Text("Bahasa Indonesia") }
                    )
                    FilterChip(
                        selected = language == "en",
                        onClick = { language = "en" },
                        label = { Text("English") }
                    )
                }

                ToggleRow(strings.autoStartAll, autoStartAll) { autoStartAll = it }
                ToggleRow(strings.autoVirtualHosts, autoVirtualHosts) { autoVirtualHosts = it }
                ToggleRow(strings.autoCreateDb, autoCreateDatabase) { autoCreateDatabase = it }
            }
        }

        Text(strings.servicesAndPorts, style = MaterialTheme.typography.titleMedium)

        Card(shape = RoundedCornerShape(14.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ToggleRow(strings.httpServer, httpEnabled) { httpEnabled = it }
                PortField(strings.httpPort, httpPortText) { httpPortText = it }
                ToggleRow(strings.bindLan, bindLan) { bindLan = it }

                ToggleRow(strings.phpProxy, phpProxyEnabled) { phpProxyEnabled = it }
                PortField(strings.phpProxyPort, phpPortText) { phpPortText = it }

                ToggleRow(strings.mysqlEnabled, mysqlEnabled) { mysqlEnabled = it }
                PortField(strings.mysqlPort, mysqlPortText) { mysqlPortText = it }

                ToggleRow(strings.mailCatcher, smtpEnabled) { smtpEnabled = it }
                PortField(strings.smtpPort, smtpPortText) { smtpPortText = it }
            }
        }

        Button(
            onClick = {
                val updated = saved.copy(
                    language = language,
                    autoStartAll = autoStartAll,
                    autoVirtualHosts = autoVirtualHosts,
                    autoCreateDatabase = autoCreateDatabase,
                    httpEnabled = httpEnabled,
                    httpPort = parseValidPort(httpPortText, saved.httpPort),
                    bindLan = bindLan,
                    smtpEnabled = smtpEnabled,
                    smtpPort = parseValidPort(smtpPortText, saved.smtpPort),
                    phpProxyEnabled = phpProxyEnabled,
                    phpProxyPort = parseValidPort(phpPortText, saved.phpProxyPort),
                    mysqlEnabled = mysqlEnabled,
                    mysqlPort = parseValidPort(mysqlPortText, saved.mysqlPort)
                )
                vm.saveAndRestart(updated)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(strings.saveAndRestart)
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(text = label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PortField(label: String, value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw -> onValueChange(raw.filter { it.isDigit() }.take(5)) },
        label = { Text("$label (1024-65535)") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth()
    )
}

private fun parseValidPort(raw: String, fallback: Int): Int {
    val parsed = raw.toIntOrNull() ?: return fallback
    return if (parsed in 1024..65535) parsed else fallback
}
