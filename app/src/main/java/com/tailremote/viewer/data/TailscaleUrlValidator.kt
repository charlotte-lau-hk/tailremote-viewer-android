package com.tailremote.viewer.data

import android.net.Uri
import java.util.Locale

object TailscaleUrlValidator {
    const val DEFAULT_PORT = 7443
    private val HOSTNAME_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$")

    sealed class ValidationResult {
        data class Valid(val normalizedUrl: String, val host: String) : ValidationResult()
        data class Invalid(val message: String) : ValidationResult()
    }

    /**
     * Normalizes user input (either a bare *.ts.net hostname or full HTTPS URL) into a canonical
     * Tailscale HTTPS URL. Rejects plain HTTP and non-*.ts.net destinations.
     */
    fun normalizeAndValidate(rawInput: String): ValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return ValidationResult.Invalid("Enter a Tailscale hostname or URL.")
        }

        if (trimmed.startsWith("http://", ignoreCase = true)) {
            return ValidationResult.Invalid("Only HTTPS Tailscale (*.ts.net) connections are allowed.")
        }

        val withScheme = if (trimmed.contains("://")) {
            trimmed
        } else {
            "https://$trimmed"
        }

        val uri = try {
            Uri.parse(withScheme)
        } catch (_: Exception) {
            return ValidationResult.Invalid("Invalid URL format.")
        }

        val scheme = uri.scheme?.lowercase(Locale.US)
        if (scheme != "https") {
            return ValidationResult.Invalid("Only HTTPS connections are supported.")
        }

        val host = uri.host?.trimEnd('.')?.lowercase(Locale.US)
        if (host.isNullOrEmpty() || !isValidTailscaleHost(host)) {
            return ValidationResult.Invalid("Host must be a Tailscale MagicDNS name ending in .ts.net.")
        }

        val port = if (uri.port != -1) uri.port else DEFAULT_PORT
        if (port !in 1..65535) {
            return ValidationResult.Invalid("Port must be between 1 and 65535.")
        }

        val path = uri.encodedPath?.takeIf { it.isNotEmpty() && it != "/" }.orEmpty()
        val query = uri.encodedQuery?.let { "?$it" }.orEmpty()
        val normalized = "https://$host:$port$path$query"
        return ValidationResult.Valid(normalizedUrl = normalized, host = host)
    }

    fun isValidTailscaleHost(host: String): Boolean {
        val clean = host.trimEnd('.').lowercase(Locale.US)
        if (!clean.endsWith(".ts.net")) return false
        // Must have at least <machine>.<tailnet>.ts.net or <machine>.ts.net
        val prefix = clean.removeSuffix(".ts.net")
        if (prefix.isEmpty() || prefix.startsWith(".") || prefix.endsWith(".")) return false
        return HOSTNAME_REGEX.matches(clean)
    }

    fun isAllowedTailscaleUri(uri: Uri?): Boolean {
        if (uri == null) return false
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
        if (scheme != "https") return false
        val host = uri.host?.trimEnd('.')?.lowercase(Locale.US) ?: return false
        return isValidTailscaleHost(host)
    }

    fun defaultDisplayName(url: String): String {
        val host = try {
            Uri.parse(url).host?.trimEnd('.')?.lowercase(Locale.US)
        } catch (_: Exception) {
            null
        } ?: return "TailRemote Host"
        return host.substringBefore('.').ifBlank { host }
    }

    fun buildStatusUrl(baseUrl: String): String? {
        val uri = try {
            Uri.parse(baseUrl)
        } catch (_: Exception) {
            return null
        }
        if (!isAllowedTailscaleUri(uri)) return null
        val host = uri.host!!.trimEnd('.')
        val port = if (uri.port != -1) uri.port else DEFAULT_PORT
        return "https://$host:$port/api/status"
    }

    fun buildClipboardUrl(baseUrl: String): String? {
        val uri = try {
            Uri.parse(baseUrl)
        } catch (_: Exception) {
            return null
        }
        if (!isAllowedTailscaleUri(uri)) return null
        val host = uri.host!!.trimEnd('.')
        val port = if (uri.port != -1) uri.port else DEFAULT_PORT
        return "https://$host:$port/api/clipboard"
    }
}
