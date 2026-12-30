package com.bharatinfohub.app.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.util.Log
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.net.URLConnection
import kotlin.math.min

/**
 * Hardened in-app HTTPS-only Portal Viewer (Compose wrapper around WebView) used
 * exclusively for CAPTCHA/session-locked official portals without public JSON APIs.
 * - Domain allowlist enforced (StatePortals.isAllowedPortalUrl)
 * - Strict SSL (SslErrorHandler.cancel always — never bypasses TLS errors!)
 * - Disables file/content/universal access & mixed content
 * - Never injects credentials or bypasses CAPTCHAs
 * - "Open in Browser" lives strictly in the overflow menu (⋮)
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
    var errorState by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    val initialAllowed = remember(url) { StatePortals.isAllowedPortalUrl(url) }

    var fileChooserCallback: ValueCallback<Array<Uri>?>? by remember { mutableStateOf(null) }

    // File chooser for document uploads (eDistrict, Voter, NSP portals)
    val fileChooserLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val callback = fileChooserCallback
        if (result.resultCode == Activity.RESULT_OK && result.data != null && callback != null) {
            val uri = result.data?.data
            val uris: Array<Uri>? = if (uri != null) arrayOf(uri) else emptyArray()
            callback.onReceiveValue(uris)
            fileChooserCallback = null
        } else if (callback != null) {
            callback.onReceiveValue(null)
            fileChooserCallback = null
        }
    }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) wv.goBack() else onClose()
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

    val mobileUa = remember {
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
    }
    val desktopUa = remember {
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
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
                    IconButton(onClick = { webViewRef?.reload() }, modifier = Modifier.size(38.dp)) {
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
                                onClick = {
                                    menuExpanded = false
                                    if (StatePortals.isAllowedPortalUrl(currentUrl)) {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl)).apply {
                                                    addCategory(Intent.CATEGORY_BROWSABLE)
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                            )
                                        }.onFailure {
                                            Toast.makeText(context, res.getString(R.string.toast_open_failed, currentUrl), Toast.LENGTH_SHORT).show()
                                        }
                                    }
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

            // Error state with Retry button
            errorState?.let { msg ->
                GlassShell(
                    radius = 12.dp,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg,
                            color = p.error,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { webViewRef?.reload() }) {
                            Text(res.getString(R.string.btn_retry))
                        }
                    }
                }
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
                            val webView = WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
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
                                    // Enable multiple windows for target="_blank" / window.open()
                                    setSupportMultipleWindows(true)
                                    javaScriptCanOpenWindowsAutomatically = true
                                    userAgentString = mobileUa
                                    this.textZoom = portalTextZoom
                                }
                                // Enable third-party cookies for OTP/SSO logins (DigiLocker, ECI Voter, EPFO, NSP)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        progress = newProgress
                                        isLoading = newProgress < 100
                                    }

                                    override fun onReceivedTitle(view: WebView?, newTitle: String?) {
                                        if (!newTitle.isNullOrBlank()) pageTitle = newTitle
                                    }

                                    // Handle target="_blank" / window.open()
                                    override fun onCreateWindow(
                                        view: WebView,
                                        isDialog: Boolean,
                                        isUserGesture: Boolean,
                                        resultMsg: android.os.Message
                                    ): Boolean {
                                        val newWebView = WebView(ctx).apply {
                                            settings.javaScriptEnabled = true
                                            settings.domStorageEnabled = true
                                            settings.setSupportZoom(true)
                                            settings.builtInZoomControls = true
                                            settings.displayZoomControls = false
                                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                            settings.useWideViewPort = desktopMode
                                            settings.loadWithOverviewMode = desktopMode
                                            settings.userAgentString = if (desktopMode) desktopUa else mobileUa
                                            settings.textZoom = portalTextZoom
                                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                        }
                                        val transport = resultMsg.obj as android.webkit.WebView.WebViewTransport
                                        transport.webView = newWebView
                                        resultMsg.sendToTarget()
                                        return true
                                    }

                                    // File chooser for document uploads
                                    override fun onShowFileChooser(
                                        view: WebView,
                                        filePathCallback: ValueCallback<Array<Uri>?>,
                                        fileChooserParams: WebChromeClient.FileChooserParams
                                    ): Boolean {
                                        fileChooserCallback = filePathCallback
                                        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                                            addCategory(Intent.CATEGORY_OPENABLE)
                                            type = fileChooserParams.acceptTypes.firstOrNull() ?: "*/*"
                                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
                                        }
                                        fileChooserLauncher.launch(Intent.createChooser(intent, "Select File"))
                                        return true
                                    }
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                        val next = request?.url?.toString().orEmpty()
                                        val mime = request?.requestHeaders?.entries
                                            ?.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                                            ?.value.orEmpty()

                                        // Detect PDF by URL extension, query, or MIME type
                                        val isPdf = next.endsWith(".pdf", ignoreCase = true) ||
                                                next.contains("type=pdf", ignoreCase = true) ||
                                                mime.equals("application/pdf", ignoreCase = true)

                                        if (isPdf && StatePortals.isAllowedPortalUrl(next)) {
                                            onOpenPdfInApp(next, pageTitle)
                                            return true
                                        }

                                        // Allow safe HTTPS downloads (PDF, images, ZIPs, receipts)
                                        val isSafeDownload = listOf(
                                            "application/pdf",
                                            "image/jpeg",
                                            "image/png",
                                            "image/webp",
                                            "application/zip",
                                            "application/x-zip-compressed"
                                        ).any { mime.equals(it, ignoreCase = true) }

                                        if (isSafeDownload && StatePortals.isAllowedPortalUrl(next)) {
                                            // Use DownloadManager for safe downloads
                                            val downloadManager = ctx.getSystemService(android.content.Context.DOWNLOAD_SERVICE) as android.app.DownloadManager
                                            val downloadRequest = android.app.DownloadManager.Request(Uri.parse(next)).apply {
                                                setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                                setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, Uri.parse(next).lastPathSegment.orEmpty())
                                            }
                                            downloadManager.enqueue(downloadRequest)
                                            Toast.makeText(ctx, "Download started", Toast.LENGTH_SHORT).show()
                                            return true
                                        }

                                        if (StatePortals.isAllowedPortalUrl(next)) {
                                            blockedMsg = null
                                            return false
                                        }
                                        blockedMsg = res.getString(R.string.portal_blocked_redirect, Uri.parse(next).host ?: next)
                                        return true
                                    }

                                    override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                                        if (!loadedUrl.isNullOrBlank()) currentUrl = loadedUrl
                                        canGoBack = view?.canGoBack() == true
                                        canGoForward = view?.canGoForward() == true
                                        isLoading = false
                                        errorState = null
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: android.webkit.WebResourceError
                                    ) {
                                        super.onReceivedError(view, request, error)
                                        if (!isLoading) return
                                        errorState = "${res.getString(R.string.portal_error_code, error.errorCode)}: ${error.description}"
                                    }

                                    override fun onReceivedHttpError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        errorResponse: android.webkit.WebResourceResponse
                                    ) {
                                        super.onReceivedHttpError(view, request, errorResponse)
                                        if (!isLoading) return
                                        val code = errorResponse.statusCode
                                        if (code >= 400) {
                                            errorState = "HTTP $code: ${errorResponse.reasonPhrase}"
                                        }
                                    }

                                    override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                                        // NEVER proceed on SSL errors — strict verification always!
                                        handler?.cancel()
                                        errorState = res.getString(R.string.portal_ssl_error)
                                    }
                                }
                                setDownloadListener { dlUrl, userAgent, contentDisposition, mime, contentLength ->
                                    val isPdf = mime.equals("application/pdf", ignoreCase = true) || dlUrl.endsWith(".pdf", ignoreCase = true)
                                    val isSafeDownload = listOf(
                                        "application/pdf",
                                        "image/jpeg",
                                        "image/png",
                                        "image/webp",
                                        "application/zip",
                                        "application/x-zip-compressed"
                                    ).any { mime.equals(it, ignoreCase = true) }

                                    if ((isPdf || isSafeDownload) && StatePortals.isAllowedPortalUrl(dlUrl)) {
                                        val downloadManager = ctx.getSystemService(android.content.Context.DOWNLOAD_SERVICE) as android.app.DownloadManager
                                        val downloadRequest = android.app.DownloadManager.Request(Uri.parse(dlUrl)).apply {
                                            setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                            setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, Uri.parse(dlUrl).lastPathSegment.orEmpty())
                                        }
                                        downloadManager.enqueue(downloadRequest)
                                        Toast.makeText(ctx, res.getString(R.string.portal_download_started), Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(ctx, res.getString(R.string.portal_download_blocked), Toast.LENGTH_SHORT).show()
                                    }
                                }
                                webViewRef = this
                                loadUrl(url)
                            }
                            webView
                        }
                    )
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