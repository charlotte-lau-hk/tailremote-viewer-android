package com.tailremote.viewer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tailremote.viewer.data.HostReachability
import com.tailremote.viewer.data.SavedHost
import com.tailremote.viewer.data.TailnetDevice
import com.tailremote.viewer.data.TailnetFilter
import com.tailremote.viewer.ui.theme.LocalIsDarkTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostListScreen(
    viewModel: MainViewModel,
    isTailscaleAppInstalled: Boolean,
    appLockCapability: AppLockCapability,
    onOpenBiometricSettings: () -> Unit,
    pendingScannedUrl: String?,
    onConsumeScannedUrl: () -> Unit,
    onConnect: (url: String, name: String) -> Unit,
    onScanQr: () -> Unit,
    onOpenTailscaleApp: () -> Unit,
    onPinHomeShortcut: (SavedHost) -> Unit,
    onRequestExportBackup: (includeCredentials: Boolean, passphrase: String?) -> Unit,
    onRequestImportBackup: () -> Unit
) {
    val savedHosts by viewModel.savedHosts.collectAsState()
    val tailnetDevices by viewModel.tailnetDevices.collectAsState()
    val reachability by viewModel.reachability.collectAsState()
    val isSyncing by viewModel.isSyncingTailnet.collectAsState()
    val syncError by viewModel.syncError.collectAsState()
    val apiConfig by viewModel.apiConfig.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val tailnetFilter by viewModel.tailnetFilter.collectAsState()
    val isVpnActive by viewModel.isVpnActive.collectAsState()
    val statusBanner by viewModel.statusBanner.collectAsState()
    val pendingEncryptedBackup by viewModel.pendingEncryptedBackup.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val coroutineScope = rememberCoroutineScope()

    var showAddDialog by remember { mutableStateOf(false) }
    var editingHost by remember { mutableStateOf<SavedHost?>(null) }
    var showTailnetSyncDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showFilterMenu by remember { mutableStateOf(false) }
    var inspectedHost by remember { mutableStateOf<HostStatusTarget?>(null) }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusBanner()
        }
    }

    LaunchedEffect(pendingScannedUrl) {
        if (pendingScannedUrl != null) {
            editingHost = null
            showAddDialog = true
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "TR Viewer",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Unofficial TailRemote Viewer • Tailscale Only",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                actions = {
                    IconButton(onClick = onScanQr) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan TailRemote QR")
                    }
                    IconButton(onClick = { viewModel.refreshAll() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh status")
                    }
                    IconButton(onClick = { showSettingsDialog = true }) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Viewer settings")
                    }
                }
            )
        },
        floatingActionButton = {
            if (pagerState.currentPage == 0) {
                ExtendedFloatingActionButton(
                    onClick = {
                        editingHost = null
                        showAddDialog = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("Add Host", fontWeight = FontWeight.SemiBold) }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            PrimaryTabRow(
                selectedTabIndex = pagerState.currentPage,
                containerColor = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                Tab(
                    selected = pagerState.currentPage == 0,
                    onClick = { coroutineScope.launch { pagerState.animateScrollToPage(0) } },
                    text = {
                        Text(
                            text = if (savedHosts.isNotEmpty()) "Saved (${savedHosts.size})" else "Saved",
                            maxLines = 1,
                            softWrap = false,
                            fontWeight = if (pagerState.currentPage == 0) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                )
                Tab(
                    selected = pagerState.currentPage == 1,
                    onClick = { coroutineScope.launch { pagerState.animateScrollToPage(1) } },
                    text = {
                        Text(
                            text = if (apiConfig.isConfigured && tailnetDevices.isNotEmpty()) {
                                "Tailnet (${tailnetDevices.size})"
                            } else {
                                "Tailnet"
                            },
                            maxLines = 1,
                            softWrap = false,
                            fontWeight = if (pagerState.currentPage == 1) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                )
            }

            if (!isVpnActive) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.VpnKey,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Tailscale VPN not detected",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Connect Tailscale to reach *.ts.net hosts.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                                )
                            }
                        }
                        if (isTailscaleAppInstalled) {
                            TextButton(onClick = onOpenTailscaleApp) {
                                Text("Open", color = MaterialTheme.colorScheme.onErrorContainer, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { page ->
                if (page == 0) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (savedHosts.isEmpty()) {
                            item(key = "saved_empty") {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = "No saved hosts yet",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = "Add a Tailscale host (e.g. mac-mini.tail1234.ts.net), scan a TailRemote QR code, or discover devices on the Tailnet tab.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.height(14.dp))
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            OutlinedButton(
                                                onClick = onScanQr,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Scan QR", maxLines = 1, softWrap = false)
                                            }
                                            OutlinedButton(
                                                onClick = { showAddDialog = true },
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Add Host", maxLines = 1, softWrap = false)
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        TextButton(
                                            onClick = { coroutineScope.launch { pagerState.animateScrollToPage(1) } }
                                        ) {
                                            Text("Browse Tailnet devices")
                                        }
                                    }
                                }
                            }
                        } else {
                            items(savedHosts, key = { it.id }) { host ->
                                val hostState = reachability[host.url] ?: HostReachability.Unknown
                                SavedHostCard(
                                    host = host,
                                    reachability = hostState,
                                    onConnect = {
                                        if (isVpnActive && hostState is HostReachability.Ready) {
                                            onConnect(host.url, host.name)
                                        } else {
                                            inspectedHost = HostStatusTarget(
                                                name = host.name,
                                                url = host.url
                                            )
                                            if (isVpnActive && hostState is HostReachability.Unknown) {
                                                viewModel.probeUrls(listOf(host.url))
                                            }
                                        }
                                    },
                                    onTogglePin = { viewModel.togglePin(host.id) },
                                    onAddToHomeScreen = { onPinHomeShortcut(host) },
                                    onEdit = {
                                        editingHost = host
                                        showAddDialog = true
                                    },
                                    onDelete = { viewModel.deleteHost(host.id) }
                                )
                            }
                        }
                    }
                } else {
                    val savedUrlSet = remember(savedHosts) {
                        savedHosts.map { it.url.lowercase() }.toSet()
                    }
                    val filtered = tailnetDevices.filter { device ->
                        val passDesktop = !tailnetFilter.desktopsOnly || device.isDesktopCandidate
                        val passOnline = !tailnetFilter.onlineOnly || device.isOnline
                        val state = reachability[device.tailRemoteUrl]
                        val passReady = !tailnetFilter.tailRemoteReadyOnly || state is HostReachability.Ready
                        val isSaved = device.tailRemoteUrl.lowercase() in savedUrlSet
                        val passUnsaved = !tailnetFilter.hideAlreadySaved || !isSaved
                        passDesktop && passOnline && passReady && passUnsaved
                    }
                    val isProbingAny = tailnetDevices.any { device ->
                        reachability[device.tailRemoteUrl] is HostReachability.Checking
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (!apiConfig.isConfigured) {
                            item(key = "tailnet_setup_card") {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Text(
                                            text = "Read your tailnet host list automatically",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Connect a read-only Tailscale OAuth client (devices:core:read) or API token to list your tailnet machines and detect which ones are running TailRemote on :7443.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.height(12.dp))
                                        OutlinedButton(onClick = { showTailnetSyncDialog = true }) {
                                            Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Connect Tailscale API")
                                        }
                                    }
                                }
                            }
                        } else {
                            item(key = "tailnet_controls") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box {
                                            FilterChip(
                                                selected = tailnetFilter.hasAnyFilter,
                                                onClick = { showFilterMenu = true },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Rounded.FilterList,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                },
                                                label = {
                                                    Text(
                                                        text = "${tailnetFilter.summaryLabel()} (${filtered.size})",
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                },
                                                trailingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Rounded.ArrowDropDown,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            )

                                            DropdownMenu(
                                                expanded = showFilterMenu,
                                                onDismissRequest = { showFilterMenu = false }
                                            ) {
                                                DropdownMenuItem(
                                                    text = {
                                                        Column {
                                                            Text("Desktops only", fontWeight = FontWeight.Medium)
                                                            Text(
                                                                "macOS, Windows, Linux",
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    },
                                                    trailingIcon = {
                                                        Checkbox(
                                                            checked = tailnetFilter.desktopsOnly,
                                                            onCheckedChange = null
                                                        )
                                                    },
                                                    onClick = {
                                                        viewModel.updateTailnetFilter(
                                                            tailnetFilter.copy(desktopsOnly = !tailnetFilter.desktopsOnly)
                                                        )
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = {
                                                        Column {
                                                            Text("Online only", fontWeight = FontWeight.Medium)
                                                            Text(
                                                                "Hide offline tailnet devices",
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    },
                                                    trailingIcon = {
                                                        Checkbox(
                                                            checked = tailnetFilter.onlineOnly,
                                                            onCheckedChange = null
                                                        )
                                                    },
                                                    onClick = {
                                                        viewModel.updateTailnetFilter(
                                                            tailnetFilter.copy(onlineOnly = !tailnetFilter.onlineOnly)
                                                        )
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = {
                                                        Column {
                                                            Text("TailRemote ready only", fontWeight = FontWeight.Medium)
                                                            Text(
                                                                "Hide hosts without :7443 active",
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    },
                                                    trailingIcon = {
                                                        Checkbox(
                                                            checked = tailnetFilter.tailRemoteReadyOnly,
                                                            onCheckedChange = null
                                                        )
                                                    },
                                                    onClick = {
                                                        viewModel.updateTailnetFilter(
                                                            tailnetFilter.copy(tailRemoteReadyOnly = !tailnetFilter.tailRemoteReadyOnly)
                                                        )
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = {
                                                        Column {
                                                            Text("Hide already saved", fontWeight = FontWeight.Medium)
                                                            Text(
                                                                "Only show unsaved tailnet hosts",
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    },
                                                    trailingIcon = {
                                                        Checkbox(
                                                            checked = tailnetFilter.hideAlreadySaved,
                                                            onCheckedChange = null
                                                        )
                                                    },
                                                    onClick = {
                                                        viewModel.updateTailnetFilter(
                                                            tailnetFilter.copy(hideAlreadySaved = !tailnetFilter.hideAlreadySaved)
                                                        )
                                                    }
                                                )
                                                if (tailnetFilter.hasAnyFilter) {
                                                    HorizontalDivider()
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                "Show all devices",
                                                                color = MaterialTheme.colorScheme.primary,
                                                                fontWeight = FontWeight.Medium
                                                            )
                                                        },
                                                        onClick = {
                                                            viewModel.updateTailnetFilter(
                                                                TailnetFilter(
                                                                    desktopsOnly = false,
                                                                    onlineOnly = false,
                                                                    tailRemoteReadyOnly = false,
                                                                    hideAlreadySaved = false
                                                                )
                                                            )
                                                            showFilterMenu = false
                                                        }
                                                    )
                                                }
                                            }
                                        }

                                        if (isSyncing || (tailnetFilter.tailRemoteReadyOnly && isProbingAny)) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                        }
                                    }

                                    TextButton(
                                        onClick = { showTailnetSyncDialog = true },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.CloudSync,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("API", maxLines = 1, softWrap = false)
                                    }
                                }
                            }

                            if (syncError != null) {
                                item(key = "tailnet_error") {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = syncError!!,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                            }

                            if (filtered.isEmpty() && !isSyncing && syncError == null) {
                                item(key = "tailnet_empty") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = when {
                                                tailnetFilter.tailRemoteReadyOnly && isProbingAny ->
                                                    "Checking online devices for TailRemote on :7443…"
                                                tailnetFilter.tailRemoteReadyOnly && !isVpnActive ->
                                                    "Connect Tailscale VPN to detect TailRemote hosts."
                                                tailnetFilter.hasAnyFilter ->
                                                    "No devices match the current filter."
                                                else ->
                                                    "No tailnet devices found."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (tailnetFilter.hasAnyFilter && !isProbingAny) {
                                            TextButton(
                                                onClick = {
                                                    viewModel.updateTailnetFilter(
                                                        TailnetFilter(
                                                            desktopsOnly = false,
                                                            onlineOnly = false,
                                                            tailRemoteReadyOnly = false,
                                                            hideAlreadySaved = false
                                                        )
                                                    )
                                                }
                                            ) {
                                                Text("Show all")
                                            }
                                        }
                                    }
                                }
                            } else {
                                items(filtered, key = { "ts_${it.id}" }) { device ->
                                    val isSaved = device.tailRemoteUrl.lowercase() in savedUrlSet
                                    val devState = reachability[device.tailRemoteUrl] ?: HostReachability.Unknown
                                    TailnetDeviceCard(
                                        device = device,
                                        reachability = devState,
                                        isSaved = isSaved,
                                        onConnect = {
                                            if (isVpnActive && device.isOnline && devState is HostReachability.Ready) {
                                                onConnect(device.tailRemoteUrl, device.hostname)
                                            } else {
                                                inspectedHost = HostStatusTarget(
                                                    name = device.hostname,
                                                    url = device.tailRemoteUrl,
                                                    os = device.os,
                                                    tailnetOnline = device.isOnline,
                                                    lastSeen = device.lastSeen
                                                )
                                                if (isVpnActive && device.isOnline && devState is HostReachability.Unknown) {
                                                    viewModel.probeUrls(listOf(device.tailRemoteUrl))
                                                }
                                            }
                                        },
                                        onSave = { viewModel.saveTailnetDevice(device) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddEditHostDialog(
            initialHost = editingHost,
            initialUrlOverride = pendingScannedUrl,
            onDismiss = {
                showAddDialog = false
                editingHost = null
                if (pendingScannedUrl != null) onConsumeScannedUrl()
            },
            onSave = { name, rawUrl, preferredOrientation, connectImmediately ->
                val error = viewModel.saveHost(editingHost?.id, name, rawUrl, preferredOrientation)
                if (error == null && connectImmediately) {
                    val normalized = com.tailremote.viewer.data.TailscaleUrlValidator.normalizeAndValidate(rawUrl)
                    if (normalized is com.tailremote.viewer.data.TailscaleUrlValidator.ValidationResult.Valid) {
                        val displayName = name.trim().ifBlank {
                            com.tailremote.viewer.data.TailscaleUrlValidator.defaultDisplayName(normalized.normalizedUrl)
                        }
                        onConnect(normalized.normalizedUrl, displayName)
                    }
                }
                error
            }
        )
    }

    if (showTailnetSyncDialog) {
        TailnetSyncDialog(
            currentConfig = apiConfig,
            onDismiss = { showTailnetSyncDialog = false },
            onSave = { viewModel.saveApiConfig(it) },
            onClear = { viewModel.clearApiConfig() }
        )
    }

    if (showSettingsDialog) {
        ViewerSettingsDialog(
            currentSettings = settings,
            appLockCapability = appLockCapability,
            onOpenBiometricSettings = onOpenBiometricSettings,
            onDismiss = { showSettingsDialog = false },
            onUpdateSettings = { viewModel.updateSettings(it) },
            onOpenExportBackup = { showExportDialog = true },
            onOpenImportBackup = onRequestImportBackup,
            onClearWebViewData = { viewModel.clearWebViewData() }
        )
    }

    if (showExportDialog) {
        ExportBackupDialog(
            hasCredentials = apiConfig.isConfigured,
            hostCount = savedHosts.size,
            onDismiss = { showExportDialog = false },
            onConfirmExport = { includeCredentials, passphrase ->
                onRequestExportBackup(includeCredentials, passphrase)
            }
        )
    }

    if (pendingEncryptedBackup != null) {
        UnlockBackupDialog(
            onDismiss = { viewModel.cancelEncryptedBackup() },
            onUnlock = { passphrase, onError, onSuccess ->
                viewModel.unlockEncryptedBackup(passphrase, onError, onSuccess)
            }
        )
    }

    val activeStatusTarget = inspectedHost
    if (activeStatusTarget != null) {
        val liveTailnetDevice = tailnetDevices.firstOrNull {
            it.tailRemoteUrl.equals(activeStatusTarget.url, ignoreCase = true)
        }
        val liveTarget = if (liveTailnetDevice != null) {
            activeStatusTarget.copy(
                os = liveTailnetDevice.os,
                tailnetOnline = liveTailnetDevice.isOnline,
                lastSeen = liveTailnetDevice.lastSeen
            )
        } else {
            activeStatusTarget
        }
        val liveReachability = reachability[liveTarget.url] ?: HostReachability.Unknown
        HostStatusDialog(
            target = liveTarget,
            reachability = liveReachability,
            isVpnActive = isVpnActive,
            isTailscaleAppInstalled = isTailscaleAppInstalled,
            onRecheck = {
                viewModel.refreshVpnState()
                viewModel.probeUrls(listOf(liveTarget.url))
                if (apiConfig.isConfigured && liveTarget.tailnetOnline == false) {
                    viewModel.syncTailnetDevices()
                }
            },
            onConnect = { onConnect(liveTarget.url, liveTarget.name) },
            onOpenTailscaleApp = onOpenTailscaleApp,
            onDismiss = { inspectedHost = null }
        )
    }
}

@Composable
private fun SavedHostCard(
    host: SavedHost,
    reachability: HostReachability,
    onConnect: () -> Unit,
    onTogglePin: () -> Unit,
    onAddToHomeScreen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (reachability is HostReachability.Ready) {
                Color(0xFF10B981).copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onConnect)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Computer,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (host.pinned) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = "Pinned",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = host.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = host.url.removePrefix("https://"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ReachabilityBadge(reachability)
                    val prefOrient = host.preferredOrientation
                    if (prefOrient != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = prefOrient.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Host options")
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(if (host.pinned) "Unpin" else "Pin to top") },
                        leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onTogglePin()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Add to Home screen") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.AddToHomeScreen, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onAddToHomeScreen()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Edit") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onEdit()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TailnetDeviceCard(
    device: TailnetDevice,
    reachability: HostReachability,
    isSaved: Boolean,
    onConnect: () -> Unit,
    onSave: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        border = BorderStroke(
            width = 1.dp,
            color = if (reachability is HostReachability.Ready) {
                Color(0xFF10B981).copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onConnect)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (device.isDesktopCandidate) Icons.Rounded.Computer else Icons.Rounded.Smartphone,
                contentDescription = null,
                tint = if (device.isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = device.hostname,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = device.os,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = device.fqdn,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (device.isOnline) "Tailnet Online" else "Tailnet Offline",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (device.isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (reachability !is HostReachability.Unknown) {
                        ReachabilityBadge(reachability)
                    }
                }
            }

            IconButton(
                onClick = onSave,
                enabled = !isSaved
            ) {
                Icon(
                    imageVector = if (isSaved) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkAdd,
                    contentDescription = if (isSaved) "Saved" else "Save host",
                    tint = if (isSaved) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ReachabilityBadge(reachability: HostReachability) {
    val isDark = LocalIsDarkTheme.current
    val (label, bgColor, textColor) = when (reachability) {
        HostReachability.Unknown -> Triple(
            "Tap to check",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        HostReachability.Checking -> Triple(
            "Checking :7443…",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.primary
        )
        is HostReachability.Ready -> Triple(
            "TailRemote Ready • ${reachability.latencyMs}ms",
            if (isDark) Color(0xFF064E3B) else Color(0xFFD1FAE5),
            if (isDark) Color(0xFF6EE7B7) else Color(0xFF065F46)
        )
        is HostReachability.Offline -> Triple(
            reachability.detail,
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bgColor
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            fontWeight = if (reachability is HostReachability.Ready) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
