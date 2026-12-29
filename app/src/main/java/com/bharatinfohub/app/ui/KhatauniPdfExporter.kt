package com.bharatinfohub.app.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.bharatinfohub.app.data.UpRorSummary
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates an uncertified UP Khatauni PDF (अप्रमाणित प्रति) using Android's built-in
 * PdfDocument + Canvas bitmap rendering so Devanagari matras shape cleanly across viewers.
 */
object KhatauniPdfExporter {
    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val SCALE = 2f
    private const val MARGIN = 38f
    private const val CONTENT_W = PAGE_W - 2 * MARGIN
    private const val BOTTOM = PAGE_H - 46f

    private val BLUE = Color.rgb(2, 132, 199)
    private val DARK = Color.rgb(15, 23, 42)
    private val GREY = Color.rgb(71, 85, 105)
    private val WARN_BG = Color.rgb(254, 243, 199)
    private val WARN_TEXT = Color.rgb(146, 64, 14)
    private val HEAD_BG = Color.rgb(224, 242, 254)
    private val BORDER = Color.rgb(203, 213, 225)

    fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_")
            .trim()
            .replace(Regex("\\s+"), "-")
            .take(64)
            .ifBlank { "khatauni" }

    fun writeKhatauniPdf(
        out: OutputStream,
        ror: UpRorSummary,
        districtLabel: String,
        tehsilLabel: String,
        villageLabel: String,
        isHindi: Boolean
    ) {
        val doc = PdfDocument()
        try {
            val pager = Pager(doc)
            val stamp = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date())

            pager.centered(
                if (isHindi) "उद्धरण खतौनी — अप्रमाणित प्रति" else "Khatauni Extract — Uncertified Copy",
                20f, bold = true, color = BLUE
            )
            pager.noteBox(
                if (isHindi) {
                    "अप्रमाणित प्रति (Uncertified Extract): केवल जानकारी हेतु। न्यायालय, बैंक या सरकारी कार्य के लिए प्रमाणित प्रति तहसील / CSC से प्राप्त करें।"
                } else {
                    "Uncertified Extract (अप्रमाणित प्रति): For informational purposes only. Obtain a certified copy from Tehsil / CSC for legal, bank, or govt use."
                },
                WARN_BG, WARN_TEXT, spaceBefore = 8f
            )
            pager.space(10f)
            pager.infoLine(if (isHindi) "जनपद" else "District", districtLabel)
            pager.infoLine(if (isHindi) "तहसील" else "Tehsil", tehsilLabel)
            pager.infoLine(if (isHindi) "ग्राम" else "Village", villageLabel)
            pager.infoLine(if (isHindi) "खाता संख्या" else "Khata No.", ror.khata)
            pager.infoLine(if (isHindi) "यूनीक कोड" else "Unique Code", ror.uniqueCode)
            if (ror.landTypes.isNotEmpty()) {
                pager.infoLine(if (isHindi) "श्रेणी" else "Category", ror.landTypes.joinToString("; "))
            }
            pager.infoLine(if (isHindi) "भू-राजस्व" else "Revenue", ror.revenue.ifBlank { "-" })
            pager.infoLine(if (isHindi) "निर्यात समय" else "Generated", stamp)

            pager.space(12f)
            pager.sectionHeader(if (isHindi) "गाटा / क्षेत्रफल (हेक्टेयर)" else "Plots / Area (Hectare)")
            pager.space(4f)
            pager.table(
                headers = if (isHindi) listOf("गाटा संख्या", "क्षेत्रफल (हे०)", "प्रारंभ वर्ष")
                else listOf("Gata / Plot", "Area (ha)", "Start Year"),
                rows = ror.khasraEntries.map { listOf(it.khasraNo, it.areaHectare, it.year.ifBlank { "-" }) }
            )

            if (ror.ownerEntries.isNotEmpty()) {
                pager.space(14f)
                pager.sectionHeader(if (isHindi) "खातेदार विवरण" else "Owner Details")
                pager.space(4f)
                ror.owners(isHindi).forEach { pager.text(it, 11.5f, spaceBefore = 2f) }
            }

            if (ror.orders.isNotEmpty()) {
                pager.space(14f)
                pager.sectionHeader(if (isHindi) "आदेश / वरासत" else "Orders / Mutation")
                pager.space(4f)
                ror.orders.forEach { pager.text("• $it", 11f, color = GREY, spaceBefore = 2f) }
            }

            if (ror.remarks.isNotEmpty()) {
                pager.space(14f)
                pager.sectionHeader(if (isHindi) "अभ्युक्ति" else "Remarks")
                pager.space(4f)
                ror.remarks.forEach { pager.text("• $it", 11f, color = GREY, spaceBefore = 2f) }
            }

            pager.finish()
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }

    /** Saves into internal cache PDF dir (for immediate in-app PdfViewer preview) and returns File. */
    fun saveToAppPdfs(
        context: Context,
        ror: UpRorSummary,
        districtLabel: String,
        tehsilLabel: String,
        villageLabel: String,
        isHindi: Boolean
    ): File {
        val dir = File(context.filesDir, "pdfs")
        if (!dir.exists()) dir.mkdirs()
        val fname = sanitizeFileName("Khatauni_${villageLabel}_${ror.khata}") + ".pdf"
        val outFile = File(dir, fname)
        FileOutputStream(outFile).use { out ->
            writeKhatauniPdf(out, ror, districtLabel, tehsilLabel, villageLabel, isHindi)
        }
        return outFile
    }

    /** Saves to public Downloads (API 29+) or app Download/ folder (API 24-28). */
    fun saveToDownloads(context: Context, fileName: String, sourceFile: File): Uri {
        val safe = sanitizeFileName(fileName.removeSuffix(".pdf")) + ".pdf"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safe)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create Downloads entry")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { inp -> inp.copyTo(out) }
                } ?: throw IllegalStateException("Could not open Downloads stream")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            return uri
        }
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        if (!dir.exists()) dir.mkdirs()
        val dest = File(dir, safe)
        sourceFile.copyTo(dest, overwrite = true)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dest)
    }

    private class Pager(private val doc: PdfDocument) {
        private var pageNum = 1
        private var bmp: Bitmap = newBmp()
        private var canvas: Canvas = Canvas(bmp)
        private var y = MARGIN

        private fun newBmp(): Bitmap {
            val b = Bitmap.createBitmap((PAGE_W * SCALE).toInt(), (PAGE_H * SCALE).toInt(), Bitmap.Config.ARGB_8888)
            Canvas(b).drawColor(Color.WHITE)
            return b
        }

        private fun flush() {
            val fp = paint(9f, color = GREY)
            canvas.drawText(
                "Bharat Info Hub • अप्रमाणित प्रति (Uncertified) • Source: upbhulekh.gov.in",
                MARGIN * SCALE, (PAGE_H - 22f) * SCALE, fp
            )
            val pn = "Page $pageNum"
            canvas.drawText(pn, (PAGE_W - MARGIN - fp.measureText(pn) / SCALE) * SCALE, (PAGE_H - 22f) * SCALE, fp)
            val info = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create()
            val page = doc.startPage(info)
            page.canvas.drawBitmap(bmp, null, RectF(0f, 0f, PAGE_W.toFloat(), PAGE_H.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
            doc.finishPage(page)
            bmp.recycle()
            pageNum++
            bmp = newBmp()
            canvas = Canvas(bmp)
            y = MARGIN
        }

        fun finish() = flush()
        private fun ensure(h: Float) { if (y + h > BOTTOM && y > MARGIN) flush() }
        fun space(pt: Float) { ensure(pt + 6f); y += pt }

        private fun paint(sizePt: Float, bold: Boolean = false, color: Int = DARK): TextPaint =
            TextPaint().apply {
                isAntiAlias = true
                this.color = color
                textSize = sizePt * SCALE
                typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }

        private fun wrap(text: String, p: TextPaint, widthPt: Float): List<String> {
            val maxPx = widthPt * SCALE
            val out = mutableListOf<String>()
            for (para in text.split("\n")) {
                if (p.measureText(para) <= maxPx) {
                    out.add(para)
                    continue
                }
                var cur = StringBuilder()
                for (w in para.split(" ")) {
                    if (w.isEmpty()) continue
                    val cand = if (cur.isEmpty()) w else "$cur $w"
                    if (p.measureText(cand) <= maxPx) cur = StringBuilder(cand)
                    else {
                        if (cur.isNotEmpty()) out.add(cur.toString())
                        var rest = w
                        while (p.measureText(rest) > maxPx) {
                            val cnt = p.breakText(rest, true, maxPx, null).coerceAtLeast(1)
                            out.add(rest.substring(0, cnt))
                            rest = rest.substring(cnt)
                        }
                        cur = StringBuilder(rest)
                    }
                }
                if (cur.isNotEmpty()) out.add(cur.toString())
            }
            return out.ifEmpty { listOf("") }
        }

        fun centered(text: String, sizePt: Float, bold: Boolean = false, color: Int = DARK) {
            val p = paint(sizePt, bold, color)
            for (line in wrap(text, p, CONTENT_W)) {
                val lh = sizePt * 1.45f
                ensure(lh)
                val wPt = p.measureText(line) / SCALE
                canvas.drawText(line, ((PAGE_W - wPt) / 2f) * SCALE, (y + sizePt) * SCALE, p)
                y += lh
            }
        }

        fun text(text: String, sizePt: Float, bold: Boolean = false, color: Int = DARK, spaceBefore: Float = 0f) {
            y += spaceBefore
            val p = paint(sizePt, bold, color)
            val lh = sizePt * 1.45f
            for (line in wrap(text, p, CONTENT_W)) {
                ensure(lh)
                canvas.drawText(line, MARGIN * SCALE, (y + sizePt) * SCALE, p)
                y += lh
            }
        }

        fun infoLine(label: String, value: String) {
            val lp = paint(11.5f, bold = true)
            val vp = paint(11.5f)
            val lbl = "$label: "
            val lw = lp.measureText(lbl) / SCALE
            val lh = 17f
            wrap(value, vp, CONTENT_W - lw).forEachIndexed { idx, line ->
                ensure(lh)
                if (idx == 0) canvas.drawText(lbl, MARGIN * SCALE, (y + 11.5f) * SCALE, lp)
                canvas.drawText(line, (MARGIN + lw) * SCALE, (y + 11.5f) * SCALE, vp)
                y += lh
            }
        }

        fun noteBox(text: String, bg: Int, fg: Int, spaceBefore: Float = 0f) {
            y += spaceBefore
            val pad = 9f
            val p = paint(10.5f, bold = true, color = fg)
            val lh = 15.5f
            val lines = wrap(text, p, CONTENT_W - 2 * pad)
            val h = lines.size * lh + 2 * pad
            ensure(h)
            canvas.drawRoundRect(
                RectF(MARGIN * SCALE, y * SCALE, (PAGE_W - MARGIN) * SCALE, (y + h) * SCALE),
                8f * SCALE, 8f * SCALE,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg }
            )
            var ly = y + pad
            for (l in lines) {
                canvas.drawText(l, (MARGIN + pad) * SCALE, (ly + 10.5f) * SCALE, p)
                ly += lh
            }
            y += h
        }

        fun sectionHeader(text: String) {
            val h = 24f
            ensure(h)
            canvas.drawRoundRect(
                RectF(MARGIN * SCALE, y * SCALE, (PAGE_W - MARGIN) * SCALE, (y + h) * SCALE),
                6f * SCALE, 6f * SCALE,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BLUE }
            )
            canvas.drawText(text, (MARGIN + 10f) * SCALE, (y + 16.5f) * SCALE, paint(12f, bold = true, color = Color.WHITE))
            y += h
        }

        fun table(headers: List<String>, rows: List<List<String>>) {
            val colW = CONTENT_W / headers.size.coerceAtLeast(1)
            val bp = Paint().apply { color = BORDER; style = Paint.Style.STROKE; strokeWidth = 1f * SCALE }

            fun drawRow(cells: List<String>, bold: Boolean, bg: Int?) {
                val p = paint(11f, bold = bold)
                val lh = 15.5f
                val wrapped = cells.map { wrap(it, p, colW - 12f) }
                val rh = wrapped.maxOf { it.size } * lh + 8f
                ensure(rh)
                var x = MARGIN
                wrapped.forEachIndexed { _, lines ->
                    val rect = RectF(x * SCALE, y * SCALE, (x + colW) * SCALE, (y + rh) * SCALE)
                    if (bg != null) canvas.drawRect(rect, Paint().apply { color = bg })
                    canvas.drawRect(rect, bp)
                    lines.forEachIndexed { li, line ->
                        canvas.drawText(line, (x + 6f) * SCALE, (y + 4f + li * lh + 11f) * SCALE, p)
                    }
                    x += colW
                }
                y += rh
            }

            drawRow(headers, bold = true, bg = HEAD_BG)
            rows.forEach { drawRow(it, bold = false, bg = null) }
        }
    }
}
