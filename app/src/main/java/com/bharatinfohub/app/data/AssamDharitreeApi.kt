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
import org.json.JSONArray
import org.json.JSONObject

/**
 * Assam — Dharitree / ILRMS native land records (Jamabandi / RoR).
 *
 * Official portal: https://landhub.assam.gov.in/jamabandiLanguage/index.php/Welcome/SelectLOC
 * CAPTCHA: rendered natively for manual user entry — never bypassed.
 *
 * Verified live endpoints (Jan 2027, from location.js & SelectLOC):
 *   1. GET  index.php/Welcome/SelectLOC -> districts (`dist_code`) + session-bound CAPTCHA img URL
 *   2. POST index.php/Chithacontrol/subdivisiondetails {id} -> [{subdiv_code, loc_name}]
 *   3. POST index.php/Chithacontrol/circledetails {dis, subdiv} -> [{cir_code, loc_name}]
 *   4. POST index.php/Chithacontrol/mouzadetails {dis, subdiv, cir} -> [{mouza_pargona_code, loc_name}]
 *   5. POST index.php/Chithacontrol/lotdetails {dis, subdiv, cir, mza} -> [{lot_no, loc_name}]
 *   6. POST index.php/Chithacontrol/villagedetails {dis, subdiv, cir, mza, lot} -> {test: [{vill_townprt_code, loc_name}]}
 *   7. POST index.php/Chithacontrol/pattatype {dis} -> [{type_code, patta_type}]
 *   8. POST index.php/Chithacontrol/pattanoDetails {dis, subdiv, cir, mza, lot, vill, pattatype}
 *           -> {test: [[{patta_no}], [{dag_no}]]}
 *   9. POST index.php/get-patta-no-for-jamabandi -> HTML Jamabandi report
 */
data class AssamOption(val value: String, val label: String)

enum class AssamSearchMode(val apiType: String) { PATTA("P"), DAG("D") }

data class AssamBootstrapResult(
    val districts: List<AssamOption>,
    val captchaUrl: String?,
    val captchaBytes: ByteArray?
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is AssamBootstrapResult &&
            districts == other.districts &&
            captchaUrl == other.captchaUrl &&
            ((captchaBytes == null && other.captchaBytes == null) ||
                (captchaBytes != null && other.captchaBytes != null && captchaBytes.contentEquals(other.captchaBytes))))

    override fun hashCode(): Int {
        var result = districts.hashCode()
        result = 31 * result + (captchaUrl?.hashCode() ?: 0)
        result = 31 * result + (captchaBytes?.contentHashCode() ?: 0)
        return result
    }
}

data class AssamPattaDagLists(
    val pattaNumbers: List<AssamOption>,
    val dagNumbers: List<AssamOption>
)

data class AssamJamabandiResult(
    val district: String,
    val subdivision: String,
    val circle: String,
    val mouza: String,
    val village: String,
    val pattaOrDag: String,
    val rawText: String,
    val sourceUrl: String = AssamDharitreeApi.SELECT_LOC_PAGE
)

class AssamApiException(message: String, cause: Throwable? = null) :
    IOException(message, cause)

object AssamDharitreeApi {
    const val BASE = "https://landhub.assam.gov.in/jamabandiLanguage/"
    const val SELECT_LOC_PAGE = "${BASE}index.php/Welcome/SelectLOC"
    const val JAMABANDI_SUBMIT_URL = "${BASE}index.php/get-patta-no-for-jamabandi"

    private const val SUBDIV_ENDPOINT = "index.php/Chithacontrol/subdivisiondetails"
    private const val CIRCLE_ENDPOINT = "index.php/Chithacontrol/circledetails"
    private const val MOUZA_ENDPOINT = "index.php/Chithacontrol/mouzadetails"
    private const val LOT_ENDPOINT = "index.php/Chithacontrol/lotdetails"
    private const val VILLAGE_ENDPOINT = "index.php/Chithacontrol/villagedetails"
    private const val PATTA_TYPE_ENDPOINT = "index.php/Chithacontrol/pattatype"
    private const val PATTA_NO_ENDPOINT = "index.php/Chithacontrol/pattanoDetails"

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

    private fun request(url: String, isAjax: Boolean = false): Request.Builder =
        Request.Builder().url(url)
            .header("User-Agent", UA)
            .header("Referer", SELECT_LOC_PAGE)
            .apply {
                if (isAjax) header("X-Requested-With", "XMLHttpRequest")
            }

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        client.newCall(request(url).get().build()).execute().use { resp ->
            if (!resp.isSuccessful) throw AssamApiException("Dharitree HTTP ${resp.code}")
            resp.body?.string() ?: throw AssamApiException("Dharitree empty response")
        }
    }

    private suspend fun getBytes(url: String): ByteArray = withContext(Dispatchers.IO) {
        client.newCall(request(url).get().build()).execute().use { resp ->
            if (!resp.isSuccessful) throw AssamApiException("CAPTCHA HTTP ${resp.code}")
            resp.body?.bytes() ?: throw AssamApiException("CAPTCHA empty response")
        }
    }

    private suspend fun postForm(url: String, fields: Map<String, String>, isAjax: Boolean = true): String =
        withContext(Dispatchers.IO) {
            val body = FormBody.Builder().apply {
                fields.forEach { (k, v) -> add(k, v) }
            }.build()
            client.newCall(request(url, isAjax = isAjax).post(body).build()).execute().use { resp ->
                if (!resp.isSuccessful) throw AssamApiException("Dharitree HTTP ${resp.code}")
                resp.body?.string() ?: throw AssamApiException("Dharitree empty response")
            }
        }

    fun stripHtml(raw: String): String = raw
        .replace(Regex("(?is)<script.*?</script>"), " ")
        .replace(Regex("(?is)<style.*?</style>"), " ")
        .replace(Regex("(?is)<br\\s*/?>"), "\n")
        .replace(Regex("(?is)</(tr|p|div|li|h[1-6])>"), "\n")
        .replace(Regex("(?is)</(td|th)>"), " ")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .lines()
        .map { it.replace(Regex("\\s+"), " ").trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")

    /** Parse `<option value="..">label</option>` lists from HTML (optionally scoped to a select). */
    fun parseHtmlOptions(html: String, selectName: String? = null): List<AssamOption> {
        val target = if (selectName != null) {
            Regex(
                """<select[^>]*name\s*=\s*["']${Regex.escape(selectName)}["'][^>]*>(.*?)</select>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            ).find(html)?.groupValues?.get(1) ?: return emptyList()
        } else html

        val re = Regex(
            """<option[^>]*value\s*=\s*["']([^"']*)["'][^>]*>(.*?)</option>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        return re.findAll(target).map {
            AssamOption(it.groupValues[1].trim(), stripHtml(it.groupValues[2]).replace("\n", " ").trim())
        }.filter {
            it.value.isNotEmpty() && !it.label.startsWith("Select", true) && !it.label.startsWith("Please select", true)
        }.toList()
    }

    /** Extracts the exact session-bound captcha image URL from SelectLOC HTML. */
    fun extractCaptchaUrl(html: String): String? {
        val m = Regex(
            """<img[^>]*src\s*=\s*["']([^"']*captcha[^"']*)["']""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(html) ?: return null
        val src = m.groupValues[1].trim()
        return when {
            src.startsWith("https://", ignoreCase = true) -> src
            src.startsWith("http://", ignoreCase = true) -> src.replaceFirst("http://", "https://")
            src.startsWith("/") -> "https://landhub.assam.gov.in$src"
            else -> "$BASE${src.trimStart('/')}"
        }
    }

    /** Parse JSON array of objects using explicit value/label keys. */
    fun parseJsonOptions(json: String, valueKey: String = "subdiv_code", labelKey: String = "loc_name"): List<AssamOption> {
        val trimmed = json.trim()
        if (trimmed.isEmpty()) return emptyList()
        val arr = runCatching {
            when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                trimmed.startsWith("{") -> JSONObject(trimmed).optJSONArray("test") ?: JSONArray()
                else -> JSONArray()
            }
        }.getOrElse { return emptyList() }
        val out = mutableListOf<AssamOption>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val v = o.optString(valueKey).trim()
            val l = o.optString(labelKey).trim()
            if (v.isNotEmpty() && l.isNotEmpty() && !l.equals("Select", true)) {
                out.add(AssamOption(v, l))
            }
        }
        return out
    }

    /** Parse `pattanoDetails` JSON: `{ "test": [ [{patta_no}], [{dag_no}] ] }`. */
    fun parsePattaDagLists(json: String): AssamPattaDagLists {
        val trimmed = json.trim()
        if (trimmed.isEmpty()) return AssamPattaDagLists(emptyList(), emptyList())
        val obj = runCatching { JSONObject(trimmed) }.getOrNull()
            ?: return AssamPattaDagLists(emptyList(), emptyList())
        val test = obj.optJSONArray("test") ?: return AssamPattaDagLists(emptyList(), emptyList())

        val pattas = mutableListOf<AssamOption>()
        val pattaArr = test.optJSONArray(0)
        if (pattaArr != null) {
            for (i in 0 until pattaArr.length()) {
                val p = pattaArr.optJSONObject(i)?.optString("patta_no")?.trim().orEmpty()
                if (p.isNotEmpty()) pattas.add(AssamOption(p, p))
            }
        }

        val dags = mutableListOf<AssamOption>()
        val dagArr = test.optJSONArray(1)
        if (dagArr != null) {
            for (i in 0 until dagArr.length()) {
                val d = dagArr.optJSONObject(i)?.optString("dag_no")?.trim().orEmpty()
                if (d.isNotEmpty()) dags.add(AssamOption(d, d))
            }
        }
        return AssamPattaDagLists(pattas, dags)
    }

    /** Loads districts + session-bound CAPTCHA image from SelectLOC. */
    suspend fun bootstrap(): AssamBootstrapResult {
        val html = get(SELECT_LOC_PAGE)
        val districts = parseHtmlOptions(html, "dist_code")
        if (districts.isEmpty()) {
            throw AssamApiException("Assam district list not found — portal form may have changed.")
        }
        val capUrl = extractCaptchaUrl(html)
        val capBytes = if (capUrl != null) runCatching { getBytes(capUrl) }.getOrNull() else null
        return AssamBootstrapResult(districts = districts, captchaUrl = capUrl, captchaBytes = capBytes)
    }

    /** Legacy helper returning only districts (kept for backward compatibility). */
    suspend fun fetchDistricts(): List<AssamOption> = bootstrap().districts

    /** Refreshes the session-bound CAPTCHA image by reloading SelectLOC. */
    suspend fun fetchCaptchaImageBytes(): ByteArray {
        val html = get(SELECT_LOC_PAGE)
        val capUrl = extractCaptchaUrl(html)
            ?: throw AssamApiException("Assam CAPTCHA image URL not found on portal page.")
        return getBytes(capUrl)
    }

    suspend fun fetchSubdivisions(distCode: String): List<AssamOption> =
        parseJsonOptions(postForm(BASE + SUBDIV_ENDPOINT, mapOf("id" to distCode)), "subdiv_code", "loc_name")

    suspend fun fetchCircles(distCode: String, subdivCode: String): List<AssamOption> =
        parseJsonOptions(
            postForm(BASE + CIRCLE_ENDPOINT, mapOf("dis" to distCode, "subdiv" to subdivCode)),
            "cir_code",
            "loc_name"
        )

    suspend fun fetchMouzas(distCode: String, subdivCode: String, cirCode: String): List<AssamOption> =
        parseJsonOptions(
            postForm(BASE + MOUZA_ENDPOINT, mapOf("dis" to distCode, "subdiv" to subdivCode, "cir" to cirCode)),
            "mouza_pargona_code",
            "loc_name"
        )

    suspend fun fetchLots(distCode: String, subdivCode: String, cirCode: String, mouzaCode: String): List<AssamOption> =
        parseJsonOptions(
            postForm(
                BASE + LOT_ENDPOINT,
                mapOf("dis" to distCode, "subdiv" to subdivCode, "cir" to cirCode, "mza" to mouzaCode)
            ),
            "lot_no",
            "loc_name"
        )

    suspend fun fetchVillages(
        distCode: String,
        subdivCode: String,
        cirCode: String,
        mouzaCode: String,
        lotNo: String
    ): List<AssamOption> =
        parseJsonOptions(
            postForm(
                BASE + VILLAGE_ENDPOINT,
                mapOf("dis" to distCode, "subdiv" to subdivCode, "cir" to cirCode, "mza" to mouzaCode, "lot" to lotNo)
            ),
            "vill_townprt_code",
            "loc_name"
        )

    suspend fun fetchPattaTypes(distCode: String): List<AssamOption> =
        parseJsonOptions(postForm(BASE + PATTA_TYPE_ENDPOINT, mapOf("dis" to distCode)), "type_code", "patta_type")

    suspend fun fetchPattaAndDagNumbers(
        distCode: String,
        subdivCode: String,
        cirCode: String,
        mouzaCode: String,
        lotNo: String,
        villCode: String,
        pattaType: String
    ): AssamPattaDagLists =
        parsePattaDagLists(
            postForm(
                BASE + PATTA_NO_ENDPOINT,
                mapOf(
                    "dis" to distCode,
                    "subdiv" to subdivCode,
                    "cir" to cirCode,
                    "mza" to mouzaCode,
                    "lot" to lotNo,
                    "vill" to villCode,
                    "pattatype" to pattaType
                )
            )
        )

    /** Submit Jamabandi search with manual user-entered CAPTCHA, parse result HTML natively. */
    suspend fun viewJamabandi(
        districtLabel: String,
        subdivLabel: String,
        circleLabel: String,
        mouzaLabel: String,
        villageLabel: String,
        distCode: String,
        subdivCode: String,
        cirCode: String,
        mouzaCode: String,
        lotNo: String,
        villCode: String,
        pattaType: String,
        searchMode: AssamSearchMode,
        pattaNo: String,
        dagNo: String,
        captcha: String
    ): AssamJamabandiResult {
        val fields = linkedMapOf(
            "dist_code" to distCode,
            "subdiv_code" to subdivCode,
            "cir_code" to cirCode,
            "mouza_pargona_code" to mouzaCode,
            "lot_no" to lotNo,
            "vill_townprt_code" to villCode,
            "patta_type" to pattaType,
            "type" to searchMode.apiType,
            "patta_no" to if (searchMode == AssamSearchMode.PATTA) pattaNo else "",
            "dag_no" to if (searchMode == AssamSearchMode.DAG) dagNo else "",
            "captcha" to captcha.trim(),
            "base" to BASE
        )
        val html = postForm(JAMABANDI_SUBMIT_URL, fields, isAjax = false)
        val text = stripHtml(html)
        if (text.contains("Invalid Captcha", ignoreCase = true) ||
            text.contains("wrong captcha", ignoreCase = true) ||
            text.contains("captcha mismatch", ignoreCase = true)
        ) {
            throw AssamApiException("Invalid CAPTCHA. Please refresh CAPTCHA and try again.")
        }
        if (text.length < 40) {
            throw AssamApiException("Record not found or empty response — please verify CAPTCHA & selection.")
        }
        return AssamJamabandiResult(
            district = districtLabel,
            subdivision = subdivLabel,
            circle = circleLabel,
            mouza = mouzaLabel,
            village = villageLabel,
            pattaOrDag = if (searchMode == AssamSearchMode.PATTA) "Patta $pattaNo" else "Dag $dagNo",
            rawText = text,
            sourceUrl = SELECT_LOC_PAGE
        )
    }
}
