package com.containarr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.TimeZone

private val tlsChoices = listOf(
    "only_http" to "Only HTTP", "only_https" to "Only HTTPS",
    "redirect_http_to_https" to "Redirect HTTP to HTTPS", "both_http_and_https" to "HTTP and HTTPS",
)

private sealed interface CreationRoute { data object Registry : CreationRoute; data class Install(val entry: RegistryEntry) : CreationRoute; data object Custom : CreationRoute }

@Composable
fun AppCreationScreen(session: AppSession, domain: String?, policies: List<PolicyResource>, onBack: () -> Unit, onSaved: (AppResource) -> Unit) {
    var route by remember { mutableStateOf<CreationRoute>(CreationRoute.Registry) }
    var registry by remember { mutableStateOf<List<RegistryEntry>?>(null) }
    var search by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(refresh) {
        try {
            val json = session.client?.objectRequest("/api/v1/app/registry") ?: return@LaunchedEffect
            registry = json.keys().asSequence().map { RegistryEntry(it, RegistryApp.from(json.getJSONObject(it))) }
                .sortedWith(compareBy<RegistryEntry> { it.app.category.lowercase() }.thenBy { it.app.name.lowercase() }).toList()
            error = null
        } catch (exception: ApiException) { if (exception.unauthorized) session.sessionExpired() else error = exception.message }
        catch (exception: Exception) { error = exception.localizedMessage }
    }
    when (val current = route) {
        CreationRoute.Registry -> PageScaffold("Add an App", onBack = onBack, actions = {
            TextButton(onClick = { route = CreationRoute.Custom }) { Icon(Icons.AutoMirrored.Filled.List, null); Spacer(Modifier.width(6.dp)); Text("Custom") }
        }) { modifier ->
            Column(modifier.fillMaxSize()) {
                OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth().padding(12.dp), label = { Text("Search apps") }, singleLine = true)
                val filtered = registry?.filter { search.isBlank() || listOf(it.id, it.app.name, it.app.category, it.app.description).any { value -> value.contains(search, true) } }
                when { error != null -> ErrorPane(error!!) { refresh++ }; filtered == null -> LoadingBodyEditor("Loading app registry…"); filtered.isEmpty() -> EmptyPane("No Results", "No registry apps match your search."); else ->
                    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { items(filtered, key = { it.id }) { entry ->
                        androidx.compose.material3.Card(onClick = { route = CreationRoute.Install(entry) }, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                RemoteLogo(entry.app.logoUrl)
                                Column { Text(entry.app.name, fontWeight = FontWeight.SemiBold); Text(entry.app.category, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall); Text(entry.app.description, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                        }
                    } }
                }
            }
        }
        is CreationRoute.Install -> RegistryInstallScreen(session, current.entry, domain, policies, { route = CreationRoute.Registry }, onSaved)
        CreationRoute.Custom -> AppEditorScreen(session, null, policies, { route = CreationRoute.Registry }, onSaved)
    }
}

@Composable
private fun LoadingBodyEditor(label: String) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator(); Text(label, Modifier.padding(top = 12.dp)) }
}

@Composable
private fun RegistryInstallScreen(session: AppSession, entry: RegistryEntry, domain: String?, policies: List<PolicyResource>, onBack: () -> Unit, onSaved: (AppResource) -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    val headless = entry.app.port == null
    var subdomain by remember { mutableStateOf(entry.id) }; var tls by remember { mutableStateOf("only_https") }; var policyId by remember { mutableStateOf("public") }
    var networkMode by remember { mutableStateOf(entry.app.dockerNetworkMode) }; var userId by remember { mutableStateOf(entry.app.dockerUserId?.toString().orEmpty()) }; var groupId by remember { mutableStateOf(entry.app.dockerGroupId?.toString().orEmpty()) }; var privileged by remember { mutableStateOf(entry.app.dockerPrivileged) }
    var environment by remember { mutableStateOf(entry.app.dockerEnvironment.toSortedMap().map { "${it.key}=${if (it.value == "$" + "TIMEZONE") TimeZone.getDefault().id else it.value}" }.joinToString("\n")) }
    var volumes by remember { mutableStateOf(entry.app.dockerVolumes.joinToString("\n")) }; var devices by remember { mutableStateOf(entry.app.dockerDevices.joinToString("\n")) }; var ports by remember { mutableStateOf(entry.app.dockerPorts.joinToString("\n") { "${it.host}:${it.container}/${it.protocol}" }) }; var capabilities by remember { mutableStateOf(entry.app.dockerCapabilities.joinToString("\n")) }
    var saving by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<String?>(null) }
    fun save() {
        if (saving || subdomain.isBlank()) return
        if (listOf(volumes, devices, environment).any { it.contains("\$REQUIRED") }) {
            error = "Replace each \$REQUIRED placeholder in the volumes, devices or environment before installing."
            return
        }
        saving = true; error = null
        val env = JSONObject(); environment.lines().forEach { line -> val trimmed = line.trim(); val split = trimmed.indexOf('='); if (split > 0) env.put(trimmed.substring(0, split).trim(), trimmed.substring(split + 1)) }
        val portArray = JSONArray(); ports.lines().forEach { line -> val parts = line.trim().split('/', limit = 2); val numbers = parts[0].split(':', limit = 2); if (numbers.size == 2) { val host = numbers[0].toIntOrNull(); val container = numbers[1].toIntOrNull(); if (host != null && container != null) portArray.put(DockerPort(host, container, if (parts.getOrNull(1)?.lowercase() == "udp") "udp" else "tcp").json()) } }
        val payload = JSONObject().put("subdomain", subdomain.trim()).put("tls", tls).put("dockerEnvironment", env)
            .put("dockerVolumes", JSONArray(volumes.lines().map { it.trim() }.filter { it.isNotEmpty() })).put("dockerDevices", JSONArray(devices.lines().map { it.trim() }.filter { it.isNotEmpty() }))
            .put("dockerPorts", portArray).put("dockerUserId", userId.toIntOrNull() ?: JSONObject.NULL).put("dockerGroupId", groupId.toIntOrNull() ?: JSONObject.NULL)
            .put("dockerPrivileged", privileged).put("dockerCapabilities", JSONArray(capabilities.lines().map { it.trim() }.filter { it.isNotEmpty() })).put("dockerNetworkMode", networkMode).put("policyId", policyId)
        // The registry endpoint requires a web port. Custom apps can omit it.
        val path = if (headless) {
            payload.put("name", entry.app.name).put("dockerImage", entry.app.dockerImage)
            "/api/v1/app"
        } else {
            payload.put("registryId", entry.id)
            "/api/v1/app/registry"
        }
        scope.launch { try { val saved = AppResource.from(session.client?.objectRequest(path, "POST", payload) ?: return@launch); onSaved(saved) } catch (exception: ApiException) { if (exception.unauthorized) session.sessionExpired() else error = exception.message } catch (exception: Exception) { error = exception.localizedMessage }; saving = false }
    }
    PageScaffold("Install ${entry.app.name}", onBack = onBack, actions = { TextButton(onClick = { save() }, enabled = !saving && subdomain.isNotBlank()) { Text("Install", fontWeight = FontWeight.Bold) } }) { modifier ->
        FormPage(modifier, title = null) {
            error?.let { ErrorText(it) }
            FormSection { Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { RemoteLogo(entry.app.logoUrl, 54); Column(Modifier.weight(1f)) { Text(entry.app.name, fontWeight = FontWeight.Bold); Text(entry.app.description, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(entry.app.dockerImage, style = MaterialTheme.typography.bodySmall) }; IconButton(onClick = { openUrl(context, entry.app.website) }) { Icon(Icons.Default.Home, "Open website") } } }
            FormSection("Access") {
                OutlinedTextField(subdomain, { subdomain = it }, Modifier.fillMaxWidth(), label = { Text("Subdomain") }, singleLine = true)
                if (headless) {
                    Text("This app has no web port. It will be installed as a custom app.")
                } else if (!domain.isNullOrBlank()) {
                    DataRow("Public URL", if (subdomain.isBlank()) domain else "$subdomain.$domain")
                }
                ChoiceField("TLS", tls, tlsChoices) { tls = it }
                ChoiceField("Firewall Policy", policyId, policies.sortedBy { it.name.lowercase() }.map { it.id to it.name }) { policyId = it }
            }
            FormSection("Docker") { ChoiceField("Network", networkMode, listOf("bridge" to "Bridge", "host" to "Host")) { networkMode = it }; NumberField("User ID (default)", userId) { userId = it }; NumberField("Group ID (default)", groupId) { groupId = it }; Row(verticalAlignment = Alignment.CenterVertically) { Text("Privileged", Modifier.weight(1f)); Switch(privileged, { privileged = it }) } }
            LongTextField("Environment", environment, { environment = it }, supporting = "One KEY=value entry per line."); LongTextField("Volumes", volumes, { volumes = it }, supporting = "One host:container mapping per line."); LongTextField("Devices", devices, { devices = it }, 3); LongTextField("Published Ports", ports, { ports = it }, 3, "One host:container/protocol mapping per line."); LongTextField("Capabilities", capabilities, { capabilities = it }, 3)
            if (saving) CircularProgressIndicator(); error?.let { ErrorText(it) }
        }
    }
}

@Composable
fun AppEditorScreen(session: AppSession, app: AppResource?, policies: List<PolicyResource>, onBack: () -> Unit, onSaved: (AppResource) -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(app?.name.orEmpty()) }; var image by remember { mutableStateOf(app?.dockerImage.orEmpty()) }; var subdomain by remember { mutableStateOf(app?.subdomain.orEmpty()) }; var port by remember { mutableStateOf(app?.port?.toString().orEmpty()) }
    var tls by remember { mutableStateOf(app?.tls ?: "only_https") }; var policyId by remember { mutableStateOf(app?.policyId ?: "public") }; var networkMode by remember { mutableStateOf(app?.dockerNetworkMode ?: "bridge") }; var userId by remember { mutableStateOf(app?.dockerUserId?.toString().orEmpty()) }; var groupId by remember { mutableStateOf(app?.dockerGroupId?.toString().orEmpty()) }; var privileged by remember { mutableStateOf(app?.dockerPrivileged ?: false) }
    var environment by remember { mutableStateOf(app?.dockerEnvironment?.toSortedMap()?.map { "${it.key}=${it.value}" }?.joinToString("\n").orEmpty()) }; var volumes by remember { mutableStateOf(app?.dockerVolumes?.joinToString("\n").orEmpty()) }; var devices by remember { mutableStateOf(app?.dockerDevices?.joinToString("\n").orEmpty()) }; var ports by remember { mutableStateOf(app?.dockerPorts?.joinToString("\n") { "${it.host}:${it.container}/${it.protocol}" }.orEmpty()) }; var capabilities by remember { mutableStateOf(app?.dockerCapabilities?.joinToString("\n").orEmpty()) }
    var saving by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<String?>(null) }
    fun save() {
        if (saving || name.isBlank() || image.isBlank()) return
        saving = true; error = null
        val env = JSONObject(); environment.lines().forEach { line -> val trimmed = line.trim(); val split = trimmed.indexOf('='); if (split > 0) env.put(trimmed.substring(0, split).trim(), trimmed.substring(split + 1)) }
        val portArray = JSONArray(); ports.lines().forEach { line -> val parts = line.trim().split('/', limit = 2); val numbers = parts[0].split(':', limit = 2); if (numbers.size == 2) { val host = numbers[0].toIntOrNull(); val container = numbers[1].toIntOrNull(); if (host != null && container != null) portArray.put(DockerPort(host, container, if (parts.getOrNull(1)?.lowercase() == "udp") "udp" else "tcp").json()) } }
        val payload = JSONObject().put("name", name.trim()).put("subdomain", subdomain.trim().takeIf { it.isNotEmpty() } ?: JSONObject.NULL).put("port", port.toIntOrNull() ?: JSONObject.NULL).put("tls", tls).put("dockerImage", image.trim()).put("dockerNetworkMode", networkMode)
            .put("dockerVolumes", JSONArray(volumes.lines().map { it.trim() }.filter { it.isNotEmpty() })).put("dockerDevices", JSONArray(devices.lines().map { it.trim() }.filter { it.isNotEmpty() })).put("dockerPorts", portArray).put("dockerEnvironment", env).put("dockerUserId", userId.toIntOrNull() ?: JSONObject.NULL).put("dockerGroupId", groupId.toIntOrNull() ?: JSONObject.NULL).put("dockerPrivileged", privileged).put("dockerCapabilities", JSONArray(capabilities.lines().map { it.trim() }.filter { it.isNotEmpty() })).put("policyId", policyId)
        scope.launch { try { val saved = AppResource.from(session.client?.objectRequest(app?.let { "/api/v1/app/${it.id}" } ?: "/api/v1/app", if (app == null) "POST" else "PUT", payload) ?: return@launch); onSaved(saved) } catch (exception: ApiException) { if (exception.unauthorized) session.sessionExpired() else error = exception.message } catch (exception: Exception) { error = exception.localizedMessage }; saving = false }
    }
    PageScaffold(if (app == null) "New App" else "Edit App", onBack = onBack, actions = { TextButton(onClick = { save() }, enabled = !saving && name.isNotBlank() && image.isNotBlank()) { Text("Save", fontWeight = FontWeight.Bold) } }) { modifier ->
        FormPage(modifier, title = null) {
            FormSection("App") { OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }); OutlinedTextField(image, { image = it }, Modifier.fillMaxWidth(), label = { Text("Docker image") }); OutlinedTextField(subdomain, { subdomain = it }, Modifier.fillMaxWidth(), label = { Text("Subdomain") }); NumberField("Port", port) { port = it } }
            FormSection("Access") { ChoiceField("TLS", tls, tlsChoices) { tls = it }; ChoiceField("Firewall Policy", policyId, policies.sortedBy { it.name.lowercase() }.map { it.id to it.name }) { policyId = it } }
            FormSection("Docker") { ChoiceField("Network", networkMode, listOf("bridge" to "Bridge", "host" to "Host")) { networkMode = it }; NumberField("User ID (default)", userId) { userId = it }; NumberField("Group ID (default)", groupId) { groupId = it }; Row(verticalAlignment = Alignment.CenterVertically) { Text("Privileged", Modifier.weight(1f)); Switch(privileged, { privileged = it }) } }
            LongTextField("Environment", environment, { environment = it }, supporting = "One KEY=value entry per line."); LongTextField("Volumes", volumes, { volumes = it }, supporting = "One host:container mapping per line."); LongTextField("Devices", devices, { devices = it }, 3); LongTextField("Published Ports", ports, { ports = it }, 3, "One host:container/protocol mapping per line, for example 8080:80/tcp."); LongTextField("Capabilities", capabilities, { capabilities = it }, 3)
            if (saving) CircularProgressIndicator(); error?.let { ErrorText(it) }
        }
    }
}

@Composable
private fun NumberField(label: String, value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(value, { if (it.all(Char::isDigit)) onValueChange(it) }, Modifier.fillMaxWidth(), label = { Text(label) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
}

@Composable
fun ProxyEditorScreen(session: AppSession, proxy: ProxyResource?, policies: List<PolicyResource>, onBack: () -> Unit, onSaved: (ProxyResource) -> Unit) {
    val scope = rememberCoroutineScope(); var subdomain by remember { mutableStateOf(proxy?.subdomain.orEmpty()) }; var sourceUrl by remember { mutableStateOf(proxy?.sourceUrl.orEmpty()) }; var tls by remember { mutableStateOf(proxy?.tls ?: "only_https") }; var policyId by remember { mutableStateOf(proxy?.policyId ?: "public") }; var saving by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<String?>(null) }
    fun save() { if (saving || subdomain.isBlank() || runCatching { java.net.URI(sourceUrl).let { it.scheme != null && it.host != null } }.getOrDefault(false).not()) return; saving = true; error = null; val payload = JSONObject().put("subdomain", subdomain.trim()).put("tls", tls).put("sourceUrl", sourceUrl.trim()).put("policyId", policyId); scope.launch { try { val saved = ProxyResource.from(session.client?.objectRequest(proxy?.let { "/api/v1/proxy/${it.id}" } ?: "/api/v1/proxy", if (proxy == null) "POST" else "PUT", payload) ?: return@launch); onSaved(saved) } catch (exception: ApiException) { if (exception.unauthorized) session.sessionExpired() else error = exception.message } catch (exception: Exception) { error = exception.localizedMessage }; saving = false } }
    PageScaffold(if (proxy == null) "New Proxy" else "Edit Proxy", onBack = onBack, actions = { TextButton(onClick = { save() }, enabled = !saving && subdomain.isNotBlank() && sourceUrl.isNotBlank()) { Text("Save", fontWeight = FontWeight.Bold) } }) { modifier -> FormPage(modifier, title = null) { FormSection("Routing") { OutlinedTextField(subdomain, { subdomain = it }, Modifier.fillMaxWidth(), label = { Text("Subdomain") }); OutlinedTextField(sourceUrl, { sourceUrl = it }, Modifier.fillMaxWidth(), label = { Text("Source URL") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)) }; FormSection("Access") { ChoiceField("TLS", tls, tlsChoices) { tls = it }; ChoiceField("Firewall Policy", policyId, policies.sortedBy { it.name.lowercase() }.map { it.id to it.name }) { policyId = it } }; if (saving) CircularProgressIndicator(); error?.let { ErrorText(it) } } }
}

@Composable
fun PolicyEditorScreen(session: AppSession, policy: PolicyResource?, onBack: () -> Unit, onSaved: (PolicyResource) -> Unit) {
    val scope = rememberCoroutineScope(); var name by remember { mutableStateOf(policy?.name.orEmpty()) }; var allowed by remember { mutableStateOf(policy?.allowedIps.orEmpty()) }; var address by remember { mutableStateOf("") }; var saving by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<String?>(null) }
    fun add() { val value = address.trim(); if (value.isNotEmpty() && value !in allowed) allowed = allowed + value; address = "" }
    fun save() { if (saving || name.isBlank()) return; saving = true; error = null; val pending = address.trim(); val submitted = if (pending.isNotEmpty() && pending !in allowed) allowed + pending else allowed; val payload = JSONObject().put("name", name.trim()).put("allowedIps", JSONArray(submitted)); scope.launch { try { val saved = PolicyResource.from(session.client?.objectRequest(policy?.let { "/api/v1/firewall/policy/${it.id}" } ?: "/api/v1/firewall/policy", if (policy == null) "POST" else "PUT", payload) ?: return@launch); onSaved(saved) } catch (exception: ApiException) { if (exception.unauthorized) session.sessionExpired() else error = exception.message } catch (exception: Exception) { error = exception.localizedMessage }; saving = false } }
    PageScaffold(if (policy == null) "New Policy" else "Edit Policy", onBack = onBack, actions = { TextButton(onClick = { save() }, enabled = !saving && name.isNotBlank()) { Text("Save", fontWeight = FontWeight.Bold) } }) { modifier -> FormPage(modifier, title = null) { FormSection("Policy") { OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }) }; FormSection("Allowed IP Addresses") { allowed.forEach { value -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(value, Modifier.weight(1f)); IconButton(onClick = { allowed = allowed - value }) { Icon(Icons.Default.Delete, "Remove") } } }; Row(verticalAlignment = Alignment.CenterVertically) { OutlinedTextField(address, { address = it }, Modifier.weight(1f), label = { Text("Address or CIDR range") }, singleLine = true); IconButton(onClick = { add() }, enabled = address.isNotBlank()) { Icon(Icons.Default.Add, "Add") } }; Text("Examples: 192.168.1.25 or 10.0.0.0/8.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; if (saving) CircularProgressIndicator(); error?.let { ErrorText(it) } } }
}
