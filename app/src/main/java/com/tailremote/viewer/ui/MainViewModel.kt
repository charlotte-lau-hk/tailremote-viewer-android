package com.tailremote.viewer.ui

import android.app.Application
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tailremote.viewer.TailRemoteApp
import com.tailremote.viewer.data.BackupManager
import com.tailremote.viewer.data.BackupPayload
import com.tailremote.viewer.data.HostReachability
import com.tailremote.viewer.data.ParsedBackup
import com.tailremote.viewer.data.SavedHost
import com.tailremote.viewer.data.TailnetDevice
import com.tailremote.viewer.data.TailnetFilter
import com.tailremote.viewer.data.TailscaleApiClient
import com.tailremote.viewer.data.TailscaleApiConfig
import com.tailremote.viewer.data.TailscaleUrlValidator
import com.tailremote.viewer.data.ViewerSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = (application as TailRemoteApp).repository
    private val apiClient = TailscaleApiClient()

    val savedHosts: StateFlow<List<SavedHost>> = repository.savedHosts
    val settings: StateFlow<ViewerSettings> = repository.settings
    val apiConfig: StateFlow<TailscaleApiConfig> = repository.apiConfig
    val tailnetFilter: StateFlow<TailnetFilter> = repository.tailnetFilter

    private val _tailnetDevices = MutableStateFlow<List<TailnetDevice>>(emptyList())
    val tailnetDevices: StateFlow<List<TailnetDevice>> = _tailnetDevices.asStateFlow()

    private val _reachability = MutableStateFlow<Map<String, HostReachability>>(emptyMap())
    val reachability: StateFlow<Map<String, HostReachability>> = _reachability.asStateFlow()

    private val _isSyncingTailnet = MutableStateFlow(false)
    val isSyncingTailnet: StateFlow<Boolean> = _isSyncingTailnet.asStateFlow()

    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    private val _isVpnActive = MutableStateFlow(TailscaleApiClient.isVpnActive(application))
    val isVpnActive: StateFlow<Boolean> = _isVpnActive.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _pendingEncryptedBackup = MutableStateFlow<String?>(null)
    val pendingEncryptedBackup: StateFlow<String?> = _pendingEncryptedBackup.asStateFlow()

    init {
        refreshAll()
    }

    fun refreshVpnState() {
        _isVpnActive.value = TailscaleApiClient.isVpnActive(getApplication())
    }

    fun refreshAll() {
        refreshVpnState()
        probeSavedHosts()
        if (apiConfig.value.isConfigured) {
            syncTailnetDevices()
        }
    }

    fun probeSavedHosts() {
        val urls = savedHosts.value.map { it.url }.distinct()
        if (urls.isEmpty()) return
        probeUrls(urls)
    }

    fun probeUrls(urls: List<String>) {
        if (urls.isEmpty()) return
        viewModelScope.launch {
            val marking = _reachability.value.toMutableMap()
            urls.forEach { marking[it] = HostReachability.Checking }
            _reachability.value = marking

            val results = urls.map { url ->
                async { url to apiClient.probeTailRemote(url) }
            }.awaitAll()

            val updated = _reachability.value.toMutableMap()
            results.forEach { (url, state) -> updated[url] = state }
            _reachability.value = updated
        }
    }

    fun syncTailnetDevices() {
        val config = apiConfig.value
        if (!config.isConfigured) {
            _tailnetDevices.value = emptyList()
            _syncError.value = null
            return
        }

        viewModelScope.launch {
            _isSyncingTailnet.value = true
            _syncError.value = null
            val result = apiClient.fetchDevices(config)
            _isSyncingTailnet.value = false

            result.onSuccess { devices ->
                _tailnetDevices.value = devices
                // Probe all online tailnet devices to detect active TailRemote hosts on :7443
                val urlsToProbe = devices
                    .filter { it.isOnline }
                    .map { it.tailRemoteUrl }
                if (urlsToProbe.isNotEmpty() && TailscaleApiClient.isVpnActive(getApplication())) {
                    probeUrls(urlsToProbe)
                }
            }.onFailure { err ->
                _syncError.value = err.message ?: "Failed to sync tailnet devices."
            }
        }
    }

    fun updateTailnetFilter(filter: TailnetFilter) {
        repository.updateTailnetFilter(filter)
        if (filter.tailRemoteReadyOnly && TailscaleApiClient.isVpnActive(getApplication())) {
            val unprobed = _tailnetDevices.value
                .filter { it.isOnline && (_reachability.value[it.tailRemoteUrl] == null || _reachability.value[it.tailRemoteUrl] is HostReachability.Unknown) }
                .map { it.tailRemoteUrl }
            if (unprobed.isNotEmpty()) {
                probeUrls(unprobed)
            }
        }
    }

    fun saveHost(
        existingId: String?,
        name: String,
        rawUrl: String,
        preferredOrientation: com.tailremote.viewer.data.ViewerOrientation? = null
    ): String? {
        return when (val result = TailscaleUrlValidator.normalizeAndValidate(rawUrl)) {
            is TailscaleUrlValidator.ValidationResult.Invalid -> result.message
            is TailscaleUrlValidator.ValidationResult.Valid -> {
                val finalName = name.trim().ifBlank { TailscaleUrlValidator.defaultDisplayName(result.normalizedUrl) }
                val existing = existingId?.let { id -> savedHosts.value.firstOrNull { it.id == id } }
                val host = if (existing != null) {
                    existing.copy(
                        name = finalName,
                        url = result.normalizedUrl,
                        preferredOrientation = preferredOrientation
                    )
                } else {
                    SavedHost(
                        name = finalName,
                        url = result.normalizedUrl,
                        preferredOrientation = preferredOrientation
                    )
                }
                repository.upsertHost(host)
                probeUrls(listOf(host.url))
                null
            }
        }
    }

    fun saveTailnetDevice(device: TailnetDevice) {
        repository.upsertHost(
            SavedHost(
                name = device.hostname,
                url = device.tailRemoteUrl
            )
        )
        _statusBanner.value = "Saved ${device.hostname} to your list."
        probeUrls(listOf(device.tailRemoteUrl))
    }

    fun deleteHost(id: String) {
        repository.deleteHost(id)
    }

    fun togglePin(id: String) {
        repository.togglePin(id)
    }

    fun updateSettings(newSettings: ViewerSettings) {
        repository.updateSettings(newSettings)
    }

    fun saveApiConfig(config: TailscaleApiConfig) {
        apiClient.clearTokenCache()
        repository.updateApiConfig(config)
        if (config.isConfigured) {
            syncTailnetDevices()
        } else {
            _tailnetDevices.value = emptyList()
            _syncError.value = null
        }
    }

    fun clearApiConfig() {
        apiClient.clearTokenCache()
        repository.clearApiConfig()
        _tailnetDevices.value = emptyList()
        _syncError.value = null
    }

    fun clearWebViewData() {
        try {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            WebView(getApplication()).apply {
                clearCache(true)
                clearHistory()
                destroy()
            }
            _statusBanner.value = "Cleared isolated WebView cache and UI preferences."
        } catch (_: Exception) {
            _statusBanner.value = "Cleared WebView storage."
        }
    }

    fun exportBackupToUri(uri: Uri, includeCredentials: Boolean, passphrase: String?) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val json = BackupManager.createBackupJson(
                        hosts = savedHosts.value,
                        settings = settings.value,
                        apiConfig = if (includeCredentials) apiConfig.value else null,
                        passphrase = passphrase
                    )
                    val resolver = getApplication<Application>().contentResolver
                    resolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: throw IllegalStateException("Could not open destination file.")
                }
            }
            result.onSuccess {
                _statusBanner.value = if (includeCredentials && apiConfig.value.isConfigured) {
                    "Encrypted backup saved (hosts, settings & credentials)."
                } else {
                    "Backup saved (hosts & settings)."
                }
            }.onFailure { err ->
                _statusBanner.value = "Export failed: ${err.message ?: "unknown error"}"
            }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            val readResult = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = getApplication<Application>().contentResolver
                    val raw = resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: throw IllegalStateException("Could not read selected file.")
                    BackupManager.inspectBackup(raw).getOrThrow()
                }
            }
            readResult.onSuccess { parsed ->
                when (parsed) {
                    is ParsedBackup.Plain -> applyBackupPayload(parsed.payload)
                    is ParsedBackup.Encrypted -> _pendingEncryptedBackup.value = parsed.rawJson
                }
            }.onFailure { err ->
                _statusBanner.value = "Import failed: ${err.message ?: "invalid backup file"}"
            }
        }
    }

    fun unlockEncryptedBackup(passphrase: String, onError: (String) -> Unit, onSuccess: () -> Unit) {
        val raw = _pendingEncryptedBackup.value ?: return
        viewModelScope.launch {
            val decryptResult = withContext(Dispatchers.Default) {
                BackupManager.decryptBackup(raw, passphrase)
            }
            decryptResult.onSuccess { payload ->
                _pendingEncryptedBackup.value = null
                applyBackupPayload(payload)
                onSuccess()
            }.onFailure { err ->
                onError(err.message ?: "Incorrect passphrase.")
            }
        }
    }

    fun cancelEncryptedBackup() {
        _pendingEncryptedBackup.value = null
    }

    private fun applyBackupPayload(payload: BackupPayload) {
        val hostCount = repository.restoreBackup(payload)
        apiClient.clearTokenCache()
        val hasCreds = payload.apiConfig != null && payload.apiConfig.isConfigured
        _statusBanner.value = if (hasCreds) {
            "Restored $hostCount host(s), settings & Tailscale credentials."
        } else {
            "Restored $hostCount host(s) and settings."
        }
        refreshAll()
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }
}
