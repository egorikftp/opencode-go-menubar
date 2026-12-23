package com.egoriku.opencodegostatus.data

import android.content.Context
import com.egoriku.opencodego.domain.StatusParser
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Native HTTP client; parsing and domain rules come from the shared KMP module. */
class StatusRepository(context: Context) {
    private val store = SettingsStore(context.applicationContext)

    /** Fetches the status endpoint and persists either the raw body or a normalized error. */
    suspend fun refresh(): Boolean = withContext(Dispatchers.IO) {
        val key = store.apiKey.trim()
        if (key.isEmpty()) {
            store.saveError(StoredErrorKind.NOT_CONFIGURED)
            return@withContext false
        }

        var connection: HttpURLConnection? = null
        try {
            connection = (URL(STATUS_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("Authorization", "Bearer $key")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "OpenCodeGoStatus-Android/0.1")
            }

            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_UNAUTHORIZED) {
                store.saveError(StoredErrorKind.INVALID_KEY)
                return@withContext false
            }
            if (code != HttpURLConnection.HTTP_OK) {
                store.saveError(StoredErrorKind.SERVER, code.toString())
                return@withContext false
            }

            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val parsed = StatusParser().parse(body)
            if (parsed.snapshot == null) {
                store.saveError(StoredErrorKind.INVALID_RESPONSE, parsed.errorMessage)
                return@withContext false
            }
            store.saveSnapshot(body, System.currentTimeMillis())
            true
        } catch (e: IOException) {
            store.saveError(StoredErrorKind.NETWORK, e.message ?: e.javaClass.simpleName)
            false
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        const val STATUS_URL = "https://opencode.ai/console/api/go/status"
        private const val TIMEOUT_MS = 20_000
    }
}
