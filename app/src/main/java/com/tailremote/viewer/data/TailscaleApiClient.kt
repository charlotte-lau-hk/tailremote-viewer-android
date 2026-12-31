package com.tailremote.viewer.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Duration
import java.time.Instant
import java.util.Locale

class TailscaleApiClient {

    private var cachedOAuthToken: String? = null
    private var cachedOAuthClientId: String? = null
    private var cachedOAuthExpiryMs: Long = 0L

    fun clearTokenCache() {
        cachedOAuthToken = null
        cachedOAuthClientId = null
        cachedOAuthExpiryMs = 0L
    }

    suspend fun fetchDevices(config: TailscaleApiConfig): Result<List<TailnetDevice>> = withContext(Dispatchers.IO) {
        runCatching {
            val token = resolveBearerToken(config)
            val tailnetEncoded = URLEncoder.encode(config.tailnet.ifBlank { "-" }, "UTF-8")
            val endpoint = URL("https://api.tailscale.com/api/v2/tailnet/$tailnetEncoded/devices?fields=default")
            val conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
            }

            try {
                val code = conn.responseCode
                val body = readResponseBody(conn, code in 200..299)
                if (code !in 200..299) {
                    if (code == 401 || code == 403) {
                        clearTokenCache()
                    }
                    val apiMessage = runCatching { JSONObject(body).optString("message") }.getOrNull()
                    throw IllegalStateException(
                        apiMessage?.takeIf { it.isNotBlank() }
                            ?: "Tailscale API error (HTTP $code)"
                    )
                }

                val root = JSONObject(body)
                val devicesArr = root.optJSONArray("devices")
                    ?: return@runCatching emptyList()

                buildList {
                    for (i in 0 until devicesArr.length()) {
                        val obj = devicesArr.getJSONObject(i)
                        val rawName = obj.optString("name").trimEnd('.').lowercase(Locale.US)
                        if (rawName.isBlank() || !TailscaleUrlValidator.isValidTailscaleHost(rawName)) {
                            continue
                        }
                        val hostname = obj.optString("hostname").ifBlank { rawName.substringBefore('.') }
                        val os = obj.optString("os").ifBlank { "unknown" }
                        val lastSeen = obj.optString("lastSeen")
                        val connected = if (obj.has("connectedToControl")) {
                            obj.optBoolean("connectedToControl", false)
                        } else {
                            isRecentlySeen(lastSeen)
                        }
                        add(
                            TailnetDevice(
                                id = obj.optString("id").ifBlank { rawName },
                                hostname = hostname,
                                fqdn = rawName,
                                os = os,
                                isOnline = connected,
                                lastSeen = lastSeen,
                                tailRemoteUrl = "https://$rawName:${TailscaleUrlValidator.DEFAULT_PORT}"
                            )
                        )
                    }
                }.sortedWith(
                    compareByDescending<TailnetDevice> { it.isDesktopCandidate }
                        .thenByDescending { it.isOnline }
                        .thenBy { it.hostname.lowercase(Locale.US) }
                )
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun resolveBearerToken(config: TailscaleApiConfig): String {
        return when (config.mode) {
            TailscaleAuthMode.API_KEY -> {
                config.apiKey.trim().takeIf { it.isNotEmpty() }
                    ?: throw IllegalStateException("API access token is empty.")
            }

            TailscaleAuthMode.OAUTH -> {
                val now = System.currentTimeMillis()
                val existing = cachedOAuthToken
                if (existing != null && cachedOAuthClientId == config.oauthClientId && now < cachedOAuthExpiryMs - 30_000L) {
                    return existing
                }

                val endpoint = URL("https://api.tailscale.com/api/v2/oauth/token")
                val conn = (endpoint.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    setRequestProperty("Accept", "application/json")
                }

                try {
                    val form = buildString {
                        append("grant_type=client_credentials")
                        append("&client_id=").append(URLEncoder.encode(config.oauthClientId.trim(), "UTF-8"))
                        append("&client_secret=").append(URLEncoder.encode(config.oauthClientSecret.trim(), "UTF-8"))
                    }
                    conn.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }

                    val code = conn.responseCode
                    val body = readResponseBody(conn, code in 200..299)
                    if (code !in 200..299) {
                        val err = runCatching { JSONObject(body).optString("error_description") }.getOrNull()
                            ?: runCatching { JSONObject(body).optString("message") }.getOrNull()
                        throw IllegalStateException(
                            err?.takeIf { it.isNotBlank() } ?: "OAuth token exchange failed (HTTP $code)"
                        )
                    }

                    val json = JSONObject(body)
                    val accessToken = json.optString("access_token")
                    if (accessToken.isBlank()) {
                        throw IllegalStateException("Tailscale OAuth response did not include an access token.")
                    }
                    val expiresInSec = json.optLong("expires_in", 3600L)
                    cachedOAuthToken = accessToken
                    cachedOAuthClientId = config.oauthClientId
                    cachedOAuthExpiryMs = now + expiresInSec * 1000L
                    accessToken
                } finally {
                    conn.disconnect()
                }
            }

            TailscaleAuthMode.NONE -> throw IllegalStateException("Tailnet API sync is not configured.")
        }
    }

    /**
     * Probes TailRemote's HTTPS /api/status endpoint over the active Tailscale VPN.
     */
    suspend fun probeTailRemote(url: String): HostReachability = withContext(Dispatchers.IO) {
        val statusUrl = TailscaleUrlValidator.buildStatusUrl(url)
            ?: return@withContext HostReachability.Offline("Invalid URL")
        val start = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(statusUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2500
                readTimeout = 2500
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            if (code in 200..399) {
                HostReachability.Ready(elapsed)
            } else {
                HostReachability.Offline("HTTP $code")
            }
        } catch (e: Exception) {
            val msg = when {
                e.javaClass.simpleName.contains("UnknownHost") -> "DNS unreachable"
                e.javaClass.simpleName.contains("Timeout") -> "Timed out"
                e.javaClass.simpleName.contains("Connect") -> "Not running"
                e.javaClass.simpleName.contains("SSL") -> "TLS error"
                else -> "Offline"
            }
            HostReachability.Offline(msg)
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun fetchRemoteClipboard(baseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clipboardUrl = TailscaleUrlValidator.buildClipboardUrl(baseUrl)
                ?: throw IllegalArgumentException("Invalid Tailscale host URL.")
            val conn = (URL(clipboardUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = conn.responseCode
                val body = readResponseBody(conn, code in 200..299)
                if (code !in 200..299) {
                    throw IllegalStateException("Remote clipboard read failed (HTTP $code)")
                }
                val json = JSONObject(body)
                json.optString("text", "")
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun pushRemoteClipboard(baseUrl: String, text: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val clipboardUrl = TailscaleUrlValidator.buildClipboardUrl(baseUrl)
                ?: throw IllegalArgumentException("Invalid Tailscale host URL.")
            val conn = (URL(clipboardUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
            }
            try {
                val payload = JSONObject().apply { put("text", text) }.toString()
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                if (code !in 200..299) {
                    val body = readResponseBody(conn, false)
                    val msg = runCatching { JSONObject(body).optString("error") }.getOrNull()
                    throw IllegalStateException(
                        msg?.takeIf { it.isNotBlank() } ?: "Remote clipboard write failed (HTTP $code)"
                    )
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun isRecentlySeen(lastSeenIso: String): Boolean {
        if (lastSeenIso.isBlank()) return false
        return try {
            val seen = Instant.parse(lastSeenIso)
            Duration.between(seen, Instant.now()).toMinutes() <= 5
        } catch (_: Exception) {
            false
        }
    }

    private fun readResponseBody(conn: HttpURLConnection, success: Boolean): String {
        val stream = (if (success) conn.inputStream else conn.errorStream) ?: return ""
        return BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
    }

    companion object {
        fun isVpnActive(context: Context): Boolean {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            return cm.allNetworks.any { network ->
                val caps = cm.getNetworkCapabilities(network)
                caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            }
        }

        fun isTailscaleInstalled(context: Context): Boolean {
            return context.packageManager.getLaunchIntentForPackage("com.tailscale.ipn") != null
        }
    }
}
