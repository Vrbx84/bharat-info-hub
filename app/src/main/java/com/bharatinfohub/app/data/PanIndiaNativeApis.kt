package com.bharatinfohub.app.data

import android.content.Context
import com.bharatinfohub.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

// ---------------- 5. All-India Live Daily Mandi Rates (data.gov.in AGMARKNET + Alias Fallback + Disk Cache) ----------------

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

enum class MandiErrorKind {
    RATE_LIMITED,
    FORBIDDEN,
    SERVER_ERROR,
    HTTP_ERROR
}

class MandiApiException(
    val kind: MandiErrorKind,
    val httpCode: Int,
    message: String
) : IllegalStateException(message)

data class MandiFetchResult(
    val rows: List<MandiRow>,
    val usingSampleKey: Boolean,
    val districtFallbackUsed: Boolean = false,
    val aliasUsed: String? = null,
    val fromCache: Boolean = false
)

object MandiNativeApi {
    private const val RESOURCE_URL =
        "https://api.data.gov.in/resource/9ef84268-d588-465a-a308-a864a43d0070"
    private const val PUBLIC_SAMPLE_KEY =
        "579b464db66ec23bdd000001cdd3946e44ce4aad7209ff7b23ac571b"

    private const val TTL_MS = 30 * 60 * 1000L
    private const val STALE_MS = 7 * 24 * 60 * 60 * 1000L
    private val cache = TtlCache<List<MandiRow>>(TTL_MS, maxEntries = 96)

    val configuredApiKey: String
        get() = BuildConfig.DATA_GOV_IN_API_KEY.trim()

    val isUsingSampleKey: Boolean
        get() = configuredApiKey.isEmpty()

    private val effectiveApiKey: String
        get() = configuredApiKey.ifEmpty { PUBLIC_SAMPLE_KEY }

    fun mapHttpError(code: Int): MandiApiException = when {
        code == 429 -> MandiApiException(
            kind = MandiErrorKind.RATE_LIMITED,
            httpCode = code,
            message = "Mandi API rate limit reached (HTTP 429). Please wait and retry."
        )
        code == 403 || code == 401 -> MandiApiException(
            kind = MandiErrorKind.FORBIDDEN,
            httpCode = code,
            message = "Mandi API access denied (HTTP $code). Check your data.gov.in API key."
        )
        code in 500..599 -> MandiApiException(
            kind = MandiErrorKind.SERVER_ERROR,
            httpCode = code,
            message = "Mandi server temporarily unavailable (HTTP $code). Please retry shortly."
        )
        else -> MandiApiException(
            kind = MandiErrorKind.HTTP_ERROR,
            httpCode = code,
            message = "Mandi HTTP $code"
        )
    }

    fun parsePrice(value: Any?): Int = when (value) {
        is Number -> value.toInt()
        is String -> value.trim().replace(",", "").toDoubleOrNull()?.toInt() ?: 0
        else -> 0
    }

    fun parseResponse(jsonText: String): List<MandiRow> {
        if (jsonText.isBlank()) return emptyList()
        val json = try {
            JSONObject(jsonText.trim())
        } catch (_: JSONException) {
            throw IllegalStateException("Malformed response from Mandi API")
        }
        val arr = json.optJSONArray("records") ?: JSONArray()
        val out = ArrayList<MandiRow>(arr.length())
        for (i in 0 until arr.length()) {
            val r = arr.optJSONObject(i) ?: continue
            out.add(
                MandiRow(
                    state = r.optString("state").trim(),
                    district = r.optString("district").trim(),
                    market = r.optString("market").trim(),
                    commodity = r.optString("commodity").trim(),
                    variety = r.optString("variety").trim(),
                    arrivalDate = r.optString("arrival_date").trim(),
                    minPrice = parsePrice(r.opt("min_price")),
                    maxPrice = parsePrice(r.opt("max_price")),
                    modalPrice = parsePrice(r.opt("modal_price"))
                )
            )
        }
        return out
    }

    fun mergeAndDeduplicate(groups: List<List<MandiRow>>): List<MandiRow> {
        val seen = LinkedHashSet<String>()
        val out = ArrayList<MandiRow>()
        for (g in groups) {
            for (r in g) {
                val key = "${r.state.lowercase()}|${r.district.lowercase()}|${r.market.lowercase()}|${r.commodity.lowercase()}|${r.variety.lowercase()}|${r.arrivalDate}"
                if (seen.add(key)) out.add(r)
            }
        }
        return out
    }

    /** Testable bidirectional district alias fallback runner for AGMARKNET Mandi queries. */
    suspend fun fetchWithDistrictAliases(
        primaryDistrict: String,
        aliases: List<String>,
        fetcher: suspend (String) -> List<MandiRow>
    ): Pair<List<MandiRow>, String?> {
        val seenTerms = LinkedHashSet<String>()
        val terms = (listOf(primaryDistrict) + aliases)
            .map { normalizeGeoName(it) }
            .filter { it.isNotEmpty() && seenTerms.add(it.lowercase()) }
        if (terms.isEmpty()) return emptyList<MandiRow>() to null

        val primaryRows = fetcher(terms.first())
        if (primaryRows.isNotEmpty()) return mergeAndDeduplicate(listOf(primaryRows)) to null

        val merged = ArrayList<List<MandiRow>>()
        var matchedAlias: String? = null
        for (alt in terms.drop(1)) {
            val rows = runCatching { fetcher(alt) }.getOrDefault(emptyList())
            if (rows.isNotEmpty()) {
                if (matchedAlias == null) matchedAlias = alt
                merged.add(rows)
            }
        }
        return mergeAndDeduplicate(merged) to matchedAlias
    }

    private suspend fun fetchSingle(
        mappedState: String,
        district: String,
        commodity: String,
        forceRefresh: Boolean,
        allowStaleOffline: Boolean
    ): ApiResult<List<MandiRow>> = withContext(Dispatchers.IO) {
        val cleanDist = normalizeGeoName(district)
        val cleanComm = commodity.trim()
        val key = "${mappedState.lowercase()}|${cleanDist.lowercase()}|${cleanComm.lowercase()}"
        val diskKey = "mandi:$key"

        if (!forceRefresh) {
            cache.getWithMeta(key, allowStale = allowStaleOffline)?.let {
                return@withContext ApiResult(it.value, fromCache = it.isStale)
            }
            DiskJsonCache.getInstance()?.get(diskKey, TTL_MS, allowStale = allowStaleOffline)?.let { hit ->
                val parsed = runCatching { parseResponse(hit.payload) }.getOrDefault(emptyList())
                if (parsed.isNotEmpty()) {
                    cache.put(key, parsed)
                    return@withContext ApiResult(parsed, fromCache = hit.isStale)
                }
            }
        }

        val limit = if (isUsingSampleKey) 10 else 50
        val sb = StringBuilder(RESOURCE_URL)
            .append("?api-key=").append(URLEncoder.encode(effectiveApiKey, "UTF-8"))
            .append("&format=json&limit=").append(limit)
        if (mappedState.isNotBlank()) {
            sb.append("&filters%5Bstate.keyword%5D=").append(URLEncoder.encode(mappedState, "UTF-8"))
        }
        if (cleanDist.isNotBlank()) {
            sb.append("&filters%5Bdistrict%5D=").append(URLEncoder.encode(cleanDist, "UTF-8"))
        }
        if (cleanComm.isNotBlank()) {
            sb.append("&filters%5Bcommodity%5D=").append(URLEncoder.encode(cleanComm, "UTF-8"))
        }
        val reqBuilder = Request.Builder()
            .url(sb.toString())
            .header("Accept", "application/json")
            .header("User-Agent", "BharatInfoHub/2.0")
        val req = HttpPool.applyCachePolicy(reqBuilder, forceRefresh, preferCache = allowStaleOffline).build()
        val body = try {
            HttpPool.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw mapHttpError(resp.code)
                resp.body?.string().orEmpty()
            }
        } catch (e: Exception) {
            DiskJsonCache.getInstance()?.get(diskKey, STALE_MS, allowStale = true)?.let { hit ->
                val parsed = runCatching { parseResponse(hit.payload) }.getOrDefault(emptyList())
                if (parsed.isNotEmpty()) return@withContext ApiResult(parsed, fromCache = true)
            }
            cache.getWithMeta(key, allowStale = true)?.let {
                return@withContext ApiResult(it.value, fromCache = true)
            }
            throw e
        }
        val parsed = parseResponse(body)
        if (parsed.isNotEmpty()) {
            cache.put(key, parsed)
            DiskJsonCache.getInstance()?.put(diskKey, body)
        }
        ApiResult(parsed, fromCache = allowStaleOffline && parsed.isNotEmpty())
    }

    suspend fun fetchRatesDetailed(
        stateEn: String,
        district: String = "",
        commodity: String = "",
        forceRefresh: Boolean = false,
        allowStaleOffline: Boolean = false
    ): MandiFetchResult {
        val cleanState = normalizeGeoName(stateEn)
        val mappedState = if (cleanState.equals("Delhi", ignoreCase = true)) "NCT of Delhi" else cleanState

        if (district.isBlank()) {
            val res = fetchSingle(mappedState, "", commodity, forceRefresh, allowStaleOffline)
            return MandiFetchResult(res.data, isUsingSampleKey, false, null, res.fromCache)
        }

        val stateEntry = GeoRepository.findState(cleanState)
        val aliases = stateEntry?.let { GeoRepository.aliasCandidates(it, district) }?.drop(1).orEmpty()

        var lastFromCache = false
        val (distRows, aliasHit) = try {
            fetchWithDistrictAliases(district, aliases) { distCandidate ->
                val r = fetchSingle(mappedState, distCandidate, commodity, forceRefresh, allowStaleOffline)
                if (r.fromCache) lastFromCache = true
                r.data
            }
        } catch (e: Exception) {
            // Try state-wide disk cache before failing (prevents blank screen on HTTP 429!)
            val stateWide = runCatching {
                fetchSingle(mappedState, "", commodity, forceRefresh = false, allowStaleOffline = true)
            }.getOrNull()
            if (stateWide != null && stateWide.data.isNotEmpty()) {
                return MandiFetchResult(
                    rows = stateWide.data,
                    usingSampleKey = isUsingSampleKey,
                    districtFallbackUsed = true,
                    fromCache = true
                )
            }
            throw e
        }

        if (distRows.isNotEmpty()) {
            return MandiFetchResult(
                rows = distRows,
                usingSampleKey = isUsingSampleKey,
                districtFallbackUsed = false,
                aliasUsed = aliasHit,
                fromCache = lastFromCache
            )
        }

        val wide = fetchSingle(mappedState, "", commodity, forceRefresh, allowStaleOffline)
        return MandiFetchResult(
            rows = wide.data,
            usingSampleKey = isUsingSampleKey,
            districtFallbackUsed = wide.data.isNotEmpty(),
            fromCache = wide.fromCache
        )
    }

    suspend fun fetchRates(
        stateEn: String,
        district: String = "",
        commodity: String = "",
        forceRefresh: Boolean = false
    ): List<MandiRow> = fetchRatesDetailed(stateEn, district, commodity, forceRefresh).rows
}

// ---------------- 6. All-India Native NCERT Textbooks Catalog (OFFLINE BUNDLE + Live Refresh) ----------------

data class NcertBookItem(
    val classValue: Int,
    val classLabel: String,
    val subject: String,
    val title: String,
    val bookCode: String,
    val startChapter: Int,
    val endChapter: Int
) {
    val hasPrelims: Boolean get() = startChapter == 0
    val chapterRange: IntRange
        get() = if (endChapter <= 0 || endChapter < maxOf(1, startChapter)) {
            IntRange.EMPTY
        } else {
            maxOf(1, startChapter)..endChapter
        }

    val prelimsPdfUrl: String get() = "https://ncert.nic.in/textbook/pdf/${bookCode}ps.pdf"
    fun chapterPdfUrl(chapter: Int): String =
        "https://ncert.nic.in/textbook/pdf/${bookCode}${chapter.toString().padStart(2, '0')}.pdf"
}

object NcertNativeApi {
    private const val PORTAL_URL = "https://ncert.nic.in/textbook.php"
    private const val DISK_KEY = "ncert_live_catalog_json"
    private const val TTL_MS = 7 * 24 * 60 * 60 * 1000L
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0.0.0 Safari/537.36"
    private val cache = TtlCache<List<NcertBookItem>>(24 * 60 * 60 * 1000L, maxEntries = 8)

    private val classLabels = mapOf(
        1 to "Class 1", 2 to "Class 2", 3 to "Class 3", 4 to "Class 4",
        5 to "Class 5", 6 to "Class 6", 7 to "Class 7", 8 to "Class 8",
        9 to "Class 9", 10 to "Class 10", 11 to "Class 11", 12 to "Class 12",
        13 to "Class 11 & 12", 14 to "Vocational"
    )

    fun classLabelFor(classValue: Int): String = classLabels[classValue] ?: "Class $classValue"

    private fun serializeBooks(books: List<NcertBookItem>): String = JSONObject().apply {
        put("books", JSONArray().apply {
            books.forEach { b ->
                put(JSONObject().apply {
                    put("c", b.classValue)
                    put("s", b.subject)
                    put("t", b.title)
                    put("k", b.bookCode)
                    put("a", b.startChapter)
                    put("b", b.endChapter)
                })
            }
        })
    }.toString()

    fun stripJsComments(js: String): String {
        val out = StringBuilder(js.length)
        var i = 0
        val n = js.length
        var inSingle = false
        var inDouble = false
        var inLineComment = false
        var inBlockComment = false
        var escaped = false

        while (i < n) {
            val c = js[i]
            val next = if (i + 1 < n) js[i + 1] else '\u0000'
            when {
                inLineComment -> if (c == '\n') {
                    inLineComment = false
                    out.append(c)
                }
                inBlockComment -> {
                    if (c == '*' && next == '/') {
                        inBlockComment = false
                        i++
                    } else if (c == '\n') {
                        out.append(c)
                    }
                }
                inSingle -> {
                    out.append(c)
                    if (escaped) escaped = false
                    else if (c == '\\') escaped = true
                    else if (c == '\'') inSingle = false
                }
                inDouble -> {
                    out.append(c)
                    if (escaped) escaped = false
                    else if (c == '\\') escaped = true
                    else if (c == '"') inDouble = false
                }
                c == '/' && next == '/' -> {
                    inLineComment = true
                    i++
                }
                c == '/' && next == '*' -> {
                    inBlockComment = true
                    i++
                }
                c == '\'' -> {
                    inSingle = true
                    out.append(c)
                }
                c == '"' -> {
                    inDouble = true
                    out.append(c)
                }
                else -> out.append(c)
            }
            i++
        }
        return out.toString()
    }

    fun parseCatalog(html: String): List<NcertBookItem> {
        val startIdx = html.indexOf("function change1(")
        if (startIdx < 0) return emptyList()
        val endIdx = html.indexOf("</script>", startIdx).takeIf { it > startIdx } ?: html.length
        val cleanJs = stripJsComments(html.substring(startIdx, endIdx))

        val condRe = Regex(
            "if\\s*\\(\\s*\\(document\\.test\\.tclass\\.value\\s*==\\s*(\\d+)\\)\\s*&&\\s*\\(document\\.test\\.tsubject\\.options\\[sind\\]\\.text\\s*==\\s*\"([^\"]+)\"\\)\\s*\\)"
        )
        val textRe = Regex("document\\.test\\.tbook\\.options\\[(\\d+)\\]\\.text\\s*=\\s*\"([^\"]*)\"")
        val valueRe = Regex(
            "document\\.test\\.tbook\\.options\\[(\\d+)\\]\\.value\\s*=\\s*\"textbook\\.php\\?([a-zA-Z0-9]+)=(\\d+)-(\\d+)\""
        )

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
                        classLabel = classLabelFor(classVal),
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

    /**
     * Loads NCERT catalog instantaneously from disk cache or bundled `assets/ncert_catalog.json`
     * (zero network/SSL dependency!), and supports live refresh from `ncert.nic.in/textbook.php`.
     */
    suspend fun fetchCatalogDetailed(
        context: Context? = null,
        forceRefresh: Boolean = false,
        allowStaleOffline: Boolean = false
    ): ApiResult<List<NcertBookItem>> = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            cache.getWithMeta("all", allowStale = true)?.let {
                if (!it.isStale || allowStaleOffline) {
                    return@withContext ApiResult(it.value, fromCache = it.isStale, sourceLabel = "Cache")
                }
            }
            DiskJsonCache.getInstance()?.get(DISK_KEY, TTL_MS, allowStale = allowStaleOffline)?.let { hit ->
                val list = runCatching { OfflineDataRepository.parseNcertCatalogJson(hit.payload) }.getOrDefault(emptyList())
                if (list.isNotEmpty()) {
                    cache.put("all", list)
                    return@withContext ApiResult(list, fromCache = hit.isStale, sourceLabel = "Cached NCERT")
                }
            }
            if (context != null) {
                val bundled = runCatching { OfflineDataRepository.loadBundledNcert(context) }.getOrDefault(emptyList())
                if (bundled.isNotEmpty()) {
                    cache.put("all", bundled)
                    return@withContext ApiResult(bundled, fromCache = true, sourceLabel = "Offline Catalog")
                }
            }
        }

        val reqBuilder = Request.Builder()
            .url(PORTAL_URL)
            .header("User-Agent", UA)
            .header("Accept", "text/html,application/xhtml+xml")
        val req = HttpPool.applyCachePolicy(reqBuilder, forceRefresh, preferCache = allowStaleOffline).build()
        val html = try {
            HttpPool.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("NCERT HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }
        } catch (e: Exception) {
            DiskJsonCache.getInstance()?.get(DISK_KEY, TTL_MS, allowStale = true)?.let { hit ->
                val list = runCatching { OfflineDataRepository.parseNcertCatalogJson(hit.payload) }.getOrDefault(emptyList())
                if (list.isNotEmpty()) return@withContext ApiResult(list, fromCache = true, sourceLabel = "Cache")
            }
            if (context != null) {
                val bundled = runCatching { OfflineDataRepository.loadBundledNcert(context) }.getOrDefault(emptyList())
                if (bundled.isNotEmpty()) return@withContext ApiResult(bundled, fromCache = true, sourceLabel = "Offline Catalog")
            }
            throw e
        }
        val parsed = parseCatalog(html)
        if (parsed.isNotEmpty()) {
            cache.put("all", parsed)
            DiskJsonCache.getInstance()?.put(DISK_KEY, serializeBooks(parsed))
            ApiResult(parsed, fromCache = false, sourceLabel = "NCERT Live")
        } else if (context != null) {
            val bundled = runCatching { OfflineDataRepository.loadBundledNcert(context) }.getOrDefault(emptyList())
            ApiResult(bundled, fromCache = true, sourceLabel = "Offline Catalog")
        } else {
            ApiResult(emptyList(), fromCache = false, sourceLabel = "NCERT Live")
        }
    }

    suspend fun fetchCatalog(forceRefresh: Boolean = false): List<NcertBookItem> =
        fetchCatalogDetailed(forceRefresh = forceRefresh).data
}

// ---------------- 7. All-India Native eCourts CNR Lookup (Exact Headers + Auto-Reset Retry) ----------------

data class EcourtsResult(
    val pairs: List<Pair<String, String>>,
    val fullText: String,
    val notFound: Boolean = false
)

data class EcourtsSearchOutcome(
    val result: EcourtsResult? = null,
    val errorMessage: String? = null,
    val nextCaptcha: ByteArray? = null,
    val sessionWasReset: Boolean = false
)

object EcourtsNativeApi {
    private const val BASE_URL = "https://services.ecourts.gov.in/ecourtindia_v6/"
    private const val ORIGIN = "https://services.ecourts.gov.in"
    private const val FALLBACK_DELIMETER = "hd4rfsf4"
    private const val FALLBACK_COMPANION_HEADER = "P7df4rf"
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    private val numericEntityRe = Regex("&#(\\d+);")
    private val hexEntityRe = Regex("&#[xX]([0-9a-fA-F]+);")

    data class AjaxSecurityHeaders(
        val delimeter: String,
        val companionHeader: String
    )

    internal fun extractComponentsJsPath(homeHtml: String): String? =
        Regex("""src\s*=\s*['"]([^'"]*components\.js(?:\?[^'"]*)?)['"]""", RegexOption.IGNORE_CASE)
            .find(homeHtml)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * eCourts rotates both `var delimeter="..."` and the companion header name
     * (e.g. `P7df4rf` -> `Zuhf793gtf` -> `R24r7fcfg`) inside `components.js?v=...`.
     * Extracting them dynamically prevents "Invalid Request" after every rotation.
     */
    internal fun extractAjaxSecurityHeaders(componentsJs: String): AjaxSecurityHeaders? {
        val delim = Regex("""var\s+delimeter\s*=\s*['"]([^'"]+)['"]""")
            .find(componentsJs)?.groupValues?.get(1)?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        val companion = Regex("""['"]delimeter['"]\s*:\s*delimeter\s*,\s*['"]([A-Za-z0-9_-]+)['"]\s*:\s*delimeter""")
            .find(componentsJs)?.groupValues?.get(1)?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: Regex("""headers\s*:\s*\{[^}]*['"]([A-Za-z0-9_-]+)['"]\s*:\s*delimeter""")
                .findAll(componentsJs)
                .map { it.groupValues[1].trim() }
                .firstOrNull { !it.equals("delimeter", ignoreCase = true) }
            ?: return null
        return AjaxSecurityHeaders(delimeter = delim, companionHeader = companion)
    }

    fun normalizeCnr(input: String): String =
        input.uppercase().replace(Regex("[^A-Z0-9]"), "")

    fun isValidCnr(input: String): Boolean =
        normalizeCnr(input).matches(Regex("^[A-Z0-9]{16}$"))

    fun validateCnr(rawCnr: String): String {
        val cnr = normalizeCnr(rawCnr)
        require(cnr.length == 16 && cnr.matches(Regex("^[A-Z0-9]{16}$"))) {
            "Enter a valid 16-character CNR number"
        }
        return cnr
    }

    fun isInvalidRequestMessage(msg: String?): Boolean {
        if (msg.isNullOrBlank()) return false
        return msg.contains("invalid request", ignoreCase = true) ||
            msg.contains("session expired", ignoreCase = true)
    }

    fun decodeEntities(s: String): String {
        val named = s
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&ndash;", "–")
            .replace("&mdash;", "—")
            .replace("&lsquo;", "‘")
            .replace("&rsquo;", "’")
            .replace("&ldquo;", "“")
            .replace("&rdquo;", "”")
        val afterHex = hexEntityRe.replace(named) { m ->
            val cp = m.groupValues[1].toIntOrNull(16)
            codePointToString(cp) ?: m.value
        }
        val afterDec = numericEntityRe.replace(afterHex) { m ->
            val cp = m.groupValues[1].toIntOrNull(10)
            codePointToString(cp) ?: m.value
        }
        return afterDec.replace("&amp;", "&").replace('\u00A0', ' ')
    }

    private fun codePointToString(cp: Int?): String? {
        if (cp == null || cp < 0 || cp > Character.MAX_CODE_POINT) return null
        if (cp in 0xD800..0xDFFF) return null
        return String(Character.toChars(cp))
    }

    internal fun stripHtml(raw: String): String =
        decodeEntities(
            raw.replace(Regex("(?is)<(script|style)\\b.*?</\\1>"), " ")
                .replace(Regex("<[^>]+>"), " ")
        ).replace(Regex("\\s+"), " ").trim()

    internal fun extractAppToken(html: String): String =
        Regex("""id\s*=\s*['"]app_token['"][^>]*value\s*=\s*['"]([^'"]*)['"]""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1)?.trim().orEmpty()

    internal fun extractCaptchaPath(fragment: String): String? =
        Regex("""securimage_show\.php\?[A-Za-z0-9_=-]+""")
            .find(fragment)?.value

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

    /** Parses an eCourts AJAX search JSON payload, preserving fresh captcha even on errors. */
    fun parseSearchJsonOutcome(rawJson: String): Pair<EcourtsSearchOutcome, String?> {
        val json = try {
            JSONObject(rawJson.trim())
        } catch (_: JSONException) {
            return EcourtsSearchOutcome(errorMessage = "Malformed response from eCourts") to null
        }
        val divCaptcha = json.optString("div_captcha").trim().takeIf { it.isNotEmpty() }
        val err = json.optString("errormsg").trim()
        if (err.isNotEmpty()) {
            return EcourtsSearchOutcome(errorMessage = stripHtml(err)) to divCaptcha
        }
        val html = json.optString("casetype_list").ifBlank { json.optString("historytable") }
        return EcourtsSearchOutcome(result = parseCaseHtml(html)) to divCaptcha
    }

    /** Minimal transport seam so JUnit tests verify Invalid Request auto-reset & token/header rotation. */
    internal interface Transport {
        fun getHomeHtml(): String
        fun getComponentsJs(path: String): String = ""
        fun setAjaxSecurityHeaders(headers: AjaxSecurityHeaders) {}
        fun postAjax(path: String, fields: Map<String, String>, appToken: String): String
        fun downloadCaptcha(pathOrFragment: String): ByteArray
        fun clearCookies()
    }

    internal class OkHttpTransport : Transport {
        private val cookies = ConcurrentHashMap<String, Cookie>()
        @Volatile
        private var ajaxHeaders = AjaxSecurityHeaders(FALLBACK_DELIMETER, FALLBACK_COMPANION_HEADER)

        private val client = HttpPool.client.newBuilder()
            .cache(null)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .cookieJar(object : CookieJar {
                override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                    val now = System.currentTimeMillis()
                    for (c in cookies) {
                        val key = "${c.domain}|${c.path}|${c.name}"
                        if (c.expiresAt < now) this@OkHttpTransport.cookies.remove(key)
                        else this@OkHttpTransport.cookies[key] = c
                    }
                }

                override fun loadForRequest(url: HttpUrl): List<Cookie> {
                    val now = System.currentTimeMillis()
                    val result = ArrayList<Cookie>()
                    val it = this@OkHttpTransport.cookies.entries.iterator()
                    while (it.hasNext()) {
                        val c = it.next().value
                        if (c.expiresAt < now) it.remove()
                        else if (c.matches(url)) result.add(c)
                    }
                    return result
                }
            })
            .build()

        override fun getHomeHtml(): String {
            val req = Request.Builder()
                .url("$BASE_URL?p=home/index")
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("User-Agent", UA)
                .header("Accept", "text/html,application/xhtml+xml")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("eCourts HTTP ${resp.code}")
                return resp.body?.string().orEmpty()
            }
        }

        override fun getComponentsJs(path: String): String {
            val url = when {
                path.startsWith("https://", ignoreCase = true) -> path
                path.startsWith("http://", ignoreCase = true) -> path.replaceFirst("http://", "https://")
                path.startsWith("/") -> "$ORIGIN$path"
                else -> "$BASE_URL${path.trimStart('/')}"
            }
            val req = Request.Builder()
                .url(url)
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("User-Agent", UA)
                .header("Referer", BASE_URL)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return ""
                return resp.body?.string().orEmpty()
            }
        }

        override fun setAjaxSecurityHeaders(headers: AjaxSecurityHeaders) {
            ajaxHeaders = headers
        }

        override fun postAjax(path: String, fields: Map<String, String>, appToken: String): String {
            val hdr = ajaxHeaders
            val body = FormBody.Builder().apply {
                fields.forEach { (k, v) -> add(k, v) }
                add("ajax_req", "true")
                add("app_token", appToken)
            }.build()
            val req = Request.Builder()
                .url("$BASE_URL?p=$path")
                .cacheControl(CacheControl.FORCE_NETWORK)
                .post(body)
                .header("User-Agent", UA)
                .header("Accept", "application/json, text/javascript, */*; q=0.01")
                .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Origin", ORIGIN)
                .header("Referer", BASE_URL)
                .header("delimeter", hdr.delimeter)
                .header(hdr.companionHeader, hdr.delimeter)
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("eCourts HTTP ${resp.code}")
                return raw
            }
        }

        override fun downloadCaptcha(pathOrFragment: String): ByteArray {
            val match = extractCaptchaPath(pathOrFragment)
                ?: "securimage_show.php?${System.currentTimeMillis()}"
            val req = Request.Builder()
                .url("${BASE_URL}vendor/securimage/$match")
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("User-Agent", UA)
                .header("Accept", "image/png,image/webp,image/*,*/*;q=0.8")
                .header("Referer", BASE_URL)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("Captcha HTTP ${resp.code}")
                val bytes = resp.body?.bytes() ?: ByteArray(0)
                if (bytes.size < 16) throw IllegalStateException("Empty captcha image received")
                return bytes
            }
        }

        override fun clearCookies() {
            cookies.clear()
        }
    }

    class Session internal constructor(private val transport: Transport = OkHttpTransport()) {
        constructor() : this(OkHttpTransport())

        @Volatile
        var appToken: String = ""
            internal set

        @Volatile
        var ajaxHeaders: AjaxSecurityHeaders? = null
            internal set

        private fun rotateTokenFromRaw(raw: String) {
            runCatching {
                val next = JSONObject(raw.trim()).optString("app_token").trim()
                if (next.isNotEmpty()) appToken = next
            }
        }

        private fun refreshAjaxHeaders(homeHtml: String) {
            val jsPath = extractComponentsJsPath(homeHtml) ?: return
            val jsBody = runCatching { transport.getComponentsJs(jsPath) }.getOrNull().orEmpty()
            if (jsBody.isBlank()) return
            extractAjaxSecurityHeaders(jsBody)?.let { hdr ->
                ajaxHeaders = hdr
                transport.setAjaxSecurityHeaders(hdr)
            }
        }

        private fun seedAndFetchCaptcha(): ByteArray {
            transport.clearCookies()
            appToken = ""
            val html = transport.getHomeHtml()
            appToken = extractAppToken(html)
            if (appToken.isEmpty()) {
                throw IllegalStateException("Could not get eCourts session token")
            }
            refreshAjaxHeaders(html)
            // Prefer AJAX getCaptcha for fresh token rotation; if it fails with "Invalid Request",
            // fall back to the captcha URL already embedded on home/index!
            val embeddedCap = extractCaptchaPath(html)
            val raw = runCatching {
                transport.postAjax("casestatus/getCaptcha", emptyMap(), appToken)
            }.getOrNull()
            if (raw != null) {
                rotateTokenFromRaw(raw)
                val json = runCatching { JSONObject(raw.trim()) }.getOrNull()
                val err = json?.optString("errormsg").orEmpty().trim()
                val div = json?.optString("div_captcha").orEmpty()
                if (err.isEmpty() && div.isNotBlank()) {
                    return transport.downloadCaptcha(div)
                }
                if (err.isNotEmpty() && !isInvalidRequestMessage(err)) {
                    throw IllegalStateException(stripHtml(err))
                }
            }
            if (!embeddedCap.isNullOrBlank()) {
                return transport.downloadCaptcha(embeddedCap)
            }
            val errMsg = raw?.let { runCatching { stripHtml(JSONObject(it).optString("errormsg")) }.getOrNull() }
                ?.takeIf { it.isNotBlank() }
                ?: "eCourts captcha unavailable"
            throw IllegalStateException(errMsg)
        }

        fun reset() {
            transport.clearCookies()
            appToken = ""
            ajaxHeaders = null
        }

        suspend fun loadCaptcha(): ByteArray = withContext(Dispatchers.IO) {
            try {
                seedAndFetchCaptcha()
            } catch (e: Exception) {
                if (isInvalidRequestMessage(e.message)) {
                    seedAndFetchCaptcha()
                } else {
                    throw e
                }
            }
        }

        suspend fun searchByCnr(rawCnr: String, captcha: String): EcourtsSearchOutcome =
            withContext(Dispatchers.IO) {
                val cnr = validateCnr(rawCnr)
                val cleanCaptcha = captcha.trim()
                require(cleanCaptcha.isNotEmpty()) { "Enter captcha code" }

                val raw = transport.postAjax(
                    "cnr_status/searchByCNR/",
                    mapOf("cino" to cnr, "fcaptcha_code" to cleanCaptcha),
                    appToken
                )
                rotateTokenFromRaw(raw)
                val (outcome, divCaptcha) = parseSearchJsonOutcome(raw)

                // If eCourts replies "Invalid Request", auto-reset session ONCE and re-seed fresh headers + captcha
                if (isInvalidRequestMessage(outcome.errorMessage)) {
                    val freshCaptcha = runCatching { seedAndFetchCaptcha() }.getOrNull()
                    return@withContext EcourtsSearchOutcome(
                        result = null,
                        errorMessage = "Session expired (Invalid Request). Session & security headers refreshed — enter the new captcha and retry.",
                        nextCaptcha = freshCaptcha,
                        sessionWasReset = true
                    )
                }

                val nextCap = if (!divCaptcha.isNullOrBlank()) {
                    runCatching { transport.downloadCaptcha(divCaptcha) }.getOrNull()
                } else null

                if (outcome.result != null && !outcome.result.notFound && outcome.result.fullText.isNotBlank()) {
                    DiskJsonCache.getInstance()?.put("ecourts_cnr:$cnr", raw)
                }
                outcome.copy(nextCaptcha = nextCap)
            }
    }
}
