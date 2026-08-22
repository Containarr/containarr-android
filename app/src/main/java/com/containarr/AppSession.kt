package com.containarr

import android.content.Context
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.net.URI
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

sealed interface SessionRoute {
    data object Loading : SessionRoute
    data object Server : SessionRoute
    data class Credentials(val onboardingRequired: Boolean) : SessionRoute
    data object Dashboard : SessionRoute
}

class AppSession(private val context: Context) {
    private val preferences = context.getSharedPreferences("containarr", Context.MODE_PRIVATE)
    var route: SessionRoute by mutableStateOf(SessionRoute.Loading)
    var serverInput by mutableStateOf("")
    var username by mutableStateOf("")
    var errorMessage by mutableStateOf<String?>(null)
    var isWorking by mutableStateOf(false)
    val savedServers = mutableStateListOf<String>()
    var client: ApiClient? by mutableStateOf(null)
        private set
    var currentUser: AuthUser? by mutableStateOf(null)
        private set

    init { savedServers.addAll(preferences.getStringSet("servers", emptySet()).orEmpty().sorted()) }

    suspend fun restore() {
        if (route != SessionRoute.Loading) return
        val savedServer = preferences.getString("server", null)
        if (savedServer == null) {
            route = SessionRoute.Server
            return
        }
        if (!savedServers.contains(savedServer)) {
            savedServers.add(savedServer)
            preferences.edit().putStringSet("servers", savedServers.toSet()).apply()
        }
        serverInput = savedServer
        client = ApiClient(savedServer)
        try {
            val state = AuthState.from(client!!.objectRequest("/api/v1/auth/state"))
            if (state.authenticated) {
                currentUser = state.user
                route = SessionRoute.Dashboard
                return
            }
            val credentials = if (!state.onboardingRequired) readCredentials(savedServer) else null
            if (credentials != null) {
                username = credentials.first
                try {
                    authenticate(credentials.first, credentials.second, false, false)
                    return
                } catch (_: Exception) {
                    errorMessage = "Saved sign-in expired. Enter your password to continue."
                }
            }
            route = SessionRoute.Credentials(state.onboardingRequired)
        } catch (error: Exception) {
            errorMessage = error.localizedMessage
            route = SessionRoute.Server
        }
    }

    suspend fun verifyServer() {
        errorMessage = null
        isWorking = true
        try { selectServer(serverInput) } catch (error: Exception) { errorMessage = error.localizedMessage }
        isWorking = false
    }

    suspend fun selectServer(server: String) {
        val value = server.trim().trimEnd('/')
        val uri = try { URI(value) } catch (_: Exception) { throw ApiException("Enter a valid HTTP or HTTPS URL.") }
        if (uri.scheme?.lowercase() !in listOf("http", "https") || uri.host.isNullOrBlank()) {
            throw ApiException("Enter a valid HTTP or HTTPS URL.")
        }
        val candidate = ApiClient(value)
        val state = AuthState.from(candidate.objectRequest("/api/v1/auth/state"))
        serverInput = value
        client = candidate
        currentUser = state.user
        preferences.edit().putString("server", value).apply()
        if (!savedServers.contains(value)) {
            savedServers.add(value)
            savedServers.sortBy { it.lowercase() }
            preferences.edit().putStringSet("servers", savedServers.toSet()).apply()
        }
        if (state.authenticated) {
            username = state.user?.username.orEmpty()
            errorMessage = null
            route = SessionRoute.Dashboard
            return
        }
        val credentials = if (!state.onboardingRequired) readCredentials(value) else null
        if (credentials != null) {
            username = credentials.first
            try {
                authenticate(credentials.first, credentials.second, false, false)
                return
            } catch (_: Exception) {
                errorMessage = "Saved sign-in expired. Enter your password to continue."
            }
        } else {
            username = ""
            errorMessage = null
        }
        route = SessionRoute.Credentials(state.onboardingRequired)
    }

    suspend fun authenticate(username: String, password: String, onboardingRequired: Boolean, saveCredentials: Boolean = true) {
        val activeClient = client ?: throw ApiException("Enter a valid HTTP or HTTPS URL.")
        val body = JSONObject().put("username", username).put("password", password)
        val path = if (onboardingRequired) "/api/v1/auth/onboarding" else "/api/v1/auth/login"
        val state = AuthState.from(activeClient.objectRequest(path, "POST", body))
        currentUser = state.user
        this.username = username
        if (saveCredentials) storeCredentials(activeClient.baseUrl, username, password)
        errorMessage = null
        route = SessionRoute.Dashboard
    }

    fun sessionExpired() {
        currentUser = null
        errorMessage = "Your session expired. Sign in again."
        route = SessionRoute.Credentials(false)
    }

    suspend fun removeServer(server: String) {
        val removingCurrent = server == client?.baseUrl
        if (removingCurrent) runCatching { client?.action("/api/v1/auth/logout") }
        savedServers.remove(server)
        preferences.edit().putStringSet("servers", savedServers.toSet()).remove("credential.$server").apply()
        runCatching {
            val uri = URI(server)
            ApiClient.cookies.cookieStore.get(uri).toList().forEach { ApiClient.cookies.cookieStore.remove(uri, it) }
        }
        if (!removingCurrent) return
        currentUser = null
        username = ""
        for (saved in savedServers) {
            try { selectServer(saved); return } catch (_: Exception) { }
        }
        if (savedServers.isNotEmpty()) {
            serverInput = savedServers.first()
            client = ApiClient(serverInput)
            preferences.edit().putString("server", serverInput).apply()
            errorMessage = "This server is currently unavailable."
            route = SessionRoute.Credentials(false)
            return
        }
        preferences.edit().remove("server").apply()
        serverInput = ""
        client = null
        errorMessage = null
        route = SessionRoute.Server
    }

    suspend fun signOut() {
        val signedOut = client?.baseUrl
        if (signedOut != null) {
            runCatching { client?.action("/api/v1/auth/logout") }
            preferences.edit().remove("credential.$signedOut").apply()
            runCatching {
                val uri = URI(signedOut)
                ApiClient.cookies.cookieStore.get(uri).toList().forEach { ApiClient.cookies.cookieStore.remove(uri, it) }
            }
        }
        currentUser = null
        username = ""
        errorMessage = null
        for (saved in savedServers.filter { it != signedOut }) {
            try { selectServer(saved); return } catch (_: Exception) { }
        }
        if (signedOut != null) {
            serverInput = signedOut
            client = ApiClient(signedOut)
            preferences.edit().putString("server", signedOut).apply()
        }
        route = SessionRoute.Credentials(false)
    }

    fun changeServer() {
        client?.baseUrl?.let { server ->
            runCatching {
                val uri = URI(server)
                ApiClient.cookies.cookieStore.get(uri).toList().forEach { ApiClient.cookies.cookieStore.remove(uri, it) }
            }
        }
        client = null
        currentUser = null
        username = ""
        errorMessage = null
        route = SessionRoute.Server
    }

    private fun storeCredentials(server: String, username: String, password: String) {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!keyStore.containsAlias("containarr.credentials")) {
            val generator = KeyGenerator.getInstance("AES", "AndroidKeyStore")
            generator.init(android.security.keystore.KeyGenParameterSpec.Builder(
                "containarr.credentials",
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT,
            ).setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generator.generateKey()
        }
        val key = keyStore.getKey("containarr.credentials", null) as SecretKey
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val plaintext = JSONObject().put("username", username).put("password", password).toString().toByteArray()
        val stored = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(cipher.doFinal(plaintext), Base64.NO_WRAP)
        preferences.edit().putString("credential.$server", stored).apply()
    }

    private fun readCredentials(server: String): Pair<String, String>? = try {
        val stored = preferences.getString("credential.$server", null) ?: return null
        val pieces = stored.split(":", limit = 2)
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = keyStore.getKey("containarr.credentials", null) as? SecretKey ?: return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, Base64.decode(pieces[0], Base64.NO_WRAP)))
        val json = JSONObject(String(cipher.doFinal(Base64.decode(pieces[1], Base64.NO_WRAP))))
        json.getString("username") to json.getString("password")
    } catch (_: Exception) { null }
}
