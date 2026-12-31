package com.tailremote.viewer.viewer

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.tailremote.viewer.TailRemoteApp
import com.tailremote.viewer.data.HostReachability
import com.tailremote.viewer.data.SavedHost
import com.tailremote.viewer.data.TailscaleApiClient
import com.tailremote.viewer.data.TailscaleUrlValidator
import com.tailremote.viewer.data.ViewerOrientation
import com.tailremote.viewer.data.ViewerSettings
import com.tailremote.viewer.ui.theme.TailRemoteTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.Inet4Address
import java.net.InetAddress
import kotlin.math.roundToInt

class ViewerActivity : ComponentActivity() {

    private var webView: WebView? = null
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private val apiClient = TailscaleApiClient()

    private var targetUrl by mutableStateOf("")
    private var hostName by mutableStateOf("")
    private var settings: ViewerSettings = ViewerSettings()

    private var isLoading by mutableStateOf(true)
    private var errorTitle by mutableStateOf<String?>(null)
    private var errorDetail by mutableStateOf<String?>(null)
    private var showSessionMenu by mutableStateOf(false)
    private var showClipboardEditor by mutableStateOf(false)
    private var showNetworkChangedBanner by mutableStateOf(false)

    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var lastObservedNetwork: Network? = null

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

        val hostOverrideOrientation = repo.findHostByUrl(targetUrl)?.preferredOrientation
        applyWindowPreferences(hostOverrideOrientation ?: settings.orientation)
        registerNetworkSwitchWatcher()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    showClipboardEditor -> {
                        showClipboardEditor = false
                        if (settings.immersiveMode) applyImmersiveMode()
                    }
                    errorTitle != null -> finish()
                    settings.confirmOnBack -> showSessionMenu = true
                    else -> finish()
                }
            }
        })

        setContent {
            TailRemoteTheme(
                themeMode = settings.themeMode,
                updateSystemBars = false
            ) {
                ViewerScreen()
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_ESCAPE &&
            errorTitle == null &&
            !showSessionMenu &&
            !showClipboardEditor &&
            !isLoading
        ) {
            val wv = webView
            if (wv != null) {
                return wv.dispatchKeyEvent(event)
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && settings.immersiveMode && !showClipboardEditor) {
            applyImmersiveMode()
        }
    }

    override fun onResume() {
        super.onResume()
        webView?.onResume()
        if (settings.immersiveMode && !showClipboardEditor) {
            applyImmersiveMode()
        }
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
        webView?.onPause()
    }

    override fun onDestroy() {
        unregisterNetworkSwitchWatcher()
        filePathCallback?.onReceiveValue(emptyArray())
        filePathCallback = null
        CookieManager.getInstance().flush()
        webView?.let { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.removeJavascriptInterface(JS_BRIDGE_NAME)
            wv.webChromeClient = null
            wv.destroy()
        }
        webView = null
        super.onDestroy()
    }

    private fun registerNetworkSwitchWatcher() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        connectivityManager = cm
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val previous = lastObservedNetwork
                lastObservedNetwork = network
                if (previous != null && previous != network && !isLoading && errorTitle == null) {
                    runOnUiThread {
                        showNetworkChangedBanner = true
                    }
                }
            }
        }
        networkCallback = callback
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { cm.registerNetworkCallback(request, callback) }
    }

    private fun unregisterNetworkSwitchWatcher() {
        val cm = connectivityManager
        val cb = networkCallback
        if (cm != null && cb != null) {
            runCatching { cm.unregisterNetworkCallback(cb) }
        }
        networkCallback = null
        connectivityManager = null
    }

    private fun applyWindowPreferences(effectiveOrientation: ViewerOrientation) {
        WindowCompat.setDecorFitsSystemWindows(window, false)

        if (settings.keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        applyOrientation(effectiveOrientation)

        if (settings.immersiveMode) {
            applyImmersiveMode()
        }
    }

    private fun applyOrientation(orientation: ViewerOrientation) {
        requestedOrientation = when (orientation) {
            ViewerOrientation.AUTO -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            ViewerOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            ViewerOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
    }

    private fun toggleOrientationQuick() {
        val currentlyLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (currentlyLandscape) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            Toast.makeText(this, "Locked to Portrait", Toast.LENGTH_SHORT).show()
        } else {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            Toast.makeText(this, "Locked to Landscape", Toast.LENGTH_SHORT).show()
        }
    }

    private fun applyImmersiveMode() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun switchToHost(host: SavedHost) {
        val validation = TailscaleUrlValidator.normalizeAndValidate(host.url)
        if (validation !is TailscaleUrlValidator.ValidationResult.Valid) return

        val repo = (application as TailRemoteApp).repository
        targetUrl = validation.normalizedUrl
        hostName = host.name
        repo.markConnected(targetUrl)

        applyOrientation(host.preferredOrientation ?: settings.orientation)
        showNetworkChangedBanner = false
        errorTitle = null
        errorDetail = null
        isLoading = true
        webView?.loadUrl(targetUrl)
    }

    private fun readLocalClipboardText(): String {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
        val clip = cm.primaryClip ?: return ""
        if (clip.itemCount == 0) return ""
        return clip.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
    }

    private fun writeLocalClipboardText(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("TailRemote", text))
    }

    private inner class TailRemoteNativeBridge {
        private fun isTrustedOrigin(): Boolean {
            val currentUrl = runOnMainSync { webView?.url } ?: return false
            return TailscaleUrlValidator.isAllowedTailscaleUri(Uri.parse(currentUrl))
        }

        @JavascriptInterface
        fun readClipboardText(): String {
            if (!isTrustedOrigin()) return ""
            return runOnMainSync { readLocalClipboardText() }.orEmpty()
        }

        @JavascriptInterface
        fun writeClipboardText(text: String?) {
            if (!isTrustedOrigin() || text == null) return
            runOnUiThread { writeLocalClipboardText(text) }
        }

        @JavascriptInterface
        fun saveBase64Download(filename: String?, mimeType: String?, base64Data: String?) {
            if (!isTrustedOrigin() || base64Data.isNullOrBlank()) return
            lifecycleScope.launch {
                val res = DownloadHelper.saveBase64ToDownloads(
                    context = this@ViewerActivity,
                    rawFilename = filename.orEmpty(),
                    mimeType = mimeType,
                    base64Data = base64Data
                )
                res.onSuccess { savedName ->
                    Toast.makeText(this@ViewerActivity, "Saved $savedName to Downloads", Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    Toast.makeText(this@ViewerActivity, "Download failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }

        private fun <T> runOnMainSync(block: () -> T): T? {
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                return block()
            }
            val latch = java.util.concurrent.CountDownLatch(1)
            var result: T? = null
            runOnUiThread {
                try {
                    result = block()
                } finally {
                    latch.countDown()
                }
            }
            latch.await(2, java.util.concurrent.TimeUnit.SECONDS)
            return result
        }
    }

    private fun injectClipboardShim(view: WebView?) {
        if (view == null) return
        val currentUrl = view.url ?: return
        if (!TailscaleUrlValidator.isAllowedTailscaleUri(Uri.parse(currentUrl))) return

        val script = """
            (function() {
              if (window.__tailremoteClipboardShimInstalled || !window.$JS_BRIDGE_NAME) return;
              window.__tailremoteClipboardShimInstalled = true;
              const nativeBridge = window.$JS_BRIDGE_NAME;
              const existing = navigator.clipboard || {};
              const origReadText = existing.readText ? existing.readText.bind(existing) : null;
              const origWriteText = existing.writeText ? existing.writeText.bind(existing) : null;
              const origRead = existing.read ? existing.read.bind(existing) : null;

              const shim = {
                readText: async () => {
                  try {
                    if (origReadText) return await origReadText();
                  } catch (_) {}
                  return String(nativeBridge.readClipboardText() || '');
                },
                writeText: async (text) => {
                  try {
                    if (origWriteText) {
                      await origWriteText(String(text ?? ''));
                      return;
                    }
                  } catch (_) {}
                  nativeBridge.writeClipboardText(String(text ?? ''));
                },
                read: async () => {
                  try {
                    if (origRead) return await origRead();
                  } catch (_) {}
                  const txt = String(nativeBridge.readClipboardText() || '');
                  if (!txt) return [];
                  return [{
                    types: ['text/plain'],
                    getType: async () => new Blob([txt], { type: 'text/plain' })
                  }];
                },
                write: existing.write ? existing.write.bind(existing) : async () => {}
              };

              try {
                Object.defineProperty(navigator, 'clipboard', {
                  configurable: true,
                  get: () => shim
                });
              } catch (_) {
                try {
                  if (navigator.clipboard) {
                    navigator.clipboard.readText = shim.readText;
                    navigator.clipboard.writeText = shim.writeText;
                    navigator.clipboard.read = shim.read;
                  }
                } catch (_) {}
              }
            })();
        """.trimIndent()
        view.evaluateJavascript(script, null)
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

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(wv, false)

        wv.addJavascriptInterface(TailRemoteNativeBridge(), JS_BRIDGE_NAME)

        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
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

        wv.setDownloadListener { url, _, contentDisposition, mimetype, _ ->
            val guessedName = URLUtil.guessFileName(url, contentDisposition, mimetype)
            if (url.startsWith("blob:", ignoreCase = true)) {
                val safeUrl = JSONObject.quote(url)
                val safeName = JSONObject.quote(guessedName)
                val safeMime = JSONObject.quote(mimetype ?: "application/octet-stream")
                val js = """
                    (async () => {
                      try {
                        const res = await fetch($safeUrl);
                        const blob = await res.blob();
                        const reader = new FileReader();
                        reader.onloadend = () => {
                          if (window.$JS_BRIDGE_NAME && typeof reader.result === 'string') {
                            window.$JS_BRIDGE_NAME.saveBase64Download($safeName, blob.type || $safeMime, reader.result);
                          }
                        };
                        reader.readAsDataURL(blob);
                      } catch (_) {}
                    })();
                """.trimIndent()
                wv.evaluateJavascript(js, null)
            } else if (TailscaleUrlValidator.isAllowedTailscaleUri(Uri.parse(url))) {
                Toast.makeText(this@ViewerActivity, "Downloading $guessedName…", Toast.LENGTH_SHORT).show()
                lifecycleScope.launch {
                    val result = DownloadHelper.downloadTailscaleUrl(
                        context = this@ViewerActivity,
                        url = url,
                        contentDisposition = contentDisposition,
                        mimeType = mimetype
                    )
                    result.onSuccess { savedName ->
                        Toast.makeText(this@ViewerActivity, "Saved $savedName to Downloads", Toast.LENGTH_LONG).show()
                    }.onFailure { err ->
                        Toast.makeText(this@ViewerActivity, "Download failed: ${err.message}", Toast.LENGTH_LONG).show()
                    }
                }
            } else {
                Toast.makeText(this@ViewerActivity, "Blocked non-Tailscale download.", Toast.LENGTH_SHORT).show()
            }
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
                injectClipboardShim(view)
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
        showNetworkChangedBanner = false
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
        val repo = (application as TailRemoteApp).repository
        val savedHosts by repo.savedHosts.collectAsState()

        val imeModifier = if (settings.resizeForKeyboard) Modifier.imePadding() else Modifier

        LaunchedEffect(showNetworkChangedBanner) {
            if (showNetworkChangedBanner) {
                delay(8000L)
                showNetworkChangedBanner = false
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(androidx.compose.ui.graphics.Color.Black)
                .then(imeModifier)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx -> createIsolatedWebView(ctx) }
            )

            if (settings.showFloatingBar && !isLoading && errorTitle == null) {
                val tailnetFqdn = remember(targetUrl) {
                    runCatching { Uri.parse(targetUrl).host?.trimEnd('.') }.getOrNull().orEmpty()
                }
                FloatingSessionPill(
                    hostName = hostName,
                    tailnetFqdn = tailnetFqdn,
                    currentUrl = targetUrl,
                    otherHosts = savedHosts.filterNot { it.url.equals(targetUrl, ignoreCase = true) },
                    onSwitchHost = { switchToHost(it) },
                    onOpenClipboard = { showClipboardEditor = true },
                    onRotate = { toggleOrientationQuick() },
                    onReload = { reloadViewer() },
                    onDisconnect = { finish() }
                )
            }

            // Network switch banner (Wi-Fi <-> 5G)
            AnimatedVisibility(
                visible = showNetworkChangedBanner && !isLoading && errorTitle == null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp, start = 16.dp, end = 16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = androidx.compose.ui.graphics.Color(0xEB0F172A),
                    border = BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0x8838BDF8)),
                    shadowElevation = 8.dp
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WifiFind,
                            contentDescription = null,
                            tint = androidx.compose.ui.graphics.Color(0xFF38BDF8),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Network changed",
                            style = MaterialTheme.typography.labelLarge,
                            color = androidx.compose.ui.graphics.Color(0xFFF8FAFC)
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = androidx.compose.ui.graphics.Color(0xFF0284C7),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { reloadViewer() }
                        ) {
                            Text(
                                text = "Reconnect",
                                style = MaterialTheme.typography.labelMedium,
                                color = androidx.compose.ui.graphics.Color.White,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .clickable { showNetworkChangedBanner = false },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss",
                                tint = androidx.compose.ui.graphics.Color(0xFF94A3B8),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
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

            if (showClipboardEditor) {
                ClipboardEditorDialog(
                    hostName = hostName,
                    currentUrl = targetUrl,
                    onDismiss = {
                        showClipboardEditor = false
                        if (settings.immersiveMode) applyImmersiveMode()
                    }
                )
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
    private fun ClipboardEditorDialog(
        hostName: String,
        currentUrl: String,
        onDismiss: () -> Unit
    ) {
        val scope = rememberCoroutineScope()
        var text by remember { mutableStateOf(readLocalClipboardText()) }
        var statusMsg by remember { mutableStateOf<String?>(null) }
        var isError by remember { mutableStateOf(false) }
        var isBusy by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Remote Clipboard") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            enabled = !isBusy,
                            onClick = {
                                text = readLocalClipboardText()
                                isError = false
                                statusMsg = if (text.isEmpty()) "Phone clipboard is empty." else "Loaded from phone clipboard."
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Phone", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            enabled = !isBusy,
                            onClick = {
                                isBusy = true
                                isError = false
                                statusMsg = "Reading $hostName clipboard…"
                                scope.launch {
                                    val res = apiClient.fetchRemoteClipboard(currentUrl)
                                    isBusy = false
                                    res.onSuccess { remoteText ->
                                        text = remoteText
                                        isError = false
                                        statusMsg = if (remoteText.isEmpty()) {
                                            "Remote clipboard is empty."
                                        } else {
                                            "Loaded from $hostName."
                                        }
                                    }.onFailure { err ->
                                        isError = true
                                        statusMsg = err.message ?: "Failed to read remote clipboard."
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Pull Remote", maxLines = 1, softWrap = false)
                        }
                    }

                    OutlinedTextField(
                        value = text,
                        onValueChange = {
                            text = it
                            statusMsg = null
                        },
                        label = { Text("Edit text before sending or copying") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = statusMsg ?: "${text.length} chars",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        if (text.isNotEmpty()) {
                            TextButton(onClick = { text = ""; statusMsg = null }) {
                                Text("Clear")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !isBusy && text.isNotEmpty(),
                        onClick = {
                            writeLocalClipboardText(text)
                            Toast.makeText(this@ViewerActivity, "Copied to phone clipboard", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Phone", maxLines = 1, softWrap = false)
                    }
                    Button(
                        enabled = !isBusy && text.isNotEmpty(),
                        onClick = {
                            isBusy = true
                            isError = false
                            statusMsg = "Sending to $hostName…"
                            scope.launch {
                                writeLocalClipboardText(text)
                                val res = apiClient.pushRemoteClipboard(currentUrl, text)
                                isBusy = false
                                res.onSuccess {
                                    Toast.makeText(
                                        this@ViewerActivity,
                                        "Sent to $hostName clipboard (press Cmd/Ctrl+V)",
                                        Toast.LENGTH_LONG
                                    ).show()
                                    onDismiss()
                                }.onFailure { err ->
                                    isError = true
                                    statusMsg = err.message ?: "Could not send to remote clipboard."
                                }
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Send", maxLines = 1, softWrap = false)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
        )
    }

    @Composable
    private fun FloatingSessionPill(
        hostName: String,
        tailnetFqdn: String,
        currentUrl: String,
        otherHosts: List<SavedHost>,
        onSwitchHost: (SavedHost) -> Unit,
        onOpenClipboard: () -> Unit,
        onRotate: () -> Unit,
        onReload: () -> Unit,
        onDisconnect: () -> Unit
    ) {
        var isExpanded by remember { mutableStateOf(true) }
        var showHostSwitcher by remember { mutableStateOf(false) }
        var dockedRight by remember { mutableStateOf(true) }
        var interactionTick by remember { mutableIntStateOf(0) }
        var resolvedIp by remember(tailnetFqdn) { mutableStateOf<String?>(null) }
        var latencyMs by remember(currentUrl) { mutableStateOf<Long?>(null) }

        val density = LocalDensity.current
        var topOffsetPx by remember { mutableFloatStateOf(with(density) { 88.dp.toPx() }) }
        var dockHeightPx by remember { mutableIntStateOf(with(density) { 56.dp.toPx() }.roundToInt()) }

        LaunchedEffect(tailnetFqdn) {
            if (tailnetFqdn.isBlank()) return@LaunchedEffect
            resolvedIp = withContext(Dispatchers.IO) {
                runCatching {
                    val addresses = InetAddress.getAllByName(tailnetFqdn)
                    val v4 = addresses.firstOrNull { it is Inet4Address }
                    (v4 ?: addresses.firstOrNull())?.hostAddress
                }.getOrNull()
            }
        }

        // Refresh live latency whenever the pill opens or host changes
        LaunchedEffect(currentUrl, isExpanded) {
            if (isExpanded && currentUrl.isNotBlank()) {
                val probe = apiClient.probeTailRemote(currentUrl)
                if (probe is HostReachability.Ready) {
                    latencyMs = probe.latencyMs
                }
            }
        }

        LaunchedEffect(isExpanded, showHostSwitcher, interactionTick) {
            if (isExpanded) {
                delay(if (showHostSwitcher) 8000L else 4500L)
                showHostSwitcher = false
                isExpanded = false
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.displayCutout.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                    )
                )
        ) {
            val containerWidthPx = with(density) { maxWidth.toPx() }
            val containerHeightPx = with(density) { maxHeight.toPx() }
            val minTopPx = with(density) { 56.dp.toPx() }
            val bottomMarginPx = with(density) { 20.dp.toPx() }
            val maxTopPx = (containerHeightPx - dockHeightPx - bottomMarginPx).coerceAtLeast(minTopPx)
            val clampedTopPx = topOffsetPx.coerceIn(minTopPx, maxTopPx)

            LaunchedEffect(minTopPx, maxTopPx) {
                topOffsetPx = topOffsetPx.coerceIn(minTopPx, maxTopPx)
            }

            Row(
                modifier = Modifier
                    .align(if (dockedRight) Alignment.TopEnd else Alignment.TopStart)
                    .offset { IntOffset(0, clampedTopPx.roundToInt()) }
                    .onSizeChanged { size -> dockHeightPx = size.height },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val pillHandle: @Composable () -> Unit = {
                    val handleShape = if (dockedRight) {
                        RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp)
                    } else {
                        RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp)
                    }
                    Surface(
                        shape = handleShape,
                        color = androidx.compose.ui.graphics.Color(if (isExpanded) 0xD90F172A else 0x730F172A),
                        border = BorderStroke(
                            1.dp,
                            androidx.compose.ui.graphics.Color(if (isExpanded) 0x6638BDF8 else 0x40FFFFFF)
                        ),
                        modifier = Modifier
                            .clip(handleShape)
                            .clickable {
                                isExpanded = !isExpanded
                                if (!isExpanded) showHostSwitcher = false
                                interactionTick++
                            }
                            .pointerInput(containerWidthPx, minTopPx, maxTopPx) {
                                var dragTotalX = 0f
                                detectDragGestures(
                                    onDragStart = {
                                        dragTotalX = 0f
                                        interactionTick++
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        topOffsetPx = (topOffsetPx + dragAmount.y).coerceIn(minTopPx, maxTopPx)
                                        dragTotalX += dragAmount.x
                                        val snapThreshold = containerWidthPx * 0.35f
                                        if (dockedRight && dragTotalX < -snapThreshold) {
                                            dockedRight = false
                                            dragTotalX = 0f
                                        } else if (!dockedRight && dragTotalX > snapThreshold) {
                                            dockedRight = true
                                            dragTotalX = 0f
                                        }
                                        interactionTick++
                                    }
                                )
                            }
                    ) {
                        Box(
                            modifier = Modifier
                                .width(22.dp)
                                .height(56.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(26.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        androidx.compose.ui.graphics.Color(
                                            if (isExpanded) 0xE6E2E8F0 else 0xB3E2E8F0
                                        )
                                    )
                            )
                        }
                    }
                }

                val sessionCard: @Composable () -> Unit = {
                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = fadeIn() + scaleIn(initialScale = 0.92f),
                        exit = fadeOut() + scaleOut(targetScale = 0.92f)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = androidx.compose.ui.graphics.Color(0xEB0F172A),
                            border = BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0x6638BDF8)),
                            shadowElevation = 8.dp,
                            modifier = Modifier.width(248.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // Header row: Host name + quick host switcher + collapse chevron
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(enabled = otherHosts.isNotEmpty()) {
                                                showHostSwitcher = !showHostSwitcher
                                                interactionTick++
                                            },
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(androidx.compose.ui.graphics.Color(0xFF34D399))
                                        )
                                        Text(
                                            text = hostName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = androidx.compose.ui.graphics.Color(0xFFF8FAFC),
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (otherHosts.isNotEmpty()) {
                                            Icon(
                                                imageVector = Icons.Rounded.SwapHoriz,
                                                contentDescription = "Switch host",
                                                tint = androidx.compose.ui.graphics.Color(0xFF38BDF8),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                showHostSwitcher = false
                                                isExpanded = false
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (dockedRight) Icons.Rounded.ChevronRight else Icons.Rounded.ChevronLeft,
                                            contentDescription = "Collapse",
                                            tint = androidx.compose.ui.graphics.Color(0xFF94A3B8),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                // Tailnet FQDN + IP + Live Latency
                                if (tailnetFqdn.isNotBlank()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = tailnetFqdn,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = androidx.compose.ui.graphics.Color(0xFF94A3B8),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val metaLine = buildString {
                                            val ip = resolvedIp
                                            if (!ip.isNullOrBlank()) append(ip)
                                            val ms = latencyMs
                                            if (ms != null) {
                                                if (isNotEmpty()) append(" · ")
                                                append("${ms}ms")
                                            }
                                        }
                                        if (metaLine.isNotEmpty()) {
                                            Text(
                                                text = metaLine,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontFamily = FontFamily.Monospace,
                                                color = androidx.compose.ui.graphics.Color(0xFF38BDF8),
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }

                                // Inline Quick Host Switcher
                                if (showHostSwitcher && otherHosts.isNotEmpty()) {
                                    HorizontalDivider(color = androidx.compose.ui.graphics.Color(0x33FFFFFF))
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 140.dp)
                                            .verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "Switch host",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = androidx.compose.ui.graphics.Color(0xFF94A3B8)
                                        )
                                        otherHosts.forEach { other ->
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = androidx.compose.ui.graphics.Color(0x1AFFFFFF),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable {
                                                        showHostSwitcher = false
                                                        isExpanded = false
                                                        onSwitchHost(other)
                                                    }
                                            ) {
                                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                                    Text(
                                                        text = other.name,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = androidx.compose.ui.graphics.Color(0xFFF8FAFC),
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = other.url.removePrefix("https://"),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = androidx.compose.ui.graphics.Color(0xFF94A3B8),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                // Quick Tools Row: Clipboard Editor + 1-Tap Rotate
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = androidx.compose.ui.graphics.Color(0x2E38BDF8),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(50))
                                            .clickable {
                                                showHostSwitcher = false
                                                isExpanded = false
                                                onOpenClipboard()
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ContentPaste,
                                                contentDescription = null,
                                                tint = androidx.compose.ui.graphics.Color(0xFFE0F2FE),
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text(
                                                text = "Clipboard",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = androidx.compose.ui.graphics.Color(0xFFE0F2FE),
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = androidx.compose.ui.graphics.Color(0x26FFFFFF),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable {
                                                interactionTick++
                                                onRotate()
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ScreenRotation,
                                                contentDescription = "Rotate",
                                                tint = androidx.compose.ui.graphics.Color(0xFFF1F5F9),
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "Rotate",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = androidx.compose.ui.graphics.Color(0xFFF1F5F9),
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }

                                // Session Actions Row: Reload + Disconnect
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = androidx.compose.ui.graphics.Color(0x26FFFFFF),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(50))
                                            .clickable {
                                                showHostSwitcher = false
                                                isExpanded = false
                                                onReload()
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = null,
                                                tint = androidx.compose.ui.graphics.Color(0xFFF1F5F9),
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "Reload",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = androidx.compose.ui.graphics.Color(0xFFF1F5F9),
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = androidx.compose.ui.graphics.Color(0xFFE11D48),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(50))
                                            .clickable { onDisconnect() }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = null,
                                                tint = androidx.compose.ui.graphics.Color.White,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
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
                        }
                    }
                }

                if (dockedRight) {
                    sessionCard()
                    pillHandle()
                } else {
                    pillHandle()
                    sessionCard()
                }
            }
        }
    }

    companion object {
        private const val EXTRA_URL = "extra_url"
        private const val EXTRA_NAME = "extra_name"
        private const val JS_BRIDGE_NAME = "TailRemoteNative"

        fun createIntent(context: Context, url: String, name: String): Intent {
            return Intent(context, ViewerActivity::class.java).apply {
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_NAME, name)
            }
        }
    }
}
