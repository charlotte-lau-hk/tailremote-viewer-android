package com.tailremote.viewer.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class HostRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val secureStorage = SecureStorage(appContext)

    private val _savedHosts = MutableStateFlow(loadHosts())
    val savedHosts: StateFlow<List<SavedHost>> = _savedHosts.asStateFlow()

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<ViewerSettings> = _settings.asStateFlow()

    private val _apiConfig = MutableStateFlow(loadApiConfig())
    val apiConfig: StateFlow<TailscaleApiConfig> = _apiConfig.asStateFlow()

    private val _tailnetFilter = MutableStateFlow(loadTailnetFilter())
    val tailnetFilter: StateFlow<TailnetFilter> = _tailnetFilter.asStateFlow()

    private fun loadHosts(): List<SavedHost> {
        val raw = prefs.getString(KEY_HOSTS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val url = obj.optString("url")
                    if (url.isNotBlank()) {
                        val orientRaw = obj.optString("preferredOrientation", "")
                        val prefOrientation = ViewerOrientation.entries.firstOrNull { it.name == orientRaw }
                        add(
                            SavedHost(
                                id = obj.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                                name = obj.optString("name").ifBlank { TailscaleUrlValidator.defaultDisplayName(url) },
                                url = url,
                                pinned = obj.optBoolean("pinned", false),
                                lastConnectedAt = obj.optLong("lastConnectedAt", 0L),
                                preferredOrientation = prefOrientation
                            )
                        )
                    }
                }
            }.sortedWith(compareByDescending<SavedHost> { it.pinned }.thenByDescending { it.lastConnectedAt }.thenBy { it.name.lowercase() })
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun persistHosts(list: List<SavedHost>) {
        val sorted = list.sortedWith(
            compareByDescending<SavedHost> { it.pinned }
                .thenByDescending { it.lastConnectedAt }
                .thenBy { it.name.lowercase() }
        )
        val arr = JSONArray()
        sorted.forEach { host ->
            arr.put(
                JSONObject().apply {
                    put("id", host.id)
                    put("name", host.name)
                    put("url", host.url)
                    put("pinned", host.pinned)
                    put("lastConnectedAt", host.lastConnectedAt)
                    if (host.preferredOrientation != null) {
                        put("preferredOrientation", host.preferredOrientation.name)
                    }
                }
            )
        }
        prefs.edit().putString(KEY_HOSTS, arr.toString()).apply()
        _savedHosts.value = sorted
    }

    fun findHostByUrl(url: String): SavedHost? {
        return _savedHosts.value.firstOrNull { it.url.equals(url, ignoreCase = true) }
    }

    fun upsertHost(host: SavedHost) {
        val current = _savedHosts.value.toMutableList()
        val existingIdx = current.indexOfFirst { it.id == host.id || it.url.equals(host.url, ignoreCase = true) }
        if (existingIdx >= 0) {
            val existing = current[existingIdx]
            current[existingIdx] = host.copy(
                id = existing.id,
                lastConnectedAt = maxOf(existing.lastConnectedAt, host.lastConnectedAt)
            )
        } else {
            current.add(host)
        }
        persistHosts(current)
    }

    fun deleteHost(id: String) {
        persistHosts(_savedHosts.value.filterNot { it.id == id })
    }

    fun togglePin(id: String) {
        persistHosts(
            _savedHosts.value.map { host ->
                if (host.id == id) host.copy(pinned = !host.pinned) else host
            }
        )
    }

    fun markConnected(url: String) {
        val now = System.currentTimeMillis()
        val updated = _savedHosts.value.map { host ->
            if (host.url.equals(url, ignoreCase = true)) host.copy(lastConnectedAt = now) else host
        }
        if (updated != _savedHosts.value) {
            persistHosts(updated)
        }
    }

    private fun loadSettings(): ViewerSettings {
        val orientationName = prefs.getString(KEY_ORIENTATION, ViewerOrientation.AUTO.name)
        val orientation = ViewerOrientation.entries.firstOrNull { it.name == orientationName }
            ?: ViewerOrientation.AUTO
        val themeName = prefs.getString(KEY_THEME_MODE, AppThemeMode.SYSTEM.name)
        val themeMode = AppThemeMode.entries.firstOrNull { it.name == themeName }
            ?: AppThemeMode.SYSTEM
        return ViewerSettings(
            keepScreenOn = prefs.getBoolean(KEY_KEEP_SCREEN_ON, true),
            immersiveMode = prefs.getBoolean(KEY_IMMERSIVE_MODE, true),
            confirmOnBack = prefs.getBoolean(KEY_CONFIRM_BACK, true),
            showFloatingBar = prefs.getBoolean(KEY_SHOW_FLOATING_BAR, true),
            resizeForKeyboard = prefs.getBoolean(KEY_RESIZE_FOR_KEYBOARD, true),
            biometricLock = prefs.getBoolean(KEY_BIOMETRIC_LOCK, false),
            orientation = orientation,
            themeMode = themeMode
        )
    }

    fun updateSettings(newSettings: ViewerSettings) {
        prefs.edit()
            .putBoolean(KEY_KEEP_SCREEN_ON, newSettings.keepScreenOn)
            .putBoolean(KEY_IMMERSIVE_MODE, newSettings.immersiveMode)
            .putBoolean(KEY_CONFIRM_BACK, newSettings.confirmOnBack)
            .putBoolean(KEY_SHOW_FLOATING_BAR, newSettings.showFloatingBar)
            .putBoolean(KEY_RESIZE_FOR_KEYBOARD, newSettings.resizeForKeyboard)
            .putBoolean(KEY_BIOMETRIC_LOCK, newSettings.biometricLock)
            .putString(KEY_ORIENTATION, newSettings.orientation.name)
            .putString(KEY_THEME_MODE, newSettings.themeMode.name)
            .apply()
        _settings.value = newSettings
    }

    private fun loadApiConfig(): TailscaleApiConfig {
        val modeName = prefs.getString(KEY_AUTH_MODE, TailscaleAuthMode.NONE.name)
        val mode = TailscaleAuthMode.entries.firstOrNull { it.name == modeName } ?: TailscaleAuthMode.NONE
        val tailnet = prefs.getString(KEY_TAILNET, "-")?.ifBlank { "-" } ?: "-"
        return TailscaleApiConfig(
            mode = mode,
            tailnet = tailnet,
            oauthClientId = secureStorage.getSecret(SEC_OAUTH_ID),
            oauthClientSecret = secureStorage.getSecret(SEC_OAUTH_SECRET),
            apiKey = secureStorage.getSecret(SEC_API_KEY)
        )
    }

    fun updateApiConfig(config: TailscaleApiConfig) {
        prefs.edit()
            .putString(KEY_AUTH_MODE, config.mode.name)
            .putString(KEY_TAILNET, config.tailnet.trim().ifBlank { "-" })
            .apply()
        secureStorage.putSecret(SEC_OAUTH_ID, config.oauthClientId.trim())
        secureStorage.putSecret(SEC_OAUTH_SECRET, config.oauthClientSecret.trim())
        secureStorage.putSecret(SEC_API_KEY, config.apiKey.trim())
        _apiConfig.value = config.copy(tailnet = config.tailnet.trim().ifBlank { "-" })
    }

    fun clearApiConfig() {
        secureStorage.clearAll()
        prefs.edit()
            .putString(KEY_AUTH_MODE, TailscaleAuthMode.NONE.name)
            .putString(KEY_TAILNET, "-")
            .apply()
        _apiConfig.value = TailscaleApiConfig()
    }

    fun restoreBackup(payload: BackupPayload): Int {
        val merged = _savedHosts.value.toMutableList()
        payload.hosts.forEach { incoming ->
            val idx = merged.indexOfFirst { it.url.equals(incoming.url, ignoreCase = true) }
            if (idx >= 0) {
                val existing = merged[idx]
                merged[idx] = existing.copy(
                    name = incoming.name,
                    pinned = existing.pinned || incoming.pinned,
                    lastConnectedAt = maxOf(existing.lastConnectedAt, incoming.lastConnectedAt),
                    preferredOrientation = incoming.preferredOrientation ?: existing.preferredOrientation
                )
            } else {
                merged.add(incoming)
            }
        }
        persistHosts(merged)
        updateSettings(payload.settings)
        if (payload.apiConfig != null && payload.apiConfig.isConfigured) {
            updateApiConfig(payload.apiConfig)
        }
        return payload.hosts.size
    }

    private fun loadTailnetFilter(): TailnetFilter {
        return TailnetFilter(
            desktopsOnly = prefs.getBoolean(KEY_FILTER_DESKTOPS, true),
            onlineOnly = prefs.getBoolean(KEY_FILTER_ONLINE, false),
            tailRemoteReadyOnly = prefs.getBoolean(KEY_FILTER_READY, false),
            hideAlreadySaved = prefs.getBoolean(KEY_FILTER_HIDE_SAVED, false)
        )
    }

    fun updateTailnetFilter(filter: TailnetFilter) {
        prefs.edit()
            .putBoolean(KEY_FILTER_DESKTOPS, filter.desktopsOnly)
            .putBoolean(KEY_FILTER_ONLINE, filter.onlineOnly)
            .putBoolean(KEY_FILTER_READY, filter.tailRemoteReadyOnly)
            .putBoolean(KEY_FILTER_HIDE_SAVED, filter.hideAlreadySaved)
            .apply()
        _tailnetFilter.value = filter
    }

    companion object {
        private const val PREFS_NAME = "tailremote_viewer_prefs"
        private const val KEY_HOSTS = "saved_hosts_json"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_IMMERSIVE_MODE = "immersive_mode"
        private const val KEY_CONFIRM_BACK = "confirm_on_back"
        private const val KEY_SHOW_FLOATING_BAR = "show_floating_bar"
        private const val KEY_RESIZE_FOR_KEYBOARD = "resize_for_keyboard"
        private const val KEY_BIOMETRIC_LOCK = "biometric_lock"
        private const val KEY_ORIENTATION = "viewer_orientation"
        private const val KEY_THEME_MODE = "app_theme_mode"
        private const val KEY_AUTH_MODE = "tailscale_auth_mode"
        private const val KEY_TAILNET = "tailscale_tailnet"
        private const val KEY_FILTER_DESKTOPS = "filter_desktops_only"
        private const val KEY_FILTER_ONLINE = "filter_online_only"
        private const val KEY_FILTER_READY = "filter_tailremote_ready_only"
        private const val KEY_FILTER_HIDE_SAVED = "filter_hide_already_saved"

        private const val SEC_OAUTH_ID = "oauth_client_id"
        private const val SEC_OAUTH_SECRET = "oauth_client_secret"
        private const val SEC_API_KEY = "api_key"
    }
}
