package com.tailremote.viewer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.tailremote.viewer.data.AppThemeMode
import com.tailremote.viewer.data.HostReachability
import com.tailremote.viewer.data.SavedHost
import com.tailremote.viewer.data.TailscaleApiConfig
import com.tailremote.viewer.data.TailscaleAuthMode
import com.tailremote.viewer.data.TailscaleUrlValidator
import com.tailremote.viewer.data.ViewerOrientation
import com.tailremote.viewer.data.ViewerSettings
import com.tailremote.viewer.ui.theme.LocalIsDarkTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditHostDialog(
    initialHost: SavedHost?,
    initialUrlOverride: String? = null,
    onDismiss: () -> Unit,
    onSave: (name: String, rawUrl: String, preferredOrientation: ViewerOrientation?, connectImmediately: Boolean) -> String?
) {
    var name by remember { mutableStateOf(initialHost?.name.orEmpty()) }
    var rawUrl by remember { mutableStateOf(initialUrlOverride ?: initialHost?.url.orEmpty()) }
    var preferredOrientation by remember { mutableStateOf(initialHost?.preferredOrientation) }
    var orientationExpanded by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val preview = remember(rawUrl) {
        if (rawUrl.isBlank()) null
        else TailscaleUrlValidator.normalizeAndValidate(rawUrl)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initialHost == null) "Add TailRemote Host" else "Edit Host")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = rawUrl,
                    onValueChange = {
                        rawUrl = it
                        errorMessage = null
                    },
                    label = { Text("Tailscale hostname or URL") },
                    placeholder = { Text("mac-mini.tail1234.ts.net") },
                    singleLine = true,
                    isError = errorMessage != null,
                    supportingText = {
                        when {
                            errorMessage != null -> Text(errorMessage!!, color = MaterialTheme.colorScheme.error)
                            preview is TailscaleUrlValidator.ValidationResult.Valid ->
                                Text("Will open: ${preview.normalizedUrl}", color = MaterialTheme.colorScheme.primary)
                            else -> Text("Tailscale HTTPS (*.ts.net) only. Default port :7443.")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display name (optional)") },
                    placeholder = { Text("Home Mac") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                ExposedDropdownMenuBox(
                    expanded = orientationExpanded,
                    onExpandedChange = { orientationExpanded = it },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = preferredOrientation?.label ?: "Global default",
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        label = { Text("Host Orientation") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = orientationExpanded)
                        },
                        colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = orientationExpanded,
                        onDismissRequest = { orientationExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Global default") },
                            onClick = {
                                preferredOrientation = null
                                orientationExpanded = false
                            }
                        )
                        ViewerOrientation.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    preferredOrientation = option
                                    orientationExpanded = false
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (initialHost == null) {
                    OutlinedButton(
                        onClick = {
                            val err = onSave(name, rawUrl, preferredOrientation, false)
                            if (err != null) errorMessage = err else onDismiss()
                        }
                    ) {
                        Text("Save")
                    }
                    Button(
                        onClick = {
                            val err = onSave(name, rawUrl, preferredOrientation, true)
                            if (err != null) errorMessage = err else onDismiss()
                        }
                    ) {
                        Text("Connect")
                    }
                } else {
                    Button(
                        onClick = {
                            val err = onSave(name, rawUrl, preferredOrientation, false)
                            if (err != null) errorMessage = err else onDismiss()
                        }
                    ) {
                        Text("Save")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TailnetSyncDialog(
    currentConfig: TailscaleApiConfig,
    onDismiss: () -> Unit,
    onSave: (TailscaleApiConfig) -> Unit,
    onClear: () -> Unit
) {
    var mode by remember {
        mutableStateOf(
            if (currentConfig.mode == TailscaleAuthMode.NONE) TailscaleAuthMode.OAUTH else currentConfig.mode
        )
    }
    var authMenuExpanded by remember { mutableStateOf(false) }

    val initialIsDefault = currentConfig.tailnet.isBlank() || currentConfig.tailnet == "-"
    var useDefaultTailnet by remember { mutableStateOf(initialIsDefault) }
    var customTailnet by remember {
        mutableStateOf(if (initialIsDefault) "" else currentConfig.tailnet)
    }

    var clientId by remember { mutableStateOf(currentConfig.oauthClientId) }
    var clientSecret by remember { mutableStateOf(currentConfig.oauthClientSecret) }
    var apiKey by remember { mutableStateOf(currentConfig.apiKey) }

    val authMethodLabel = when (mode) {
        TailscaleAuthMode.OAUTH -> "OAuth Client (Recommended)"
        TailscaleAuthMode.API_KEY -> "API Access Token"
        TailscaleAuthMode.NONE -> "OAuth Client (Recommended)"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tailnet Host Sync") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Android apps cannot read the Tailscale app's local peer list directly. " +
                        "To auto-discover your tailnet machines, connect a read-only Tailscale API credential " +
                        "(encrypted locally with Android Keystore).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                ExposedDropdownMenuBox(
                    expanded = authMenuExpanded,
                    onExpandedChange = { authMenuExpanded = it },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = authMethodLabel,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        label = { Text("Authentication Method") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = authMenuExpanded)
                        },
                        colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = authMenuExpanded,
                        onDismissRequest = { authMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text("OAuth Client (Recommended)", fontWeight = FontWeight.Medium)
                                    Text(
                                        "Read-only devices:core:read • Never expires",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            onClick = {
                                mode = TailscaleAuthMode.OAUTH
                                authMenuExpanded = false
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text("API Access Token", fontWeight = FontWeight.Medium)
                                    Text(
                                        "Personal tskey-api-... token (expires up to 90 days)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            onClick = {
                                mode = TailscaleAuthMode.API_KEY
                                authMenuExpanded = false
                            }
                        )
                    }
                }

                if (mode == TailscaleAuthMode.OAUTH) {
                    Text(
                        text = "In Tailscale Admin Console -> Settings -> Trust credentials -> OAuth clients, " +
                            "create a client with only Read access to Devices (devices:core:read).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = clientId,
                        onValueChange = { clientId = it },
                        label = { Text("OAuth Client ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = clientSecret,
                        onValueChange = { clientSecret = it },
                        label = { Text("OAuth Client Secret") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Text(
                        text = "In Tailscale Admin Console -> Settings -> Keys -> API access tokens, generate a token (tskey-api-...).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("API Access Token") },
                        placeholder = { Text("tskey-api-...") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                HorizontalDivider()

                SettingToggleRow(
                    title = "Use default tailnet",
                    subtitle = if (useDefaultTailnet) {
                        "Automatically uses the tailnet tied to your credential"
                    } else {
                        "Specify a custom Tailnet ID from Admin Console -> Settings -> General"
                    },
                    checked = useDefaultTailnet,
                    onCheckedChange = { useDefaultTailnet = it }
                )

                if (!useDefaultTailnet) {
                    OutlinedTextField(
                        value = customTailnet,
                        onValueChange = { customTailnet = it },
                        label = { Text("Custom Tailnet ID") },
                        placeholder = { Text("example.com or T123456CNTRL") },
                        supportingText = {
                            Text("Found in Tailscale Admin Console -> Settings -> General -> Tailnet ID.")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (currentConfig.isConfigured) {
                    HorizontalDivider()
                    TextButton(
                        onClick = {
                            onClear()
                            onDismiss()
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("Remove Saved Tailscale Credentials")
                    }
                }
            }
        },
        confirmButton = {
            val credentialsValid = when (mode) {
                TailscaleAuthMode.OAUTH -> clientId.isNotBlank() && clientSecret.isNotBlank()
                TailscaleAuthMode.API_KEY -> apiKey.isNotBlank()
                TailscaleAuthMode.NONE -> false
            }
            val tailnetValid = useDefaultTailnet || customTailnet.isNotBlank()

            Button(
                onClick = {
                    val resolvedTailnet = if (useDefaultTailnet) "-" else customTailnet.trim()
                    val cfg = TailscaleApiConfig(
                        mode = mode,
                        tailnet = resolvedTailnet,
                        oauthClientId = clientId.trim(),
                        oauthClientSecret = clientSecret.trim(),
                        apiKey = apiKey.trim()
                    )
                    onSave(cfg)
                    onDismiss()
                },
                enabled = credentialsValid && tailnetValid
            ) {
                Text("Save & Sync")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerSettingsDialog(
    currentSettings: ViewerSettings,
    appLockCapability: AppLockCapability,
    onOpenBiometricSettings: () -> Unit,
    onDismiss: () -> Unit,
    onUpdateSettings: (ViewerSettings) -> Unit,
    onOpenExportBackup: () -> Unit,
    onOpenImportBackup: () -> Unit,
    onClearWebViewData: () -> Unit
) {
    var settings by remember { mutableStateOf(currentSettings) }
    var themeExpanded by remember { mutableStateOf(false) }
    var orientationExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Viewer Settings") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SettingToggleRow(
                    title = "Keep screen awake",
                    subtitle = "Prevent screen sleep during remote sessions",
                    checked = settings.keepScreenOn,
                    onCheckedChange = {
                        settings = settings.copy(keepScreenOn = it)
                        onUpdateSettings(settings)
                    }
                )
                SettingToggleRow(
                    title = "Fullscreen immersive mode",
                    subtitle = "Hide Android status and navigation bars",
                    checked = settings.immersiveMode,
                    onCheckedChange = {
                        settings = settings.copy(immersiveMode = it)
                        onUpdateSettings(settings)
                    }
                )
                SettingToggleRow(
                    title = "Resize screen for keyboard",
                    subtitle = "Shrink remote view above Gboard so nothing is covered",
                    checked = settings.resizeForKeyboard,
                    onCheckedChange = {
                        settings = settings.copy(resizeForKeyboard = it)
                        onUpdateSettings(settings)
                    }
                )
                SettingToggleRow(
                    title = "Confirm before disconnect",
                    subtitle = "Prevent accidental back-swipes from closing a session",
                    checked = settings.confirmOnBack,
                    onCheckedChange = {
                        settings = settings.copy(confirmOnBack = it)
                        onUpdateSettings(settings)
                    }
                )
                SettingToggleRow(
                    title = "Floating session pill",
                    subtitle = "Auto-hiding side pill with host name, tailnet IP & disconnect",
                    checked = settings.showFloatingBar,
                    onCheckedChange = {
                        settings = settings.copy(showFloatingBar = it)
                        onUpdateSettings(settings)
                    }
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingToggleRow(
                        title = "Biometric / PIN app lock",
                        subtitle = "Require device unlock to open the app",
                        checked = settings.biometricLock && appLockCapability.canLock,
                        enabled = appLockCapability.canLock,
                        onCheckedChange = {
                            settings = settings.copy(biometricLock = it)
                            onUpdateSettings(settings)
                        }
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = appLockCapability.statusNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (appLockCapability.hasBiometric) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            if (appLockCapability.canEnrollBiometric || !appLockCapability.canLock) {
                                TextButton(
                                    onClick = onOpenBiometricSettings,
                                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (appLockCapability.canEnrollBiometric) {
                                            "Open biometric settings"
                                        } else {
                                            "Open security settings"
                                        },
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                ExposedDropdownMenuBox(
                    expanded = themeExpanded,
                    onExpandedChange = { themeExpanded = it },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = settings.themeMode.label,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        label = { Text("Theme") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = themeExpanded)
                        },
                        colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = themeExpanded,
                        onDismissRequest = { themeExpanded = false }
                    ) {
                        AppThemeMode.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    settings = settings.copy(themeMode = option)
                                    onUpdateSettings(settings)
                                    themeExpanded = false
                                }
                            )
                        }
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = orientationExpanded,
                    onExpandedChange = { orientationExpanded = it },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = settings.orientation.label,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        label = { Text("Screen Orientation") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = orientationExpanded)
                        },
                        colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = orientationExpanded,
                        onDismissRequest = { orientationExpanded = false }
                    ) {
                        ViewerOrientation.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    settings = settings.copy(orientation = option)
                                    onUpdateSettings(settings)
                                    orientationExpanded = false
                                }
                            )
                        }
                    }
                }

                HorizontalDivider()

                Text(
                    text = "Backup & Restore (Google Drive / Files)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Export your saved hosts, settings, and encrypted Tailscale OAuth credentials to Google Drive or local storage to recover after reinstall or on another phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenExportBackup()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Export", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenImportBackup()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Import", maxLines = 1, softWrap = false)
                    }
                }

                HorizontalDivider()

                Text(
                    text = "Isolated Chromium Engine",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Uses Android System WebView completely isolated from Chrome. " +
                        "TailRemote UI preferences are stored only inside this app's sandbox.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                OutlinedButton(
                    onClick = {
                        onClearWebViewData()
                        onDismiss()
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Clear Isolated WebView Data")
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}

@Composable
fun ExportBackupDialog(
    hasCredentials: Boolean,
    hostCount: Int,
    onDismiss: () -> Unit,
    onConfirmExport: (includeCredentials: Boolean, passphrase: String?) -> Unit
) {
    var includeCredentials by remember { mutableStateOf(hasCredentials) }
    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export Backup") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Saves $hostCount saved host(s) and viewer settings. Choose Google Drive or local storage on the next screen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (hasCredentials) {
                    SettingToggleRow(
                        title = "Include Tailscale OAuth / API credentials",
                        subtitle = "Protected with AES-256-GCM encryption",
                        checked = includeCredentials,
                        onCheckedChange = {
                            includeCredentials = it
                            error = null
                        }
                    )
                }

                if (includeCredentials && hasCredentials) {
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = {
                            passphrase = it
                            error = null
                        },
                        label = { Text("Backup passphrase") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPassphrase,
                        onValueChange = {
                            confirmPassphrase = it
                            error = null
                        },
                        label = { Text("Confirm passphrase") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        isError = error != null,
                        supportingText = {
                            if (error != null) {
                                Text(error!!, color = MaterialTheme.colorScheme.error)
                            } else {
                                Text("You'll need this passphrase to restore credentials on another phone or after reinstall.")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (includeCredentials && hasCredentials) {
                        when {
                            passphrase.length < 4 -> {
                                error = "Passphrase must be at least 4 characters."
                                return@Button
                            }
                            passphrase != confirmPassphrase -> {
                                error = "Passphrases do not match."
                                return@Button
                            }
                        }
                        onConfirmExport(true, passphrase)
                    } else {
                        onConfirmExport(false, null)
                    }
                    onDismiss()
                }
            ) {
                Text("Save to Drive / Files")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun UnlockBackupDialog(
    onDismiss: () -> Unit,
    onUnlock: (passphrase: String, onError: (String) -> Unit, onSuccess: () -> Unit) -> Unit
) {
    var passphrase by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var isDecrypting by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isDecrypting) onDismiss() },
        title = { Text("Unlock Encrypted Backup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "This backup includes encrypted Tailscale credentials. Enter your passphrase to restore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = {
                        passphrase = it
                        error = null
                    },
                    label = { Text("Backup passphrase") },
                    singleLine = true,
                    enabled = !isDecrypting,
                    visualTransformation = PasswordVisualTransformation(),
                    isError = error != null,
                    supportingText = error?.let { msg -> { Text(msg, color = MaterialTheme.colorScheme.error) } },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = passphrase.isNotEmpty() && !isDecrypting,
                onClick = {
                    isDecrypting = true
                    onUnlock(
                        passphrase,
                        { errMsg ->
                            isDecrypting = false
                            error = errMsg
                        },
                        {
                            isDecrypting = false
                        }
                    )
                }
            ) {
                Text(if (isDecrypting) "Decrypting…" else "Restore")
            }
        },
        dismissButton = {
            TextButton(enabled = !isDecrypting, onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                }
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

data class HostStatusTarget(
    val name: String,
    val url: String,
    val os: String? = null,
    val tailnetOnline: Boolean? = null,
    val lastSeen: String? = null
)

@Composable
fun HostStatusDialog(
    target: HostStatusTarget,
    reachability: HostReachability,
    isVpnActive: Boolean,
    isTailscaleAppInstalled: Boolean,
    onRecheck: () -> Unit,
    onConnect: () -> Unit,
    onOpenTailscaleApp: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val isReady = isVpnActive && reachability is HostReachability.Ready
    val isChecking = reachability is HostReachability.Checking

    val statusTitle = when {
        !isVpnActive -> "Tailscale VPN disconnected"
        isReady -> "TailRemote Ready • ${(reachability as HostReachability.Ready).latencyMs}ms"
        isChecking -> "Checking TailRemote on :7443…"
        target.tailnetOnline == false -> "Tailnet device offline"
        reachability is HostReachability.Offline -> "TailRemote unavailable (${reachability.detail})"
        else -> "Status not checked yet"
    }

    val statusDescription = when {
        !isVpnActive ->
            "Connect the Tailscale app before checking or connecting to *.ts.net hosts."
        isReady ->
            "Port 7443 is responding over Tailscale HTTPS. You can connect now."
        isChecking ->
            "Probing https://${target.url.removePrefix("https://")}/api/status…"
        target.tailnetOnline == false -> buildString {
            append("This device is currently reported offline on your tailnet.")
            if (!target.lastSeen.isNullOrBlank()) {
                append(" Last seen: ${target.lastSeen}.")
            }
        }
        reachability is HostReachability.Offline -> when (reachability.detail) {
            "Not running" ->
                "Connection refused on port 7443. TailRemote does not appear to be running on this machine."
            "Timed out" ->
                "Timed out waiting for port 7443. The machine may be asleep, offline, or blocking port 7443."
            "DNS unreachable" ->
                "MagicDNS could not resolve this host. Check that Tailscale VPN and MagicDNS are active."
            "TLS error" ->
                "TLS certificate validation failed. Ensure HTTPS Certificates are enabled in your Tailscale Admin Console."
            else ->
                "Could not reach TailRemote on port 7443 (${reachability.detail}). Check that the host is awake and TailRemote is running."
        }
        else ->
            "Tap Re-check to test whether TailRemote is responding on port 7443."
    }

    val cardBg = when {
        isReady -> if (isDark) Color(0xFF064E3B) else Color(0xFFD1FAE5)
        !isVpnActive -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    }
    val titleColor = when {
        isReady -> if (isDark) Color(0xFF6EE7B7) else Color(0xFF065F46)
        !isVpnActive -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val bodyColor = when {
        isReady -> if (isDark) Color(0xFFA7F3D0) else Color(0xFF065F46)
        !isVpnActive -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = target.name,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!target.os.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = target.os,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = target.url.removePrefix("https://"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (target.tailnetOnline != null) {
                    Text(
                        text = if (target.tailnetOnline) "Tailnet status: Online" else "Tailnet status: Offline",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (target.tailnetOnline) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = cardBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            }
                            Text(
                                text = statusTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = titleColor
                            )
                        }
                        Text(
                            text = statusDescription,
                            style = MaterialTheme.typography.bodySmall,
                            color = bodyColor
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (isReady) {
                Button(onClick = {
                    onDismiss()
                    onConnect()
                }) {
                    Text("Connect")
                }
            } else {
                Button(onClick = onDismiss) {
                    Text("Close")
                }
            }
        },
        dismissButton = {
            when {
                isReady -> {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                }
                !isVpnActive && isTailscaleAppInstalled -> {
                    TextButton(onClick = {
                        onDismiss()
                        onOpenTailscaleApp()
                    }) {
                        Text("Open Tailscale")
                    }
                }
                else -> {
                    TextButton(
                        enabled = !isChecking,
                        onClick = onRecheck
                    ) {
                        Text(if (isChecking) "Checking…" else "Re-check")
                    }
                }
            }
        }
    )
}
