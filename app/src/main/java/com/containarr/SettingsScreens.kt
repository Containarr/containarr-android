package com.containarr

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.URI

private sealed interface SettingsRoute {
    data object List : SettingsRoute
    data object Servers : SettingsRoute
    data object AddServer : SettingsRoute
    data class Domain(val settings: DomainSettings) : SettingsRoute
    data class Backup(val settings: BackupSettings) : SettingsRoute
    data class Updates(val status: ContainarrUpdateStatus) : SettingsRoute
}

@Composable
fun SettingsScreen(session: AppSession, modifier: Modifier = Modifier) {
    var route by remember { mutableStateOf<SettingsRoute>(SettingsRoute.List) }
    var domain by remember(session.client?.baseUrl) { mutableStateOf<DomainSettings?>(null) }
    var backup by remember(session.client?.baseUrl) { mutableStateOf<BackupSettings?>(null) }
    var updates by remember(session.client?.baseUrl) { mutableStateOf<ContainarrUpdateStatus?>(null) }
    var error by remember(session.client?.baseUrl) { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(refresh, session.client?.baseUrl, route == SettingsRoute.List) {
        if (route != SettingsRoute.List) return@LaunchedEffect
        try {
            val client = session.client ?: return@LaunchedEffect
            domain = DomainSettings.from(client.objectRequest("/api/v1/ddns/domain"))
            backup = BackupSettings.from(client.objectRequest("/api/v1/backup"))
            updates = ContainarrUpdateStatus.from(client.objectRequest("/api/v1/update"))
            error = null
        } catch (exception: ApiException) { if (exception.unauthorized) session.sessionExpired() else error = exception.message }
        catch (exception: Exception) { error = exception.localizedMessage }
    }
    when (val current = route) {
        SettingsRoute.List -> PageScaffold("Settings", modifier, actions = { IconButton(onClick = { refresh++ }) { Icon(Icons.Default.Refresh, "Refresh") } }) { bodyModifier ->
            LazyColumn(
                bodyModifier.fillMaxSize().padding(horizontal = 12.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item("servers") {
                    SettingsCard(Icons.AutoMirrored.Filled.List, "Servers", session.client?.baseUrl ?: "No server selected") { route = SettingsRoute.Servers }
                }
                domain?.let { value -> item("domain") { SettingsCard(Icons.Default.Home, "Domain", value.domain) { route = SettingsRoute.Domain(value) } } }
                backup?.let { value -> item("backups") { SettingsCard(Icons.Default.Refresh, "Backups", if (!value.configured) "Not configured" else if (value.strategy == "git") "${value.repositoryUrl} · ${value.branch}" else value.strategy.uppercase()) { route = SettingsRoute.Backup(value) } } }
                updates?.let { value -> item("updates") { SettingsCard(Icons.Default.KeyboardArrowDown, "Containarr Updates", if (value.updateAvailable) "Version ${value.latestVersion ?: "new"} available" else "Version ${value.currentVersion}") { route = SettingsRoute.Updates(value) } } }
                if (domain == null && backup == null && updates == null && error == null) {
                    item("loading") { Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() } }
                }
                error?.let { message -> item("error") { Column { ErrorText(message); Button(onClick = { refresh++ }) { Text("Try Again") } } } }
            }
        }
        SettingsRoute.Servers -> ServersScreen(session, { route = SettingsRoute.List }, { route = SettingsRoute.AddServer })
        SettingsRoute.AddServer -> AddServerScreen(session) { route = SettingsRoute.Servers; refresh++ }
        is SettingsRoute.Domain -> DomainScreen(session, current.settings, { route = SettingsRoute.List }) { domain = it; refresh++ }
        is SettingsRoute.Backup -> BackupScreen(session, current.settings, { route = SettingsRoute.List }) { backup = it; refresh++ }
        is SettingsRoute.Updates -> UpdatesScreen(session, current.status, { route = SettingsRoute.List }) { updates = it; refresh++ }
    }
}

@Composable
private fun SettingsCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ResourceAvatar(icon)
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun ServersScreen(session: AppSession, onBack: () -> Unit, onAdd: () -> Unit) {
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var switching by remember { mutableStateOf<String?>(null) }
    val servers = session.savedServers.sortedWith(compareBy<String> { it != session.client?.baseUrl }.thenBy { it.lowercase() })
    PageScaffold("Servers", onBack = onBack, actions = { IconButton(onClick = onAdd) { Icon(Icons.Default.Add, "Add Server") } }) { modifier ->
        FormPage(modifier, title = null) {
            FormSection("Servers") {
                servers.forEach { server ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ResourceAvatar(Icons.AutoMirrored.Filled.List, size = 38)
                        Column(Modifier.weight(1f)) { Text(runCatching { URI(server).host }.getOrNull() ?: server, fontWeight = FontWeight.SemiBold); Text(server, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        if (switching == server) CircularProgressIndicator() else if (server == session.client?.baseUrl) Icon(Icons.Default.CheckCircle, "Current server", tint = MaterialTheme.colorScheme.primary) else TextButton(onClick = { switching = server; scope.launch { try { session.selectServer(server); onBack() } catch (exception: Exception) { error = exception.localizedMessage }; switching = null } }, enabled = switching == null) { Text("Switch") }
                        IconButton(onClick = { scope.launch { session.removeServer(server) } }, enabled = switching == null) { Icon(Icons.Default.Delete, "Remove", tint = MaterialTheme.colorScheme.error) }
                    }
                }
                Text(if (servers.size > 1) "Switch between servers or remove one from this device." else "Remove this server to clear it from this device.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            error?.let { ErrorText(it) }
            FormSection("Account") { session.currentUser?.username?.let { DataRow("Signed in as", it) }; Button(onClick = { scope.launch { session.signOut() } }) { Text("Sign Out") } }
        }
    }
}

@Composable
private fun AddServerScreen(session: AppSession, onBack: () -> Unit) {
    val scope = rememberCoroutineScope(); var server by remember { mutableStateOf("") }; var connecting by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<String?>(null) }
    fun connect() { if (connecting || server.isBlank()) return; connecting = true; error = null; scope.launch { try { session.selectServer(server); onBack() } catch (exception: Exception) { error = exception.localizedMessage }; connecting = false } }
    PageScaffold("Add Server", onBack = onBack, actions = { TextButton(onClick = { connect() }, enabled = !connecting && server.isNotBlank()) { Text("Connect", fontWeight = FontWeight.Bold) } }) { modifier -> FormPage(modifier, title = null) { FormSection("Server URL") { OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth(), placeholder = { Text("https://containarr.example.com") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), singleLine = true); Text("Enter the HTTP or HTTPS address of your Containarr server.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; if (connecting) CircularProgressIndicator(); error?.let { ErrorText(it) } } }
}

@Composable
private fun DomainScreen(session: AppSession, initial: DomainSettings, onBack: () -> Unit, onChanged: (DomainSettings) -> Unit) {
    val scope = rememberCoroutineScope(); var settings by remember { mutableStateOf(initial) }; var custom by remember { mutableStateOf(initial.customDomain != null) }; var domain by remember { mutableStateOf(initial.customDomain.orEmpty()) }; var reachability by remember { mutableStateOf<DomainReachability?>(null) }; var working by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<String?>(null) }
    fun save() { if (working || (custom && domain.isBlank())) return; working = true; error = null; reachability = null; val submitted = domain.trim().lowercase().trim('.'); val payload = JSONObject().put("domain", if (custom) submitted else JSONObject.NULL); scope.launch { try { settings = DomainSettings.from(session.client?.objectRequest("/api/v1/ddns/domain", "PUT", payload) ?: return@launch); domain = settings.customDomain.orEmpty(); custom = settings.customDomain != null; onChanged(settings) } catch (exception: ApiException) { if (exception.unauthorized) session.sessionExpired() else error = exception.message } catch (exception: Exception) { error = exception.localizedMessage }; working = false } }
    fun check() { if (working) return; working = true; error = null; reachability = null; val submitted = if (custom) domain.trim().lowercase() else settings.generatedDomain; scope.launch { try { reachability = DomainReachability.from(session.client?.objectRequest("/api/v1/ddns/domain/check", "POST", JSONObject().put("domain", submitted)) ?: return@launch) } catch (exception: ApiException) { if (exception.unauthorized) session.sessionExpired() else error = exception.message } catch (exception: Exception) { error = exception.localizedMessage }; working = false } }
    PageScaffold("Domain", onBack = onBack) { modifier -> FormPage(modifier, title = null) {
        FormSection("Active Domain") { Text(settings.domain, fontFamily = FontFamily.Monospace) }
        FormSection("Domain Type") { ChoiceField("Domain Type", custom.toString(), listOf("false" to "Containarr.me", "true" to "Custom")) { custom = it.toBoolean() }; if (custom) OutlinedTextField(domain, { domain = it }, Modifier.fillMaxWidth(), label = { Text("homelab.example.com") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)) else DataRow("Generated", settings.generatedDomain) }
        FormSection { Button(onClick = { save() }, enabled = !working && (!custom || domain.isNotBlank())) { Text("Save Domain") }; Button(onClick = { check() }, enabled = !working) { Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(8.dp)); Text("Check Reachability") }; if (working) CircularProgressIndicator() }
        reachability?.let { value -> FormSection("Reachability") { Row { Text("DNS", Modifier.weight(1f)); StatusPill(if (value.dns.configured) "ready" else "error", if (value.dns.configured) "Configured" else "Unavailable") }; value.dns.target?.let { DataRow("DNS target", it) }; Row { Text("HTTP", Modifier.weight(1f)); StatusPill(if (value.http.reachable) "ready" else "error", if (value.http.reachable) "Reachable" else "Unavailable") }; Row { Text("HTTPS", Modifier.weight(1f)); StatusPill(if (value.https.reachable) "ready" else "error", if (value.https.reachable) "Reachable" else "Unavailable") } } }
        error?.let { ErrorText(it) }
    } }
}

@Composable
private fun BackupScreen(session: AppSession, initial: BackupSettings, onBack: () -> Unit, onChanged: (BackupSettings) -> Unit) {
    val scope = rememberCoroutineScope(); val context = LocalContext.current; var settings by remember { mutableStateOf(initial) }; var repository by remember { mutableStateOf(initial.repositoryUrl) }; var branch by remember { mutableStateOf(initial.branch) }; var working by remember { mutableStateOf(false) }; var message by remember { mutableStateOf<String?>(null) }
    fun save() { if (working || repository.isBlank() || branch.isBlank()) return; working = true; message = null; scope.launch { try { settings = BackupSettings.from(session.client?.objectRequest("/api/v1/backup", "PUT", JSONObject().put("repositoryUrl", repository.trim()).put("branch", branch.trim())) ?: return@launch); onChanged(settings); if (settings.error == null) message = "Repository connected and backup pushed." } catch (exception: ApiException) { if (exception.unauthorized) session.sessionExpired() else message = exception.message } catch (exception: Exception) { message = exception.localizedMessage }; working = false } }
    fun backupNow() { if (working) return; working = true; message = null; scope.launch { try { settings = BackupSettings.from(session.client?.objectRequest("/api/v1/backup", "POST") ?: return@launch); onChanged(settings); message = settings.error ?: "Backup complete." } catch (exception: ApiException) { if (exception.unauthorized) session.sessionExpired() else message = "Backup failed: ${exception.message}" } catch (exception: Exception) { message = "Backup failed: ${exception.localizedMessage}" }; working = false } }
    PageScaffold("Backups", onBack = onBack) { modifier -> FormPage(modifier, title = null) {
        if (settings.strategy == "git") {
            FormSection("Deploy Key") { Text("Create a private, empty Git repository and add this deploy key with write access.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(settings.publicKey, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall); Button(onClick = { (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Containarr deploy key", settings.publicKey)); message = "Deploy key copied." }) { Icon(Icons.Default.Share, null); Spacer(Modifier.width(8.dp)); Text("Copy Deploy Key") } }
            FormSection("Git Repository") { OutlinedTextField(repository, { repository = it }, Modifier.fillMaxWidth(), label = { Text("Repository SSH URL") }); OutlinedTextField(branch, { branch = it }, Modifier.fillMaxWidth(), label = { Text("Branch") }); if (settings.configured) Row { Text("Status", Modifier.weight(1f)); StatusPill(if (settings.error == null) "ready" else "error", if (settings.error == null) "Connected" else "Error") }; settings.lastBackupAt?.let { DataRow("Last backup", it) } }
        } else {
            FormSection(settings.strategy.uppercase()) {
                Text("Manage this backup destination in the Containarr web interface.")
                settings.lastBackupAt?.let { DataRow("Last backup", it) }
            }
        }
        FormSection { if (settings.configured) Button(onClick = { backupNow() }, enabled = !working && !settings.backingUp) { Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(8.dp)); Text("Back Up Now") }; if (settings.strategy == "git") Button(onClick = { save() }, enabled = !working && repository.isNotBlank() && branch.isNotBlank()) { Text("Save Backup Settings") }; if (working || settings.backingUp) CircularProgressIndicator() }
        settings.error?.let { ErrorText(it) }; message?.let { Text(it, color = if (it.contains("failed", true)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
    } }
}

@Composable
private fun UpdatesScreen(session: AppSession, initial: ContainarrUpdateStatus, onBack: () -> Unit, onChanged: (ContainarrUpdateStatus) -> Unit) {
    val scope = rememberCoroutineScope(); var status by remember { mutableStateOf(initial) }; var working by remember { mutableStateOf(false) }; var confirming by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<String?>(null) }
    fun request(path: String) { if (working) return; working = true; error = null; scope.launch { try { status = ContainarrUpdateStatus.from(session.client?.objectRequest(path, "POST") ?: return@launch); onChanged(status); if (!status.installing) working = false } catch (exception: ApiException) { if (exception.unauthorized) session.sessionExpired() else error = exception.message; working = false } catch (exception: Exception) { error = exception.localizedMessage; working = false } } }
    PageScaffold("Containarr Updates", onBack = onBack) { modifier -> FormPage(modifier, title = null) {
        FormSection { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { ResourceAvatar(if (status.updateAvailable) Icons.Default.KeyboardArrowDown else Icons.Default.CheckCircle, size = 48); Column { Text(if (status.updateAvailable) "Update Available" else "Containarr Is Up to Date", fontWeight = FontWeight.Bold); Text(if (status.updateAvailable) "Version ${status.latestVersion ?: "new"} is ready to install." else "You are running the latest available version.", color = MaterialTheme.colorScheme.onSurfaceVariant) } } }
        FormSection("Versions") { DataRow("Current", status.currentVersion); DataRow("Latest", status.latestVersion ?: "Unavailable"); status.checkedAt?.let { DataRow("Checked", it) } }
        FormSection { Button(onClick = { request("/api/v1/update/check") }, enabled = !working && !status.installing) { Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(8.dp)); Text("Check for Updates") }; if (status.updateAvailable) Button(onClick = { confirming = true }, enabled = !working && !status.installing) { Icon(Icons.Default.KeyboardArrowDown, null); Spacer(Modifier.width(8.dp)); Text("Install Update") }; if (working || status.installing) CircularProgressIndicator() }
        (status.error ?: status.installError ?: error)?.let { ErrorText(it) }
    } }
    if (confirming) AlertDialog(onDismissRequest = { confirming = false }, title = { Text("Install Containarr update?") }, text = { Text("Containarr will restart while the update is installed.") }, confirmButton = { TextButton(onClick = { confirming = false; request("/api/v1/update/install") }) { Text("Install") } }, dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } })
}
