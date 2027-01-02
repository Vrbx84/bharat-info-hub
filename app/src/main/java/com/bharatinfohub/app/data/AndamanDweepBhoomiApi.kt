package com.bharatinfohub.app.data

import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

/**
 * Andaman & Nicobar — Dweep Bhoomi native land records (Form-F / ROR).
 *
 * Official portal: https://dweepbhoomi.andamannicobar.gov.in/RORView.php
 * Verified live (Jan 2027): No CAPTCHA, no login required for View ROR (Form-F).
 *
 * Confirmed cascading AJAX flow (`ajax_report_v_csc.php`, requires X-Requested-With + Origin):
 *   Survey Mode: District -> Tehsil -> Village -> Survey No -> Subdivision -> Computer No
 *     -> GET form_f_v.php?dist=..&tehsil=..&village=..&survey_no=..&subdiv_no=..&comp_no=..
 *   Holding Mode: District -> Tehsil -> Village -> Holding No
 *     -> GET form_f_v.php?dist=..&tehsil=..&village=..&hollno=..
 */
data class AndamanOption(val value: String, val label: String)

enum class AndamanSearchMode { SURVEY, HOLDING }

data class AndamanHoldingRow(
    val holdingNo: String,
    val tenant: String,
    val natureOfRight: String,
    val surveyPlotNo: String,
    val areaHectare: String,
    val landRevenue: String,
    val soilClass: String,
    val natureOfUse: String,
    val otherRights: String,
    val detailsOfChange: String,
    val remarks: String
)

data class AndamanRorResult(
    val district: String,
    val tehsil: String,
    val village: String,
    val pcNo: String = "",
    val riCircleNo: String = "",
    val surveyOrHolding: String,
    val rows: List<AndamanHoldingRow> = emptyList(),
    val totalHoldings: String = "",
    val totalArea: String = "",
    val totalRevenue: String = "",
    val rawText: String,
    val sourceUrl: String = AndamanDweepBhoomiApi.ROR_PAGE
)

class AndamanApiException(message: String, cause: Throwable? = null) :
    IOException(message, cause)

object AndamanDweepBhoomiApi {
    const val BASE = "https://dweepbhoomi.andamannicobar.gov.in"
    const val ROR_PAGE = "$BASE/RORView.php"
    const val FORM_F_PAGE = "$BASE/form_f_v.php"
    private const val CASCADE_URL = "$BASE/ajax_report_v_csc.php"

    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val cookieStore = ConcurrentHashMap<String, ConcurrentHashMap<String, Cookie>>()

    private val client: OkHttpClient by lazy {
        HttpPool.client.newBuilder()
            .cache(null)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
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

    /** Verified A&N districts (fallback if initial page omits them, matches RORView.php). */
    val defaultDistricts: List<AndamanOption> = listOf(
        AndamanOption("01", "South Andaman"),
        AndamanOption("03", "North & Middle Andaman"),
        AndamanOption("02", "Nicobar")
    )

    private fun baseRequest(url: String, isAjax: Boolean = false): Request.Builder =
        Request.Builder().url(url)
            .header("User-Agent", UA)
            .header("Referer", ROR_PAGE)
            .header("Origin", BASE)
            .apply {
                if (isAjax) header("X-Requested-With", "XMLHttpRequest")
            }

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        client.newCall(baseRequest(url).get().build()).execute().use { resp ->
            if (!resp.isSuccessful) throw AndamanApiException("Dweep Bhoomi HTTP ${resp.code}")
            resp.body?.string() ?: throw AndamanApiException("Dweep Bhoomi empty response")
        }
    }

    private suspend fun postAjax(fields: Map<String, String>): String = withContext(Dispatchers.IO) {
        val body = FormBody.Builder().apply {
            fields.forEach { (k, v) -> add(k, v) }
        }.build()
        client.newCall(baseRequest(CASCADE_URL, isAjax = true).post(body).build()).execute().use { resp ->
            if (!resp.isSuccessful) throw AndamanApiException("Dweep Bhoomi HTTP ${resp.code}")
            resp.body?.string() ?: throw AndamanApiException("Dweep Bhoomi empty response")
        }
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

    /** Parse <option value="..">label</option> lists from HTML or AJAX fragments. */
    fun parseOptions(html: String, disallowZero: Boolean = true): List<AndamanOption> {
        val re = Regex(
            """<option[^>]*value\s*=\s*["']([^"']*)["'][^>]*>(.*?)</option>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val seen = LinkedHashSet<String>()
        val out = mutableListOf<AndamanOption>()
        re.findAll(html).forEach { m ->
            val v = decodeHtmlEntities(m.groupValues[1]).trim()
            val l = stripHtml(m.groupValues[2]).replace("\n", " ").trim()
            val lower = l.lowercase()
            if (v.isEmpty()) return@forEach
            if (disallowZero && v == "0") return@forEach
            if (lower.startsWith("select") || lower.startsWith("choose") || lower.startsWith("---select")) return@forEach
            if (seen.add("$v|$l")) {
                out.add(AndamanOption(v, l))
            }
        }
        return out
    }

    /** Extract options specifically from `<select id="dist">...</select>` to avoid duplicate selects. */
    fun parseSelectOptions(html: String, selectIdOrName: String): List<AndamanOption> {
        val re = Regex(
            """<select[^>]*(?:id|name)\s*=\s*["']${Regex.escape(selectIdOrName)}["'][^>]*>(.*?)</select>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val m = re.find(html) ?: return emptyList()
        return parseOptions(m.groupValues[1])
    }

    private fun extractMetaValue(html: String, label: String): String {
        val re = Regex(
            """${Regex.escape(label)}\s*:\s*<b>\s*(.*?)\s*</b>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        return re.find(html)?.groupValues?.get(1)?.let { stripHtml(it).replace("\n", " ").trim() }.orEmpty()
    }

    /** Parse `form_f_v.php` HTML into structured Form-F metadata + holding rows. */
    fun parseFormFHtml(
        html: String,
        fallbackDistrict: String,
        fallbackTehsil: String,
        fallbackVillage: String,
        surveyOrHolding: String,
        sourceUrl: String
    ): AndamanRorResult {
        val district = extractMetaValue(html, "District").ifBlank { fallbackDistrict }
        val tehsil = extractMetaValue(html, "Tehsil").ifBlank { fallbackTehsil }
        val village = extractMetaValue(html, "Village").ifBlank { fallbackVillage }
        val pcNo = extractMetaValue(html, "P.C.No")
        val riCircle = extractMetaValue(html, "R.I.Circle No")

        val rows = mutableListOf<AndamanHoldingRow>()
        val mainTableMatch = Regex(
            """<table[^>]*class\s*=\s*["'][^"']*formf-main-table[^"']*["'][^>]*>.*?<tbody[^>]*>(.*?)</tbody>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(html)

        if (mainTableMatch != null) {
            val trRe = Regex("""<tr([^>]*)>(.*?)</tr>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            val tdRe = Regex("""<td[^>]*>(.*?)</td>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            trRe.findAll(mainTableMatch.groupValues[1]).forEach { trMatch ->
                val attrs = trMatch.groupValues[1]
                val body = trMatch.groupValues[2]
                val cells = tdRe.findAll(body).map { cell ->
                    stripHtml(cell.groupValues[1]).replace("\n", " ").trim()
                }.toList()

                if (attrs.contains("formf-remarks-row", ignoreCase = true)) {
                    val remarkText = cells.lastOrNull { it.isNotBlank() && !it.equals("Remarks:", true) }.orEmpty()
                    if (remarkText.isNotBlank() && rows.isNotEmpty()) {
                        val last = rows.removeAt(rows.lastIndex)
                        val merged = listOf(last.remarks, remarkText).filter { it.isNotBlank() }.joinToString(" | ")
                        rows.add(last.copy(remarks = merged))
                    }
                } else if (cells.size >= 6) {
                    val holdingNo = cells.getOrNull(0).orEmpty()
                    val tenant = cells.getOrNull(1).orEmpty()
                    val survey = cells.getOrNull(3).orEmpty()
                    if (holdingNo.isNotBlank() || tenant.isNotBlank() || survey.isNotBlank()) {
                        rows.add(
                            AndamanHoldingRow(
                                holdingNo = holdingNo,
                                tenant = tenant,
                                natureOfRight = cells.getOrNull(2).orEmpty(),
                                surveyPlotNo = survey,
                                areaHectare = cells.getOrNull(4).orEmpty(),
                                landRevenue = cells.getOrNull(5).orEmpty(),
                                soilClass = cells.getOrNull(6).orEmpty(),
                                natureOfUse = cells.getOrNull(7).orEmpty(),
                                otherRights = cells.getOrNull(8).orEmpty(),
                                detailsOfChange = cells.getOrNull(9).orEmpty(),
                                remarks = cells.getOrNull(10).orEmpty()
                            )
                        )
                    }
                }
            }
        }

        var totalHoldings = ""
        var totalArea = ""
        var totalRevenue = ""
        Regex(
            """<tr[^>]*class\s*=\s*["'][^"']*formf-total-row[^"']*["'][^>]*>(.*?)</tr>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(html)?.let { totalMatch ->
            val vals = Regex("""<td[^>]*>(.*?)</td>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .findAll(totalMatch.groupValues[1])
                .map { stripHtml(it.groupValues[1]).replace("\n", " ").trim() }
                .filter { it.isNotBlank() && !it.equals("Total:", true) }
                .toList()
            totalHoldings = vals.getOrNull(0).orEmpty()
            totalArea = vals.getOrNull(1).orEmpty()
            totalRevenue = vals.getOrNull(2).orEmpty()
        }

        val cleanRaw = stripHtml(
            mainTableMatch?.groupValues?.get(1) ?: html
        )

        return AndamanRorResult(
            district = district,
            tehsil = tehsil,
            village = village,
            pcNo = pcNo,
            riCircleNo = riCircle,
            surveyOrHolding = surveyOrHolding,
            rows = rows,
            totalHoldings = totalHoldings,
            totalArea = totalArea,
            totalRevenue = totalRevenue,
            rawText = cleanRaw,
            sourceUrl = sourceUrl
        )
    }

    /** Step 1: districts from the ROR page (sets session cookies; falls back to known 3 districts). */
    suspend fun fetchDistricts(): List<AndamanOption> {
        val html = get(ROR_PAGE)
        val options = parseSelectOptions(html, "dist")
        return if (options.isNotEmpty()) options else defaultDistricts
    }

    suspend fun fetchTehsils(distCode: String): List<AndamanOption> =
        parseOptions(postAjax(mapOf("p_type" to "T", "dist_code" to distCode)))

    suspend fun fetchVillages(tehsilCode: String): List<AndamanOption> =
        parseOptions(postAjax(mapOf("p_type" to "V", "tehsil_code" to tehsilCode)))

    suspend fun fetchSurveyNumbers(
        distCode: String,
        tehsilCode: String,
        villCode: String
    ): List<AndamanOption> =
        parseOptions(
            postAjax(
                mapOf(
                    "p_type" to "S",
                    "dist_code" to distCode,
                    "tehsil_code" to tehsilCode,
                    "vill_code" to villCode
                )
            ),
            disallowZero = false
        )

    suspend fun fetchSubdivisions(
        distCode: String,
        tehsilCode: String,
        villCode: String,
        surveyNo: String
    ): List<AndamanOption> =
        parseOptions(
            postAjax(
                mapOf(
                    "p_type" to "SD",
                    "survey_no" to surveyNo,
                    "dist_code" to distCode,
                    "tehsil_code" to tehsilCode,
                    "vill_code" to villCode
                )
            ),
            disallowZero = false
        )

    suspend fun fetchComputerNumbers(
        distCode: String,
        tehsilCode: String,
        villCode: String,
        surveyNo: String,
        subdivNo: String
    ): List<AndamanOption> =
        parseOptions(
            postAjax(
                mapOf(
                    "p_type" to "C",
                    "subdiv_no" to subdivNo,
                    "survey_no" to surveyNo,
                    "dist_code" to distCode,
                    "tehsil_code" to tehsilCode,
                    "vill_code" to villCode
                )
            ),
            disallowZero = false
        )

    suspend fun fetchHoldingNumbers(
        distCode: String,
        tehsilCode: String,
        villCode: String
    ): List<AndamanOption> =
        parseOptions(
            postAjax(
                mapOf(
                    "p_type" to "H",
                    "dist_code" to distCode,
                    "tehsil_code" to tehsilCode,
                    "vill_code" to villCode
                )
            )
        )

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")

    /** Direct Form-F URL for Survey search (`form_f_v.php`). */
    fun buildSurveyFormFUrl(
        distCode: String,
        tehsilCode: String,
        villCode: String,
        surveyNo: String,
        subdivNo: String,
        computerNo: String
    ): String = "$FORM_F_PAGE?dist=${enc(distCode)}&tehsil=${enc(tehsilCode)}" +
        "&village=${enc(villCode)}&survey_no=${enc(surveyNo)}" +
        "&subdiv_no=${enc(subdivNo)}&comp_no=${enc(computerNo.ifBlank { "-" })}"

    /** Direct Form-F URL for Holding search (`form_f_v.php`). */
    fun buildHoldingFormFUrl(
        distCode: String,
        tehsilCode: String,
        villCode: String,
        holdingNo: String
    ): String = "$FORM_F_PAGE?dist=${enc(distCode)}&tehsil=${enc(tehsilCode)}" +
        "&village=${enc(villCode)}&hollno=${enc(holdingNo)}"

    /** Final: fetch Form-F ROR by Survey Number (Survey + Subdiv + Comp No). */
    suspend fun viewRorBySurvey(
        district: AndamanOption,
        tehsil: AndamanOption,
        village: AndamanOption,
        surveyNo: AndamanOption,
        subdivNo: AndamanOption,
        computerNo: AndamanOption
    ): AndamanRorResult {
        val url = buildSurveyFormFUrl(
            district.value, tehsil.value, village.value,
            surveyNo.value, subdivNo.value, computerNo.value
        )
        val html = get(url)
        val parsed = parseFormFHtml(
            html = html,
            fallbackDistrict = district.label,
            fallbackTehsil = tehsil.label,
            fallbackVillage = village.label,
            surveyOrHolding = "${surveyNo.label}/${subdivNo.label}",
            sourceUrl = url
        )
        if (parsed.rows.isEmpty() && parsed.rawText.length < 30) {
            throw AndamanApiException("No Form-F record found for this survey number.")
        }
        return parsed
    }

    /** Final: fetch Form-F ROR by Holding Number. */
    suspend fun viewRorByHolding(
        district: AndamanOption,
        tehsil: AndamanOption,
        village: AndamanOption,
        holdingNo: AndamanOption
    ): AndamanRorResult {
        val url = buildHoldingFormFUrl(
            district.value, tehsil.value, village.value, holdingNo.value
        )
        val html = get(url)
        val parsed = parseFormFHtml(
            html = html,
            fallbackDistrict = district.label,
            fallbackTehsil = tehsil.label,
            fallbackVillage = village.label,
            surveyOrHolding = "Holding ${holdingNo.label}",
            sourceUrl = url
        )
        if (parsed.rows.isEmpty() && parsed.rawText.length < 30) {
            throw AndamanApiException("No Form-F record found for this holding number.")
        }
        return parsed
    }
}
