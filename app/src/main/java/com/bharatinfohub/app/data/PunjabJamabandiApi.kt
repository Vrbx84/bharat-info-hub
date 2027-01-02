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
 * Punjab — PLRS Jamabandi native land records (Khasra-Number-Wise).
 *
 * Official portal: https://jamabandi.punjab.gov.in/Jamabandi.aspx?section=Khasra-Number-Wise&itemID=9&itemPID=3
 * CAPTCHA: rendered natively on the app screen for manual user entry — never bypassed.
 *
 * Verified live ASP.NET WebForms flow (Jan 2027):
 *   1. GET Jamabandi.aspx?section=Khasra-Number-Wise&itemID=9&itemPID=3 -> 23 districts
 *   2. PostBack `ddlDistrict` -> tehsils
 *   3. PostBack `ddlTehsil` -> villages
 *   4. PostBack `ddlVillage` -> jamabandi years
 *   5. Click `btnSearch` ("ਚੁਣੋ/Select") -> Khasra dropdown + session-bound CAPTCHA (`GenerateCaptcha.aspx?...`)
 *   6. Submit `ddlKhasraNumber` + `txtCaptchaKhasra` + `btnViewReportKhasraNumber` -> Jamabandi HTML report
 */
data class PunjabOption(val value: String, val label: String)

data class PunjabRegionStepResult(
    val khasraNumbers: List<PunjabOption>,
    val captchaUrl: String?,
    val captchaBytes: ByteArray?
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is PunjabRegionStepResult &&
            khasraNumbers == other.khasraNumbers &&
            captchaUrl == other.captchaUrl &&
            ((captchaBytes == null && other.captchaBytes == null) ||
                (captchaBytes != null && other.captchaBytes != null && captchaBytes.contentEquals(other.captchaBytes))))

    override fun hashCode(): Int {
        var result = khasraNumbers.hashCode()
        result = 31 * result + (captchaUrl?.hashCode() ?: 0)
        result = 31 * result + (captchaBytes?.contentHashCode() ?: 0)
        return result
    }
}

data class PunjabJamabandiResult(
    val district: String,
    val tehsil: String,
    val village: String,
    val year: String,
    val khasra: String,
    val rawText: String,
    val sourceUrl: String = PunjabJamabandiApi.PAGE_URL
)

class PunjabApiException(message: String, cause: Throwable? = null) :
    IOException(message, cause)

object PunjabJamabandiApi {
    const val BASE = "https://jamabandi.punjab.gov.in/"
    const val PAGE_URL = "${BASE}Jamabandi.aspx?section=Khasra-Number-Wise&itemID=9&itemPID=3"

    private const val RD_PERIOD_TOP = "ctl00\$SelectRegion\$rdPeriod"
    private const val RD_PERIOD = "ctl00\$ContentPlaceHolder1\$SelectRegionF\$rdPeriod"
    private const val DDL_DIST = "ctl00\$ContentPlaceHolder1\$SelectRegionF\$ddlDistrict"
    private const val DDL_TEHSIL = "ctl00\$ContentPlaceHolder1\$SelectRegionF\$ddlTehsil"
    private const val DDL_VILLAGE = "ctl00\$ContentPlaceHolder1\$SelectRegionF\$ddlVillage"
    private const val DDL_YEAR = "ctl00\$ContentPlaceHolder1\$SelectRegionF\$ddlYear"
    private const val BTN_SELECT = "ctl00\$ContentPlaceHolder1\$SelectRegionF\$btnSearch"
    private const val DDL_KHASRA = "ctl00\$ContentPlaceHolder1\$ddlKhasraNumber"
    private const val TXT_CAPTCHA = "ctl00\$ContentPlaceHolder1\$txtCaptchaKhasra"
    private const val BTN_VIEW_REPORT = "ctl00\$ContentPlaceHolder1\$btnViewReportKhasraNumber"
    private const val BTN_REFRESH_KHASRA = "ctl00\$ContentPlaceHolder1\$btnRefreshKhasra"

    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val cookieStore = ConcurrentHashMap<String, ConcurrentHashMap<String, Cookie>>()
    @Volatile private var lastHiddenFields: Map<String, String> = emptyMap()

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
    }

    fun decodeHtmlEntities(raw: String): String = OdishaBhulekhApi.decodeHtmlEntities(raw)

    fun stripHtml(raw: String): String = OdishaBhulekhApi.stripHtml(raw)

    fun extractHiddenFields(html: String): Map<String, String> =
        OdishaBhulekhApi.extractHiddenFields(html)

    fun parseSelectOptions(html: String, selectName: String): List<PunjabOption> =
        OdishaBhulekhApi.parseSelectOptions(html, selectName)
            .filter {
                !it.label.contains("Choose ", ignoreCase = true) &&
                    !it.label.contains("Please Select", ignoreCase = true)
            }
            .map { PunjabOption(it.value, it.label) }

    fun extractCaptchaUrl(html: String): String? {
        val m = Regex(
            """<img[^>]*src\s*=\s*["']([^"']*GenerateCaptcha\.aspx[^"']*)["']""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(html) ?: return null
        val src = decodeHtmlEntities(m.groupValues[1]).trim()
        return when {
            src.startsWith("https://", ignoreCase = true) -> src
            src.startsWith("http://", ignoreCase = true) -> src.replaceFirst("http://", "https://")
            src.startsWith("/") -> "https://jamabandi.punjab.gov.in$src"
            else -> "$BASE${src.trimStart('/')}"
        }
    }

    private suspend fun getBytes(url: String): ByteArray = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Referer", PAGE_URL)
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw PunjabApiException("Punjab CAPTCHA HTTP ${resp.code}")
            resp.body?.bytes() ?: throw PunjabApiException("Punjab CAPTCHA empty response")
        }
    }

    private suspend fun postBack(eventTarget: String, extra: Map<String, String>): String =
        withContext(Dispatchers.IO) {
            val fields = LinkedHashMap(lastHiddenFields)
            fields["__EVENTTARGET"] = eventTarget
            fields["__EVENTARGUMENT"] = ""
            fields[RD_PERIOD_TOP] = "1"
            fields[RD_PERIOD] = "1"
            extra.forEach { (k, v) -> fields[k] = v }
            val body = FormBody.Builder().apply {
                fields.forEach { (k, v) -> add(k, v) }
            }.build()
            val req = Request.Builder()
                .url(PAGE_URL)
                .header("User-Agent", UA)
                .header("Referer", PAGE_URL)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw PunjabApiException("Punjab Jamabandi HTTP ${resp.code}")
                val html = resp.body?.string() ?: throw PunjabApiException("Punjab Jamabandi empty response")
                val hidden = extractHiddenFields(html)
                if (hidden.containsKey("__VIEWSTATE")) lastHiddenFields = hidden
                html
            }
        }

    suspend fun fetchDistricts(): List<PunjabOption> = withContext(Dispatchers.IO) {
        resetSession()
        val req = Request.Builder()
            .url(PAGE_URL)
            .header("User-Agent", UA)
            .get()
            .build()
        val html = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw PunjabApiException("Punjab Jamabandi HTTP ${resp.code}")
            resp.body?.string() ?: throw PunjabApiException("Empty response")
        }
        lastHiddenFields = extractHiddenFields(html)
        val dists = parseSelectOptions(html, DDL_DIST)
        if (dists.isEmpty()) throw PunjabApiException("Punjab district list unavailable.")
        dists
    }

    suspend fun fetchTehsils(distCode: String): List<PunjabOption> {
        val html = postBack(DDL_DIST, mapOf(DDL_DIST to distCode))
        return parseSelectOptions(html, DDL_TEHSIL)
    }

    suspend fun fetchVillages(distCode: String, tehsilCode: String): List<PunjabOption> {
        val html = postBack(DDL_TEHSIL, mapOf(DDL_DIST to distCode, DDL_TEHSIL to tehsilCode))
        return parseSelectOptions(html, DDL_VILLAGE)
    }

    suspend fun fetchYears(distCode: String, tehsilCode: String, villageCode: String): List<PunjabOption> {
        val html = postBack(
            DDL_VILLAGE,
            mapOf(DDL_DIST to distCode, DDL_TEHSIL to tehsilCode, DDL_VILLAGE to villageCode)
        )
        return parseSelectOptions(html, DDL_YEAR)
    }

    /** Submits region selection and retrieves Khasra dropdown + session-bound CAPTCHA image. */
    suspend fun selectRegionAndLoadKhasras(
        distCode: String,
        tehsilCode: String,
        villageCode: String,
        yearCode: String
    ): PunjabRegionStepResult {
        val html = postBack(
            "",
            mapOf(
                DDL_DIST to distCode,
                DDL_TEHSIL to tehsilCode,
                DDL_VILLAGE to villageCode,
                DDL_YEAR to yearCode,
                BTN_SELECT to "ਚੁਣੋ/Select"
            )
        )
        val khasras = parseSelectOptions(html, DDL_KHASRA)
        val capUrl = extractCaptchaUrl(html)
        val capBytes = if (capUrl != null) runCatching { getBytes(capUrl) }.getOrNull() else null
        return PunjabRegionStepResult(khasraNumbers = khasras, captchaUrl = capUrl, captchaBytes = capBytes)
    }

    suspend fun refreshCaptcha(khasraValue: String = ""): ByteArray {
        val html = postBack(
            "",
            mapOf(
                DDL_KHASRA to khasraValue,
                BTN_REFRESH_KHASRA to "Refresh"
            )
        )
        val capUrl = extractCaptchaUrl(html)
            ?: throw PunjabApiException("Punjab CAPTCHA image URL not found.")
        return getBytes(capUrl)
    }

    suspend fun viewJamabandi(
        district: PunjabOption,
        tehsil: PunjabOption,
        village: PunjabOption,
        year: PunjabOption,
        khasra: PunjabOption,
        captcha: String
    ): PunjabJamabandiResult {
        val html = postBack(
            "",
            mapOf(
                DDL_KHASRA to khasra.value,
                TXT_CAPTCHA to captcha.trim(),
                BTN_VIEW_REPORT to "ਰਿਪੋਰਟ ਵੇਖੋ/View Report"
            )
        )
        val text = stripHtml(html)
        if (text.contains("Invalid Captcha", ignoreCase = true) ||
            text.contains("Wrong Captcha", ignoreCase = true) ||
            text.contains("incorrect captcha", ignoreCase = true) ||
            text.contains("ਕੈਪਚਾ", ignoreCase = true) && text.contains("ਗਲਤ", ignoreCase = true)
        ) {
            throw PunjabApiException("Invalid CAPTCHA. Please refresh CAPTCHA and try again.")
        }
        if (text.length < 40) {
            throw PunjabApiException("Jamabandi report not found or empty response.")
        }
        return PunjabJamabandiResult(
            district = district.label,
            tehsil = tehsil.label,
            village = village.label,
            year = year.label,
            khasra = khasra.label,
            rawText = text,
            sourceUrl = PAGE_URL
        )
    }
}
