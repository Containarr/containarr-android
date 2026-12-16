package com.containarr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.CookieHandler
import java.net.CookieManager
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

class ApiException(message: String, val unauthorized: Boolean = false) : Exception(message)

class ApiClient(val baseUrl: String) {
    companion object {
        // Each Containarr origin is a separate server, even on the same host.
        val cookies = ConcurrentHashMap<URI, CookieManager>()

        init {
            CookieHandler.setDefault(object : CookieHandler() {
                override fun get(uri: URI, headers: Map<String, List<String>>): Map<String, List<String>> =
                    cookies[uri.resolve("/")]?.get(uri, headers).orEmpty()

                override fun put(uri: URI, headers: Map<String, List<String>>) {
                    cookies[uri.resolve("/")]?.put(uri, headers)
                }
            })
        }
    }

    init {
        cookies.putIfAbsent(URI(baseUrl).resolve("/"), CookieManager())
    }

    suspend fun objectRequest(path: String, method: String = "GET", body: JSONObject? = null): JSONObject =
        withContext(Dispatchers.IO) { JSONObject(textRequest(path, method, body)) }

    suspend fun arrayRequest(path: String): JSONArray =
        withContext(Dispatchers.IO) { JSONArray(textRequest(path, "GET", null)) }

    suspend fun action(path: String, method: String = "POST") {
        withContext(Dispatchers.IO) { textRequest(path, method, null) }
    }

    suspend fun image(path: String): Bitmap? = withContext(Dispatchers.IO) {
        val connection = URI(baseUrl).resolve(path).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("Accept", "image/png")
        try {
            if (connection.responseCode == 200) BitmapFactory.decodeStream(connection.inputStream) else null
        } catch (_: java.io.IOException) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun textRequest(path: String, method: String, body: JSONObject?): String {
        val connection = URI(baseUrl).resolve(path).toURL().openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("Accept", "application/json")
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        }
        try {
            val status = connection.responseCode
            if (status == 401 && path == "/api/v1/auth/login") throw ApiException("Invalid username or password.")
            if (status == 401) throw ApiException("Your session has expired. Sign in again.", true)
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val message = try { JSONObject(text).optString("error").ifBlank { connection.responseMessage } }
                catch (_: Exception) { connection.responseMessage ?: "Server error ($status)" }
                throw ApiException(message)
            }
            return text
        } catch (error: ApiException) {
            throw error
        } catch (error: Exception) {
            throw ApiException(error.localizedMessage ?: "Could not connect to this server.")
        } finally {
            connection.disconnect()
        }
    }
}
