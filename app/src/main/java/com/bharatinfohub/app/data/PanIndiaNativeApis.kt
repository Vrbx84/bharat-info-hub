package com.bharatinfohub.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

// ---------------- 5. All-India Live Daily Mandi Rates (data.gov.in AGMARKNET) ----------------

data class MandiRow(
    val state: String,
    val district: String,
    val market: String,
    val commodity: String,
    val variety: String,
    val arrivalDate: String,
    val minPrice: Int,
    val maxPrice: Int,
    val modalPrice: Int
)

object MandiNativeApi {
    private const val RESOURCE_URL =
        "https://api.data.gov.in/resource/9ef84268-d588-465a-a308-a864a43d0070"
    private const val PUBLIC_SAMPLE_KEY =
        "579b464db66ec23bdd000001cdd3946e44ce4aad7209ff7b23ac571b"

    private val cache = TtlCache<List<MandiRow>>(30 * 60 * 1000L)

    fun parsePrice(value: Any?): Int = when (value) {
        is Number -> value.toInt()
        is String -> value.trim().toDoubleOrNull()?.toInt() ?: 0
        else -> 0
    }

    fun parseResponse(jsonText: String): List<MandiRow> {
        val json = JSONObject(jsonText)
        val arr = json.optJSONArray("records") ?: JSONArray()
        val out = ArrayList<MandiRow>(arr.length())
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            out.add(
                MandiRow(
                    state = r.optString("state"),
                    district = r.optString("district"),
                    market = r.optString("market"),
                    commodity = r.optString("commodity"),
                    variety = r.optString("variety"),
                    arrivalDate = r.optString("arrival_date"),
                    minPrice = parsePrice(r.opt("min_price")),
                    maxPrice = parsePrice(r.opt("max_price")),
                    modalPrice = parsePrice(r.opt("modal_price"))
                )
            )
        }
        return out
    }

    suspend fun fetchRates(
        stateEn: String,
        district: String = "",
        commodity: String = ""
    ): List<MandiRow> = withContext(Dispatchers.IO) {
        val cleanState = stateEn.replace(Regex("\\s*\\(.*?\\)\\s*"), "").trim()
        val mappedState = if (cleanState.equals("Delhi", ignoreCase = true)) "NCT of Delhi" else cleanState
        val key = "${mappedState.lowercase()}|${district.trim().lowercase()}|${commodity.trim().lowercase()}"
        cache.get(key)?.let { return@withContext it }

        val sb = StringBuilder(RESOURCE_URL)
            .append("?api-key=").append(URLEncoder.encode(PUBLIC_SAMPLE_KEY, "UTF-8"))
            .append("&format=json&limit=10")
        if (mappedState.isNotBlank()) {
            sb.append("&filters%5Bstate.keyword%5D=").append(URLEncoder.encode(mappedState, "UTF-8"))
        }
        if (district.isNotBlank()) {
            sb.append("&filters%5Bdistrict%5D=").append(URLEncoder.encode(district.trim(), "UTF-8"))
        }
        if (commodity.isNotBlank()) {
            sb.append("&filters%5Bcommodity%5D=").append(URLEncoder.encode(commodity.trim(), "UTF-8"))
        }
        val req = Request.Builder()
            .url(sb.toString())
            .header("Accept", "application/json")
            .header("User-Agent", "BharatInfoHub/1.0")
            .build()
        val body = HttpPool.client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Mandi HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        parseResponse(body).also { if (it.isNotEmpty()) cache.put(key, it) }
    }
}

// ---------------- 6. All-India Native NCERT Textbooks Catalog ----------------

data class NcertBookItem(
    val classValue: Int,
    val classLabel: String,
    val subject: String,
    val title: String,
    val bookCode: String,
    val startChapter: Int,
    val endChapter: Int
) {
    val prelimsPdfUrl: String get() = "https://ncert.nic.in/textbook/pdf/${bookCode}ps.pdf"
    fun chapterPdfUrl(chapter: Int): String =
        "https://ncert.nic.in/textbook/pdf/${bookCode}${chapter.toString().padStart(2, '0')}.pdf"
}

object NcertNativeApi {
    private const val PORTAL_URL = "https://ncert.nic.in/textbook.php"
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0.0.0 Safari/537.36"
    private val cache = TtlCache<List<NcertBookItem>>(24 * 60 * 60 * 1000L)

    private val classLabels = mapOf(
        1 to "Class 1", 2 to "Class 2", 3 to "Class 3", 4 to "Class 4",
        5 to "Class 5", 6 to "Class 6", 7 to "Class 7", 8 to "Class 8",
        9 to "Class 9", 10 to "Class 10", 11 to "Class 11", 12 to "Class 12",
        13 to "Class 11 & 12", 14 to "Vocational"
    )

    private fun stripJsComments(js: String): String {
        val noBlock = Regex("""/\*[\s\S]*?\*/""").replace(js, "")
        return noBlock.lines().joinToString("\n") { line ->
            val idx = line.indexOf("//")
            if (idx >= 0 && !line.contains("://")) line.substring(0, idx) else line
        }
    }

    fun parseCatalog(html: String): List<NcertBookItem> {
        val startIdx = html.indexOf("function change1(")
        if (startIdx < 0) return emptyList()
        val endIdx = html.indexOf("</script>", startIdx).takeIf { it > startIdx } ?: html.length
        val cleanJs = stripJsComments(html.substring(startIdx, endIdx))

        val condRe = Regex(
            """if\s*\(\s*\(document\.test\.tclass\.value\s*==\s*(\d+)\)\s*&&\s*\(document\.test\.tsubject\.options\[sind\]\.text\s*==\s*"([^"]+)"\)\s*\)"""
        )
        val textRe = Regex("""document\.test\.tbook\.options\[(\d+)\]\.text\s*=\s*"([^"]*)"""")
        val valueRe = Regex("""document\.test\.tbook\.options\[(\d+)\]\.value\s*=\s*"textbook\.php\?([a-zA-Z0-9]+)=(\d+)-(\d+)"""")

        val matches = condRe.findAll(cleanJs).toList()
        val books = mutableListOf<NcertBookItem>()
        for (i in matches.indices) {
            val m = matches[i]
            val classVal = m.groupValues[1].toIntOrNull() ?: continue
            val subject = m.groupValues[2].trim()
            val blockStart = m.range.last + 1
            val blockEnd = if (i + 1 < matches.size) matches[i + 1].range.first else cleanJs.length
            val block = cleanJs.substring(blockStart, blockEnd)

            val titles = mutableMapOf<Int, String>()
            for (tm in textRe.findAll(block)) {
                val idx = tm.groupValues[1].toIntOrNull() ?: continue
                if (idx == 0) continue
                val t = tm.groupValues[2].trim()
                if (t.isNotEmpty() && !t.startsWith("..")) titles[idx] = t
            }
            for (vm in valueRe.findAll(block)) {
                val idx = vm.groupValues[1].toIntOrNull() ?: continue
                val title = titles[idx] ?: continue
                val code = vm.groupValues[2].trim()
                val startCh = vm.groupValues[3].toIntOrNull() ?: 0
                val endCh = vm.groupValues[4].toIntOrNull() ?: continue
                if (endCh <= 0) continue
                books.add(
                    NcertBookItem(
                        classValue = classVal,
                        classLabel = classLabels[classVal] ?: "Class $classVal",
                        subject = subject,
                        title = title,
                        bookCode = code,
                        startChapter = startCh,
                        endChapter = endCh
                    )
                )
            }
        }
        return books.distinctBy { "${it.classValue}|${it.subject}|${it.bookCode}" }
    }

    suspend fun fetchCatalog(): List<NcertBookItem> = withContext(Dispatchers.IO) {
        cache.get("all")?.let { return@withContext it }
        val req = Request.Builder()
            .url(PORTAL_URL)
            .header("User-Agent", UA)
            .header("Accept", "text/html,application/xhtml+xml")
            .build()
        val html = HttpPool.client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("NCERT HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        parseCatalog(html).also { if (it.isNotEmpty()) cache.put("all", it) }
    }
}

// ---------------- 7. All-India Native eCourts CNR Lookup ----------------

data class EcourtsResult(
    val pairs: List<Pair<String, String>>,
    val fullText: String,
    val notFound: Boolean = false
)

object EcourtsNativeApi {
    private const val BASE_URL = "https://services.ecourts.gov.in/ecourtindia_v6/"
    private const val ORIGIN = "https://services.ecourts.gov.in"
    private const val DELIMETER = "hd4rfsf4"
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0.0.0 Safari/537.36"

    fun normalizeCnr(input: String): String =
        input.uppercase().replace(Regex("[^A-Z0-9]"), "")

    private fun decodeEntities(s: String): String = s
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")

    private fun stripHtml(raw: String): String =
        decodeEntities(
            raw.replace(Regex("(?is)<(script|style)\\b.*?</\\1>"), " ")
                .replace(Regex("<[^>]+>"), " ")
        ).replace(Regex("\\s+"), " ").trim()

    fun parseCaseHtml(html: String): EcourtsResult {
        if (html.isBlank()) return EcourtsResult(emptyList(), "No case details found.", true)
        val plain = stripHtml(html)
        if (plain.contains("does not exist", true) || plain.contains("No Record Found", true)) {
            return EcourtsResult(emptyList(), plain, true)
        }
        val pairs = mutableListOf<Pair<String, String>>()
        val rowRe = Regex("(?is)<tr\\b[^>]*>(.*?)</tr>")
        val cellRe = Regex("(?is)<t[dh]\\b[^>]*>(.*?)</t[dh]>")
        for (rm in rowRe.findAll(html)) {
            val cells = cellRe.findAll(rm.groupValues[1])
                .map { stripHtml(it.groupValues[1]) }
                .filter { it.isNotBlank() }
                .toList()
            when (cells.size) {
                2 -> {
                    val k = cells[0].trimEnd(':').trim()
                    if (k.length in 2..100 && cells[1].isNotEmpty()) pairs.add(k to cells[1])
                }
                4 -> {
                    val k1 = cells[0].trimEnd(':').trim()
                    val k2 = cells[2].trimEnd(':').trim()
                    if (k1.isNotEmpty() && cells[1].isNotEmpty()) pairs.add(k1 to cells[1])
                    if (k2.isNotEmpty() && cells[3].isNotEmpty()) pairs.add(k2 to cells[3])
                }
            }
        }
        val lines = html
            .replace(Regex("(?is)<(script|style)\\b.*?</\\1>"), " ")
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</(tr|p|div|li|h[1-6]|table)>"), "\n")
            .replace(Regex("<[^>]+>"), " ")
            .split("\n")
            .map { decodeEntities(it).replace(Regex("\\s+"), " ").trim() }
            .filter { it.length > 1 }
            .joinToString("\n")
        return EcourtsResult(pairs, lines, false)
    }

    class Session {
        private val cookies = mutableListOf<Cookie>()
        private var appToken: String = ""

        private val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .cookieJar(object : CookieJar {
                override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                    for (c in cookies) {
                        this@Session.cookies.removeAll { it.name == c.name && it.domain == c.domain }
                        this@Session.cookies.add(c)
                    }
                }
                override fun loadForRequest(url: HttpUrl): List<Cookie> =
                    this@Session.cookies.filter { it.matches(url) }
            })
            .build()

        private fun rotateToken(json: JSONObject) {
            val next = json.optString("app_token").trim()
            if (next.isNotEmpty()) appToken = next
        }

        private fun postAjax(path: String, fields: Map<String, String>): JSONObject {
            val body = FormBody.Builder().apply {
                fields.forEach { (k, v) -> add(k, v) }
                add("ajax_req", "true")
                add("app_token", appToken)
            }.build()
            val req = Request.Builder()
                .url("$BASE_URL?p=$path")
                .post(body)
                .header("User-Agent", UA)
                .header("Accept", "application/json, text/javascript, */*; q=0.01")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Origin", ORIGIN)
                .header("Referer", BASE_URL)
                .header("delimeter", DELIMETER)
                .header("P7df4rf", DELIMETER)
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("eCourts HTTP ${resp.code}")
                return JSONObject(raw).also { rotateToken(it) }
            }
        }

        private fun downloadCaptcha(divCaptcha: String): ByteArray {
            val path = Regex("""securimage_show\.php\?[A-Za-z0-9_=-]+""").find(divCaptcha)?.value
                ?: "securimage_show.php?${System.currentTimeMillis()}"
            val req = Request.Builder()
                .url("${BASE_URL}vendor/securimage/$path")
                .header("User-Agent", UA)
                .header("Referer", BASE_URL)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("Captcha HTTP ${resp.code}")
                return resp.body?.bytes() ?: ByteArray(0)
            }
        }

        suspend fun loadCaptcha(): ByteArray = withContext(Dispatchers.IO) {
            cookies.clear()
            appToken = ""
            val req = Request.Builder()
                .url("$BASE_URL?p=home/index")
                .header("User-Agent", UA)
                .build()
            val html = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("eCourts HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }
            appToken = Regex(
                """id\s*=\s*['"]app_token['"][^>]*value\s*=\s*['"]([^'"]*)['"]""",
                RegexOption.IGNORE_CASE
            ).find(html)?.groupValues?.get(1)?.trim().orEmpty()
            if (appToken.isEmpty()) throw IllegalStateException("Could not get eCourts session token")
            val json = postAjax("casestatus/getCaptcha", emptyMap())
            downloadCaptcha(json.optString("div_captcha"))
        }

        suspend fun searchByCnr(rawCnr: String, captcha: String): Pair<EcourtsResult, ByteArray?> =
            withContext(Dispatchers.IO) {
                val cnr = normalizeCnr(rawCnr)
                require(cnr.length == 16) { "Enter a valid 16-character CNR number" }
                require(captcha.trim().isNotEmpty()) { "Enter captcha code" }
                val json = postAjax(
                    "cnr_status/searchByCNR/",
                    mapOf("cino" to cnr, "fcaptcha_code" to captcha.trim())
                )
                val nextCap = runCatching {
                    val div = json.optString("div_captcha")
                    if (div.isNotBlank()) downloadCaptcha(div) else null
                }.getOrNull()
                val err = json.optString("errormsg").trim()
                if (err.isNotEmpty()) throw IllegalStateException(stripHtml(err))
                val html = json.optString("casetype_list").ifBlank { json.optString("historytable") }
                parseCaseHtml(html) to nextCap
            }
    }
}
