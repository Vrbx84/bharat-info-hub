package com.bharatinfohub.app.data

import java.io.IOException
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
 * Andaman & Nicobar — Dweep Bhoomi native land records (Form-F / ROR).
 *
 * Official portal: https://dweepbhoomi.andamannicobar.gov.in/RORView.php
 * No public API, no CAPTCHA, no login on View ROR (checked Dec 2026).
 * Native flow = replay the portal's own cascading form from native screens:
 *   District -> Tehsil -> Village -> Survey No -> Subdivision -> Computer No
 *   or District -> Tehsil -> Village -> Holding No
 * then POST View ROR and parse the Form-F result HTML natively.
 *
 * Endpoints and field names confirmed from portal JS (ajax_report_v_csc.php,
 * RORView.php form) via apply_andaman_native.py --probe on 1 Jan 2027.
 */
data class AndamanOption(val value: String, val label: String)

data class AndamanRorResult(
    val district: String,
    val tehsil: String,
    val village: String,
    val surveyOrHolding: String,
    val rawText: String,
    val sourceUrl: String = AndamanDweepBhoomiApi.ROR_PAGE
)

class AndamanApiException(message: String, cause: Throwable? = null) :
    IOException(message, cause)

object AndamanDweepBhoomiApi {
    const val BASE = "https://dweepbhoomi.andamannicobar.gov.in"
    const val ROR_PAGE = "$BASE/RORView.php"

    // Confirmed from portal JS (ajax_report_v_csc.php, RORView.php form).
    // All cascading dropdowns POST to ajax_report_v_csc.php with p_type + codes.
    private const val CASCADE_ENDPOINT = "ajax_report_v_csc.php"
    private const val VIEW_ROR_ENDPOINT = "RORView.php"

    private val cookieStore = mutableMapOf<String, MutableList<Cookie>>()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .cookieJar(object : CookieJar {
                override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                    cookieStore[url.host] = cookies.toMutableList()
                }
                override fun loadForRequest(url: HttpUrl): List<Cookie> =
                    cookieStore[url.host].orEmpty()
            })
            .build()
    }

    private fun request(url: String): Request.Builder =
        Request.Builder().url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android) BharatInfoHub")
            .header("Referer", ROR_PAGE)

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        client.newCall(request(url).get().build()).execute().use { resp ->
            if (!resp.isSuccessful) throw AndamanApiException("Portal HTTP ${resp.code}")
            resp.body?.string() ?: throw AndamanApiException("Portal empty response")
        }
    }

    private suspend fun postForm(url: String, fields: Map<String, String>): String =
        withContext(Dispatchers.IO) {
            val body = FormBody.Builder().apply {
                fields.forEach { (k, v) -> add(k, v) }
            }.build()
            client.newCall(request(url).post(body).build()).execute().use { resp ->
                if (!resp.isSuccessful) throw AndamanApiException("Portal HTTP ${resp.code}")
                resp.body?.string() ?: throw AndamanApiException("Portal empty response")
            }
        }

    /** Parse <option value="..">label</option> lists from HTML or AJAX fragments. */
    fun parseOptions(html: String): List<AndamanOption> {
        val re = Regex(
            """<option[^>]*value\s*=\s*["']([^"']*)["'][^>]*>(.*?)</option>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        return re.findAll(html).map {
            AndamanOption(it.groupValues[1].trim(), stripHtml(it.groupValues[2]).trim())
        }.filter { it.value.isNotEmpty() && !it.label.startsWith("Select", true) }.toList()
    }

    fun stripHtml(raw: String): String = raw
        .replace(Regex("(?is)<script.*?</script>"), " ")
        .replace(Regex("(?is)<style.*?</style>"), " ")
        .replace(Regex("(?is)<br\\s*/?>"), "\n")
        .replace(Regex("(?is)</(tr|p|div|li)>"), "\n")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&nbsp;", " ").replace("&amp;", "&")
        .lines().map { it.replace(Regex("\\s+"), " ").trim() }
        .filter { it.isNotEmpty() }.joinToString("\n")

    /** Step 1: districts from the ROR page itself (session cookie set here). */
    suspend fun fetchDistricts(): List<AndamanOption> {
        val html = get(ROR_PAGE)
        val options = parseOptions(html)
        if (options.isEmpty()) throw AndamanApiException(
            "District list nahi mili — portal form badal gaya hoga, --probe dobara chalao"
        )
        return options
    }

    // Steps 2-5: cascading lists. Field names PROBE se confirm karo.
    suspend fun fetchTehsils(district: AndamanOption): List<AndamanOption> =
        parseOptions(postForm(BASE + CASCADE_ENDPOINT, mapOf("p_type" to "T", "dist_code" to district.value)))

    suspend fun fetchVillages(tehsil: AndamanOption): List<AndamanOption> =
        parseOptions(postForm(BASE + CASCADE_ENDPOINT, mapOf("p_type" to "V", "tehsil_code" to tehsil.value)))

    suspend fun fetchSurveyNumbers(
        district: AndamanOption, tehsil: AndamanOption, village: AndamanOption
    ): List<AndamanOption> =
        parseOptions(postForm(BASE + CASCADE_ENDPOINT, mapOf(
            "p_type" to "S", "dist_code" to district.value,
            "tehsil_code" to tehsil.value, "vill_code" to village.value
        )))

    suspend fun fetchHoldingNumbers(
        district: AndamanOption, tehsil: AndamanOption, village: AndamanOption
    ): List<AndamanOption> =
        parseOptions(postForm(BASE + CASCADE_ENDPOINT, mapOf(
            "p_type" to "H", "dist_code" to district.value,
            "tehsil_code" to tehsil.value, "vill_code" to village.value
        )))

    /** Final: View ROR (Form-F) by survey or holding, parsed to native text. */
    suspend fun viewRor(
        district: AndamanOption, tehsil: AndamanOption, village: AndamanOption,
        surveyOrHolding: AndamanOption, subdivision: String = "-", computerNo: String = "-"
    ): AndamanRorResult {
        val html = postForm(
            BASE + VIEW_ROR_ENDPOINT,
            mapOf(
                "dist" to district.value, "tehsil" to tehsil.value,
                "village" to village.value, "survey" to surveyOrHolding.value,
                "subdiv" to subdivision, "computer_no" to computerNo
            )
        )
        val text = stripHtml(html)
        if (text.length < 40) throw AndamanApiException(
            "Record nahi mila ya portal ne khaali jawab diya"
        )
        return AndamanRorResult(
            district.label, tehsil.label, village.label, surveyOrHolding.label, text
        )
    }
}
