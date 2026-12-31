package com.tailremote.viewer.data

import java.util.UUID

data class SavedHost(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val url: String,
    val pinned: Boolean = false,
    val lastConnectedAt: Long = 0L,
    val preferredOrientation: ViewerOrientation? = null
)

data class TailnetDevice(
    val id: String,
    val hostname: String,
    val fqdn: String,
    val os: String,
    val isOnline: Boolean,
    val lastSeen: String,
    val tailRemoteUrl: String
) {
    val isDesktopCandidate: Boolean
        get() {
            val lower = os.lowercase()
            return lower.contains("mac") || lower.contains("win") || lower.contains("linux")
        }
}

sealed class HostReachability {
    data object Unknown : HostReachability()
    data object Checking : HostReachability()
    data class Ready(val latencyMs: Long) : HostReachability()
    data class Offline(val detail: String) : HostReachability()
}

enum class TailscaleAuthMode {
    NONE,
    OAUTH,
    API_KEY
}

data class TailscaleApiConfig(
    val mode: TailscaleAuthMode = TailscaleAuthMode.NONE,
    val tailnet: String = "-",
    val oauthClientId: String = "",
    val oauthClientSecret: String = "",
    val apiKey: String = ""
) {
    val isConfigured: Boolean
        get() = when (mode) {
            TailscaleAuthMode.NONE -> false
            TailscaleAuthMode.OAUTH -> oauthClientId.isNotBlank() && oauthClientSecret.isNotBlank()
            TailscaleAuthMode.API_KEY -> apiKey.isNotBlank()
        }
}

enum class ViewerOrientation(val label: String) {
    AUTO("Auto-rotate"),
    LANDSCAPE("Landscape"),
    PORTRAIT("Portrait")
}

enum class AppThemeMode(val label: String) {
    SYSTEM("System default"),
    DARK("Dark"),
    LIGHT("Light")
}

data class ViewerSettings(
    val keepScreenOn: Boolean = true,
    val immersiveMode: Boolean = true,
    val confirmOnBack: Boolean = true,
    val showFloatingBar: Boolean = true,
    val resizeForKeyboard: Boolean = true,
    val biometricLock: Boolean = false,
    val orientation: ViewerOrientation = ViewerOrientation.AUTO,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM
)

data class TailnetFilter(
    val desktopsOnly: Boolean = true,
    val onlineOnly: Boolean = false,
    val tailRemoteReadyOnly: Boolean = false,
    val hideAlreadySaved: Boolean = false
) {
    val hasAnyFilter: Boolean
        get() = desktopsOnly || onlineOnly || tailRemoteReadyOnly || hideAlreadySaved

    fun summaryLabel(): String {
        val parts = buildList {
            if (desktopsOnly) add("Desktops")
            if (onlineOnly) add("Online")
            if (tailRemoteReadyOnly) add("TailRemote Ready")
            if (hideAlreadySaved) add("Unsaved")
        }
        return if (parts.isEmpty()) "All devices" else parts.joinToString(" · ")
    }
}
