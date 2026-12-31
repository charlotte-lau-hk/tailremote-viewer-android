package com.tailremote.viewer.ui

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.fragment.app.FragmentActivity
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.tailremote.viewer.R
import com.tailremote.viewer.data.SavedHost
import com.tailremote.viewer.data.TailscaleApiClient
import com.tailremote.viewer.data.TailscaleUrlValidator
import com.tailremote.viewer.ui.theme.TailRemoteTheme
import com.tailremote.viewer.viewer.ViewerActivity

data class AppLockCapability(
    val canLock: Boolean,
    val hasBiometric: Boolean,
    val hasDeviceCredential: Boolean,
    val canEnrollBiometric: Boolean,
    val statusNote: String
)

class MainActivity : FragmentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private var pendingScannedUrl by mutableStateOf<String?>(null)

    private var pendingExportIncludeCreds: Boolean = false
    private var pendingExportPassphrase: String? = null

    private var isLocked by mutableStateOf(false)
    private var appLockCapability by mutableStateOf(
        AppLockCapability(
            canLock = false,
            hasBiometric = false,
            hasDeviceCredential = false,
            canEnrollBiometric = false,
            statusNote = ""
        )
    )
    private var pendingShortcutLaunch: Pair<String, String>? = null
    private var launchedChildActivity: Boolean = false
    private var backgroundedAtMs: Long = 0L
    private var biometricPromptShowing: Boolean = false

    private val qrLauncher = registerForActivityResult(ScanContract()) { result ->
        launchedChildActivity = false
        val raw = result.contents?.trim() ?: return@registerForActivityResult
        when (val validation = TailscaleUrlValidator.normalizeAndValidate(raw)) {
            is TailscaleUrlValidator.ValidationResult.Valid -> {
                pendingScannedUrl = validation.normalizedUrl
            }
            is TailscaleUrlValidator.ValidationResult.Invalid -> {
                Toast.makeText(
                    this,
                    "QR code is not a valid Tailscale (*.ts.net) HTTPS host.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private val createBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        launchedChildActivity = false
        val includeCreds = pendingExportIncludeCreds
        val passphrase = pendingExportPassphrase
        pendingExportIncludeCreds = false
        pendingExportPassphrase = null
        if (uri != null) {
            viewModel.exportBackupToUri(uri, includeCreds, passphrase)
        }
    }

    private val openBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        launchedChildActivity = false
        if (uri != null) {
            viewModel.importBackupFromUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        captureShortcutIntent(intent)

        appLockCapability = detectAppLockCapability()
        if (viewModel.settings.value.biometricLock && appLockCapability.canLock) {
            isLocked = true
        } else {
            flushPendingShortcut()
        }

        setContent {
            val currentSettings by viewModel.settings.collectAsState()
            TailRemoteTheme(
                themeMode = currentSettings.themeMode,
                updateSystemBars = true
            ) {
                if (isLocked) {
                    LockScreenOverlay(
                        hasBiometric = appLockCapability.hasBiometric,
                        onUnlockClick = { triggerBiometricPrompt() }
                    )
                } else {
                    HostListScreen(
                        viewModel = viewModel,
                        isTailscaleAppInstalled = TailscaleApiClient.isTailscaleInstalled(this),
                        appLockCapability = appLockCapability,
                        onOpenBiometricSettings = { openBiometricSettings() },
                        pendingScannedUrl = pendingScannedUrl,
                        onConsumeScannedUrl = { pendingScannedUrl = null },
                        onConnect = { url, name -> launchViewer(url, name) },
                        onScanQr = {
                            launchedChildActivity = true
                            val options = ScanOptions().apply {
                                setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                setPrompt("Scan TailRemote host QR code (*.ts.net)")
                                setBeepEnabled(false)
                                setOrientationLocked(false)
                            }
                            qrLauncher.launch(options)
                        },
                        onOpenTailscaleApp = {
                            val tsIntent = packageManager.getLaunchIntentForPackage("com.tailscale.ipn")
                            if (tsIntent != null) {
                                startActivity(tsIntent)
                            } else {
                                Toast.makeText(this, "Tailscale app is not installed.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onPinHomeShortcut = { host -> pinHostShortcut(host) },
                        onRequestExportBackup = { includeCredentials, passphrase ->
                            launchedChildActivity = true
                            pendingExportIncludeCreds = includeCredentials
                            pendingExportPassphrase = passphrase
                            val suggestedName = if (includeCredentials) {
                                "tailremote-backup-encrypted.json"
                            } else {
                                "tailremote-backup.json"
                            }
                            createBackupLauncher.launch(suggestedName)
                        },
                        onRequestImportBackup = {
                            launchedChildActivity = true
                            openBackupLauncher.launch(arrayOf("application/json", "*/*"))
                        }
                    )
                }
            }
        }

        if (isLocked) {
            triggerBiometricPrompt()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureShortcutIntent(intent)
        if (!isLocked) {
            flushPendingShortcut()
        } else {
            triggerBiometricPrompt()
        }
    }

    override fun onStop() {
        super.onStop()
        if (!launchedChildActivity) {
            backgroundedAtMs = System.currentTimeMillis()
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshVpnState()
        appLockCapability = detectAppLockCapability()

        val wasChild = launchedChildActivity
        launchedChildActivity = false

        if (!wasChild &&
            !isLocked &&
            backgroundedAtMs > 0L &&
            System.currentTimeMillis() - backgroundedAtMs > LOCK_TIMEOUT_MS &&
            viewModel.settings.value.biometricLock &&
            appLockCapability.canLock
        ) {
            isLocked = true
            triggerBiometricPrompt()
        }
        backgroundedAtMs = 0L
    }

    private fun captureShortcutIntent(incoming: Intent?) {
        val url = incoming?.getStringExtra(EXTRA_SHORTCUT_URL) ?: return
        val name = incoming.getStringExtra(EXTRA_SHORTCUT_NAME).orEmpty()
        incoming.removeExtra(EXTRA_SHORTCUT_URL)
        incoming.removeExtra(EXTRA_SHORTCUT_NAME)
        pendingShortcutLaunch = url to name
    }

    private fun flushPendingShortcut() {
        val pending = pendingShortcutLaunch ?: return
        pendingShortcutLaunch = null
        launchViewer(pending.first, pending.second)
    }

    private fun launchViewer(url: String, name: String) {
        launchedChildActivity = true
        startActivity(ViewerActivity.createIntent(this, url, name))
    }

    private fun pinHostShortcut(host: SavedHost) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
            Toast.makeText(this, "Home screen shortcuts are not supported by this launcher.", Toast.LENGTH_LONG).show()
            return
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(EXTRA_SHORTCUT_URL, host.url)
            putExtra(EXTRA_SHORTCUT_NAME, host.name)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val shortcut = ShortcutInfoCompat.Builder(this, "tailremote_host_${host.id}")
            .setShortLabel(host.name.take(24))
            .setLongLabel("${host.name} (TR Viewer)")
            .setIcon(IconCompat.createWithResource(this, R.mipmap.ic_launcher))
            .setIntent(launchIntent)
            .build()

        val requested = ShortcutManagerCompat.requestPinShortcut(this, shortcut, null)
        if (requested) {
            Toast.makeText(this, "Shortcut requested for ${host.name}.", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Could not add shortcut to Home screen.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun detectAppLockCapability(): AppLockCapability {
        val manager = BiometricManager.from(this)
        val bioResult = manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
        val hasBiometric = bioResult == BiometricManager.BIOMETRIC_SUCCESS
        val keyguard = getSystemService(KeyguardManager::class.java)
        val hasDeviceCredential = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager.canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL) ==
                BiometricManager.BIOMETRIC_SUCCESS
        } else {
            keyguard?.isDeviceSecure == true
        }
        val canLock = hasBiometric || hasDeviceCredential
        val canEnrollBiometric = bioResult == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED

        val statusNote = when {
            hasBiometric && hasDeviceCredential ->
                "Ready: Fingerprint / Face + device screen lock (PIN / pattern)"
            hasBiometric ->
                "Ready: Fingerprint / Face"
            canEnrollBiometric && hasDeviceCredential ->
                "Screen lock (PIN / pattern) only — no fingerprint or face enrolled in this profile. Work Profiles manage biometrics separately."
            hasDeviceCredential ->
                "Screen lock (PIN / pattern) only — biometric hardware is not available in this profile."
            canEnrollBiometric ->
                "Unavailable — set up a screen lock or biometric in Android Settings."
            else ->
                "Unavailable — set a screen lock (PIN, pattern, or password) in Android Settings first."
        }

        return AppLockCapability(
            canLock = canLock,
            hasBiometric = hasBiometric,
            hasDeviceCredential = hasDeviceCredential,
            canEnrollBiometric = canEnrollBiometric,
            statusNote = statusNote
        )
    }

    private fun openBiometricSettings() {
        launchedChildActivity = true
        val enrollIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                putExtra(
                    Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
        val fallbackIntent = Intent(Settings.ACTION_SECURITY_SETTINGS)
        try {
            startActivity(enrollIntent)
        } catch (_: Exception) {
            try {
                startActivity(fallbackIntent)
            } catch (_: Exception) {
                launchedChildActivity = false
                Toast.makeText(
                    this,
                    "Open Android Settings → Security to set up screen lock or biometrics.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun triggerBiometricPrompt() {
        if (biometricPromptShowing || !isLocked) return
        val capability = detectAppLockCapability()
        appLockCapability = capability
        if (!capability.canLock) {
            isLocked = false
            flushPendingShortcut()
            return
        }

        biometricPromptShowing = true
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    biometricPromptShowing = false
                    isLocked = false
                    flushPendingShortcut()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    biometricPromptShowing = false
                }

                override fun onAuthenticationFailed() {
                    // System prompt stays open for retry
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock TR Viewer")
            .setSubtitle("Authenticate to access your Tailscale hosts")
            .setAllowedAuthenticators(BIOMETRIC_AUTHENTICATORS)
            .build()

        prompt.authenticate(promptInfo)
    }

    @Composable
    private fun LockScreenOverlay(
        hasBiometric: Boolean,
        onUnlockClick: () -> Unit
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Fingerprint,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(64.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "TR Viewer Locked",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (hasBiometric) {
                        "Verify with fingerprint, face, or device screen lock."
                    } else {
                        "Verify with your device PIN, pattern, or password."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(onClick = onUnlockClick) {
                    Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Unlock")
                }
            }
        }
    }

    companion object {
        const val EXTRA_SHORTCUT_URL = "extra_shortcut_url"
        const val EXTRA_SHORTCUT_NAME = "extra_shortcut_name"
        private const val LOCK_TIMEOUT_MS = 60_000L
        private const val BIOMETRIC_AUTHENTICATORS =
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
    }
}
