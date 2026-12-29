package com.bharatinfohub.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class ApiResult<T>(
    val data: T,
    val fromCache: Boolean = false
)

enum class LocalityMatchScope {
    STRICT_DISTRICT,
    STATE_ONLY_FALLBACK,
    NONE
}

data class LocalityFilterResult(
    val items: List<PostOfficeItem>,
    val matchScope: LocalityMatchScope,
    val fromCache: Boolean = false
)

object HttpPool {
    @Volatile
    private var initializedClient: OkHttpClient? = null

    fun init(context: Context) {
        if (initializedClient != null) return
        synchronized(this) {
            if (initializedClient != null) return
            val cacheDir = File(context.applicationContext.cacheDir, "bharat_http_cache")
            initializedClient = OkHttpClient.Builder()
                .cache(Cache(cacheDir, 10L * 1024L * 1024L))
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(18, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }
    }

    val client: OkHttpClient
        get() = initializedClient ?: synchronized(this) {
            initializedClient ?: OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(18, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
                .also { initializedClient = it }
        }

    internal fun applyCachePolicy(
        builder: Request.Builder,
        forceRefresh: Boolean,
        preferCache: Boolean = false
    ): Request.Builder = when {
        forceRefresh -> builder.cacheControl(CacheControl.FORCE_NETWORK)
        preferCache -> builder.cacheControl(CacheControl.FORCE_CACHE)
        else -> builder
    }
}

internal fun normalizeGeoName(raw: String): String =
    raw.replace(Regex("\\s*\\(.*?\\)\\s*"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

private fun normalizeStateForMatch(raw: String): String {
    val clean = normalizeGeoName(raw).lowercase()
    return when (clean) {
        "nct of delhi", "delhi nct" -> "delhi"
        else -> clean
    }
}

// ---------------- 1. All-India Postal PIN (LIVE NATIVE JSON API) ----------------

data class PostOfficeItem(
    val name: String,
    val branchType: String,
    val deliveryStatus: String,
    val block: String,
    val district: String,
    val division: String,
    val region: String,
    val state: String,
    val pincode: String
)

object PostalPinApi {
    private val lookupCache = TtlCache<List<PostOfficeItem>>(24 * 60 * 60 * 1000L, maxEntries = 128)
    private val districtCache = TtlCache<LocalityFilterResult>(24 * 60 * 60 * 1000L, maxEntries = 128)

    fun normalizeQuery(raw: String): String = normalizeGeoName(raw)

    fun parseResponse(jsonText: String): List<PostOfficeItem> {
        if (jsonText.isBlank()) return emptyList()
        val root = try {
            JSONArray(jsonText.trim())
        } catch (_: JSONException) {
            throw IllegalStateException("Malformed response from Postal PIN API")
        }
        if (root.length() == 0) return emptyList()
        val first = root.optJSONObject(0) ?: return emptyList()
        if (!first.optString("Status").equals("Success", ignoreCase = true)) return emptyList()
        val arr = first.optJSONArray("PostOffice") ?: return emptyList()
        val out = ArrayList<PostOfficeItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                PostOfficeItem(
                    name = o.optString("Name").trim(),
                    branchType = o.optString("BranchType").trim(),
                    deliveryStatus = o.optString("DeliveryStatus").trim(),
                    block = o.optString("Block").trim(),
                    district = o.optString("District").trim(),
                    division = o.optString("Division").trim(),
                    region = o.optString("Region").trim(),
                    state = o.optString("State").trim(),
                    pincode = o.optString("Pincode").trim()
                )
            )
        }
        return out
    }

    /**
     * Strictly matches state & district while guarding against blank substrings
     * and reporting whether a state-only fallback was used instead of silently
     * returning unrelated districts.
     */
    fun filterLocalitiesWithScope(
        items: List<PostOfficeItem>,
        stateNameEn: String,
        districtNameEn: String
    ): LocalityFilterResult {
        if (items.isEmpty()) return LocalityFilterResult(emptyList(), LocalityMatchScope.NONE)
        val cleanState = normalizeStateForMatch(stateNameEn)
        val cleanDist = normalizeGeoName(districtNameEn).lowercase()
        if (cleanState.isBlank()) return LocalityFilterResult(emptyList(), LocalityMatchScope.NONE)

        val stateMatched = items.filter { po ->
            val poState = normalizeStateForMatch(po.state)
            poState.isNotBlank() && (poState == cleanState || poState.contains(cleanState) || cleanState.contains(poState))
        }
        if (stateMatched.isEmpty()) return LocalityFilterResult(emptyList(), LocalityMatchScope.NONE)

        if (cleanDist.isNotBlank()) {
            val strict = stateMatched.filter { po ->
                val poDist = normalizeGeoName(po.district).lowercase()
                poDist.isNotBlank() && (poDist == cleanDist || poDist.contains(cleanDist) || cleanDist.contains(poDist))
            }
            if (strict.isNotEmpty()) {
                return LocalityFilterResult(strict, LocalityMatchScope.STRICT_DISTRICT)
            }
        }
        return LocalityFilterResult(stateMatched, LocalityMatchScope.STATE_ONLY_FALLBACK)
    }

    /** Returns only strict state+district matches (empty if strict matching fails). */
    fun filterLocalities(
        items: List<PostOfficeItem>,
        stateNameEn: String,
        districtNameEn: String
    ): List<PostOfficeItem> {
        val result = filterLocalitiesWithScope(items, stateNameEn, districtNameEn)
        return if (result.matchScope == LocalityMatchScope.STRICT_DISTRICT) result.items else emptyList()
    }

    fun groupLabel(item: PostOfficeItem): String {
        val b = item.block.trim()
        if (b.isNotEmpty() && !b.equals("NA", ignoreCase = true)) return b
        val d = item.division.trim()
        if (d.isNotEmpty() && !d.equals("NA", ignoreCase = true)) return d
        return item.district.ifBlank { "General" }
    }

    suspend fun lookupDetailed(
        query: String,
        forceRefresh: Boolean = false,
        allowStaleOffline: Boolean = false
    ): ApiResult<List<PostOfficeItem>> = withContext(Dispatchers.IO) {
        val clean = normalizeQuery(query)
        require(clean.isNotEmpty()) { "Query cannot be empty" }
        val cacheKey = clean.lowercase()
        if (!forceRefresh) {
            lookupCache.getWithMeta(cacheKey, allowStale = allowStaleOffline)?.let {
                return@withContext ApiResult(it.value, fromCache = it.isStale)
            }
        }
        val url = if (clean.matches(Regex("^\\d{6}$"))) {
            "https://api.postalpincode.in/pincode/$clean"
        } else {
            val enc = URLEncoder.encode(clean, "UTF-8")
            "https://api.postalpincode.in/postoffice/$enc"
        }
        val reqBuilder = Request.Builder().url(url).header("Accept", "application/json")
        val req = HttpPool.applyCachePolicy(reqBuilder, forceRefresh, preferCache = allowStaleOffline).build()
        val body = try {
            HttpPool.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("Postal PIN HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }
        } catch (e: Exception) {
            lookupCache.getWithMeta(cacheKey, allowStale = true)?.let {
                return@withContext ApiResult(it.value, fromCache = true)
            }
            throw e
        }
        val parsed = parseResponse(body)
        if (parsed.isNotEmpty()) lookupCache.put(cacheKey, parsed)
        ApiResult(parsed, fromCache = allowStaleOffline && parsed.isNotEmpty())
    }

    suspend fun lookup(query: String, forceRefresh: Boolean = false): List<PostOfficeItem> =
        lookupDetailed(query, forceRefresh = forceRefresh).data

    suspend fun localitiesForDistrictDetailed(
        stateNameEn: String,
        districtNameEn: String,
        forceRefresh: Boolean = false,
        allowStaleOffline: Boolean = false
    ): LocalityFilterResult = withContext(Dispatchers.IO) {
        val cleanState = normalizeGeoName(stateNameEn)
        val cleanDist = normalizeGeoName(districtNameEn)
        if (cleanState.isBlank() || cleanDist.isBlank()) {
            return@withContext LocalityFilterResult(emptyList(), LocalityMatchScope.NONE)
        }
        val key = "${cleanState.lowercase()}|${cleanDist.lowercase()}"
        if (!forceRefresh) {
            districtCache.getWithMeta(key, allowStale = allowStaleOffline)?.let {
                return@withContext it.value.copy(fromCache = it.isStale)
            }
        }
        val raw = lookupDetailed(cleanDist, forceRefresh = forceRefresh, allowStaleOffline = allowStaleOffline)
        val filtered = filterLocalitiesWithScope(raw.data, cleanState, cleanDist)
        val sorted = filtered.copy(
            items = filtered.items.sortedWith(compareBy({ groupLabel(it) }, { it.name })),
            fromCache = raw.fromCache
        )
        if (sorted.items.isNotEmpty()) {
            districtCache.put(key, sorted.copy(fromCache = false))
        }
        sorted
    }

    suspend fun localitiesForDistrict(
        stateNameEn: String,
        districtNameEn: String,
        forceRefresh: Boolean = false
    ): List<PostOfficeItem> =
        localitiesForDistrictDetailed(stateNameEn, districtNameEn, forceRefresh = forceRefresh).items
}

// ---------------- 2. All-India Bank IFSC (LIVE NATIVE JSON API) ----------------

data class IfscDetails(
    val ifsc: String,
    val bank: String,
    val branch: String,
    val address: String,
    val city: String,
    val district: String,
    val state: String,
    val micr: String,
    val contact: String,
    val upi: Boolean,
    val imps: Boolean,
    val neft: Boolean,
    val rtgs: Boolean
)

object IfscApi {
    private val cache = TtlCache<IfscDetails>(7 * 24 * 60 * 60 * 1000L, maxEntries = 128)

    fun parseResponse(jsonText: String): IfscDetails {
        if (jsonText.isBlank()) throw IllegalStateException("Empty response from IFSC API")
        val o = try {
            JSONObject(jsonText.trim())
        } catch (_: JSONException) {
            throw IllegalStateException("Malformed response from IFSC API")
        }
        val ifsc = o.optString("IFSC").trim()
        if (ifsc.isEmpty()) throw IllegalStateException("IFSC record missing code")
        return IfscDetails(
            ifsc = ifsc,
            bank = o.optString("BANK").trim(),
            branch = o.optString("BRANCH").trim(),
            address = o.optString("ADDRESS").trim(),
            city = o.optString("CITY").trim(),
            district = o.optString("DISTRICT").trim(),
            state = o.optString("STATE").trim(),
            micr = o.optString("MICR").trim(),
            contact = o.optString("CONTACT").trim(),
            upi = o.optBoolean("UPI", false),
            imps = o.optBoolean("IMPS", false),
            neft = o.optBoolean("NEFT", false),
            rtgs = o.optBoolean("RTGS", false)
        )
    }

    suspend fun lookupDetailed(
        ifscCode: String,
        forceRefresh: Boolean = false,
        allowStaleOffline: Boolean = false
    ): ApiResult<IfscDetails> = withContext(Dispatchers.IO) {
        val clean = ifscCode.trim().uppercase()
        require(clean.matches(Regex("^[A-Z]{4}0[A-Z0-9]{6}$"))) { "Invalid IFSC format" }
        if (!forceRefresh) {
            cache.getWithMeta(clean, allowStale = allowStaleOffline)?.let {
                return@withContext ApiResult(it.value, fromCache = it.isStale)
            }
        }
        val reqBuilder = Request.Builder()
            .url("https://ifsc.razorpay.com/$clean")
            .header("Accept", "application/json")
        val req = HttpPool.applyCachePolicy(reqBuilder, forceRefresh, preferCache = allowStaleOffline).build()
        val body = try {
            HttpPool.client.newCall(req).execute().use { resp ->
                if (resp.code == 404) throw IllegalStateException("IFSC not found")
                if (!resp.isSuccessful) throw IllegalStateException("IFSC HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }
        } catch (e: Exception) {
            cache.getWithMeta(clean, allowStale = true)?.let {
                return@withContext ApiResult(it.value, fromCache = true)
            }
            throw e
        }
        val parsed = parseResponse(body)
        cache.put(clean, parsed)
        ApiResult(parsed, fromCache = allowStaleOffline)
    }

    suspend fun lookup(ifscCode: String, forceRefresh: Boolean = false): IfscDetails =
        lookupDetailed(ifscCode, forceRefresh = forceRefresh).data
}

// ---------------- 3. All-India Live Weather (Open-Meteo, NO KEY) ----------------

data class DailyForecast(
    val date: String,
    val maxTemp: Double,
    val minTemp: Double,
    val rainChance: Int,
    val weatherCode: Int
)

data class WeatherReport(
    val locationLabel: String,
    val currentTemp: Double,
    val windSpeed: Double,
    val currentCode: Int,
    val daily: List<DailyForecast>
)

object WeatherApi {
    private val cache = TtlCache<WeatherReport>(30 * 60 * 1000L, maxEntries = 64)

    fun weatherDescription(code: Int, isHindi: Boolean): String = when (code) {
        0 -> if (isHindi) "साफ़ आसमान" else "Clear sky"
        1, 2, 3 -> if (isHindi) "हल्के बादल" else "Partly cloudy"
        45, 48 -> if (isHindi) "कोहरा" else "Fog"
        51, 53, 55 -> if (isHindi) "बूंदाबांदी" else "Drizzle"
        61, 63, 65 -> if (isHindi) "बारिश" else "Rain"
        71, 73, 75 -> if (isHindi) "बर्फबारी" else "Snowfall"
        80, 81, 82 -> if (isHindi) "तेज़ बौछारें" else "Rain showers"
        95, 96, 99 -> if (isHindi) "आंधी-तूफ़ान" else "Thunderstorm"
        else -> if (isHindi) "सामान्य मौसम" else "Normal"
    }

    /**
     * Picks the best Open-Meteo geocoding result by matching admin1 against the selected state.
     * Prevents disambiguation bugs like Pratapgarh (UP vs RJ) or Bilaspur (HP vs CG).
     */
    fun pickBestPlace(results: JSONArray, stateHint: String?): JSONObject? {
        if (results.length() == 0) return null
        val target = stateHint?.let { normalizeStateForMatch(it) }.orEmpty()
        if (target.isNotBlank()) {
            // 1. Exact admin1 match
            for (i in 0 until results.length()) {
                val candidate = results.optJSONObject(i) ?: continue
                val admin1 = normalizeStateForMatch(candidate.optString("admin1"))
                if (admin1.isNotBlank() && admin1 == target) return candidate
            }
            // 2. Contains match (guards against blank strings)
            for (i in 0 until results.length()) {
                val candidate = results.optJSONObject(i) ?: continue
                val admin1 = normalizeStateForMatch(candidate.optString("admin1"))
                if (admin1.isNotBlank() && (admin1.contains(target) || target.contains(admin1))) {
                    return candidate
                }
            }
        }
        return results.optJSONObject(0)
    }

    fun parseForecast(locationLabel: String, jsonText: String): WeatherReport {
        if (jsonText.isBlank()) throw IllegalStateException("Empty weather response")
        val root = try {
            JSONObject(jsonText.trim())
        } catch (_: JSONException) {
            throw IllegalStateException("Malformed weather response")
        }
        val cur = root.optJSONObject("current_weather")
            ?: throw IllegalStateException("Missing current weather data")
        val dailyObj = root.optJSONObject("daily")
            ?: throw IllegalStateException("Missing daily forecast data")
        val dates = dailyObj.optJSONArray("time") ?: JSONArray()
        val maxArr = dailyObj.optJSONArray("temperature_2m_max") ?: JSONArray()
        val minArr = dailyObj.optJSONArray("temperature_2m_min") ?: JSONArray()
        val rainArr = dailyObj.optJSONArray("precipitation_probability_max")
        val codeArr = dailyObj.optJSONArray("weathercode")
        val days = ArrayList<DailyForecast>(dates.length())
        for (i in 0 until dates.length()) {
            days.add(
                DailyForecast(
                    date = dates.optString(i),
                    maxTemp = maxArr.optDouble(i, 0.0),
                    minTemp = minArr.optDouble(i, 0.0),
                    rainChance = rainArr?.optInt(i, 0) ?: 0,
                    weatherCode = codeArr?.optInt(i, 0) ?: 0
                )
            )
        }
        return WeatherReport(
            locationLabel = locationLabel,
            currentTemp = cur.optDouble("temperature", 0.0),
            windSpeed = cur.optDouble("windspeed", 0.0),
            currentCode = cur.optInt("weathercode", 0),
            daily = days
        )
    }

    suspend fun fetchForCityDetailed(
        cityQuery: String,
        stateHint: String? = null,
        forceRefresh: Boolean = false,
        allowStaleOffline: Boolean = false
    ): ApiResult<WeatherReport> = withContext(Dispatchers.IO) {
        val cleanCity = normalizeGeoName(cityQuery)
        require(cleanCity.isNotEmpty()) { "City cannot be empty" }
        val cleanState = stateHint?.let { normalizeStateForMatch(it) }.orEmpty()
        val key = "${cleanCity.lowercase()}|$cleanState"
        if (!forceRefresh) {
            cache.getWithMeta(key, allowStale = allowStaleOffline)?.let {
                return@withContext ApiResult(it.value, fromCache = it.isStale)
            }
        }
        try {
            val q = URLEncoder.encode(cleanCity, "UTF-8")
            val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=$q&count=5&countryCode=IN"
            val geoReq = HttpPool.applyCachePolicy(
                Request.Builder().url(geoUrl).header("Accept", "application/json"),
                forceRefresh,
                preferCache = allowStaleOffline
            ).build()
            val geoBody = HttpPool.client.newCall(geoReq).execute().use { r ->
                if (!r.isSuccessful) throw IllegalStateException("Geocoding HTTP ${r.code}")
                r.body?.string().orEmpty()
            }
            val geoJson = try {
                JSONObject(geoBody.trim())
            } catch (_: JSONException) {
                throw IllegalStateException("Malformed geocoding response")
            }
            val results = geoJson.optJSONArray("results")
                ?: throw IllegalStateException("Location not found in India")
            val place = pickBestPlace(results, stateHint)
                ?: throw IllegalStateException("Location not found in India")
            val lat = place.getDouble("latitude")
            val lon = place.getDouble("longitude")
            val label = listOfNotNull(
                place.optString("name").takeIf { it.isNotBlank() },
                place.optString("admin1").takeIf { it.isNotBlank() }
            ).joinToString(", ")

            val fcUrl =
                "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current_weather=true&daily=temperature_2m_max,temperature_2m_min," +
                    "precipitation_probability_max,weathercode&timezone=Asia%2FKolkata"
            val fcReq = HttpPool.applyCachePolicy(
                Request.Builder().url(fcUrl).header("Accept", "application/json"),
                forceRefresh,
                preferCache = allowStaleOffline
            ).build()
            val fcBody = HttpPool.client.newCall(fcReq).execute().use { r ->
                if (!r.isSuccessful) throw IllegalStateException("Weather HTTP ${r.code}")
                r.body?.string().orEmpty()
            }
            val report = parseForecast(label, fcBody)
            cache.put(key, report)
            ApiResult(report, fromCache = allowStaleOffline)
        } catch (e: Exception) {
            cache.getWithMeta(key, allowStale = true)?.let {
                return@withContext ApiResult(it.value, fromCache = true)
            }
            throw e
        }
    }

    suspend fun fetchForCity(cityQuery: String, stateHint: String? = null): WeatherReport =
        fetchForCityDetailed(cityQuery, stateHint).data
}

// ---------------- 4. UP Bhulekh Live Native JSON API (NO WEBVIEW) ----------------

data class UpDistrict(val code: String, val hi: String, val en: String)
data class UpTehsil(val code: String, val hi: String, val en: String)
data class UpVillage(val code: String, val hi: String, val en: String, val pargana: String)
data class UpRecordRow(
    val name: String,
    val father: String,
    val khata: String,
    val khasra: String,
    val area: String,
    val uniqueCode: String
)

data class UpKhasraEntry(
    val khasraNo: String,
    val areaHectare: String
)

data class UpOwnerEntry(
    val index: Int,
    val name: String,
    val father: String,
    val address: String,
    val share: String? = null,
    val hissa: String? = null
)

data class UpRorSummary(
    val khata: String,
    val uniqueCode: String,
    val landTypes: List<String>,
    val khasraEntries: List<UpKhasraEntry>,
    val ownerEntries: List<UpOwnerEntry>,
    val orders: List<String>,
    val remarks: List<String>,
    val revenue: String
) {
    fun formatKhasra(entry: UpKhasraEntry, isHindi: Boolean): String {
        val unit = if (isHindi) "हे०" else "ha"
        return "${entry.khasraNo} — ${entry.areaHectare} $unit"
    }

    fun formatOwner(entry: UpOwnerEntry, isHindi: Boolean): String {
        val main = listOf(entry.name, entry.father, entry.address)
            .filter { it.isNotBlank() }
            .joinToString(" / ")
        val shareLabel = if (isHindi) "अंश" else "Share"
        val unit = if (isHindi) "हे०" else "ha"
        val extra = listOfNotNull(
            entry.share?.let { "$shareLabel: $it" },
            entry.hissa?.let { "$it $unit" }
        ).joinToString(" | ")
        return if (extra.isNotEmpty()) "${entry.index}) $main ($extra)" else "${entry.index}) $main"
    }

    fun khasras(isHindi: Boolean): List<String> = khasraEntries.map { formatKhasra(it, isHindi) }
    fun owners(isHindi: Boolean): List<String> = ownerEntries.map { formatOwner(it, isHindi) }
}

object UpBhulekhNativeApi {
    private const val BASE = "https://upbhulekh.gov.in/WS_bhulekh/api"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36"

    private val tehsilCache = TtlCache<List<UpTehsil>>(7 * 24 * 60 * 60 * 1000L, maxEntries = 80)
    private val villageCache = TtlCache<List<UpVillage>>(7 * 24 * 60 * 60 * 1000L, maxEntries = 128)
    private val searchCache = TtlCache<List<UpRecordRow>>(60 * 60 * 1000L, maxEntries = 64)
    private val rorCache = TtlCache<UpRorSummary>(60 * 60 * 1000L, maxEntries = 64)

    /** Single source of truth for all 75 Uttar Pradesh districts (matches states_districts.json 1-to-1). */
    val districts: List<UpDistrict> = listOf(
        UpDistrict("146", "आगरा", "Agra"),
        UpDistrict("143", "अलीगढ़", "Aligarh"),
        UpDistrict("178", "अम्बेडकर नगर", "Ambedkar Nagar"),
        UpDistrict("203", "अमेठी", "Amethi"),
        UpDistrict("137", "अमरोहा", "Amroha"),
        UpDistrict("162", "औरैया", "Auraiya"),
        UpDistrict("177", "अयोध्या", "Ayodhya"),
        UpDistrict("191", "आजमगढ़", "Azamgarh"),
        UpDistrict("139", "बागपत", "Baghpat"),
        UpDistrict("180", "बहराइच", "Bahraich"),
        UpDistrict("193", "बलिया", "Ballia"),
        UpDistrict("182", "बलरामपुर", "Balrampur"),
        UpDistrict("170", "बाँदा", "Banda"),
        UpDistrict("176", "बाराबंकी", "Barabanki"),
        UpDistrict("150", "बरेली", "Bareilly"),
        UpDistrict("185", "बस्ती", "Basti"),
        UpDistrict("198", "भदोही", "Bhadohi"),
        UpDistrict("134", "बिजनौर", "Bijnor"),
        UpDistrict("149", "बदायूँ", "Budaun"),
        UpDistrict("142", "बुलन्दशहर", "Bulandshahr"),
        UpDistrict("196", "चन्दौली", "Chandauli"),
        UpDistrict("171", "चित्रकूट", "Chitrakoot"),
        UpDistrict("190", "देवरिया", "Deoria"),
        UpDistrict("201", "एटा", "Etah"),
        UpDistrict("161", "इटावा", "Etawah"),
        UpDistrict("159", "फर्रुखाबाद", "Farrukhabad"),
        UpDistrict("172", "फतेहपुर", "Fatehpur"),
        UpDistrict("147", "फिरोजाबाद", "Firozabad"),
        UpDistrict("141", "गौतम बुद्ध नगर", "Gautam Buddha Nagar"),
        UpDistrict("140", "गाजियाबाद", "Ghaziabad"),
        UpDistrict("195", "गाजीपुर", "Ghazipur"),
        UpDistrict("183", "गोण्डा", "Gonda"),
        UpDistrict("188", "गोरखपुर", "Gorakhpur"),
        UpDistrict("168", "हमीरपुर", "Hamirpur"),
        UpDistrict("204", "हापुड़", "Hapur"),
        UpDistrict("155", "हरदोई", "Hardoi"),
        UpDistrict("144", "हाथरस", "Hathras"),
        UpDistrict("165", "जालौन", "Jalaun"),
        UpDistrict("194", "जौनपुर", "Jaunpur"),
        UpDistrict("166", "झाँसी", "Jhansi"),
        UpDistrict("160", "कन्नौज", "Kannauj"),
        UpDistrict("163", "कानपुर देहात", "Kanpur Dehat"),
        UpDistrict("164", "कानपुर नगर", "Kanpur Nagar"),
        UpDistrict("202", "कासगंज", "Kasganj"),
        UpDistrict("174", "कौशाम्बी", "Kaushambi"),
        UpDistrict("189", "कुशीनगर", "Kushinagar"),
        UpDistrict("153", "खीरी", "Lakhimpur Kheri"),
        UpDistrict("167", "ललितपुर", "Lalitpur"),
        UpDistrict("157", "लखनऊ", "Lucknow"),
        UpDistrict("187", "महराजगंज", "Maharajganj"),
        UpDistrict("169", "महोबा", "Mahoba"),
        UpDistrict("148", "मैनपुरी", "Mainpuri"),
        UpDistrict("145", "मथुरा", "Mathura"),
        UpDistrict("192", "मऊ", "Mau"),
        UpDistrict("138", "मेरठ", "Meerut"),
        UpDistrict("199", "मिर्जापुर", "Mirzapur"),
        UpDistrict("135", "मुरादाबाद", "Moradabad"),
        UpDistrict("133", "मुजफ्फरनगर", "Muzaffarnagar"),
        UpDistrict("151", "पीलीभीत", "Pilibhit"),
        UpDistrict("173", "प्रतापगढ़", "Pratapgarh"),
        UpDistrict("175", "प्रयागराज", "Prayagraj"),
        UpDistrict("158", "रायबरेली", "Raebareli"),
        UpDistrict("136", "रामपुर", "Rampur"),
        UpDistrict("132", "सहारनपुर", "Saharanpur"),
        UpDistrict("205", "सम्भल", "Sambhal"),
        UpDistrict("186", "सन्त कबीर नगर", "Sant Kabir Nagar"),
        UpDistrict("152", "शाहजहाँपुर", "Shahjahanpur"),
        UpDistrict("206", "शामली", "Shamli"),
        UpDistrict("181", "श्रावस्ती", "Shravasti"),
        UpDistrict("184", "सिद्धार्थनगर", "Siddharthnagar"),
        UpDistrict("154", "सीतापुर", "Sitapur"),
        UpDistrict("200", "सोनभद्र", "Sonbhadra"),
        UpDistrict("179", "सुल्तानपुर", "Sultanpur"),
        UpDistrict("156", "उन्नाव", "Unnao"),
        UpDistrict("197", "वाराणसी", "Varanasi")
    ).sortedBy { it.en }

    private val districtsByNormalizedName: Map<String, UpDistrict> =
        districts.associateBy { normalizeGeoName(it.en).lowercase() }

    private val legacyNameMap: Map<String, String> = mapOf(
        "allahabad" to "prayagraj",
        "faizabad" to "ayodhya",
        "kanshiram nagar" to "kasganj",
        "shamali" to "shamli",
        "prabuddh nagar" to "shamli",
        "sant ravidas nagar" to "bhadohi",
        "jp nagar" to "amroha",
        "j.p. nagar" to "amroha",
        "jyotiba phule nagar" to "amroha",
        "lakhimpur - kheri" to "lakhimpur kheri",
        "kheri" to "lakhimpur kheri",
        "siddharth nagar" to "siddharthnagar",
        "rae bareli" to "raebareli",
        "badaun" to "budaun"
    )

    fun findByName(name: String): UpDistrict? {
        val norm = normalizeGeoName(name).lowercase()
        if (norm.isBlank()) return null
        districtsByNormalizedName[norm]?.let { return it }
        legacyNameMap[norm]?.let { return districtsByNormalizedName[it] }
        return null
    }

    private suspend fun postJson(
        path: String,
        fields: Map<String, String>,
        forceRefresh: Boolean
    ): String = withContext(Dispatchers.IO) {
        val payload = JSONObject()
        fields.forEach { (k, v) -> payload.put(k, v) }
        val reqBuilder = Request.Builder()
            .url("$BASE$path")
            .header("User-Agent", UA)
            .header("Origin", "https://upbhulekh.gov.in")
            .header("Referer", "https://upbhulekh.gov.in/")
            .header("Accept", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA))
        if (forceRefresh) reqBuilder.cacheControl(CacheControl.FORCE_NETWORK)
        HttpPool.client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("UP Bhulekh HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
    }

    private fun parseJsonArraySafe(raw: String, label: String): JSONArray {
        if (raw.isBlank()) return JSONArray()
        return try {
            JSONArray(raw.trim())
        } catch (_: JSONException) {
            throw IllegalStateException("Malformed UP Bhulekh $label response")
        }
    }

    suspend fun tehsils(
        districtCode: String,
        forceRefresh: Boolean = false,
        allowStaleOffline: Boolean = false
    ): List<UpTehsil> {
        if (!forceRefresh) {
            tehsilCache.getWithMeta(districtCode, allowStale = allowStaleOffline)?.let { return it.value }
        }
        val raw = try {
            postJson("/tehsils", mapOf("districtCode" to districtCode), forceRefresh)
        } catch (e: Exception) {
            tehsilCache.getWithMeta(districtCode, allowStale = true)?.let { return it.value }
            throw e
        }
        val arr = parseJsonArraySafe(raw, "tehsils")
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            UpTehsil(
                code = o.optString("tehsil_code_census").trim(),
                hi = o.optString("tname").trim(),
                en = o.optString("tname_eng").trim()
            )
        }.sortedBy { it.hi }.also { if (it.isNotEmpty()) tehsilCache.put(districtCode, it) }
    }

    suspend fun villages(
        districtCode: String,
        tehsilCode: String,
        forceRefresh: Boolean = false,
        allowStaleOffline: Boolean = false
    ): List<UpVillage> {
        val key = "$districtCode|$tehsilCode"
        if (!forceRefresh) {
            villageCache.getWithMeta(key, allowStale = allowStaleOffline)?.let { return it.value }
        }
        val raw = try {
            postJson(
                "/villagesRtk",
                mapOf("districtCode" to districtCode, "tehsilCode" to tehsilCode),
                forceRefresh
            )
        } catch (e: Exception) {
            villageCache.getWithMeta(key, allowStale = true)?.let { return it.value }
            throw e
        }
        val arr = parseJsonArraySafe(raw, "villages")
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            UpVillage(
                code = o.optString("village_code_census").trim(),
                hi = o.optString("vname").trim(),
                en = o.optString("vname_eng").trim(),
                pargana = o.optString("pname").trim()
            )
        }.sortedBy { it.hi }.also { if (it.isNotEmpty()) villageCache.put(key, it) }
    }

    private fun parseRecords(raw: String): List<UpRecordRow> {
        val arr = parseJsonArraySafe(raw, "search")
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            UpRecordRow(
                name = o.optString("name").trim(),
                father = o.optString("father").trim(),
                khata = o.optString("khata_number").trim(),
                khasra = o.optString("khasra_no").trim(),
                area = o.optString("area").trim(),
                uniqueCode = o.optString("unique_code").trim()
            )
        }
    }

    suspend fun searchDetailed(
        districtCode: String,
        villageCode: String,
        query: String,
        mode: String,
        forceRefresh: Boolean = false,
        allowStaleOffline: Boolean = false
    ): ApiResult<List<UpRecordRow>> {
        val q = query.trim()
        val key = "$districtCode|$villageCode|$mode|$q"
        if (!forceRefresh) {
            searchCache.getWithMeta(key, allowStale = allowStaleOffline)?.let {
                return ApiResult(it.value, fromCache = it.isStale)
            }
        }
        val res = try {
            when (mode) {
                "gata" -> parseRecords(
                    postJson(
                        "/uniqueCode",
                        mapOf("villageCodeCensus" to villageCode, "khataNumber" to q, "eDCC" to districtCode),
                        forceRefresh
                    )
                )
                "khata" -> parseRecords(
                    postJson(
                        "/uniqueCodek",
                        mapOf(
                            "villageCode" to villageCode,
                            "khataNumber" to q.padStart(5, '0'),
                            "districtCode" to districtCode
                        ),
                        forceRefresh
                    )
                )
                else -> parseRecords(
                    postJson(
                        "/uniqueCoden",
                        mapOf("villageCode" to villageCode, "name" to q, "districtCode" to districtCode),
                        forceRefresh
                    )
                )
            }
        } catch (e: Exception) {
            searchCache.getWithMeta(key, allowStale = true)?.let {
                return ApiResult(it.value, fromCache = true)
            }
            throw e
        }
        if (res.isNotEmpty()) searchCache.put(key, res)
        return ApiResult(res, fromCache = false)
    }

    suspend fun search(
        districtCode: String,
        villageCode: String,
        query: String,
        mode: String,
        forceRefresh: Boolean = false
    ): List<UpRecordRow> = searchDetailed(districtCode, villageCode, query, mode, forceRefresh).data

    fun parseRorJson(khata: String, uniqueCode: String, raw: String): UpRorSummary {
        if (raw.isBlank()) throw IllegalStateException("Empty UP Bhulekh RoR response")
        val obj = try {
            JSONObject(raw.trim())
        } catch (_: JSONException) {
            throw IllegalStateException("Malformed UP Bhulekh RoR response")
        }
        val landTypes = mutableListOf<String>()
        obj.optJSONArray("landDesc")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val s = "${o.optString("land_type")} ${o.optString("land_type_desc")}".trim()
                if (s.isNotEmpty()) landTypes.add(s)
            }
        }
        val khasraEntries = mutableListOf<UpKhasraEntry>()
        obj.optJSONArray("khasra")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                khasraEntries.add(
                    UpKhasraEntry(
                        khasraNo = o.optString("khasra_no").trim(),
                        areaHectare = o.optString("area").trim()
                    )
                )
            }
        }
        val ownerEntries = mutableListOf<UpOwnerEntry>()
        obj.optJSONObject("response1")?.optJSONArray("data")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                ownerEntries.add(
                    UpOwnerEntry(
                        index = i + 1,
                        name = o.optString("name").trim(),
                        father = o.optString("father").trim(),
                        address = o.optString("address").trim(),
                        share = o.optString("share").trim().takeIf { it.isNotEmpty() && it != "-" },
                        hissa = o.optString("hissa").trim().takeIf { it.isNotEmpty() && it != "0" }
                    )
                )
            }
        }
        val orders = mutableListOf<String>()
        obj.optJSONObject("cnameResponse1")?.optJSONArray("data")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val line = listOf(
                    o.optString("designation"),
                    o.optString("order_no"),
                    o.optString("order_date"),
                    o.optString("transfer_type_desc")
                ).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" / ")
                if (line.isNotBlank()) orders.add(line)
            }
        }
        val remarks = mutableListOf<String>()
        for (k in listOf("remark", "remark1", "remarkCompliance", "remarksNotRelated")) {
            obj.optJSONObject(k)?.optJSONArray("data")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val t = arr.optJSONObject(i)?.optString("remark_desc")?.trim().orEmpty()
                    if (t.isNotBlank()) remarks.add(t)
                }
            }
        }
        var rev = ""
        obj.optJSONArray("lr_payblexDTOs")?.let { arr ->
            if (arr.length() > 0) rev = arr.optJSONObject(0)?.optString("land_revenue_payable")?.trim().orEmpty()
        }
        return UpRorSummary(khata, uniqueCode, landTypes, khasraEntries, ownerEntries, orders, remarks, rev)
    }

    suspend fun rorDetailDetailed(
        districtCode: String,
        tehsilCode: String,
        villageCode: String,
        khata: String,
        uniqueCode: String,
        forceRefresh: Boolean = false,
        allowStaleOffline: Boolean = false
    ): ApiResult<UpRorSummary> {
        val key = "$districtCode|$tehsilCode|$villageCode|$khata|$uniqueCode"
        if (!forceRefresh) {
            rorCache.getWithMeta(key, allowStale = allowStaleOffline)?.let {
                return ApiResult(it.value, fromCache = it.isStale)
            }
        }
        val raw = try {
            postJson(
                "/ror",
                mapOf(
                    "districtCode" to districtCode,
                    "tehsilCode" to tehsilCode,
                    "villageCode" to villageCode,
                    "khataNumber" to khata,
                    "uniqueCode" to uniqueCode
                ),
                forceRefresh
            )
        } catch (e: Exception) {
            rorCache.getWithMeta(key, allowStale = true)?.let {
                return ApiResult(it.value, fromCache = true)
            }
            throw e
        }
        val parsed = parseRorJson(khata, uniqueCode, raw)
        rorCache.put(key, parsed)
        return ApiResult(parsed, fromCache = false)
    }

    suspend fun rorDetail(
        districtCode: String,
        tehsilCode: String,
        villageCode: String,
        khata: String,
        uniqueCode: String,
        forceRefresh: Boolean = false
    ): UpRorSummary =
        rorDetailDetailed(districtCode, tehsilCode, villageCode, khata, uniqueCode, forceRefresh).data
}
