package com.tailremote.viewer.data

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class BackupPayload(
    val hosts: List<SavedHost>,
    val settings: ViewerSettings,
    val apiConfig: TailscaleApiConfig?
)

sealed class ParsedBackup {
    data class Plain(val payload: BackupPayload) : ParsedBackup()
    data class Encrypted(val rawJson: String) : ParsedBackup()
}

/**
 * Serializes and (when credentials are included) encrypts app backups using
 * PBKDF2-HMAC-SHA256 + AES-256-GCM so backups can be safely stored on Google Drive.
 */
object BackupManager {
    private const val FORMAT_ID = "tailremote-viewer-backup"
    private const val FORMAT_VERSION = 1
    private const val KDF_ALGO = "PBKDF2WithHmacSHA256"
    private const val KDF_ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    fun createBackupJson(
        hosts: List<SavedHost>,
        settings: ViewerSettings,
        apiConfig: TailscaleApiConfig?,
        passphrase: String?
    ): String {
        val includeCreds = apiConfig != null && apiConfig.isConfigured
        if (includeCreds && passphrase.isNullOrEmpty()) {
            throw IllegalArgumentException("A passphrase is required when exporting Tailscale credentials.")
        }

        val payloadJson = encodePayload(hosts, settings, if (includeCreds) apiConfig else null)

        val envelope = JSONObject().apply {
            put("format", FORMAT_ID)
            put("version", FORMAT_VERSION)
        }

        if (!passphrase.isNullOrEmpty()) {
            val random = SecureRandom()
            val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
            val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }

            val key = deriveKey(passphrase, salt, KDF_ITERATIONS)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            val ciphertext = cipher.doFinal(payloadJson.toString().toByteArray(Charsets.UTF_8))

            envelope.put("encrypted", true)
            envelope.put("kdf", KDF_ALGO)
            envelope.put("iterations", KDF_ITERATIONS)
            envelope.put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            envelope.put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            envelope.put("ciphertext", Base64.encodeToString(ciphertext, Base64.NO_WRAP))
        } else {
            envelope.put("encrypted", false)
            envelope.put("payload", payloadJson)
        }

        return envelope.toString(2)
    }

    fun inspectBackup(rawJson: String): Result<ParsedBackup> = runCatching {
        val root = JSONObject(rawJson)
        if (root.optString("format") != FORMAT_ID) {
            throw IllegalArgumentException("Not a valid TailRemote Viewer backup file.")
        }
        val version = root.optInt("version", -1)
        if (version != FORMAT_VERSION) {
            throw IllegalArgumentException("Unsupported backup version ($version).")
        }
        if (root.optBoolean("encrypted", false)) {
            if (!root.has("salt") || !root.has("iv") || !root.has("ciphertext")) {
                throw IllegalArgumentException("Encrypted backup file is incomplete.")
            }
            ParsedBackup.Encrypted(rawJson)
        } else {
            val payloadObj = root.optJSONObject("payload")
                ?: throw IllegalArgumentException("Backup file is missing payload data.")
            ParsedBackup.Plain(decodePayload(payloadObj))
        }
    }

    fun decryptBackup(rawJson: String, passphrase: String): Result<BackupPayload> = runCatching {
        if (passphrase.isEmpty()) {
            throw IllegalArgumentException("Enter the backup passphrase.")
        }
        val root = JSONObject(rawJson)
        val iterations = root.optInt("iterations", KDF_ITERATIONS).coerceIn(10_000, 1_000_000)
        val salt = Base64.decode(root.getString("salt"), Base64.NO_WRAP)
        val iv = Base64.decode(root.getString("iv"), Base64.NO_WRAP)
        val ciphertext = Base64.decode(root.getString("ciphertext"), Base64.NO_WRAP)

        val key = deriveKey(passphrase, salt, iterations)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plaintext = try {
            cipher.doFinal(ciphertext)
        } catch (_: Exception) {
            throw IllegalArgumentException("Incorrect passphrase or corrupted backup file.")
        }

        val payloadObj = JSONObject(String(plaintext, Charsets.UTF_8))
        decodePayload(payloadObj)
    }

    private fun deriveKey(passphrase: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance(KDF_ALGO)
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, KEY_BITS)
        val bytes = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(bytes, "AES")
    }

    private fun encodePayload(
        hosts: List<SavedHost>,
        settings: ViewerSettings,
        apiConfig: TailscaleApiConfig?
    ): JSONObject {
        val hostsArr = JSONArray()
        hosts.forEach { host ->
            hostsArr.put(
                JSONObject().apply {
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

        val settingsObj = JSONObject().apply {
            put("keepScreenOn", settings.keepScreenOn)
            put("immersiveMode", settings.immersiveMode)
            put("confirmOnBack", settings.confirmOnBack)
            put("showFloatingBar", settings.showFloatingBar)
            put("resizeForKeyboard", settings.resizeForKeyboard)
            put("biometricLock", settings.biometricLock)
            put("orientation", settings.orientation.name)
            put("themeMode", settings.themeMode.name)
        }

        return JSONObject().apply {
            put("hosts", hostsArr)
            put("settings", settingsObj)
            if (apiConfig != null && apiConfig.isConfigured) {
                put(
                    "tailscaleApi",
                    JSONObject().apply {
                        put("mode", apiConfig.mode.name)
                        put("tailnet", apiConfig.tailnet)
                        put("oauthClientId", apiConfig.oauthClientId)
                        put("oauthClientSecret", apiConfig.oauthClientSecret)
                        put("apiKey", apiConfig.apiKey)
                    }
                )
            }
        }
    }

    private fun decodePayload(obj: JSONObject): BackupPayload {
        val hosts = buildList {
            val arr = obj.optJSONArray("hosts")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val rawUrl = item.optString("url")
                    val validated = TailscaleUrlValidator.normalizeAndValidate(rawUrl)
                    if (validated is TailscaleUrlValidator.ValidationResult.Valid) {
                        val name = item.optString("name").ifBlank {
                            TailscaleUrlValidator.defaultDisplayName(validated.normalizedUrl)
                        }
                        val prefOrientName = item.optString("preferredOrientation", "")
                        val prefOrient = ViewerOrientation.entries.firstOrNull { it.name == prefOrientName }
                        add(
                            SavedHost(
                                name = name,
                                url = validated.normalizedUrl,
                                pinned = item.optBoolean("pinned", false),
                                lastConnectedAt = item.optLong("lastConnectedAt", 0L),
                                preferredOrientation = prefOrient
                            )
                        )
                    }
                }
            }
        }

        val sObj = obj.optJSONObject("settings")
        val settings = if (sObj != null) {
            val orientName = sObj.optString("orientation", ViewerOrientation.AUTO.name)
            val orientation = ViewerOrientation.entries.firstOrNull { it.name == orientName }
                ?: ViewerOrientation.AUTO
            val themeName = sObj.optString("themeMode", AppThemeMode.SYSTEM.name)
            val themeMode = AppThemeMode.entries.firstOrNull { it.name == themeName }
                ?: AppThemeMode.SYSTEM
            ViewerSettings(
                keepScreenOn = sObj.optBoolean("keepScreenOn", true),
                immersiveMode = sObj.optBoolean("immersiveMode", true),
                confirmOnBack = sObj.optBoolean("confirmOnBack", true),
                showFloatingBar = sObj.optBoolean("showFloatingBar", true),
                resizeForKeyboard = sObj.optBoolean("resizeForKeyboard", true),
                biometricLock = sObj.optBoolean("biometricLock", false),
                orientation = orientation,
                themeMode = themeMode
            )
        } else {
            ViewerSettings()
        }

        val apiObj = obj.optJSONObject("tailscaleApi")
        val apiConfig = if (apiObj != null) {
            val modeName = apiObj.optString("mode", TailscaleAuthMode.NONE.name)
            val mode = TailscaleAuthMode.entries.firstOrNull { it.name == modeName }
                ?: TailscaleAuthMode.NONE
            TailscaleApiConfig(
                mode = mode,
                tailnet = apiObj.optString("tailnet", "-").ifBlank { "-" },
                oauthClientId = apiObj.optString("oauthClientId"),
                oauthClientSecret = apiObj.optString("oauthClientSecret"),
                apiKey = apiObj.optString("apiKey")
            ).takeIf { it.isConfigured }
        } else {
            null
        }

        return BackupPayload(
            hosts = hosts,
            settings = settings,
            apiConfig = apiConfig
        )
    }
}
