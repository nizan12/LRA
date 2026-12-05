package com.laragon.android.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.laragon.android.BuildConfig
import com.laragon.android.R
import com.laragon.android.ui.LaragonViewModel
import com.laragon.android.ui.i18n.AppStrings
import com.laragon.android.ui.theme.LaragonAmber
import com.laragon.android.ui.theme.LaragonDanger
import com.laragon.android.ui.theme.LaragonEmerald
import com.laragon.android.ui.theme.LaragonTeal
import com.laragon.android.ui.theme.MonoTextStyle

@Composable
fun DashboardScreen(
    vm: LaragonViewModel,
    strings: AppStrings,
    onStartAllRequested: () -> Unit,
    onRequestPublicStorage: () -> Unit,
    onNavigateToWebRoot: () -> Unit,
    onNavigateToDatabase: () -> Unit,
    onNavigateToTerminal: () -> Unit
) {
    val runtime by vm.runtimeState.collectAsState()
    val lanIp by vm.lanIp.collectAsState()
    val quote by vm.dailyQuote.collectAsState()
    val anyRunning = runtime.httpRunning || runtime.smtpRunning || runtime.phpRunning || runtime.mariaDbRunning

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header card with Laragon elephant
        ElevatedCard(
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Image(
                        painter = painterResource(
                            id = if (anyRunning) R.drawable.laragon_on else R.drawable.laragon_off
                        ),
                        contentDescription = "Laragon",
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Laragon",
                                style = MaterialTheme.typography.headlineSmall
                            )
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "v${BuildConfig.VERSION_NAME}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(if (anyRunning) LaragonEmerald else LaragonDanger)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (anyRunning) strings.running else strings.stopped,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = if (anyRunning) LaragonEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (quote.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "\"$quote\"",
                        style = MaterialTheme.typography.bodySmall,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        if (anyRunning) vm.toggleAllServices() else onStartAllRequested()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (anyRunning) LaragonDanger else LaragonTeal
                    )
                ) {
                    Icon(
                        imageVector = if (anyRunning) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (anyRunning) strings.stopAll else strings.startAll,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // 4 Classic Laragon Action Buttons: Web, Database, Terminal, Root
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            QuickActionButton(
                icon = Icons.Outlined.Language,
                label = strings.actionWeb,
                modifier = Modifier.weight(1f),
                onClick = {
                    if (!runtime.httpRunning) {
                        onStartAllRequested()
                    }
                    vm.openInBrowser("http://127.0.0.1:${runtime.httpPort}/")
                }
            )
            QuickActionButton(
                icon = Icons.Outlined.Storage,
                label = strings.actionDatabase,
                modifier = Modifier.weight(1f),
                onClick = onNavigateToDatabase
            )
            QuickActionButton(
                icon = Icons.Outlined.Terminal,
                label = strings.actionTerminal,
                modifier = Modifier.weight(1f),
                onClick = onNavigateToTerminal
            )
            QuickActionButton(
                icon = Icons.Outlined.Folder,
                label = strings.actionRoot,
                modifier = Modifier.weight(1f),
                onClick = onNavigateToWebRoot
            )
        }

        // Document Root path card
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = strings.documentRootLabel,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    StatusPill(
                        text = if (runtime.isPublicStorage) "Public" else "App Storage",
                        isPositive = runtime.isPublicStorage
                    )
                }
                Text(
                    text = runtime.documentRootPath,
                    style = MonoTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!runtime.isPublicStorage) {
                    FilledTonalButton(
                        onClick = onRequestPublicStorage,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(strings.grantPublicStorage, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Text(
                        text = strings.publicStorageActive,
                        style = MaterialTheme.typography.labelSmall,
                        color = LaragonEmerald
                    )
                }
            }
        }

        // Services & Ports
        Text(
            text = strings.servicesTitle,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 4.dp)
        )

        // HTTP Server Card
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.httpServer, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Port ${runtime.httpPort} • ${strings.requestsServed}: ${runtime.requestCount}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = runtime.httpRunning,
                        onCheckedChange = { vm.toggleHttp() }
                    )
                }
                if (runtime.httpRunning) {
                    Spacer(Modifier.height(8.dp))
                    val localUrl = "http://127.0.0.1:${runtime.httpPort}/"
                    UrlChipRow(
                        label = strings.localUrl,
                        url = localUrl,
                        onOpen = { vm.openInBrowser(localUrl) },
                        onCopy = { vm.copyToClipboard("Local URL", localUrl) }
                    )
                    if (runtime.bindLan && lanIp != "127.0.0.1") {
                        Spacer(Modifier.height(6.dp))
                        val lanUrl = "http://$lanIp:${runtime.httpPort}/"
                        UrlChipRow(
                            label = strings.lanUrl,
                            url = lanUrl,
                            onOpen = { vm.openInBrowser(lanUrl) },
                            onCopy = { vm.copyToClipboard("LAN URL", lanUrl) }
                        )
                    }
                }
            }
        }

        // Bundled PHP Engine Card
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(strings.phpEngine, fontWeight = FontWeight.SemiBold)
                        StatusPill(
                            text = if (runtime.phpBinaryFound) strings.bundledLabel else strings.notBundledLabel,
                            isPositive = runtime.phpBinaryFound
                        )
                    }
                    Text(
                        text = "127.0.0.1:${runtime.phpPort}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = runtime.phpRunning,
                    onCheckedChange = { vm.togglePhp() }
                )
            }
        }

        // Bundled MariaDB Server Card
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(strings.mariaDbServer, fontWeight = FontWeight.SemiBold)
                        StatusPill(
                            text = if (runtime.mariaDbBinaryFound) strings.bundledLabel else strings.notBundledLabel,
                            isPositive = runtime.mariaDbBinaryFound
                        )
                    }
                    Text(
                        text = "127.0.0.1:${runtime.mariaDbPort}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = runtime.mariaDbRunning,
                    onCheckedChange = { vm.toggleMariaDb() }
                )
            }
        }

        // phpMyAdmin 5.2.2 Card
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.phpMyAdmin,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = if (runtime.phpMyAdminReady) "http://127.0.0.1:${runtime.httpPort}/phpmyadmin/" else "Extracting...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                FilledTonalButton(onClick = { vm.openPhpMyAdmin() }) {
                    Text(strings.openPhpMyAdmin)
                }
            }
        }

        // SMTP Mail Catcher Card
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(strings.mailCatcher, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "SMTP 127.0.0.1:${runtime.smtpPort}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = runtime.smtpRunning,
                    onCheckedChange = { vm.toggleSmtp() }
                )
            }
        }
    }
}

@Composable
private fun StatusPill(text: String, isPositive: Boolean) {
    Surface(
        color = if (isPositive) LaragonEmerald.copy(alpha = 0.16f) else LaragonAmber.copy(alpha = 0.18f),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (isPositive) LaragonEmerald else LaragonAmber,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun QuickActionButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    ElevatedCard(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun UrlChipRow(
    label: String,
    url: String,
    onOpen: () -> Unit,
    onCopy: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(url, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onCopy, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onOpen, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Outlined.OpenInBrowser, contentDescription = "Open", modifier = Modifier.size(18.dp))
            }
        }
    }
}
