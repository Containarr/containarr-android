package com.containarr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

private sealed interface AppsRoute {
    data object Overview : AppsRoute
    data class Create(val domain: String?, val policies: List<PolicyResource>) : AppsRoute
    data class Detail(val app: AppResource, val domain: String?, val policies: List<PolicyResource>) : AppsRoute
}

@Composable
fun AppsScreen(session: AppSession, modifier: Modifier = Modifier) {
    var route by remember { mutableStateOf<AppsRoute>(AppsRoute.Overview) }
    var apps by remember { mutableStateOf<List<AppResource>?>(null) }
    var domain by remember { mutableStateOf<String?>(null) }
    var policies by remember { mutableStateOf<List<PolicyResource>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(refresh, session.client?.baseUrl) {
        val client = session.client ?: return@LaunchedEffect
        error = null
        try {
            val objectValue = client.objectRequest("/api/v1/app")
            apps = objectValue.keys().asSequence().map { AppResource.from(objectValue.getJSONObject(it)) }.sortedBy { it.name?.lowercase() }.toList()
            domain = client.objectRequest("/api/v1/ddns/domain").getString("domain")
            val policyObject = client.objectRequest("/api/v1/firewall/policy")
            policies = policyObject.keys().asSequence().map { PolicyResource.from(policyObject.getJSONObject(it)) }.toList()
        } catch (exception: ApiException) {
            if (exception.unauthorized) session.sessionExpired() else error = exception.message
        } catch (exception: Exception) { error = exception.localizedMessage }
    }
    when (val current = route) {
        AppsRoute.Overview -> PageScaffold(
            "Apps", modifier,
            actions = {
                IconButton(onClick = { refresh++ }) { Icon(Icons.Default.Refresh, "Refresh") }
                IconButton(onClick = { route = AppsRoute.Create(domain, policies) }) { Icon(Icons.Default.Add, "New App") }
            },
        ) { bodyModifier ->
            when {
                error != null -> ErrorPane(error!!) { refresh++ }
                apps == null -> LoadingBody("Loading apps…", bodyModifier)
                apps!!.isEmpty() -> EmptyPane("No Apps", "No apps have been configured yet.")
                else -> LazyColumn(bodyModifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(apps!!, key = { it.id }) { app ->
                        ResourceListCard(
                            onClick = { route = AppsRoute.Detail(app, domain, policies) },
                            leading = { AppLogo(session, app.id) },
                            title = app.name ?: "Unnamed app",
                            subtitle = app.subdomain ?: app.dockerImage,
                            status = {
                                val containerError = app.containerError != null && app.state?.lowercase() in listOf("dead", "exited", "restarting")
                                StatusPill(
                                    if (app.isDisabled) "disabled" else if (app.certificate.status == "error" || containerError) "error" else app.state,
                                    if (app.isDisabled) "Disabled" else if (app.certificate.status == "error" || containerError) "Error" else if (app.state == "running") "Live" else "Starting",
                                )
                            },
                        )
                    }
                }
            }
        }
        is AppsRoute.Create -> AppCreationScreen(session, current.domain, current.policies, { route = AppsRoute.Overview }) { saved ->
            refresh++
            route = AppsRoute.Detail(saved, current.domain, current.policies)
        }
        is AppsRoute.Detail -> AppDetailScreen(session, current.app, current.domain, current.policies, { route = AppsRoute.Overview }) { refresh++ }
    }
}

@Composable
private fun ResourceListCard(
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
    title: String,
    subtitle: String,
    status: @Composable () -> Unit = {},
) {
    androidx.compose.material3.Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            leading()
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
            status()
        }
    }
}

@Composable
private fun LoadingBody(label: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator()
        Text(label, Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AppDetailScreen(
    session: AppSession,
    initial: AppResource,
    domain: String?,
    policies: List<PolicyResource>,
    onBack: () -> Unit,
    onChanged: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var app by remember(initial.id) { mutableStateOf(initial) }
    var editing by remember { mutableStateOf(false) }
    var container by remember { mutableStateOf<ContainerResource?>(null) }
    var policy by remember { mutableStateOf<PolicyResource?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    if (editing) {
        AppEditorScreen(session, app, policies, { editing = false }) { app = it; editing = false; onChanged() }
        return
    }
    container?.let { selected ->
        ContainerDetailScreen(session, selected, { container = null }, onChanged)
        return
    }
    policy?.let { selected ->
        PolicyDetailScreen(session, selected, { policy = null }, {})
        return
    }
    LaunchedEffect(app.id) {
        while (isActive) {
            delay(2_000)
            try { app = AppResource.from(session.client?.objectRequest("/api/v1/app/${app.id}") ?: return@LaunchedEffect) }
            catch (exception: ApiException) { if (exception.unauthorized) { session.sessionExpired(); return@LaunchedEffect } }
        }
    }
    fun action(path: String, method: String = "POST", body: JSONObject? = null) {
        if (working) return
        working = true; error = null
        scope.launch {
            try {
                val client = session.client ?: return@launch
                if (body == null) client.action(path, method) else app = AppResource.from(client.objectRequest(path, method, body))
                if (body == null) { delay(400); app = AppResource.from(client.objectRequest("/api/v1/app/${app.id}")) }
                onChanged()
            } catch (exception: ApiException) { if (exception.unauthorized) session.sessionExpired() else error = exception.message }
            catch (exception: Exception) { error = exception.localizedMessage }
            working = false
        }
    }
    val state = when {
        app.isDisabled -> "disabled"
        app.certificate.status == "error" -> "error"
        app.containerError != null && app.state?.lowercase() in listOf("dead", "exited", "restarting") -> "error"
        app.certificate.status in listOf("provisioning", "renewing") -> "provisioning"
        app.state == "running" -> "running"
        else -> "starting"
    }
    PageScaffold(app.name ?: "App", onBack = onBack, actions = {
        IconButton(onClick = { editing = true }) { Icon(Icons.Default.Edit, "Edit") }
        IconButton(onClick = { deleting = true }) { Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.error) }
    }) { modifier ->
        FormPage(modifier, title = null) {
            FormSection {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    AppLogo(session, app.id, 54)
                    Column { Text(app.name ?: "Unnamed app", fontWeight = FontWeight.Bold); StatusPill(state, when (state) { "running" -> "Live"; "provisioning" -> "Provisioning Certificate"; else -> state.replaceFirstChar { it.uppercase() } }) }
                }
            }
            if (!app.isDisabled && app.port != null && app.subdomain != null && !domain.isNullOrBlank()) {
                val url = "${if (app.tls == "only_http") "http" else "https"}://${app.subdomain}.$domain"
                FormSection("Public URL") { TextButton(onClick = { openUrl(context, url) }) { Icon(Icons.Default.Home, null); Spacer(Modifier.width(8.dp)); Text(url) } }
            }
            FormSection("Configuration") {
                DataRow("Subdomain", app.subdomain ?: "—")
                DataRow("TLS", tlsLabel(app.tls))
                DataRow("Firewall Policy", policies.firstOrNull { it.id == app.policyId }?.name ?: app.policyId, onClick = { policies.firstOrNull { it.id == app.policyId }?.let { policy = it } })
                DataRow("Port", app.port?.toString() ?: "—")
                DataRow("Network", app.dockerNetworkMode.replaceFirstChar { it.uppercase() })
                DataRow("User ID", app.dockerUserId?.toString() ?: "Default")
                DataRow("Group ID", app.dockerGroupId?.toString() ?: "Default")
                if (app.disabled != null) DataRow("Status", if (app.isDisabled) "Disabled" else "Enabled")
                DataRow("Privileged", if (app.dockerPrivileged) "Yes" else "No")
            }
            FormSection("Container") {
                DataRow("Image", app.dockerImage, true)
                DataRow("Container ID", app.containerId?.take(12) ?: "Not created", true, app.containerId?.let { id ->
                    { container = ContainerResource(id, app.name ?: "App container", app.dockerImage, app.state ?: "unknown", app.state ?: "unknown", mapOf("containarr.app.id" to app.id)) }
                })
            }
            FormSection("Updates") {
                if (app.disabled != null || true) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Automatic Updates", Modifier.weight(1f)); Switch(app.autoUpdate, { action("/api/v1/app/${app.id}/auto-update", "PUT", JSONObject().put("enabled", it)) }, enabled = !working)
                }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Status", Modifier.weight(1f)); StatusPill(app.imageUpdate.status) }
                Button(onClick = { action("/api/v1/app/${app.id}/update/check") }, enabled = !working) { Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(8.dp)); Text("Check for Image Update") }
                if (app.imageUpdate.status == "available") Button(onClick = { action("/api/v1/app/${app.id}/update/apply") }, enabled = !working) { Icon(Icons.Default.KeyboardArrowDown, null); Spacer(Modifier.width(8.dp)); Text("Install Image Update") }
                app.imageUpdate.error?.let { ErrorText(it) }
            }
            FormSection("Certificate") {
                Row { Text("Status", Modifier.weight(1f)); StatusPill(app.certificate.status) }
                app.certificate.hostname?.let { DataRow("Hostname", it) }
                app.certificate.expiresAt?.let { DataRow("Expires", it) }
                app.certificate.error?.let { ErrorText(it); Button(onClick = { action("/api/v1/app/${app.id}/certificate/retry") }) { Text("Retry Certificate") } }
            }
            KeyValueSections(app)
            app.containerError?.let { value ->
                FormSection("Last Container Error") {
                    DataRow("Exit code", value.exitCode.toString()); DataRow("Finished", value.finishedAt)
                    if (value.logs.isNotEmpty()) Text(value.logs, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
            }
            FormSection("Actions") {
                if (app.disabled != null) Button(
                    onClick = { action("/api/v1/app/${app.id}/disabled", "PUT", JSONObject().put("disabled", !app.isDisabled)) },
                    enabled = !working, colors = if (!app.isDisabled) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error) else ButtonDefaults.buttonColors(),
                ) { Icon(Icons.Default.Lock, null); Spacer(Modifier.width(8.dp)); Text(if (app.isDisabled) "Enable" else "Disable") }
                Button(onClick = { action("/api/v1/app/${app.id}/recreate") }, enabled = !working && !app.isDisabled) { Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(8.dp)); Text("Restart App") }
                if (working) CircularProgressIndicator()
                error?.let { ErrorText(it) }
            }
        }
    }
    if (deleting) ConfirmDeleteDialog("Delete ${app.name ?: "app"}?", "This removes the app and its managed container. This action cannot be undone.", {
        deleting = false
        scope.launch {
            try { session.client?.action("/api/v1/app/${app.id}", "DELETE"); onChanged(); onBack() }
            catch (exception: Exception) { error = exception.localizedMessage }
        }
    }, { deleting = false })
}

@Composable
private fun KeyValueSections(app: AppResource) {
    if (app.dockerEnvironment.isNotEmpty()) FormSection("Environment") { app.dockerEnvironment.toSortedMap().forEach { (key, value) -> DataRow(key, value, true) } }
    if (app.dockerVolumes.isNotEmpty()) FormSection("Volumes") { app.dockerVolumes.forEach { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) } }
    if (app.dockerDevices.isNotEmpty()) FormSection("Devices") { app.dockerDevices.forEach { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) } }
    if (app.dockerPorts.isNotEmpty()) FormSection("Published Ports") { app.dockerPorts.forEach { DataRow("${it.container}/${it.protocol}", it.host.toString()) } }
    if (app.dockerCapabilities.isNotEmpty()) FormSection("Capabilities") { app.dockerCapabilities.forEach { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) } }
}

private fun tlsLabel(value: String) = when (value) {
    "only_http" -> "Only HTTP"; "only_https" -> "Only HTTPS"
    "redirect_http_to_https" -> "Redirect HTTP to HTTPS"; "both_http_and_https" -> "HTTP and HTTPS"
    else -> value
}

@Composable
fun ContainersScreen(session: AppSession, modifier: Modifier = Modifier) {
    var selected by remember { mutableStateOf<ContainerResource?>(null) }
    var containers by remember { mutableStateOf<List<ContainerResource>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(refresh, session.client?.baseUrl) {
        try {
            val array = session.client?.arrayRequest("/api/v1/container") ?: return@LaunchedEffect
            containers = List(array.length()) { ContainerResource.from(array.getJSONObject(it)) }.sortedBy { it.name.lowercase() }
            error = null
        } catch (exception: ApiException) { if (exception.unauthorized) session.sessionExpired() else error = exception.message }
        catch (exception: Exception) { error = exception.localizedMessage }
    }
    selected?.let { ContainerDetailScreen(session, it, { selected = null }) { refresh++ }; return }
    PageScaffold("Containers", modifier, actions = { IconButton(onClick = { refresh++ }) { Icon(Icons.Default.Refresh, "Refresh") } }) { bodyModifier ->
        when {
            error != null -> ErrorPane(error!!) { refresh++ }
            containers == null -> LoadingBody("Loading containers…", bodyModifier)
            containers!!.isEmpty() -> EmptyPane("No Containers", "No containers were found on this host.")
            else -> LazyColumn(bodyModifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(containers!!, key = { it.id }) { value ->
                    ResourceListCard(
                        { selected = value },
                        { value.labels["containarr.app.id"]?.takeIf { it.isNotBlank() }?.let { AppLogo(session, it) } ?: ResourceAvatar(Icons.AutoMirrored.Filled.List) },
                        value.name.ifBlank { "Unnamed container" }, value.image,
                        { StatusPill(value.state) },
                    )
                }
            }
        }
    }
}

@Composable
fun ContainerDetailScreen(session: AppSession, container: ContainerResource, onBack: () -> Unit, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    var details by remember { mutableStateOf<ContainerDetails?>(null) }
    var stats by remember { mutableStateOf<ContainerStats?>(null) }
    var logs by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    if (logs) { ContainerLogsScreen(session, container.id, { logs = false }); return }
    LaunchedEffect(container.id, refresh) {
        val client = session.client ?: return@LaunchedEffect
        try { details = ContainerDetails.from(client.objectRequest("/api/v1/container/${container.id}")); error = null }
        catch (exception: ApiException) { if (exception.unauthorized) session.sessionExpired() else error = exception.message }
        while (isActive) {
            try { stats = ContainerStats.from(client.objectRequest("/api/v1/container/${container.id}/stats")) } catch (_: Exception) { stats = null }
            delay(2_000)
        }
    }
    fun perform(action: String) {
        if (working) return
        working = true; error = null
        scope.launch {
            try {
                session.client?.action("/api/v1/container/${container.id}/$action")
                delay(400); details = session.client?.objectRequest("/api/v1/container/${container.id}")?.let(ContainerDetails::from); onChanged()
            } catch (exception: ApiException) { if (exception.unauthorized) session.sessionExpired() else error = exception.message }
            catch (exception: Exception) { error = exception.localizedMessage }
            working = false
        }
    }
    PageScaffold(container.name, onBack = onBack, actions = {
        IconButton(onClick = { refresh++ }) { Icon(Icons.Default.Refresh, "Refresh") }
        IconButton(onClick = { deleting = true }) { Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.error) }
    }) { modifier ->
        FormPage(modifier, title = null) {
            FormSection { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                container.labels["containarr.app.id"]?.takeIf { it.isNotBlank() }?.let { AppLogo(session, it, 54) } ?: ResourceAvatar(Icons.AutoMirrored.Filled.List, size = 54)
                Column { Text(container.name, fontWeight = FontWeight.Bold); StatusPill(details?.state ?: container.state) }
            } }
            FormSection("Container") {
                DataRow("Image", details?.image ?: container.image, true); DataRow("ID", container.id.take(12), true)
                details?.let { DataRow("Platform", it.platform); DataRow("Network", it.networkMode); DataRow("Restarts", it.restartCount.toString()); DataRow("Privileged", if (it.privileged) "Yes" else "No") }
            }
            stats?.let { value -> FormSection("Live Usage") {
                DataRow("CPU", "%.1f%%".format(value.cpuPercent)); DataRow("Memory", "${formatBytes(value.memoryUsage)} / ${formatBytes(value.memoryLimit)}")
                DataRow("Network received", formatBytes(value.networkRxBytes)); DataRow("Network sent", formatBytes(value.networkTxBytes))
                DataRow("Disk read", formatBytes(value.blockReadBytes)); DataRow("Disk written", formatBytes(value.blockWriteBytes))
            } }
            FormSection("Diagnostics") { Button(onClick = { logs = true }) { Icon(Icons.Default.Info, null); Spacer(Modifier.width(8.dp)); Text("Logs") } }
            details?.ports?.takeIf { it.isNotEmpty() }?.let { values -> FormSection("Ports") { values.toSortedMap().forEach { (key, bindings) -> DataRow(key, bindings.joinToString { "${it.hostIP}:${it.hostPort}" }, true) } } }
            details?.mounts?.takeIf { it.isNotEmpty() }?.let { values -> FormSection("Mounts") { values.forEach { DataRow(it.destination, it.source, true) } } }
            details?.environment?.takeIf { it.isNotEmpty() }?.let { values -> FormSection("Environment") { values.forEach { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) } } }
            FormSection("Actions") {
                if ((details?.state ?: container.state) == "running") {
                    Button(onClick = { perform("restart") }, enabled = !working) { Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(8.dp)); Text("Restart") }
                    Button(onClick = { perform("stop") }, enabled = !working, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Icon(Icons.Default.Close, null); Spacer(Modifier.width(8.dp)); Text("Stop") }
                } else Button(onClick = { perform("start") }, enabled = !working) { Text("Start") }
                if (working) CircularProgressIndicator(); error?.let { ErrorText(it) }
            }
        }
    }
    if (deleting) ConfirmDeleteDialog("Delete ${container.name}?", "This permanently removes the container. This action cannot be undone.", {
        deleting = false
        scope.launch { try { session.client?.action("/api/v1/container/${container.id}", "DELETE"); onChanged(); onBack() } catch (exception: Exception) { error = exception.localizedMessage } }
    }, { deleting = false })
}

@Composable
private fun ContainerLogsScreen(session: AppSession, containerId: String, onBack: () -> Unit) {
    var logs by remember { mutableStateOf<String?>(null) }
    var tail by remember { mutableIntStateOf(200) }
    var refresh by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(containerId, tail, refresh) {
        while (isActive) {
            try { logs = session.client?.objectRequest("/api/v1/container/$containerId/logs?tail=$tail")?.getString("logs"); error = null }
            catch (exception: ApiException) { if (exception.unauthorized) { session.sessionExpired(); return@LaunchedEffect } else error = exception.message }
            delay(2_000)
        }
    }
    PageScaffold("Logs", onBack = onBack, actions = {
        listOf(100, 200, 500, 1000).forEach { value -> TextButton(onClick = { tail = value }) { Text(if (value == 1000) "1k" else value.toString(), fontWeight = if (tail == value) FontWeight.Bold else FontWeight.Normal) } }
    }) { modifier ->
        when { error != null && logs == null -> ErrorPane(error!!) { refresh++ }; logs == null -> LoadingBody("Loading logs…", modifier); else ->
            Column(modifier.fillMaxSize().horizontalScroll(rememberScrollState()).padding(16.dp)) { Text(logs!!.ifEmpty { "No logs available." }, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

private sealed interface ProxyRoute { data object List : ProxyRoute; data class Edit(val proxy: ProxyResource?) : ProxyRoute; data class Detail(val proxy: ProxyResource) : ProxyRoute }

@Composable
fun ProxiesScreen(session: AppSession, modifier: Modifier = Modifier) {
    var route by remember { mutableStateOf<ProxyRoute>(ProxyRoute.List) }
    var proxies by remember { mutableStateOf<List<ProxyResource>?>(null) }
    var domain by remember { mutableStateOf<String?>(null) }
    var policies by remember { mutableStateOf<List<PolicyResource>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(refresh, session.client?.baseUrl) {
        try {
            val objectValue = session.client?.objectRequest("/api/v1/proxy") ?: return@LaunchedEffect
            proxies = objectValue.keys().asSequence().map { ProxyResource.from(objectValue.getJSONObject(it)) }.sortedBy { it.subdomain.lowercase() }.toList()
            domain = session.client?.objectRequest("/api/v1/ddns/domain")?.getString("domain")
            val policyObject = session.client?.objectRequest("/api/v1/firewall/policy") ?: return@LaunchedEffect
            policies = policyObject.keys().asSequence().map { PolicyResource.from(policyObject.getJSONObject(it)) }.toList(); error = null
        } catch (exception: ApiException) { if (exception.unauthorized) session.sessionExpired() else error = exception.message }
        catch (exception: Exception) { error = exception.localizedMessage }
    }
    when (val current = route) {
        ProxyRoute.List -> PageScaffold("Proxies", modifier, actions = { IconButton(onClick = { refresh++ }) { Icon(Icons.Default.Refresh, "Refresh") }; IconButton(onClick = { route = ProxyRoute.Edit(null) }) { Icon(Icons.Default.Add, "New Proxy") } }) { bodyModifier ->
            when { error != null -> ErrorPane(error!!) { refresh++ }; proxies == null -> LoadingBody("Loading proxies…", bodyModifier); proxies!!.isEmpty() -> EmptyPane("No Proxies", "No proxies have been configured yet."); else ->
                LazyColumn(bodyModifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { items(proxies!!, key = { it.id }) { value ->
                    ResourceListCard({ route = ProxyRoute.Detail(value) }, { ResourceAvatar(Icons.AutoMirrored.Filled.Send) }, value.subdomain, value.sourceUrl) {
                        StatusPill(if (value.isDisabled) "disabled" else if (value.certificate.status == "error") "error" else "running", if (value.isDisabled) "Disabled" else if (value.certificate.status == "error") "Error" else "Live")
                    }
                } }
            }
        }
        is ProxyRoute.Edit -> ProxyEditorScreen(session, current.proxy, policies, { route = if (current.proxy == null) ProxyRoute.List else ProxyRoute.Detail(current.proxy) }) { saved -> refresh++; route = ProxyRoute.Detail(saved) }
        is ProxyRoute.Detail -> ProxyDetailScreen(session, current.proxy, domain, policies, { route = ProxyRoute.List }, { refresh++ }, { route = ProxyRoute.Edit(it) })
    }
}

@Composable
private fun ProxyDetailScreen(session: AppSession, initial: ProxyResource, domain: String?, policies: List<PolicyResource>, onBack: () -> Unit, onChanged: () -> Unit, onEdit: (ProxyResource) -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    var proxy by remember { mutableStateOf(initial) }; var deleting by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<String?>(null) }; var policy by remember { mutableStateOf<PolicyResource?>(null) }
    policy?.let { PolicyDetailScreen(session, it, { policy = null }, {}); return }
    fun update(path: String, method: String = "POST", body: JSONObject? = null) { scope.launch { try { val client = session.client ?: return@launch; proxy = if (body == null) { client.action(path, method); ProxyResource.from(client.objectRequest("/api/v1/proxy/${proxy.id}")) } else ProxyResource.from(client.objectRequest(path, method, body)); onChanged() } catch (exception: ApiException) { if (exception.unauthorized) session.sessionExpired() else error = exception.message } catch (exception: Exception) { error = exception.localizedMessage } } }
    PageScaffold(proxy.subdomain, onBack = onBack, actions = { IconButton(onClick = { onEdit(proxy) }) { Icon(Icons.Default.Edit, "Edit") }; IconButton(onClick = { deleting = true }) { Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.error) } }) { modifier ->
        FormPage(modifier, title = null) {
            FormSection { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) { ResourceAvatar(Icons.AutoMirrored.Filled.Send, size = 54); Column { Text(proxy.subdomain, fontWeight = FontWeight.Bold); StatusPill(if (proxy.isDisabled) "disabled" else if (proxy.certificate.status == "error") "error" else "running") } } }
            if (!proxy.isDisabled && !domain.isNullOrBlank()) { val url = "${if (proxy.tls == "only_http") "http" else "https"}://${proxy.subdomain}.$domain"; FormSection("Public Address") { TextButton(onClick = { openUrl(context, url) }) { Icon(Icons.Default.Home, null); Spacer(Modifier.width(8.dp)); Text(url) } } }
            FormSection("Routing") { DataRow("Source", proxy.sourceUrl, true); DataRow("TLS", tlsLabel(proxy.tls)); DataRow("Firewall Policy", policies.firstOrNull { it.id == proxy.policyId }?.name ?: proxy.policyId, onClick = { policies.firstOrNull { it.id == proxy.policyId }?.let { policy = it } }) }
            FormSection("Certificate") { Row { Text("Status", Modifier.weight(1f)); StatusPill(proxy.certificate.status) }; proxy.certificate.hostname?.let { DataRow("Hostname", it) }; proxy.certificate.expiresAt?.let { DataRow("Expires", it) }; proxy.certificate.error?.let { ErrorText(it); Button(onClick = { update("/api/v1/proxy/${proxy.id}/certificate/retry") }) { Text("Retry Certificate") } } }
            if (proxy.disabled != null) FormSection("Actions") { Button(onClick = { update("/api/v1/proxy/${proxy.id}/disabled", "PUT", JSONObject().put("disabled", !proxy.isDisabled)) }, colors = if (!proxy.isDisabled) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error) else ButtonDefaults.buttonColors()) { Icon(Icons.Default.Lock, null); Spacer(Modifier.width(8.dp)); Text(if (proxy.isDisabled) "Enable" else "Disable") } }
            error?.let { ErrorText(it) }
        }
    }
    if (deleting) ConfirmDeleteDialog("Delete ${proxy.subdomain}?", "This removes the reverse proxy rule. This action cannot be undone.", { deleting = false; scope.launch { try { session.client?.action("/api/v1/proxy/${proxy.id}", "DELETE"); onChanged(); onBack() } catch (exception: Exception) { error = exception.localizedMessage } } }, { deleting = false })
}

private sealed interface PolicyRoute { data object List : PolicyRoute; data class Edit(val policy: PolicyResource?) : PolicyRoute; data class Detail(val policy: PolicyResource) : PolicyRoute }

@Composable
fun FirewallScreen(session: AppSession, modifier: Modifier = Modifier) {
    var route by remember { mutableStateOf<PolicyRoute>(PolicyRoute.List) }; var policies by remember { mutableStateOf<List<PolicyResource>?>(null) }; var error by remember { mutableStateOf<String?>(null) }; var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(refresh, session.client?.baseUrl) { try { val objectValue = session.client?.objectRequest("/api/v1/firewall/policy") ?: return@LaunchedEffect; policies = objectValue.keys().asSequence().map { PolicyResource.from(objectValue.getJSONObject(it)) }.sortedWith(compareBy<PolicyResource> { it.id != "public" }.thenBy { it.name.lowercase() }).toList(); error = null } catch (exception: ApiException) { if (exception.unauthorized) session.sessionExpired() else error = exception.message } catch (exception: Exception) { error = exception.localizedMessage } }
    when (val current = route) {
        PolicyRoute.List -> PageScaffold("Firewall", modifier, actions = { IconButton(onClick = { refresh++ }) { Icon(Icons.Default.Refresh, "Refresh") }; IconButton(onClick = { route = PolicyRoute.Edit(null) }) { Icon(Icons.Default.Add, "New Policy") } }) { bodyModifier -> when { error != null -> ErrorPane(error!!) { refresh++ }; policies == null -> LoadingBody("Loading firewall…", bodyModifier); policies!!.isEmpty() -> EmptyPane("No Policies", "No firewall policies have been configured yet."); else -> LazyColumn(bodyModifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { items(policies!!, key = { it.id }) { value -> val count = value.allowedIps.size + value.tailscaleDevices.orEmpty().size; ResourceListCard({ route = PolicyRoute.Detail(value) }, { ResourceAvatar(if (value.id == "public") Icons.Default.Home else Icons.Default.Lock) }, value.name, if (value.id == "public") "Everyone can access" else "$count allowed ${if (count == 1) "source" else "sources"}") } } } }
        is PolicyRoute.Edit -> PolicyEditorScreen(session, current.policy, { route = current.policy?.let { PolicyRoute.Detail(it) } ?: PolicyRoute.List }) { saved -> refresh++; route = PolicyRoute.Detail(saved) }
        is PolicyRoute.Detail -> PolicyDetailScreen(session, current.policy, { route = PolicyRoute.List }, { refresh++ }, { route = PolicyRoute.Edit(it) })
    }
}

@Composable
fun PolicyDetailScreen(session: AppSession, initial: PolicyResource, onBack: () -> Unit, onChanged: () -> Unit, onEdit: ((PolicyResource) -> Unit)? = null) {
    val scope = rememberCoroutineScope(); var policy by remember { mutableStateOf(initial) }; var deleting by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<String?>(null) }
    PageScaffold(policy.name, onBack = onBack, actions = { if (policy.id != "public" && onEdit != null) { IconButton(onClick = { onEdit(policy) }) { Icon(Icons.Default.Edit, "Edit") }; IconButton(onClick = { deleting = true }) { Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.error) } } }) { modifier ->
        FormPage(modifier, title = null) {
            FormSection { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) { ResourceAvatar(if (policy.id == "public") Icons.Default.Home else Icons.Default.Lock, size = 54); Column { Text(policy.name, fontWeight = FontWeight.Bold); Text(if (policy.id == "public") "Default policy" else "Restricted access", color = MaterialTheme.colorScheme.onSurfaceVariant) } } }
            if (policy.id == "public") FormSection("Access") { Text("All addresses are allowed") } else {
                FormSection("Allowed IP Addresses") { if (policy.allowedIps.isEmpty()) Text("No IP addresses", color = MaterialTheme.colorScheme.onSurfaceVariant); policy.allowedIps.forEach { Text(it, fontFamily = FontFamily.Monospace) } }
                FormSection("Tailscale Devices") { if (policy.tailscaleDevices.orEmpty().isEmpty()) Text("No Tailscale devices", color = MaterialTheme.colorScheme.onSurfaceVariant); policy.tailscaleDevices.orEmpty().forEach { DataRow(it.name, it.address) } }
            }
            error?.let { ErrorText(it) }
        }
    }
    if (deleting) ConfirmDeleteDialog("Delete ${policy.name}?", "Apps and proxies using this policy will become Public. This action cannot be undone.", { deleting = false; scope.launch { try { session.client?.action("/api/v1/firewall/policy/${policy.id}", "DELETE"); onChanged(); onBack() } catch (exception: Exception) { error = exception.localizedMessage } } }, { deleting = false })
}
