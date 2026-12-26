package com.egoriku.opencodegostatus.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class LatestRelease(val tag: String, val url: String)

/** Reads the latest GitHub Release for update checks. */
object UpdateChecker {
    private const val LATEST_URL = "https://api.github.com/repos/egorikftp/opencode-go-usage/releases/latest"
    private const val TIMEOUT_MS = 10_000

    suspend fun latest(): LatestRelease? = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(LATEST_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "OpenCodeGoStatus-Android")
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return@withContext null
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(body)
            val tag = root.optString("tag_name")
            val url = root.optString("html_url")
            if (tag.isBlank() || url.isBlank()) null else LatestRelease(tag, url)
        } catch (_: IOException) {
            null
        } finally {
            connection?.disconnect()
        }
    }
}
