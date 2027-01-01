package com.bharatinfohub.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.Request
import okhttp3.RequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

// ---------------- Odisha Bhulekh Native API (RoR Search) ----------------

data class OdishaDistrict(
    val code: String,
    val nameEn: String,
    val nameHi: String
)

data class OdishaTahasil(
    val code: String,
    val nameEn: String,
    val nameHi: String
)

data class OdishaVillage(
    val code: String,
    val nameEn: String,
    val nameHi: String
)

data class OdishaRorRecord(
    val khataNo: String,
    val plotNo: String,
    val tenantName: String,
    val fatherName: String,
    val area: String,
    val landType: String,
    val rent: String,
    val otherDetails: String
)

/**
 * Odisha Bhulekh (bhulekh.ori.nic.in) Native API for RoR (Record of Rights) search.
 * Uses ASP.NET WebForms POST with VIEWSTATE/EVENTVALIDATION.
 * 
 * Flow:
 * 1. GET RoRView.aspx to get initial VIEWSTATE/EVENTVALIDATION
 * 2. POST with district selection to get tahasils
 * 3. POST with tahasil selection to get villages
 * 4. POST with village + khata/plot/tenant search to get RoR records
 * 
 * All requests require proper VIEWSTATE and EVENTVALIDATION handling.
 */
object OdishaBhulekhNativeApi {
    private const val BASE = "https://bhulekh.ori.nic.in"
    private const val ROR_VIEW = "/RoRView.aspx"
    private const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"
    
    private val cookieJar = object : CookieJar {
        private val cookieStore = ConcurrentHashMap<HttpUrl, List<Cookie>>()
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            cookieStore[url] = cookies
        }
        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            return cookieStore[url] ?: emptyList()
        }
    }

    private val client = HttpPool.client.newBuilder()
        .cookieJar(cookieJar)
        .build()

    @Volatile
    private var cachedDistricts: List<OdishaDistrict>? = null
    @Volatile
    private var cachedDistrictsWithTahasils: Map<String, List<OdishaTahasil>>? = null

    data class ViewState(
        val viewState: String,
        val eventValidation: String,
        val viewStateGenerator: String
    )

    /** Extracts VIEWSTATE, EVENTVALIDATION, VIEWSTATEGENERATOR from ASP.NET page */
    private fun extractViewState(html: String): ViewState? {
        val vs = Regex("""id="__VIEWSTATE"\s+value="([^"]*)"""").find(html)?.groupValues?.get(1)
        val ev = Regex("""id="__EVENTVALIDATION"\s+value="([^"]*)"""").find(html)?.groupValues?.get(1)
        val vsg = Regex("""id="__VIEWSTATEGENERATOR"\s+value="([^"]*)"""").find(html)?.groupValues?.get(1)
        return if (vs != null && ev != null && vsg != null) ViewState(vs, ev, vsg) else null
    }

    /** Loads the initial RoRView page to get VIEWSTATE */
    private suspend fun loadInitialViewState(): ViewState = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$BASE$ROR_VIEW?lang=eng")
            .header("User-Agent", UA)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.5")
            .cacheControl(CacheControl.FORCE_NETWORK)
            .build()
        
        val resp = client.newCall(req).execute()
        if (!resp.isSuccessful) throw IllegalStateException("Failed to load RoRView: HTTP ${resp.code}")
        val html = resp.body?.string().orEmpty()
        extractViewState(html) ?: throw IllegalStateException("Failed to extract VIEWSTATE from RoRView")
    }

    /** POST to select district and get tahasils */
    private suspend fun postSelectDistrict(
        viewState: ViewState,
        districtCode: String
    ): Pair<ViewState, String> = withContext(Dispatchers.IO) {
        val formBody = FormBody.Builder()
            .add("__VIEWSTATE", viewState.viewState)
            .add("__VIEWSTATEGENERATOR", viewState.viewStateGenerator)
            .add("__EVENTVALIDATION", viewState.eventValidation)
            .add("ctl00\$ContentPlaceHolder1\$ddlDistrict", districtCode)
            .add("__EVENTTARGET", "ctl00\$ContentPlaceHolder1\$ddlDistrict")
            .add("__EVENTARGUMENT", "")
            .add("__LASTFOCUS", "")
            .build()

        val req = Request.Builder()
            .url("$BASE$ROR_VIEW?lang=eng")
            .header("User-Agent", UA)
            .header("Referer", "$BASE$ROR_VIEW?lang=eng")
            .header("Content-Type", "application/x-www-form-urlencoded")
            .header("Origin", BASE)
            .post(formBody)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .build()

        val resp = client.newCall(req).execute()
        if (!resp.isSuccessful) throw IllegalStateException("District POST failed: HTTP ${resp.code}")
        val html = resp.body?.string().orEmpty()
        val newVs = extractViewState(html) ?: throw IllegalStateException("Failed to extract VIEWSTATE after district select")
        newVs to html
    }

    /** POST to select tahasil and get villages */
    private suspend fun postSelectTahasil(
        viewState: ViewState,
        tahasilCode: String
    ): Pair<ViewState, String> = withContext(Dispatchers.IO) {
        val formBody = FormBody.Builder()
            .add("__VIEWSTATE", viewState.viewState)
            .add("__VIEWSTATEGENERATOR", viewState.viewStateGenerator)
            .add("__EVENTVALIDATION", viewState.eventValidation)
            .add("ctl00\$ContentPlaceHolder1\$ddlTahasil", tahasilCode)
            .add("__EVENTTARGET", "ctl00\$ContentPlaceHolder1\$ddlTahasil")
            .add("__EVENTARGUMENT", "")
            .add("__LASTFOCUS", "")
            .build()

        val req = Request.Builder()
            .url("$BASE$ROR_VIEW?lang=eng")
            .header("User-Agent", UA)
            .header("Referer", "$BASE$ROR_VIEW?lang=eng")
            .header("Content-Type", "application/x-www-form-urlencoded")
            .header("Origin", BASE)
            .post(formBody)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .build()

        val resp = client.newCall(req).execute()
        if (!resp.isSuccessful) throw IllegalStateException("Tahasil POST failed: HTTP ${resp.code}")
        val html = resp.body?.string().orEmpty()
        val newVs = extractViewState(html) ?: throw IllegalStateException("Failed to extract VIEWSTATE after tahasil select")
        newVs to html
    }

    /** POST to select village and search by khata/plot/name */
    private suspend fun postSearchRor(
        viewState: ViewState,
        villageCode: String,
        searchType: String, // "khata", "plot", "name"
        searchValue: String
    ): String = withContext(Dispatchers.IO) {
        val builder = FormBody.Builder()
            .add("__VIEWSTATE", viewState.viewState)
            .add("__VIEWSTATEGENERATOR", viewState.viewStateGenerator)
            .add("__EVENTVALIDATION", viewState.eventValidation)
            .add("ctl00\$ContentPlaceHolder1\$ddlVillage", villageCode)

        when (searchType) {
            "khata" -> builder.add("ctl00\$ContentPlaceHolder1\$txtKhata", searchValue)
            "plot" -> builder.add("ctl00\$ContentPlaceHolder1\$txtPlot", searchValue)
            "name" -> builder.add("ctl00\$ContentPlaceHolder1\$txtName", searchValue)
        }

        builder.add("ctl00\$ContentPlaceHolder1\$btnSearch", "Search")
        .add("__EVENTTARGET", "")
        .add("__EVENTARGUMENT", "")
        .add("__LASTFOCUS", "")

        val formBody = builder.build()

        val req = Request.Builder()
            .url("$BASE$ROR_VIEW?lang=eng")
            .header("User-Agent", UA)
            .header("Referer", "$BASE$ROR_VIEW?lang=eng")
            .header("Content-Type", "application/x-www-form-urlencoded")
            .header("Origin", BASE)
            .post(formBody)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .build()

        val resp = client.newCall(req).execute()
        if (!resp.isSuccessful) throw IllegalStateException("Search POST failed: HTTP ${resp.code}")
        resp.body?.string().orEmpty()
    }

    /** Parses RoR result HTML to extract records */
    private fun parseRorResult(html: String): List<OdishaRorRecord> {
        val records = mutableListOf<OdishaRorRecord>()
        
        // Look for result table - Odisha Bhulekh returns results in a GridView/table
        val tableRegex = Regex("""(?s)<table[^>]*id="[^"]*gvRoR[^"]*"[^>]*>.*?</table>""")
            .or(Regex("""(?s)<table[^>]*id="[^"]*grdRoR[^"]*"[^>]*>.*?</table>"""))
            .or(Regex("""(?s)<table[^>]*id="[^"]*GridView[^"]*"[^>]*>.*?</table>"""))
            .or(Regex("""(?s)<table[^>]*class="[^"]*grid[^"]*"[^>]*>.*?</table>"""))
            .or(Regex("""(?s)<table[^>]*>.*?Khata.*?Plot.*?Tenant.*?</table>"""))
        
        val tableHtml = tableRegex.find(html)?.value ?: html
        
        // Parse rows
        val rowRegex = Regex("""(?s)<tr[^>]*>(.*?)</tr>""")
        val cellRegex = Regex("""(?s)<td[^>]*>(.*?)</td>""")
        
        val rows = rowRegex.findAll(tableHtml).map { it.groupValues[1] }
        for (rowHtml in rows) {
            val cells = cellRegex.findAll(rowHtml).map { 
                it.groupValues[1]
                    .replace("<br>", "\n")
                    .replace("<br/>", "\n")
                    .replace("<br />", "\n")
                    .replace(Regex("<[^>]+>"), "")
                    .trim()
            }.toList()
            
            if (cells.size >= 5) {
                records.add(OdishaRorRecord(
                    khataNo = cells.getOrNull(0) ?: "",
                    plotNo = cells.getOrNull(1) ?: "",
                    tenantName = cells.getOrNull(2) ?: "",
                    fatherName = cells.getOrNull(3) ?: "",
                    area = cells.getOrNull(4) ?: "",
                    landType = cells.getOrNull(5) ?: "",
                    rent = cells.getOrNull(6) ?: "",
                    otherDetails = cells.drop(7).joinToString(" | ")
                ))
            }
        }
        
        return records
    }

    /** Gets all districts for Odisha */
    suspend fun getDistricts(): List<OdishaDistrict> = withContext(Dispatchers.IO) {
        cachedDistricts?.let { return@withContext it }
        
        val vs = loadInitialViewState()
        val html = vs.toString() // We need the HTML from initial load
        
        // Actually fetch the page again to get the district dropdown options
        val req = Request.Builder()
            .url("$BASE$ROR_VIEW?lang=eng")
            .header("User-Agent", UA)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .build()
        
        val resp = client.newCall(req).execute()
        if (!resp.isSuccessful) throw IllegalStateException("Failed to load districts: HTTP ${resp.code}")
        val html = resp.body?.string().orEmpty()
        
        // Extract district options from dropdown
        val districts = mutableListOf<OdishaDistrict>()
        val optionRegex = Regex("""<option\s+value="([^"]*)"[^>]*>([^<]+)</option>""")
        val selectMatch = Regex("""(?s)<select[^>]*id="[^"]*ddlDistrict[^"]*"[^>]*>.*?</select>""").find(html)
        val selectHtml = selectMatch?.value ?: html
        
        for (match in optionRegex.findAll(selectHtml)) {
            val code = match.groupValues[1]
            val name = match.groupValues[2].trim()
            if (code.isNotEmpty() && name.isNotEmpty() && !code.equals("0", ignoreCase = true)) {
                districts.add(OdishaDistrict(code, name, name))
            }
        }
        
        cachedDistricts = districts.sortedBy { it.nameEn }
        cachedDistricts!!
    }

    /** Gets tahasils for a district */
    suspend fun getTahasils(districtCode: String): List<OdishaTahasil> = withContext(Dispatchers.IO) {
        val key = districtCode
        cachedDistrictsWithTahasils?.get(key)?.let { return@withContext it }
        
        val vs = loadInitialViewState()
        val (newVs, html) = postSelectDistrict(vs, districtCode)
        
        // Extract tahasil options
        val tahasils = mutableListOf<OdishaTahasil>()
        val optionRegex = Regex("""<option\s+value="([^"]*)"[^>]*>([^<]+)</option>""")
        val selectMatch = Regex("""(?s)<select[^>]*id="[^"]*ddlTahasil[^"]*"[^>]*>.*?</select>""").find(html)
        val selectHtml = selectMatch?.value ?: html
        
        for (match in optionRegex.findAll(selectHtml)) {
            val code = match.groupValues[1]
            val name = match.groupValues[2].trim()
            if (code.isNotEmpty() && name.isNotEmpty() && !code.equals("0", ignoreCase = true)) {
                tahasils.add(OdishaTahasil(code, name, name))
            }
        }
        
        val result = tahasils.sortedBy { it.nameEn }
        if (cachedDistrictsWithTahasils == null) cachedDistrictsWithTahasils = mutableMapOf()
        cachedDistrictsWithTahasils!![key] = result
        result
    }

    /** Gets villages for a tahasil */
    suspend fun getVillages(districtCode: String, tahasilCode: String): List<OdishaVillage> = withContext(Dispatchers.IO) {
        val vs = loadInitialViewState()
        val (vsAfterDistrict, _) = postSelectDistrict(vs, districtCode)
        val (vsAfterTahasil, html) = postSelectTahasil(vsAfterDistrict, tahasilCode)
        
        // Extract village options
        val villages = mutableListOf<OdishaVillage>()
        val optionRegex = Regex("""<option\s+value="([^"]*)"[^>]*>([^<]+)</option>""")
        val selectMatch = Regex("""(?s)<select[^>]*id="[^"]*ddlVillage[^"]*"[^>]*>.*?</select>""").find(html)
        val selectHtml = selectMatch?.value ?: html
        
        for (match in optionRegex.findAll(selectHtml)) {
            val code = match.groupValues[1]
            val name = match.groupValues[2].trim()
            if (code.isNotEmpty() && name.isNotEmpty() && !code.equals("0", ignoreCase = true)) {
                villages.add(OdishaVillage(code, name, name))
            }
        }
        
        villages.sortedBy { it.nameEn }
    }

    /** Searches RoR by Khata number */
    suspend fun searchByKhata(
        districtCode: String,
        tahasilCode: String,
        villageCode: String,
        khataNo: String
    ): List<OdishaRorRecord> = withContext(Dispatchers.IO) {
        val vs = loadInitialViewState()
        val (vsAfterDistrict, _) = postSelectDistrict(vs, districtCode)
        val (vsAfterTahasil, _) = postSelectTahasil(vsAfterDistrict, tahasilCode)
        val html = postSearchRor(vsAfterTahasil, villageCode, "khata", khataNo)
        parseRorResult(html)
    }

    /** Searches RoR by Plot number */
    suspend fun searchByPlot(
        districtCode: String,
        tahasilCode: String,
        villageCode: String,
        plotNo: String
    ): List<OdishaRorRecord> = withContext(Dispatchers.IO) {
        val vs = loadInitialViewState()
        val (vsAfterDistrict, _) = postSelectDistrict(vs, districtCode)
        val (vsAfterTahasil, _) = postSelectTahasil(vsAfterDistrict, tahasilCode)
        val html = postSearchRor(vsAfterTahasil, villageCode, "plot", plotNo)
        parseRorResult(html)
    }

    /** Searches RoR by tenant name */
    suspend fun searchByName(
        districtCode: String,
        tahasilCode: String,
        villageCode: String,
        name: String
    ): List<OdishaRorRecord> = withContext(Dispatchers.IO) {
        val vs = loadInitialViewState()
        val (vsAfterDistrict, _) = postSelectDistrict(vs, districtCode)
        val (vsAfterTahasil, _) = postSelectTahasil(vsAfterDistrict, tahasilCode)
        val html = postSearchRor(vsAfterTahasil, villageCode, "name", name)
        parseRorResult(html)
    }
}