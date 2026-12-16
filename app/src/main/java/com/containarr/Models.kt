package com.containarr

import org.json.JSONArray
import org.json.JSONObject

private fun JSONObject.stringOrNull(key: String): String? =
    if (has(key) && !isNull(key)) getString(key) else null

private fun JSONObject.intOrNull(key: String): Int? =
    if (has(key) && !isNull(key)) getInt(key) else null

private fun JSONObject.boolOrNull(key: String): Boolean? =
    if (has(key) && !isNull(key)) getBoolean(key) else null

private fun JSONArray.strings(): List<String> = List(length()) { getString(it) }

private fun JSONObject.stringMap(): Map<String, String> = keys().asSequence().associateWith { getString(it) }

data class AuthUser(val id: String, val username: String) {
    companion object { fun from(json: JSONObject) = AuthUser(json.getString("id"), json.getString("username")) }
}

data class AuthState(val onboardingRequired: Boolean, val authenticated: Boolean, val user: AuthUser?) {
    companion object {
        fun from(json: JSONObject) = AuthState(
            json.getBoolean("onboardingRequired"),
            json.getBoolean("authenticated"),
            json.optJSONObject("user")?.let(AuthUser::from),
        )
    }
}

data class CertificateStatus(val hostname: String?, val status: String, val expiresAt: String?, val error: String?) {
    companion object {
        fun from(json: JSONObject) = CertificateStatus(
            json.stringOrNull("hostname"), json.getString("status"),
            json.stringOrNull("expiresAt"), json.stringOrNull("error"),
        )
    }
}

data class AppContainerError(val containerId: String, val exitCode: Int, val finishedAt: String, val logs: String) {
    companion object {
        fun from(json: JSONObject) = AppContainerError(
            json.getString("containerId"), json.getInt("exitCode"),
            json.getString("finishedAt"), json.getString("logs"),
        )
    }
}

data class ImageUpdateStatus(val status: String, val checkedAt: String?, val error: String?) {
    companion object {
        fun from(json: JSONObject) = ImageUpdateStatus(
            json.getString("status"), json.stringOrNull("checkedAt"), json.stringOrNull("error"),
        )
    }
}

data class DockerPort(val host: Int, val container: Int, val protocol: String) {
    fun json() = JSONObject().put("host", host).put("container", container).put("protocol", protocol)
    companion object {
        fun from(json: JSONObject) = DockerPort(json.getInt("host"), json.getInt("container"), json.getString("protocol"))
    }
}

data class AppResource(
    val id: String, val name: String?, val subdomain: String?, val state: String?, val port: Int?,
    val url: String?, val registryId: String?, val registryVersion: Int?, val tls: String,
    val containerId: String?, val containerError: AppContainerError?, val dockerImage: String,
    val autoUpdate: Boolean, val disabled: Boolean?, val policyId: String,
    val imageUpdate: ImageUpdateStatus, val dockerNetworkMode: String, val dockerVolumes: List<String>,
    val dockerDevices: List<String>, val dockerPorts: List<DockerPort>,
    val dockerEnvironment: Map<String, String>, val dockerUserId: Int?, val dockerGroupId: Int?,
    val dockerPrivileged: Boolean, val dockerCapabilities: List<String>, val certificate: CertificateStatus,
) {
    val isDisabled get() = disabled ?: false
    companion object {
        fun from(json: JSONObject) = AppResource(
            id = json.getString("id"), name = json.stringOrNull("name"), subdomain = json.stringOrNull("subdomain"),
            state = json.stringOrNull("state"), port = json.intOrNull("port"), url = json.stringOrNull("url"),
            registryId = json.stringOrNull("registryId"), registryVersion = json.intOrNull("registryVersion"),
            tls = json.getString("tls"), containerId = json.stringOrNull("containerId"),
            containerError = json.optJSONObject("containerError")?.let(AppContainerError::from),
            dockerImage = json.getString("dockerImage"), autoUpdate = json.optBoolean("autoUpdate", false),
            disabled = json.boolOrNull("disabled"), policyId = json.getString("policyId"),
            imageUpdate = ImageUpdateStatus.from(json.getJSONObject("imageUpdate")),
            dockerNetworkMode = json.optString("dockerNetworkMode", "bridge"),
            dockerVolumes = json.optJSONArray("dockerVolumes")?.strings() ?: emptyList(),
            dockerDevices = json.optJSONArray("dockerDevices")?.strings() ?: emptyList(),
            dockerPorts = json.optJSONArray("dockerPorts")?.let { a -> List(a.length()) { DockerPort.from(a.getJSONObject(it)) } } ?: emptyList(),
            dockerEnvironment = json.optJSONObject("dockerEnvironment")?.stringMap() ?: emptyMap(),
            dockerUserId = json.intOrNull("dockerUserId"), dockerGroupId = json.intOrNull("dockerGroupId"),
            dockerPrivileged = json.optBoolean("dockerPrivileged", false),
            dockerCapabilities = json.optJSONArray("dockerCapabilities")?.strings() ?: emptyList(),
            certificate = CertificateStatus.from(json.getJSONObject("certificate")),
        )
    }
}

data class RegistryApp(
    val category: String, val version: Int, val name: String, val logoUrl: String, val port: Int?,
    val description: String, val website: String, val dockerImage: String, val dockerPorts: List<DockerPort>,
    val dockerNetworkMode: String, val dockerVolumes: List<String>, val dockerDevices: List<String>,
    val dockerEnvironment: Map<String, String>, val dockerUserId: Int?, val dockerGroupId: Int?,
    val dockerPrivileged: Boolean, val dockerCapabilities: List<String>,
) {
    companion object {
        fun from(json: JSONObject): RegistryApp {
            fun mappings(key: String): List<String> {
                val array = json.optJSONArray(key)
                if (array != null) return array.strings()
                val objectValue = json.optJSONObject(key) ?: return emptyList()
                return objectValue.keys().asSequence().sorted().map { "$it:${objectValue.getString(it)}" }.toList()
            }
            return RegistryApp(
                json.getString("category"), json.getInt("version"), json.getString("name"),
                json.getString("logoUrl"), json.intOrNull("port"), json.getString("description"),
                json.getString("website"), json.getString("dockerImage"),
                json.optJSONArray("dockerPorts")?.let { a -> List(a.length()) { DockerPort.from(a.getJSONObject(it)) } } ?: emptyList(),
                json.optString("dockerNetworkMode", "bridge"), mappings("dockerVolumes"), mappings("dockerDevices"),
                json.optJSONObject("dockerEnvironment")?.stringMap() ?: emptyMap(),
                json.intOrNull("dockerUserId"), json.intOrNull("dockerGroupId"),
                json.optBoolean("dockerPrivileged", false),
                json.optJSONArray("dockerCapabilities")?.strings() ?: emptyList(),
            )
        }
    }
}

data class RegistryEntry(val id: String, val app: RegistryApp)

data class ContainerResource(
    val id: String, val name: String, val image: String, val state: String, val status: String,
    val labels: Map<String, String>,
) {
    companion object {
        fun from(json: JSONObject) = ContainerResource(
            json.getString("id"), json.getString("name"), json.getString("image"),
            json.getString("state"), json.getString("status"),
            json.optJSONObject("labels")?.stringMap() ?: emptyMap(),
        )
    }
}

data class ContainerPortBinding(val hostIP: String, val hostPort: String)
data class ContainerMount(val type: String, val source: String, val destination: String, val mode: String, val readWrite: Boolean)

data class ContainerDetails(
    val id: String, val name: String, val image: String, val imageId: String, val state: String,
    val status: String, val created: String, val startedAt: String, val finishedAt: String,
    val platform: String, val restartCount: Int, val networkMode: String, val privileged: Boolean,
    val ports: Map<String, List<ContainerPortBinding>>, val mounts: List<ContainerMount>, val environment: List<String>,
) {
    companion object {
        fun from(json: JSONObject): ContainerDetails {
            val portsObject = json.getJSONObject("ports")
            val ports = portsObject.keys().asSequence().associateWith { key ->
                if (portsObject.isNull(key)) emptyList() else {
                    val values = portsObject.getJSONArray(key)
                    List(values.length()) { index ->
                        val value = values.getJSONObject(index)
                        ContainerPortBinding(value.getString("HostIp"), value.getString("HostPort"))
                    }
                }
            }
            val mountsArray = json.getJSONArray("mounts")
            return ContainerDetails(
                json.getString("id"), json.getString("name"), json.getString("image"), json.getString("imageId"),
                json.getString("state"), json.getString("status"), json.getString("created"),
                json.getString("startedAt"), json.getString("finishedAt"), json.getString("platform"),
                json.getInt("restartCount"), json.getString("networkMode"), json.getBoolean("privileged"), ports,
                List(mountsArray.length()) { index ->
                    val value = mountsArray.getJSONObject(index)
                    ContainerMount(value.getString("Type"), value.getString("Source"), value.getString("Destination"), value.getString("Mode"), value.getBoolean("RW"))
                },
                json.getJSONArray("environment").strings(),
            )
        }
    }
}

data class ContainerStats(
    val id: String, val read: String, val cpuPercent: Double, val memoryUsage: Double, val memoryLimit: Double,
    val blockReadBytes: Double, val blockWriteBytes: Double, val networkRxBytes: Double, val networkTxBytes: Double,
) {
    companion object {
        fun from(json: JSONObject) = ContainerStats(
            json.getString("id"), json.getString("read"), json.getDouble("cpuPercent"),
            json.getDouble("memoryUsage"), json.getDouble("memoryLimit"), json.getDouble("blockReadBytes"),
            json.getDouble("blockWriteBytes"), json.getDouble("networkRxBytes"), json.getDouble("networkTxBytes"),
        )
    }
}

data class ProxyResource(
    val id: String, val subdomain: String, val tls: String, val sourceUrl: String, val policyId: String,
    val disabled: Boolean?, val createdAt: String, val updatedAt: String, val certificate: CertificateStatus,
) {
    val isDisabled get() = disabled ?: false
    companion object {
        fun from(json: JSONObject) = ProxyResource(
            json.getString("id"), json.getString("subdomain"), json.getString("tls"),
            json.getString("sourceUrl"), json.getString("policyId"), json.boolOrNull("disabled"),
            json.getString("createdAt"), json.getString("updatedAt"),
            CertificateStatus.from(json.getJSONObject("certificate")),
        )
    }
}

data class TailscaleDeviceReference(val id: String, val name: String, val address: String)

data class PolicyResource(
    val id: String, val name: String, val allowedIps: List<String>,
    val tailscaleDevices: List<TailscaleDeviceReference>?, val createdAt: String?, val updatedAt: String?,
) {
    companion object {
        fun from(json: JSONObject): PolicyResource {
            val devices = json.optJSONArray("tailscaleDevices")?.let { values ->
                List(values.length()) { index ->
                    val value = values.getJSONObject(index)
                    TailscaleDeviceReference(value.getString("id"), value.getString("name"), value.getString("address"))
                }
            }
            return PolicyResource(
                json.getString("id"), json.getString("name"), json.getJSONArray("allowedIps").strings(),
                devices, json.stringOrNull("createdAt"), json.stringOrNull("updatedAt"),
            )
        }
    }
}

data class DomainSettings(val domain: String, val customDomain: String?, val generatedDomain: String) {
    companion object {
        fun from(json: JSONObject) = DomainSettings(
            json.getString("domain"), json.stringOrNull("customDomain"), json.getString("generatedDomain"),
        )
    }
}

data class ProtocolReachability(val reachable: Boolean, val statusCode: Int?, val error: String?)
data class DNSReachability(val configured: Boolean, val target: String?, val error: String?)
data class DomainReachability(
    val hostname: String, val expectedTarget: String, val dns: DNSReachability,
    val http: ProtocolReachability, val https: ProtocolReachability,
) {
    companion object {
        fun from(json: JSONObject): DomainReachability {
            val dns = json.getJSONObject("dns")
            val http = json.getJSONObject("http")
            val https = json.getJSONObject("https")
            return DomainReachability(
                json.getString("hostname"), json.getString("expectedTarget"),
                DNSReachability(dns.getBoolean("configured"), dns.stringOrNull("target"), dns.stringOrNull("error")),
                ProtocolReachability(http.getBoolean("reachable"), http.intOrNull("statusCode"), http.stringOrNull("error")),
                ProtocolReachability(https.getBoolean("reachable"), https.intOrNull("statusCode"), https.stringOrNull("error")),
            )
        }
    }
}

data class BackupSettings(
    val strategy: String, val repositoryUrl: String, val branch: String, val publicKey: String, val configured: Boolean,
    val backingUp: Boolean, val lastBackupAt: String?, val error: String?,
) {
    companion object {
        fun from(json: JSONObject) = BackupSettings(
            json.optString("strategy", "git"), json.getString("repositoryUrl"), json.getString("branch"), json.getString("publicKey"),
            json.getBoolean("configured"), json.getBoolean("backingUp"),
            json.stringOrNull("lastBackupAt"), json.stringOrNull("error"),
        )
    }
}

data class ContainarrUpdateStatus(
    val currentVersion: String, val latestVersion: String?, val updateAvailable: Boolean,
    val checkedAt: String?, val error: String?, val installing: Boolean, val installError: String?,
) {
    companion object {
        fun from(json: JSONObject) = ContainarrUpdateStatus(
            json.getString("currentVersion"), json.stringOrNull("latestVersion"), json.getBoolean("updateAvailable"),
            json.stringOrNull("checkedAt"), json.stringOrNull("error"), json.getBoolean("installing"),
            json.stringOrNull("installError"),
        )
    }
}
