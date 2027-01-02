package com.bharatinfohub.app.data

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Odisha — Bhulekh native land records (Schedule I Form No. 39-A / RoR).
 *
 * Official portal: https://bhulekh.ori.nic.in/RoRView.aspx
 * Verified live (Jan 2027): No CAPTCHA, no login required!
 *
 * Confirmed ASP.NET WebForms flow:
 *   1. GET / -> establishes `ASP.NET_SessionId` and redirects to `RoRView.aspx` (30 districts)
 *   2. PostBack `ctl00$ContentPlaceHolder1$ddlDistrict` -> populates `ddlTahsil`
 *   3. PostBack `ctl00$ContentPlaceHolder1$ddlTahsil` -> populates `ddlVillage`
 *   4. PostBack `ctl00$ContentPlaceHolder1$ddlVillage` -> populates `ddlRI` + `ddlBindData` (Khatiyan list)
 *   5. Optional PostBack `ctl00$ContentPlaceHolder1$rbtnRORSearchtype` ("Khatiyan" | "Plot" | "Tenant")
 *      -> refreshes `ddlBindData`
 *   6. Submit `ctl00$ContentPlaceHolder1$btnRORFront`="View RoR" -> returns `SRoRFront_Uni.aspx` HTML
 */
data class OdishaOption(val value: String, val label: String)

enum class OdishaSearchMode(val radioValue: String, val radioTarget: String) {
    KHATIYAN("Khatiyan", "ctl00\$ContentPlaceHolder1\$rbtnRORSearchtype\$0"),
    PLOT("Plot", "ctl00\$ContentPlaceHolder1\$rbtnRORSearchtype\$1"),
    TENANT("Tenant", "ctl00\$ContentPlaceHolder1\$rbtnRORSearchtype\$2")
}

data class OdishaRorResult(
    val district: String,
    val tehsil: String,
    val village: String,
    val riCircle: String,
    val searchMode: OdishaSearchMode,
    val selectedRecord: String,
    val rawText: String,
    val sourceUrl: String = OdishaBhulekhApi.ROR_VIEW_URL
)

class OdishaApiException(message: String, cause: Throwable? = null) :
    IOException(message, cause)

object OdishaBhulekhApi {
    const val HOME_URL = "https://bhulekh.ori.nic.in/"
    const val ROR_VIEW_URL = "https://bhulekh.ori.nic.in/RoRView.aspx"

    private const val DDL_DIST = "ctl00\$ContentPlaceHolder1\$ddlDistrict"
    private const val DDL_TAHSIL = "ctl00\$ContentPlaceHolder1\$ddlTahsil"
    private const val DDL_VILLAGE = "ctl00\$ContentPlaceHolder1\$ddlVillage"
    private const val DDL_RI = "ctl00\$ContentPlaceHolder1\$ddlRI"
    private const val DDL_DATA = "ctl00\$ContentPlaceHolder1\$ddlBindData"
    private const val RBTN_TYPE = "ctl00\$ContentPlaceHolder1\$rbtnRORSearchtype"
    private const val BTN_VIEW_ROR = "ctl00\$ContentPlaceHolder1\$btnRORFront"

    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val cookieStore = ConcurrentHashMap<String, ConcurrentHashMap<String, Cookie>>()

    // Retain latest WebForms state for the active session
    @Volatile private var lastHiddenFields: Map<String, String> = emptyMap()
    @Volatile private var lastActionUrl: String = ROR_VIEW_URL

    private val client: OkHttpClient by lazy {
        HttpPool.client.newBuilder()
            .cache(null)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .cookieJar(object : CookieJar {
                override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                    val hostMap = cookieStore.getOrPut(url.host) { ConcurrentHashMap() }
                    cookies.forEach { hostMap[it.name] = it }
                }

                override fun loadForRequest(url: HttpUrl): List<Cookie> {
                    val now = System.currentTimeMillis()
                    return cookieStore[url.host]?.values?.filter { it.expiresAt >= now }.orEmpty()
                }
            })
            .build()
    }

    fun resetSession() {
        cookieStore.clear()
        lastHiddenFields = emptyMap()
        lastActionUrl = ROR_VIEW_URL
    }

    fun decodeHtmlEntities(raw: String): String = raw
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace(Regex("&#(\\d+);")) { m ->
            m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
        }

    fun stripHtml(raw: String): String = decodeHtmlEntities(
        raw
            .replace(Regex("(?is)<script.*?</script>"), " ")
            .replace(Regex("(?is)<style.*?</style>"), " ")
            .replace(Regex("(?is)<br\\s*/?>"), "\n")
            .replace(Regex("(?is)</(tr|p|div|li|h[1-6])>"), "\n")
            .replace(Regex("(?is)</(td|th)>"), " ")
            .replace(Regex("<[^>]+>"), " ")
    )
        .lines()
        .map { it.replace(Regex("\\s+"), " ").trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")

    /** Extract ASP.NET hidden input fields regardless of attribute order. */
    fun extractHiddenFields(html: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val inputRe = Regex("""<input[^>]*>""", RegexOption.IGNORE_CASE)
        val typeRe = Regex("""type\s*=\s*["']hidden["']""", RegexOption.IGNORE_CASE)
        val nameRe = Regex("""name\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val valRe = Regex("""value\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
        inputRe.findAll(html).forEach { m ->
            val tag = m.value
            if (!typeRe.containsMatchIn(tag)) return@forEach
            val name = nameRe.find(tag)?.groupValues?.get(1) ?: return@forEach
            val value = valRe.find(tag)?.groupValues?.get(1)?.let { decodeHtmlEntities(it) }.orEmpty()
            out[name] = value
        }
        return out
    }

    /** Extract `<option>` entries for a named `<select>`. */
    fun parseSelectOptions(html: String, selectName: String): List<OdishaOption> {
        val selRe = Regex(
            """<select[^>]*name\s*=\s*["']${Regex.escape(selectName)}["'][^>]*>(.*?)</select>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val block = selRe.find(html)?.groupValues?.get(1) ?: return emptyList()
        val optRe = Regex(
            """<option[^>]*value\s*=\s*["']([^"']*)["'][^>]*>(.*?)</option>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        return optRe.findAll(block).map { m ->
            val rawVal = decodeHtmlEntities(m.groupValues[1])
            val label = stripHtml(m.groupValues[2]).replace("\n", " ").trim()
            OdishaOption(rawVal, label)
        }.filter { opt ->
            val v = opt.value.trim()
            val l = opt.label.lowercase()
            v.isNotEmpty() && !v.startsWith("Select", true) && !l.startsWith("select ")
        }.toList()
    }

    private suspend fun postBack(eventTarget: String, extra: Map<String, String>): Pair<String, String> =
        withContext(Dispatchers.IO) {
            val fields = LinkedHashMap(lastHiddenFields)
            fields["__EVENTTARGET"] = eventTarget
            fields["__EVENTARGUMENT"] = ""
            extra.forEach { (k, v) -> fields[k] = v }

            val body = FormBody.Builder().apply {
                fields.forEach { (k, v) -> add(k, v) }
            }.build()
            val req = Request.Builder()
                .url(lastActionUrl)
                .header("User-Agent", UA)
                .header("Referer", lastActionUrl)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw OdishaApiException("Odisha Bhulekh HTTP ${resp.code}")
                val finalUrl = resp.request.url.toString()
                val html = resp.body?.string() ?: throw OdishaApiException("Odisha Bhulekh empty response")
                if (finalUrl.contains("BhulekhError", ignoreCase = true)) {
                    throw OdishaApiException("Odisha Bhulekh session expired. Please refresh districts.")
                }
                val hidden = extractHiddenFields(html)
                if (hidden.containsKey("__VIEWSTATE")) {
                    lastHiddenFields = hidden
                    if (finalUrl.contains("RoRView.aspx", ignoreCase = true)) {
                        lastActionUrl = finalUrl
                    }
                }
                finalUrl to html
            }
        }

    /** Step 1: Hit landing page to establish session cookie and load 30 districts. */
    suspend fun fetchDistricts(): List<OdishaOption> = withContext(Dispatchers.IO) {
        resetSession()
        val req = Request.Builder()
            .url(HOME_URL)
            .header("User-Agent", UA)
            .get()
            .build()
        val (finalUrl, html) = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw OdishaApiException("Odisha Bhulekh HTTP ${resp.code}")
            resp.request.url.toString() to (resp.body?.string() ?: throw OdishaApiException("Empty response"))
        }
        if (finalUrl.contains("BhulekhError", ignoreCase = true)) {
            throw OdishaApiException("Odisha Bhulekh returned error page. Please retry.")
        }
        lastHiddenFields = extractHiddenFields(html)
        lastActionUrl = if (finalUrl.contains("RoRView.aspx", ignoreCase = true)) finalUrl else ROR_VIEW_URL
        val dists = parseSelectOptions(html, DDL_DIST)
        if (dists.isEmpty()) throw OdishaApiException("Odisha district list unavailable — portal may be busy.")
        dists
    }

    /** Step 2: Load tahasils for selected district. */
    suspend fun fetchTahasils(distCode: String): List<OdishaOption> {
        val (_, html) = postBack(DDL_DIST, mapOf(DDL_DIST to distCode))
        return parseSelectOptions(html, DDL_TAHSIL)
    }

    /** Step 3: Load villages for selected tahasil. */
    suspend fun fetchVillages(distCode: String, tahasilCode: String): List<OdishaOption> {
        val (_, html) = postBack(DDL_TAHSIL, mapOf(DDL_DIST to distCode, DDL_TAHSIL to tahasilCode))
        return parseSelectOptions(html, DDL_VILLAGE)
    }

    data class OdishaVillageData(
        val riCircles: List<OdishaOption>,
        val records: List<OdishaOption>
    )

    /** Step 4: Load RI circle + Khatiyan/Plot/Tenant list for selected village. */
    suspend fun fetchVillageRecords(
        distCode: String,
        tahasilCode: String,
        villageCode: String
    ): OdishaVillageData {
        val (_, html) = postBack(
            DDL_VILLAGE,
            mapOf(DDL_DIST to distCode, DDL_TAHSIL to tahasilCode, DDL_VILLAGE to villageCode)
        )
        return OdishaVillageData(
            riCircles = parseSelectOptions(html, DDL_RI),
            records = parseSelectOptions(html, DDL_DATA)
        )
    }

    /** Step 5: Switch search type (Khatiyan / Plot / Tenant) and reload `ddlBindData`. */
    suspend fun switchSearchMode(
        distCode: String,
        tahasilCode: String,
        villageCode: String,
        riCode: String,
        mode: OdishaSearchMode
    ): List<OdishaOption> {
        val (_, html) = postBack(
            mode.radioTarget,
            mapOf(
                DDL_DIST to distCode,
                DDL_TAHSIL to tahasilCode,
                DDL_VILLAGE to villageCode,
                DDL_RI to riCode,
                RBTN_TYPE to mode.radioValue
            )
        )
        return parseSelectOptions(html, DDL_DATA)
    }

    /** Step 6: Fetch RoR (Form 39-A) HTML and extract clean readable Odia/English text. */
    suspend fun viewRor(
        district: OdishaOption,
        tehsil: OdishaOption,
        village: OdishaOption,
        riCircle: OdishaOption?,
        mode: OdishaSearchMode,
        record: OdishaOption
    ): OdishaRorResult {
        val (finalUrl, html) = postBack(
            "",
            mapOf(
                DDL_DIST to district.value,
                DDL_TAHSIL to tehsil.value,
                DDL_VILLAGE to village.value,
                DDL_RI to (riCircle?.value.orEmpty()),
                RBTN_TYPE to mode.radioValue,
                DDL_DATA to record.value,
                BTN_VIEW_ROR to "View RoR"
            )
        )
        val text = stripHtml(html)
        if (text.length < 40) {
            throw OdishaApiException("Odisha RoR record not found or portal returned empty response.")
        }
        return OdishaRorResult(
            district = district.label,
            tehsil = tehsil.label,
            village = village.label,
            riCircle = riCircle?.label.orEmpty(),
            searchMode = mode,
            selectedRecord = record.label,
            rawText = text,
            sourceUrl = finalUrl.ifBlank { ROR_VIEW_URL }
        )
    }
}
