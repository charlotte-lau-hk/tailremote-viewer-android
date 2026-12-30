package com.tailremote.viewer.viewer

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.tailremote.viewer.TailRemoteApp
import com.tailremote.viewer.data.TailscaleApiClient
import com.tailremote.viewer.data.TailscaleUrlValidator
import com.tailremote.viewer.data.ViewerOrientation
import com.tailremote.viewer.data.ViewerSettings
import com.tailremote.viewer.ui.theme.TailRemoteTheme

class ViewerActivity : ComponentActivity() {

    private var webView: WebView? = null
    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    private var targetUrl: String = ""
    private var hostName: String = ""
    private var settings: ViewerSettings = ViewerSettings()

    private var isLoading by mutableStateOf(true)
    private var errorTitle by mutableStateOf<String?>(null)
    private var errorDetail by mutableStateOf<String?>(null)
    private var showSessionMenu by mutableStateOf(false)

    private val openMultipleFilesLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        filePathCallback?.onReceiveValue(uris?.toTypedArray() ?: emptyArray())
        filePathCallback = null
    }

    private val openSingleFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        filePathCallback?.onReceiveValue(if (uri != null) arrayOf(uri) else emptyArray())
        filePathCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val rawUrl = intent.getStringExtra(EXTRA_URL).orEmpty()
        val validation = TailscaleUrlValidator.normalizeAndValidate(rawUrl)
        if (validation !is TailscaleUrlValidator.ValidationResult.Valid) {
            Toast.makeText(this, "Only Tailscale (*.ts.net) HTTPS hosts are allowed.", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        targetUrl = validation.normalizedUrl
        hostName = intent.getStringExtra(EXTRA_NAME)?.ifBlank { null }
            ?: TailscaleUrlValidator.defaultDisplayName(targetUrl)

        val repo = (application as TailRemoteApp).repository
        settings = repo.settings.value
        repo.markConnected(targetUrl)

        applyWindowPreferences()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (errorTitle != null) {
                    finish()
                } else if (settings.confirmOnBack) {
                    showSessionMenu = true
                } else {
                    finish()
                }
            }
        })

        setContent {
            TailRemoteTheme {
                ViewerScreen()
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && settings.immersiveMode) {
            applyImmersiveMode()
        }
    }

    override fun onResume() {
        super.onResume()
        webView?.onResume()
        if (settings.immersiveMode) {
            applyImmersiveMode()
        }
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
        webView?.onPause()
    }

    override fun onDestroy() {
        filePathCallback?.onReceiveValue(emptyArray())
        filePathCallback = null
        CookieManager.getInstance().flush()
        webView?.let { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.webChromeClient = null
            wv.destroy()
        }
        webView = null
        super.onDestroy()
    }

    private fun applyWindowPreferences() {
        WindowCompat.setDecorFitsSystemWindows(window, !settings.immersiveMode)

        if (settings.keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        requestedOrientation = when (settings.orientation) {
            ViewerOrientation.AUTO -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            ViewerOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            ViewerOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }

        if (settings.immersiveMode) {
            applyImmersiveMode()
        }
    }

    private fun applyImmersiveMode() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createIsolatedWebView(context: Context): WebView {
        val wv = WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.BLACK)
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            isFocusable = true
            isFocusableInTouchMode = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }

        // Cookies & WebStorage remain strictly inside this app's sandbox (never shared with Chrome)
        // so TailRemote UI preferences persist cleanly without any Chrome profile.
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(wv, false)

        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = false
            displayZoomControls = false
            setSupportZoom(false)
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            allowFileAccess = false
            allowContentAccess = true
            cacheMode = WebSettings.LOAD_DEFAULT
        }

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                val uri = request.url
                return if (TailscaleUrlValidator.isAllowedTailscaleUri(uri)) {
                    false
                } else {
                    Toast.makeText(
                        this@ViewerActivity,
                        "Blocked non-Tailscale navigation (${uri.host ?: uri})",
                        Toast.LENGTH_SHORT
                    ).show()
                    true
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                isLoading = true
                errorTitle = null
                errorDetail = null
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                isLoading = false
                view?.requestFocus()
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                if (!request.isForMainFrame) return
                isLoading = false
                val vpnOn = TailscaleApiClient.isVpnActive(this@ViewerActivity)
                errorTitle = if (!vpnOn) {
                    "Tailscale VPN is not connected"
                } else {
                    "Could not reach $hostName"
                }
                errorDetail = buildString {
                    append(error.description?.toString().orEmpty().ifBlank { "Connection failed" })
                    append("\n\nURL: $targetUrl")
                    if (!vpnOn) {
                        append("\nTurn on Tailscale on this phone and tap Retry.")
                    } else {
                        append("\nCheck that TailRemote is running on the host and Tailscale HTTPS is enabled.")
                    }
                }
            }

            override fun onReceivedSslError(
                view: WebView,
                handler: SslErrorHandler,
                error: SslError
            ) {
                // Strictly enforce valid Tailscale HTTPS certificates.
                handler.cancel()
                isLoading = false
                errorTitle = "HTTPS certificate error"
                errorDetail = "TailRemote requires a valid Tailscale HTTPS certificate.\n\n" +
                    "Enable HTTPS Certificates in your Tailscale Admin Console and verify $targetUrl."
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                if (TailscaleUrlValidator.isAllowedTailscaleUri(request.origin)) {
                    val allowed = request.resources.filter { res ->
                        res == PermissionRequest.RESOURCE_AUDIO_CAPTURE ||
                            res == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID ||
                            res == PermissionRequest.RESOURCE_VIDEO_CAPTURE
                    }.toTypedArray()
                    if (allowed.isNotEmpty()) {
                        request.grant(allowed)
                    } else {
                        request.deny()
                    }
                } else {
                    request.deny()
                }
            }

            override fun onShowFileChooser(
                webView: WebView,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: FileChooserParams
            ): Boolean {
                this@ViewerActivity.filePathCallback?.onReceiveValue(emptyArray())
                this@ViewerActivity.filePathCallback = filePathCallback
                val mimeTypes = fileChooserParams.acceptTypes
                    ?.filter { it.isNotBlank() }
                    ?.toTypedArray()
                    ?.takeIf { it.isNotEmpty() }
                    ?: arrayOf("*/*")
                return try {
                    if (fileChooserParams.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                        openMultipleFilesLauncher.launch(mimeTypes)
                    } else {
                        openSingleFileLauncher.launch(mimeTypes)
                    }
                    true
                } catch (_: Exception) {
                    this@ViewerActivity.filePathCallback = null
                    false
                }
            }
        }

        wv.loadUrl(targetUrl)
        webView = wv
        return wv
    }

    private fun reloadViewer() {
        errorTitle = null
        errorDetail = null
        isLoading = true
        webView?.loadUrl(targetUrl)
    }

    private fun openTailscaleApp() {
        val intent = packageManager.getLaunchIntentForPackage("com.tailscale.ipn")
        if (intent != null) {
            startActivity(intent)
        } else {
            Toast.makeText(this, "Tailscale app is not installed.", Toast.LENGTH_SHORT).show()
        }
    }

    @Composable
    private fun ViewerScreen() {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(androidx.compose.ui.graphics.Color.Black)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx -> createIsolatedWebView(ctx) }
            )

            if (settings.showFloatingBar && !isLoading && errorTitle == null) {
                FloatingSessionPill(
                    hostName = hostName,
                    onReload = { reloadViewer() },
                    onDisconnect = { finish() }
                )
            }

            if (isLoading && errorTitle == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(androidx.compose.ui.graphics.Color(0xD90B1120)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 3.dp
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Connecting to $hostName…",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = targetUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            val currentError = errorTitle
            if (currentError != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(androidx.compose.ui.graphics.Color(0xF50B1120))
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 4.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = currentError,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = errorDetail.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = { finish() },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Hosts")
                                }
                                Button(
                                    onClick = { reloadViewer() },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Retry")
                                }
                            }
                            if (TailscaleApiClient.isTailscaleInstalled(this@ViewerActivity)) {
                                Spacer(modifier = Modifier.height(8.dp))
                                TextButton(onClick = { openTailscaleApp() }) {
                                    Icon(Icons.Rounded.VpnKey, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Open Tailscale App")
                                }
                            }
                        }
                    }
                }
            }

            if (showSessionMenu) {
                AlertDialog(
                    onDismissRequest = {
                        showSessionMenu = false
                        if (settings.immersiveMode) applyImmersiveMode()
                    },
                    title = { Text(hostName) },
                    text = {
                        Text(
                            text = targetUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                showSessionMenu = false
                                finish()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            )
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Disconnect")
                        }
                    },
                    dismissButton = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = {
                                    showSessionMenu = false
                                    reloadViewer()
                                    if (settings.immersiveMode) applyImmersiveMode()
                                }
                            ) {
                                Text("Reload")
                            }
                            TextButton(
                                onClick = {
                                    showSessionMenu = false
                                    if (settings.immersiveMode) applyImmersiveMode()
                                }
                            ) {
                                Text("Resume")
                            }
                        }
                    }
                )
            }
        }
    }

    @Composable
    private fun FloatingSessionPill(
        hostName: String,
        onReload: () -> Unit,
        onDisconnect: () -> Unit
    ) {
        var isExpanded by remember { mutableStateOf(true) }
        var interactionTick by remember { mutableIntStateOf(0) }
        var offsetXPx by remember { mutableFloatStateOf(0f) }
        var pillWidthPx by remember { mutableIntStateOf(0) }

        LaunchedEffect(isExpanded, interactionTick) {
            if (isExpanded) {
                delay(4000L)
                isExpanded = false
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
                .padding(top = 8.dp, start = 12.dp, end = 12.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            val density = LocalDensity.current
            val containerWidthPx = with(density) { maxWidth.toPx() }
            val maxHorizontalOffset = ((containerWidthPx - pillWidthPx) / 2f).coerceAtLeast(0f)
            val clampedOffsetX = offsetXPx.coerceIn(-maxHorizontalOffset, maxHorizontalOffset)

            // Keep stored offset clamped whenever orientation or pill size changes
            LaunchedEffect(maxHorizontalOffset) {
                offsetXPx = offsetXPx.coerceIn(-maxHorizontalOffset, maxHorizontalOffset)
            }

            Box(
                modifier = Modifier
                    .offset { IntOffset(clampedOffsetX.roundToInt(), 0) }
                    .onSizeChanged { size -> pillWidthPx = size.width }
                    .pointerInput(maxHorizontalOffset) {
                        detectHorizontalDragGestures { change, dragAmount ->
                            change.consume()
                            offsetXPx = (offsetXPx + dragAmount).coerceIn(-maxHorizontalOffset, maxHorizontalOffset)
                            interactionTick++
                        }
                    }
            ) {
                AnimatedContent(
                    targetState = isExpanded,
                    transitionSpec = {
                        (fadeIn() + scaleIn(initialScale = 0.92f)) togetherWith
                            (fadeOut() + scaleOut(targetScale = 0.92f))
                    },
                    label = "floating_session_pill"
                ) { expanded ->
                    if (expanded) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = androidx.compose.ui.graphics.Color(0xD90F172A),
                            border = BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0x5538BDF8)),
                            shadowElevation = 6.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { isExpanded = false }
                                        .padding(vertical = 2.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(androidx.compose.ui.graphics.Color(0xFF34D399))
                                    )
                                    Text(
                                        text = hostName,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = androidx.compose.ui.graphics.Color(0xFFF8FAFC),
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 130.dp)
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(androidx.compose.ui.graphics.Color(0x26FFFFFF))
                                        .clickable {
                                            interactionTick++
                                            isExpanded = false
                                            onReload()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Reload",
                                        tint = androidx.compose.ui.graphics.Color(0xFFE2E8F0),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = androidx.compose.ui.graphics.Color(0xFFE11D48),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { onDisconnect() }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = null,
                                            tint = androidx.compose.ui.graphics.Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Disconnect",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = androidx.compose.ui.graphics.Color.White,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Subtle translucent auto-hidden handle; tap to expand or drag horizontally
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = androidx.compose.ui.graphics.Color(0x590F172A),
                            border = BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0x38FFFFFF)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable {
                                    isExpanded = true
                                    interactionTick++
                                }
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(34.dp)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(androidx.compose.ui.graphics.Color(0xA6E2E8F0))
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        private const val EXTRA_URL = "extra_url"
        private const val EXTRA_NAME = "extra_name"

        fun createIntent(context: Context, url: String, name: String): Intent {
            return Intent(context, ViewerActivity::class.java).apply {
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_NAME, name)
            }
        }
    }
}
