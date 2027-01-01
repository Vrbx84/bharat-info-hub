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
 * Assam — Dharitree / ILRMS native land records (Jamabandi / RoR).
 *
 * Official portal: https://landhub.assam.gov.in/jamabandiLanguage (Dharitree Services for Citizen)
 * CAPTCHA: present on native screen — user enters it; never bypassed.
 * No public JSON API; native flow = replay portal's cascading form from native screens:
 *   District -> Subdivision -> Circle -> Mouza -> Lot -> Village -> Patta Type
 *   then enter Patta/Dag No + CAPTCHA -> POST get-patta-no-for-jamabandi
 *   then parse Jamabandi result HTML natively.
 *
 * Endpoints & field names confirmed from portal JS (location.js) + HTML form on 1 Jan 2027.
 */
data class AssamOption(val value: String, val label: String)

data class AssamJamabandiResult(
    val district: String,
    val subdivision: String,
    val circle: String,
    val mouza: String,
    val village: String,
    val pattaOrDag: String,
    val rawText: String,
    val sourceUrl: String = AssamDharitreeApi.JAMABANDI_PAGE
)

class AssamApiException(message: String, cause: Throwable? = null) :
    IOException(message, cause)

object AssamDharitreeApi {
    const val BASE = "https://landhub.assam.gov.in/jamabandiLanguage/"
    const val JAMABANDI_PAGE = "${BASE}index.php/get-patta-no-for-jamabandi"

    // Cascading dropdown endpoints (all return JSON arrays).
    private const val SUBDIV_ENDPOINT = "index.php/Chithacontrol/subdivisiondetails"
    private const val CIRCLE_ENDPOINT = "index.php/Chithacontrol/circledetails"
    private const val MOUZA_ENDPOINT = "index.php/Chithacontrol/mouzadetails"
    private const val LOT_ENDPOINT = "index.php/Chithacontrol/lotdetails"
    private const val VILLAGE_ENDPOINT = "index.php/Chithacontrol/villagedetails"
    private const val PATA_TYPE_ENDPOINT = "index.php/Chithacontrol/pattatype"
    private const val SUBMIT_ENDPOINT = "index.php/get-patta-no-for-jamabandi"

    // CAPTCHA image endpoint (served on native screen for user to type).
    private const val CAPTCHA_ENDPOINT = "captcha/"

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
            .header("Referer", JAMABANDI_PAGE)

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        client.newCall(request(url).get().build()).execute().use { resp ->
            if (!resp.isSuccessful) throw AssamApiException("Portal HTTP ${resp.code}")
            resp.body?.string() ?: throw AssamApiException("Portal empty response")
        }
    }

    private suspend fun postForm(url: String, fields: Map<String, String>): String =
        withContext(Dispatchers.IO) {
            val body = FormBody.Builder().apply {
                fields.forEach { (k, v) -> add(k, v) }
            }.build()
            client.newCall(request(url).post(body).build()).execute().use { resp ->
                if (!resp.isSuccessful) throw AssamApiException("Portal HTTP ${resp.code}")
                resp.body?.string() ?: throw AssamApiException("Portal empty response")
            }
        }

    /** CAPTCHA image bytes — rendered on native screen, user types the code. */
    suspend fun fetchCaptchaImageBytes(): ByteArray = withContext(Dispatchers.IO) {
        val captchaUrl = "$BASE$CAPTCHA_ENDPOINT${System.currentTimeMillis()}.jpg"
        client.newCall(request(captchaUrl).get().build()).execute().use { resp ->
            if (!resp.isSuccessful) throw AssamApiException("CAPTCHA HTTP ${resp.code}")
            resp.body?.bytes() ?: throw AssamApiException("CAPTCHA empty response")
        }
    }

    /** Parse JSON array [{value, label}] returned by Chithacontrol endpoints. */
    fun parseJsonOptions(json: String): List<AssamOption> {
        // Minimal manual parse to avoid adding a JSON dependency: expect [{"subdiv_code":"..","loc_name":".."},...]
        val options = mutableListOf<AssamOption>()
        val re = Regex(
            """\{"[^"]+"\s*:\s*"([^"]*)"[^}]*"[^"]+"\s*:\s*"([^"]*)"\}""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        re.findAll(json).forEach {
            val v = it.groupValues[1].trim()
            val l = it.groupValues[2].trim()
            if (v.isNotEmpty() && l.isNotEmpty() && !l.equals("Select", true)) {
                options += AssamOption(v, l)
            }
        }
        return options
    }

    /** Step 1: districts — load from the page's <option> list (or a districts endpoint if exposed). */
    suspend fun fetchDistricts(): List<AssamOption> {
        val html = get(JAMABANDI_PAGE)
        val options = parseHtmlOptions(html)
        if (options.isEmpty()) throw AssamApiException(
            "District list nahi mili — portal form badal gaya hoga, probe dobara karein"
        )
        return options
    }

    /** Parse <option value="..">label</option> lists from HTML. */
    fun parseHtmlOptions(html: String): List<AssamOption> {
        val re = Regex(
            """<option[^>]*value\s*=\s*["']([^"']*)["'][^>]*>(.*?)</option>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        return re.findAll(html).map {
            AssamOption(it.groupValues[1].trim(), stripHtml(it.groupValues[2]).trim())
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

    // Steps 2-6: cascading JSON lists.
    suspend fun fetchSubdivisions(distCode: String): List<AssamOption> =
        parseJsonOptions(postForm(BASE + SUBDIV_ENDPOINT, mapOf("id" to distCode)))

    suspend fun fetchCircles(distCode: String, subdivCode: String): List<AssamOption> =
        parseJsonOptions(postForm(BASE + CIRCLE_ENDPOINT, mapOf("dis" to distCode, "subdiv" to subdivCode)))

    suspend fun fetchMouzas(distCode: String, subdivCode: String, cirCode: String): List<AssamOption> =
        parseJsonOptions(postForm(BASE + MOUZA_ENDPOINT, mapOf(
            "dis" to distCode, "subdiv" to subdivCode, "cir" to cirCode
        )))

    suspend fun fetchLots(distCode: String, subdivCode: String, cirCode: String, mouzaCode: String): List<AssamOption> =
        parseJsonOptions(postForm(BASE + LOT_ENDPOINT, mapOf(
            "dis" to distCode, "subdiv" to subdivCode, "cir" to cirCode, "mza" to mouzaCode
        )))

    suspend fun fetchVillages(distCode: String, subdivCode: String, cirCode: String,
                              mouzaCode: String, lotNo: String): List<AssamOption> =
        parseJsonOptions(postForm(BASE + VILLAGE_ENDPOINT, mapOf(
            "dis" to distCode, "subdiv" to subdivCode, "cir" to cirCode,
            "mza" to mouzaCode, "lot" to lotNo
        )))

    suspend fun fetchPattaTypes(distCode: String): List<AssamOption> =
        parseJsonOptions(postForm(BASE + PATA_TYPE_ENDPOINT, mapOf("dis" to distCode)))

    /** Final: submit Jamabandi search with CAPTCHA, parse result HTML to native text. */
    suspend fun viewJamabandi(
        distCode: String, subdivCode: String, cirCode: String, mouzaCode: String,
        lotNo: String, villCode: String, pattaType: String, searchType: String,
        pattaNo: String, dagNo: String, captcha: String
    ): AssamJamabandiResult {
        val html = postForm(
            BASE + SUBMIT_ENDPOINT,
            mapOf(
                "dist_code" to distCode, "subdiv_code" to subdivCode,
                "cir_code" to cirCode, "mouza_pargona_code" to mouzaCode,
                "lot_no" to lotNo, "vill_townprt_code" to villCode,
                "patta_type" to pattaType, "type" to searchType,
                "patta_no" to pattaNo, "dag_no" to dagNo, "captcha" to captcha,
                "base" to BASE
            )
        )
        val text = stripHtml(html)
        if (text.length < 40) throw AssamApiException(
            "Record nahi mila ya portal ne khaali jawab diya — CAPTCHA galat ho sakta hai"
        )
        return AssamJamabandiResult(
            district = distCode, subdivision = subdivCode, circle = cirCode,
            mouza = mouzaCode, village = villCode,
            pattaOrDag = if (pattaNo.isNotBlank()) pattaNo else dagNo,
            rawText = text
        )
    }
}
