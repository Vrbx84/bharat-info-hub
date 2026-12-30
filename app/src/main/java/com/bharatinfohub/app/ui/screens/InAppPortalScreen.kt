package com.bharatinfohub.app.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.bharatinfohub.app.R
import com.bharatinfohub.app.data.StatePortals
import com.bharatinfohub.app.ui.copyText
import com.bharatinfohub.app.ui.theme.AmbientGlassBackground
import com.bharatinfohub.app.ui.theme.GlassShell
import com.bharatinfohub.app.ui.theme.LocalGlass
import com.bharatinfohub.app.ui.theme.LocalResContext
import java.net.URI

/**
 * Hardened in-app HTTPS-only Portal Viewer (Compose wrapper around WebView) used
 * exclusively for CAPTCHA/session-locked official portals without public JSON APIs.
 * - Domain allowlist enforced (StatePortals.isAllowedPortalUrl)
 * - Strict SSL (SslErrorHandler.cancel always — never bypasses TLS errors!)
 * - Third-party cookies enabled (required by OTP/SSO flows on DigiLocker, ECI, EPFO, NSP)
 * - target="_blank" / window.open() routed into the same viewer instead of failing silently
 * - Clear error overlay with Retry + Open in Browser fallback on network/HTTP/SSL errors
 * - Disables file/content/universal access & mixed content
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppPortalScreen(
    url: String,
    title: String,
    copyLabel: String? = null,
    copyValue: String? = null,
    onOpenPdfInApp: (String, String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val p = LocalGlass.current
    val res = LocalResContext.current

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember(url) { mutableStateOf(url) }
    var pageTitle by remember(url) { mutableStateOf(title) }
    var progress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var desktopMode by remember { mutableStateOf(false) }
    var portalTextZoom by remember { mutableIntStateOf(100) }
    var menuExpanded by remember { mutableStateOf(false) }
    var blockedMsg by remember { mutableStateOf<String?>(null) }
    var pageError by remember(url) { mutableStateOf<String?>(null) }
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        pendingFileCallback?.onReceiveValue(uris)
        pendingFileCallback = null
    }

    val initialAllowed = remember(url) { StatePortals.isAllowedPortalUrl(url) }

    fun isPdfUrl(raw: String): Boolean {
        val path = runCatching { URI(raw.trim()).path }.getOrNull().orEmpty()
        return path.endsWith(".pdf", ignoreCase = true) ||
            raw.substringBefore('#').endsWith(".pdf", ignoreCase = true)
    }

    fun openExternalBrowser(targetUrl: String) {
        if (!StatePortals.isAllowedPortalUrl(targetUrl)) {
            Toast.makeText(context, res.getString(R.string.portal_blocked_domain), Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }.onFailure {
            Toast.makeText(context, res.getString(R.string.toast_open_failed, targetUrl), Toast.LENGTH_SHORT).show()
        }
    }

    fun routePortalUrl(view: WebView?, next: String): Boolean {
        if (next.isBlank()) return true
        if (next.startsWith("tel:", ignoreCase = true) || next.startsWith("mailto:", ignoreCase = true)) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(next)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return true
        }
        if (isPdfUrl(next) && StatePortals.isAllowedPortalUrl(next)) {
            onOpenPdfInApp(next, pageTitle)
            return true
        }
        if (StatePortals.isAllowedPortalUrl(next)) {
            blockedMsg = null
            pageError = null
            currentUrl = next
            view?.loadUrl(next)
            return true
        }
        blockedMsg = res.getString(R.string.portal_blocked_redirect, Uri.parse(next).host ?: next)
        return true
    }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) wv.goBack() else onClose()
    }

    DisposableEffect(Unit) {
        onDispose {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

    val mobileUa = remember {
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }
    val desktopUa = remember {
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }

    AmbientGlassBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top bar
            GlassShell(
                radius = 14.dp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = res.getString(R.string.btn_close), tint = p.textPrimary)
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(pageTitle, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            Uri.parse(currentUrl).host.orEmpty(),
                            fontSize = 10.5.sp,
                            color = p.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            pageError = null
                            blockedMsg = null
                            webViewRef?.reload()
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = res.getString(R.string.cd_refresh), tint = p.accent, modifier = Modifier.size(19.dp))
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = res.getString(R.string.cd_more_options), tint = p.textPrimary, modifier = Modifier.size(19.dp))
                        }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text(if (desktopMode) res.getString(R.string.portal_mobile_view) else res.getString(R.string.portal_desktop_view)) },
                                leadingIcon = { Icon(Icons.Rounded.DesktopWindows, contentDescription = null) },
                                onClick = {
                                    desktopMode = !desktopMode
                                    menuExpanded = false
                                    pageError = null
                                    webViewRef?.apply {
                                        settings.userAgentString = if (desktopMode) desktopUa else mobileUa
                                        settings.useWideViewPort = desktopMode
                                        settings.loadWithOverviewMode = desktopMode
                                        reload()
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(res.getString(R.string.portal_zoom_in)) },
                                leadingIcon = { Icon(Icons.Rounded.ZoomIn, contentDescription = null) },
                                onClick = {
                                    portalTextZoom = (portalTextZoom + 15).coerceAtMost(180)
                                    webViewRef?.settings?.textZoom = portalTextZoom
                                    menuExpanded = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(res.getString(R.string.portal_zoom_out)) },
                                leadingIcon = { Icon(Icons.Rounded.ZoomOut, contentDescription = null) },
                                onClick = {
                                    portalTextZoom = (portalTextZoom - 15).coerceAtLeast(70)
                                    webViewRef?.settings?.textZoom = portalTextZoom
                                    menuExpanded = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(res.getString(R.string.portal_open_in_browser)) },
                                leadingIcon = { Icon(Icons.Rounded.OpenInBrowser, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    openExternalBrowser(currentUrl)
                                }
                            )
                        }
                    }
                }
            }

            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                )
            }

            // Clipboard auto-copy helper bar when the user launched with Roll No / App No / Plot note
            if (!copyValue.isNullOrBlank()) {
                GlassShell(
                    radius = 12.dp,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${copyLabel.orEmpty()}: $copyValue",
                            fontSize = 11.5.sp,
                            color = p.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { copyText(context, res, copyLabel ?: "Value", copyValue, isSensitive = true) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = res.getString(R.string.cd_copy), tint = p.accent, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            if (blockedMsg != null) {
                Text(
                    text = blockedMsg.orEmpty(),
                    color = p.warning,
                    fontSize = 11.5.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            // WebView surface
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                if (!initialAllowed) {
                    Text(
                        text = res.getString(R.string.portal_blocked_domain),
                        color = p.error,
                        fontSize = 13.5.sp,
                        modifier = Modifier.align(Alignment.Center).padding(20.dp)
                    )
                } else {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                val cookieManager = CookieManager.getInstance()
                                cookieManager.setAcceptCookie(true)
                                cookieManager.setAcceptThirdPartyCookies(this, true)
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    @Suppress("DEPRECATION")
                                    allowFileAccessFromFileURLs = false
                                    @Suppress("DEPRECATION")
                                    allowUniversalAccessFromFileURLs = false
                                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                    setSupportZoom(true)
                                    builtInZoomControls = true
                                    displayZoomControls = false
                                    setSupportMultipleWindows(true)
                                    javaScriptCanOpenWindowsAutomatically = true
                                    userAgentString = mobileUa
                                    this.textZoom = portalTextZoom
                                }
                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        progress = newProgress
                                    }

                                    override fun onReceivedTitle(view: WebView?, newTitle: String?) {
                                        if (!newTitle.isNullOrBlank()) pageTitle = newTitle
                                    }

                                    override fun onCreateWindow(
                                        view: WebView?,
                                        isDialog: Boolean,
                                        isUserGesture: Boolean,
                                        resultMsg: Message?
                                    ): Boolean {
                                        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                        val popup = WebView(ctx).apply {
                                            webViewClient = object : WebViewClient() {
                                                override fun shouldOverrideUrlLoading(
                                                    popupView: WebView?,
                                                    request: WebResourceRequest?
                                                ): Boolean {
                                                    val next = request?.url?.toString().orEmpty()
                                                    routePortalUrl(view, next)
                                                    popupView?.post { popupView.destroy() }
                                                    return true
                                                }
                                            }
                                        }
                                        transport.webView = popup
                                        resultMsg.sendToTarget()
                                        return true
                                    }

                                    override fun onShowFileChooser(
                                        webView: WebView?,
                                        filePathCallback: ValueCallback<Array<Uri>>?,
                                        fileChooserParams: FileChooserParams?
                                    ): Boolean {
                                        pendingFileCallback?.onReceiveValue(null)
                                        pendingFileCallback = filePathCallback
                                        val intent = runCatching { fileChooserParams?.createIntent() }.getOrNull()
                                            ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                                                addCategory(Intent.CATEGORY_OPENABLE)
                                                type = "*/*"
                                            }
                                        return runCatching {
                                            fileChooserLauncher.launch(intent)
                                            true
                                        }.getOrElse {
                                            pendingFileCallback?.onReceiveValue(null)
                                            pendingFileCallback = null
                                            false
                                        }
                                    }
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun onPageStarted(view: WebView?, loadedUrl: String?, favicon: android.graphics.Bitmap?) {
                                        pageError = null
                                        if (!loadedUrl.isNullOrBlank()) currentUrl = loadedUrl
                                    }

                                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                        val next = request?.url?.toString().orEmpty()
                                        if (next.startsWith("tel:", ignoreCase = true) || next.startsWith("mailto:", ignoreCase = true)) {
                                            runCatching {
                                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(next)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                            }
                                            return true
                                        }
                                        if (isPdfUrl(next) && StatePortals.isAllowedPortalUrl(next)) {
                                            onOpenPdfInApp(next, pageTitle)
                                            return true
                                        }
                                        if (StatePortals.isAllowedPortalUrl(next)) {
                                            blockedMsg = null
                                            pageError = null
                                            return false
                                        }
                                        blockedMsg = res.getString(R.string.portal_blocked_redirect, Uri.parse(next).host ?: next)
                                        return true
                                    }

                                    override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                                        if (!loadedUrl.isNullOrBlank()) currentUrl = loadedUrl
                                        canGoBack = view?.canGoBack() == true
                                        canGoForward = view?.canGoForward() == true
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?
                                    ) {
                                        if (request?.isForMainFrame == true) {
                                            val desc = error?.description?.toString().orEmpty().ifBlank { "Connection error" }
                                            pageError = res.getString(R.string.portal_load_error, desc)
                                        }
                                    }

                                    override fun onReceivedHttpError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        errorResponse: WebResourceResponse?
                                    ) {
                                        val code = errorResponse?.statusCode ?: 0
                                        if (request?.isForMainFrame == true && code >= 400) {
                                            pageError = res.getString(R.string.portal_http_error, code)
                                        }
                                    }

                                    override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                                        // NEVER proceed on SSL errors — strict verification always!
                                        handler?.cancel()
                                        val sslMsg = res.getString(R.string.portal_ssl_error)
                                        blockedMsg = sslMsg
                                        pageError = sslMsg
                                    }
                                }
                                setDownloadListener { dlUrl, _, _, mime, _ ->
                                    if ((mime.equals("application/pdf", ignoreCase = true) || isPdfUrl(dlUrl)) &&
                                        StatePortals.isAllowedPortalUrl(dlUrl)
                                    ) {
                                        onOpenPdfInApp(dlUrl, pageTitle)
                                    } else {
                                        Toast.makeText(ctx, res.getString(R.string.portal_download_blocked), Toast.LENGTH_SHORT).show()
                                    }
                                }
                                webViewRef = this
                                loadUrl(url)
                            }
                        }
                    )

                    pageError?.let { errText ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.45f))
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = errText,
                                        color = p.error,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.Center
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                pageError = null
                                                blockedMsg = null
                                                webViewRef?.reload()
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(res.getString(R.string.btn_retry))
                                        }
                                        OutlinedButton(
                                            onClick = { openExternalBrowser(currentUrl) },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(res.getString(R.string.portal_open_in_browser), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom back/forward bar
            GlassShell(
                radius = 12.dp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { webViewRef?.goBack() }, enabled = canGoBack, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = if (canGoBack) p.textPrimary else p.textSecondary.copy(alpha = 0.4f))
                    }
                    Text(
                        text = res.getString(R.string.portal_secure_badge),
                        fontSize = 11.sp,
                        color = p.success,
                        fontWeight = FontWeight.SemiBold
                    )
                    IconButton(onClick = { webViewRef?.goForward() }, enabled = canGoForward, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Forward", tint = if (canGoForward) p.textPrimary else p.textSecondary.copy(alpha = 0.4f))
                    }
                }
            }
        }
    }
}
