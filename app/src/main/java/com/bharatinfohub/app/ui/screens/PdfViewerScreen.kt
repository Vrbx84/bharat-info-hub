package com.bharatinfohub.app.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.DisplayMetrics
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.bharatinfohub.app.R
import com.bharatinfohub.app.data.HttpPool
import com.bharatinfohub.app.ui.KhatauniPdfExporter
import com.bharatinfohub.app.ui.theme.AmbientGlassBackground
import com.bharatinfohub.app.ui.theme.GlassBadge
import com.bharatinfohub.app.ui.theme.GlassShell
import com.bharatinfohub.app.ui.theme.LocalGlass
import com.bharatinfohub.app.ui.theme.LocalResContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.LinkedHashMap
import kotlin.math.min
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Built-in zero-dependency PDF viewer powered by Android's native [PdfRenderer].
 * Supports HTTPS downloads (cached to `filesDir/pdfs/` for instant offline re-open)
 * and local files, with download progress bar, pinch-to-zoom/pan, page indicator,
 * Save to Downloads, and Share.
 */
@Composable
fun PdfViewerScreen(
    source: String, // "https://..." or absolute local file path
    title: String,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val p = LocalGlass.current
    val res = LocalResContext.current
    BackHandler(onBack = onClose)

    val isRemote = source.startsWith("https://", ignoreCase = true)
    var localFile by remember(source) { mutableStateOf<File?>(null) }
    var fromOfflineCache by remember(source) { mutableStateOf(false) }
    var downloadProgress by remember(source) { mutableFloatStateOf(0f) }
    var downloading by remember(source) { mutableStateOf(false) }
    var errorMsg by remember(source) { mutableStateOf<String?>(null) }
    var retryTick by remember { mutableIntStateOf(0) }

    var pfd by remember(source) { mutableStateOf<ParcelFileDescriptor?>(null) }
    var renderer by remember(source) { mutableStateOf<PdfRenderer?>(null) }
    var pageCount by remember(source) { mutableIntStateOf(0) }
    val renderMutex = remember(source) { Mutex() }

    // LRU cache for PDF files (max 50 MB / 15 files)
    val pdfCache = remember {
        object : LinkedHashMap<String, File>(0, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, File>): Boolean {
                val totalSize = values.sumOf { it.length() }
                return size >= 15 || totalSize > 50_000_000L
            }
        }
    }

    // Device screen width for rendering
    val screenWidthPx = remember {
        val wm = context.getSystemService(android.content.Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        wm.defaultDisplay.getRealMetrics(metrics)
        metrics.widthPixels
    }
    val renderWidthPx = min(screenWidthPx, 1080)

    val listState = rememberLazyListState()
    val currentPage by remember {
        derivedStateOf {
            if (pageCount == 0) 0 else (listState.firstVisibleItemIndex + 1).coerceIn(1, pageCount)
        }
    }

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(source, retryTick) {
        errorMsg = null
        fromOfflineCache = false
        downloadProgress = 0f
        try {
            val file = withContext(Dispatchers.IO) {
                if (!isRemote) {
                    val f = File(source)
                    if (!f.exists() || f.length() == 0L) throw IllegalStateException("PDF file missing")
                    f
                } else {
                    val dir = File(context.filesDir, "pdfs")
                    if (!dir.exists()) dir.mkdirs()
                    val hash = MessageDigest.getInstance("SHA-256")
                        .digest(source.toByteArray(Charsets.UTF_8))
                        .joinToString("") { "%02x".format(it) }.take(24)
                    val target = File(dir, "doc_$hash.pdf")
                    val tmp = File(dir, "doc_$hash.tmp")

                    // Check cache first (if not retrying)
                    if (retryTick == 0) {
                        pdfCache[source]?.let { cached ->
                            if (cached.exists() && cached.length() > 1000L) {
                                fromOfflineCache = true
                                return@withContext cached
                            }
                        }
                        if (target.exists() && target.length() > 1000L) {
                            fromOfflineCache = true
                            pdfCache[source] = target
                            return@withContext target
                        }
                    }

                    downloading = true
                    try {
                        val req = Request.Builder()
                            .url(source)
                            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36")
                            .build()
                        HttpPool.client.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) throw IllegalStateException("PDF HTTP ${resp.code}")
                            val body = resp.body ?: throw IllegalStateException("Empty PDF response")
                            
                            // Validate Content-Type
                            val contentType = resp.header("Content-Type") ?: ""
                            if (!contentType.equals("application/pdf", ignoreCase = true) && 
                                !source.endsWith(".pdf", ignoreCase = true)) {
                                // Still try to validate magic header
                            }
                            
                            val total = body.contentLength()
                            var read = 0L
                            body.byteStream().use { inp ->
                                FileOutputStream(tmp).use { out ->
                                    val buf = ByteArray(32 * 1024)
                                    while (true) {
                                        val n = inp.read(buf)
                                        if (n <= 0) break
                                        out.write(buf, 0, n)
                                        read += n
                                        if (total > 0) {
                                            downloadProgress = (read.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                        }
                                    }
                                    out.flush()
                                }
                            }
                        }
                        
                        // Validate PDF magic header (%PDF-)
                        if (!validatePdfHeader(tmp)) {
                            tmp.delete()
                            throw IllegalStateException("Downloaded file is not a valid PDF (missing %PDF- header)")
                        }
                        
                        if (tmp.length() < 128L) throw IllegalStateException("Downloaded file is not a valid PDF")
                        if (target.exists()) target.delete()
                        if (!tmp.renameTo(target)) {
                            tmp.copyTo(target, overwrite = true)
                            tmp.delete()
                        }
                        
                        // Add to LRU cache
                        pdfCache[source] = target
                        
                        target
                    } finally {
                        downloading = false
                        if (tmp.exists()) tmp.delete()
                    }
                }
            }
            localFile = file
            val (fd, r) = withContext(Dispatchers.IO) {
                renderMutex.withLock {
                    // Close existing renderer and PFD if any
                    runCatching { renderer?.close() }
                    runCatching { pfd?.close() }
                    
                    val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    val pr = try {
                        PdfRenderer(descriptor)
                    } catch (e: Exception) {
                        descriptor.close()
                        throw IllegalStateException(
                            if (e is SecurityException) "Password-protected PDF"
                            else "Invalid or unsupported PDF file"
                        )
                    }
                    descriptor to pr
                }
            }
            pfd = fd
            renderer = r
            pageCount = r.pageCount
        } catch (e: Exception) {
            errorMsg = e.message ?: res.getString(R.string.pdf_open_failed)
        }
    }

    DisposableEffect(source) {
        onDispose {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            renderer = null
            pfd = null
        }
    }

    fun sharePdf() {
        val f = localFile ?: return
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, res.getString(R.string.share_chooser_title)))
        }.onFailure {
            Toast.makeText(context, res.getString(R.string.toast_open_failed, title), Toast.LENGTH_SHORT).show()
        }
    }

    fun savePdf() {
        val f = localFile ?: return
        runCatching {
            KhatauniPdfExporter.saveToDownloads(context, "$title.pdf", f)
            Toast.makeText(context, res.getString(R.string.pdf_saved_downloads), Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(context, res.getString(R.string.toast_open_failed, title), Toast.LENGTH_SHORT).show()
        }
    }

    AmbientGlassBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            GlassShell(
                radius = 16.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = res.getString(R.string.btn_close), tint = p.textPrimary)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = p.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (pageCount > 0) {
                                Text(res.getString(R.string.pdf_page_indicator, currentPage, pageCount), fontSize = 11.sp, color = p.textSecondary)
                            }
                            if (fromOfflineCache) {
                                GlassBadge(res.getString(R.string.label_cached_offline), p.success)
                            }
                        }
                    }
                    if (localFile != null) {
                        IconButton(onClick = { savePdf() }) {
                            Icon(Icons.Rounded.Download, contentDescription = res.getString(R.string.btn_save_pdf), tint = p.accent)
                        }
                        IconButton(onClick = { sharePdf() }) {
                            Icon(Icons.Rounded.Share, contentDescription = res.getString(R.string.cd_share), tint = p.accent)
                        }
                    }
                    if (isRemote) {
                        IconButton(onClick = { retryTick++ }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = res.getString(R.string.cd_refresh), tint = p.textPrimary)
                        }
                    }
                }
            }

            if (downloading) {
                if (downloadProgress > 0f) {
                    LinearProgressIndicator(
                        progress = { downloadProgress },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp))
                }
            }

            Box(modifier = Modifier.fillMaxSize().weight(1f)) {
                when {
                    downloading || (errorMsg == null && renderer == null) -> {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(color = p.accent)
                            val pct = (downloadProgress * 100).roundToInt()
                            Text(
                                text = if (pct > 0) res.getString(R.string.pdf_downloading_pct, pct)
                                else res.getString(R.string.pdf_loading),
                                color = p.textPrimary,
                                fontSize = 13.5.sp
                            )
                        }
                    }

                    errorMsg != null -> {
                        GlassShell(modifier = Modifier.align(Alignment.Center).padding(20.dp).fillMaxWidth()) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(errorMsg.orEmpty(), color = p.error, fontSize = 13.5.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (isRemote) {
                                        Button(onClick = { retryTick++ }) {
                                            Text(res.getString(R.string.btn_retry))
                                        }
                                    }
                                    OutlinedButton(onClick = onClose) {
                                        Text(res.getString(R.string.btn_close))
                                    }
                                }
                            }
                        }
                    }

                    renderer != null && pageCount > 0 -> {
                        val activeRenderer = renderer!!
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        val nextScale = (scale * zoom).coerceIn(1f, 3.5f)
                                        val prevScale = scale
                                        scale = nextScale
                                        
                                        if (nextScale > 1f) {
                                            val bound = 600f * (nextScale - 1f)
                                            offsetX = (offsetX + pan.x).coerceIn(-bound, bound)
                                            offsetY = (offsetY + pan.y).coerceIn(-bound, bound)
                                        } else {
                                            offsetX = 0f
                                            offsetY = 0f
                                        }
                                    }
                                }
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        translationX = offsetX
                                        translationY = offsetY
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(pageCount, key = { it }) { idx ->
                                    PdfPageItem(renderer = activeRenderer, pageIndex = idx, mutex = renderMutex, renderWidthPx = renderWidthPx)
                                }
                                item { Spacer(Modifier.height(14.dp)) }
                            }
                            if (scale > 1.05f) {
                                OutlinedButton(
                                    onClick = { scale = 1f; offsetX = 0f; offsetY = 0f },
                                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
                                ) {
                                    Text(res.getString(R.string.pdf_reset_zoom))
                                }
                            }
                            
                            // Double-tap to zoom
                            if (scale == 1f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(Unit) {
                                            detectTransformGestures { _, _, zoom, _ ->
                                                // Not used for double-tap
                                            }
                                        }
                                ) {
                                    // This is a workaround - the double-tap handling needs a separate implementation
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageItem(
    renderer: PdfRenderer,
    pageIndex: Int,
    mutex: Mutex,
    renderWidthPx: Int
) {
    var bitmap by remember(renderer, pageIndex, renderWidthPx) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(renderer, pageIndex) { mutableStateOf(false) }

    LaunchedEffect(renderer, pageIndex, renderWidthPx) {
        val rendered = withContext(Dispatchers.IO) {
            runCatching {
                mutex.withLock {
                    renderer.openPage(pageIndex).use { page ->
                        val w = renderWidthPx
                        val ratio = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                        val h = (w * ratio).roundToInt().coerceIn(220, 2400)
                        // Use RGB_565 to cut RAM ~4x vs ARGB_8888
                        val b = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
                        Canvas(b).drawColor(AndroidColor.WHITE)
                        page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        b
                    }
                }
            }.getOrNull()
        }
        if (rendered != null) bitmap = rendered else failed = true
    }

    DisposableEffect(renderer, pageIndex) {
        onDispose {
            bitmap?.recycle()
            bitmap = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        when {
            bitmap != null -> Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = "Page ${pageIndex + 1}",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth()
            )
            failed -> Text(
                "Page ${pageIndex + 1} failed to render.",
                color = Color.DarkGray,
                fontSize = 12.5.sp,
                modifier = Modifier.padding(24.dp)
            )
            else -> Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(26.dp))
            }
        }
    }
}

private fun validatePdfHeader(file: File): Boolean {
    return try {
        val fis = FileInputStream(file)
        val header = ByteArray(5)
        val read = fis.read(header)
        fis.close()
        read == 5 && header.contentEquals("%PDF-".toByteArray(Charsets.US_ASCII))
    } catch (e: Exception) {
        false
    }
}