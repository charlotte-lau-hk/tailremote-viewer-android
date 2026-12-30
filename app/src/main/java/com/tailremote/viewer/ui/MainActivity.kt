package com.tailremote.viewer.ui

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.tailremote.viewer.data.TailscaleApiClient
import com.tailremote.viewer.data.TailscaleUrlValidator
import com.tailremote.viewer.ui.theme.TailRemoteTheme
import com.tailremote.viewer.viewer.ViewerActivity

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private var pendingScannedUrl by mutableStateOf<String?>(null)

    private var pendingExportIncludeCreds: Boolean = false
    private var pendingExportPassphrase: String? = null

    private val qrLauncher = registerForActivityResult(ScanContract()) { result ->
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
        if (uri != null) {
            viewModel.importBackupFromUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            TailRemoteTheme {
                HostListScreen(
                    viewModel = viewModel,
                    isTailscaleAppInstalled = TailscaleApiClient.isTailscaleInstalled(this),
                    pendingScannedUrl = pendingScannedUrl,
                    onConsumeScannedUrl = { pendingScannedUrl = null },
                    onConnect = { url, name ->
                        startActivity(ViewerActivity.createIntent(this, url, name))
                    },
                    onScanQr = {
                        val options = ScanOptions().apply {
                            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            setPrompt("Scan TailRemote host QR code (*.ts.net)")
                            setBeepEnabled(false)
                            setOrientationLocked(false)
                        }
                        qrLauncher.launch(options)
                    },
                    onOpenTailscaleApp = {
                        val intent = packageManager.getLaunchIntentForPackage("com.tailscale.ipn")
                        if (intent != null) {
                            startActivity(intent)
                        } else {
                            Toast.makeText(this, "Tailscale app is not installed.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onRequestExportBackup = { includeCredentials, passphrase ->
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
                        openBackupLauncher.launch(arrayOf("application/json", "*/*"))
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshVpnState()
    }
}
