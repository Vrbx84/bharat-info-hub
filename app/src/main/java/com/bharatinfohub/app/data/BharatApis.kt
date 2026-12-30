package com.bharatinfohub.app.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random

data class ApiResult<T>(
    val data: T,
    val fromCache: Boolean = false,
    val sourceLabel: String = ""
)

enum class LocalityMatchScope {
    STRICT_DISTRICT,
    STATE_ONLY_FALLBACK,
    NONE
}

data class LocalityFilterResult(
    val items: List<PostOfficeItem>,
    val matchScope: LocalityMatchScope,
    val fromCache: Boolean = false,
    val sourceLabel: String = ""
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
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(22, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }
    }

    val client: OkHttpClient
        get() = initializedClient ?: synchronized(this) {
            initializedClient ?: OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(22, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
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
    raw.replace(Regex("\\s+\\((UT|NCT)\\)\\s*$"), "")
        .replace(Regex("\\s+"), " ")
        .trim()

private fun normalizeStateForMatch(raw: String): String {
    val clean = normalizeGeoName(raw).lowercase()
    return when (clean) {
        "nct of delhi", "delhi nct" -> "delhi"
        else -> clean
    }
}

// ---------------- 1. All-India Postal PIN (OFFLINE SQLite FIRST + Live Alias Fallback) ----------------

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
    private const val TTL_MS = 24 * 60 * 60 * 1000L
    private const val STALE_MS = 30 * 24 * 60 * 60 * 1000L
    private val lookupCache = TtlCache<List<PostOfficeItem>>(TTL_MS, maxEntries = 128)
    private val districtCache = TtlCache<LocalityFilterResult>(TTL_MS, maxEntries = 128)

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

    /** Deduplicates merged post-office lists across primary & alias lookups. */
    fun mergeAndDeduplicate(groups: List<List<PostOfficeItem>>): List<PostOfficeItem> {
        val seen = LinkedHashSet<String>()
        val out = ArrayList<PostOfficeItem>()
        for (list in groups) {
            for (po in list) {
                val key = "${po.pincode}|${po.name.lowercase()}|${GeoRepository.normAlnum(po.district)}|${GeoRepository.normAlnum(po.state)}"
                if (seen.add(key)) out.add(po)
            }
        }
        return out
    }

    /**
     * Strictly matches state & district (including optional alias candidates and alphanumeric
     * space-collapse matching like "Ahmednagar" == "Ahmed Nagar") while guarding against blank
     * substrings and reporting whether a state-only fallback was used.
     */
    fun filterLocalitiesWithScope(
        items: List<PostOfficeItem>,
        stateNameEn: String,
        districtNameEn: String,
        districtAliases: List<String> = emptyList()
    ): LocalityFilterResult {
        if (items.isEmpty()) return LocalityFilterResult(emptyList(), LocalityMatchScope.NONE)
        val cleanState = normalizeStateForMatch(stateNameEn)
        if (cleanState.isBlank()) return LocalityFilterResult(emptyList(), LocalityMatchScope.NONE)

        val stateMatched = items.filter { po ->
            val poState = normalizeStateForMatch(po.state)
            poState.isNotBlank() && (poState == cleanState || poState.contains(cleanState) || cleanState.contains(poState))
        }
        if (stateMatched.isEmpty()) return LocalityFilterResult(emptyList(), LocalityMatchScope.NONE)

        val candidateNorms = (listOf(districtNameEn) + districtAliases)
            .map { GeoRepository.normAlnum(it) }
            .filter { it.isNotBlank() }
            .toSet()

        if (candidateNorms.isNotEmpty()) {
            fun matchesNorm(candidate: String): Boolean =
                candidate.length >= 4 && candidateNorms.any { cn ->
                    cn.length >= 4 && (candidate.contains(cn) || cn.contains(candidate))
                }
            val strict = stateMatched.filter { po ->
                val poNorm = GeoRepository.normAlnum(po.district)
                val poBlockNorm = GeoRepository.normAlnum(po.block)
                val poNameNorm = GeoRepository.normAlnum(po.name)
                (poNorm.isNotBlank() && (poNorm in candidateNorms || matchesNorm(poNorm))) ||
                    (poBlockNorm.isNotBlank() && (poBlockNorm in candidateNorms || matchesNorm(poBlockNorm))) ||
                    (poNameNorm.isNotBlank() && (poNameNorm in candidateNorms || matchesNorm(poNameNorm)))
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
        districtNameEn: String,
        districtAliases: List<String> = emptyList()
    ): List<PostOfficeItem> {
        val result = filterLocalitiesWithScope(items, stateNameEn, districtNameEn, districtAliases)
        return if (result.matchScope == LocalityMatchScope.STRICT_DISTRICT) result.items else emptyList()
    }

    fun groupLabel(item: PostOfficeItem): String {
        val b = item.block.trim()
        if (b.isNotEmpty() && !b.equals("NA", ignoreCase = true)) return b
        val d = item.division.trim()
        if (d.isNotEmpty() && !d.equals("NA", ignoreCase = true)) return d
        return item.district.ifBlank { "General" }
    }

    /**
     * Reusable bidirectional alias-fallback executor (unit-testable without network!).
     * Tries the primary query first; if it returns 0 items, retries every alias candidate
     * and merges/deduplicates all hits.
     */
    suspend fun lookupWithAliases(
        primary: String,
        aliases: List<String>,
        fetcher: suspend (String) -> List<PostOfficeItem>
    ): List<PostOfficeItem> {
        val seenTerms = LinkedHashSet<String>()
        val terms = (listOf(primary) + aliases).map { normalizeQuery(it) }.filter { it.isNotEmpty() && seenTerms.add(it.lowercase()) }
        if (terms.isEmpty()) return emptyList()
        val first = fetcher(terms.first())
        if (first.isNotEmpty()) return mergeAndDeduplicate(listOf(first))
        val collected = ArrayList<List<PostOfficeItem>>()
        for (alt in terms.drop(1)) {
            val res = runCatching { fetcher(alt) }.getOrDefault(emptyList())
            if (res.isNotEmpty()) collected.add(res)
        }
        return mergeAndDeduplicate(collected)
    }

    private suspend fun fetchLiveSingle(term: String, forceRefresh: Boolean): List<PostOfficeItem> {
        val clean = normalizeQuery(term)
        val diskKey = "pin_live:${clean.lowercase()}"
        val url = if (clean.matches(Regex("^\\d{6}$"))) {
            "https://api.postalpincode.in/pincode/$clean"
        } else {
            val enc = URLEncoder.encode(clean, "UTF-8").replace("+", "%20")
            "https://api.postalpincode.in/postoffice/$enc"
        }
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "BharatInfoHub/2.0")
        val req = HttpPool.applyCachePolicy(reqBuilder, forceRefresh, preferCache = false).build()
        val body = HttpPool.client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Postal PIN HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        val parsed = parseResponse(body)
        if (parsed.isNotEmpty()) {
            DiskJsonCache.getInstance()?.put(diskKey, body)
        }
        return parsed
    }

    suspend fun lookupDetailed(
        query: String,
        forceRefresh: Boolean = false,
        allowStaleOffline: Boolean = false,
        extraAliases: List<String> = emptyList()
    ): ApiResult<List<PostOfficeItem>> = withContext(Dispatchers.IO) {
        val clean = normalizeQuery(query)
        require(clean.isNotEmpty()) { "Query cannot be empty" }
        val isPin = clean.matches(Regex("^\\d{6}$"))
        val aliases = if (isPin) emptyList() else {
            (extraAliases + GeoRepository.globalDistrictAliases(clean)).distinct()
        }
        val cacheKey = clean.lowercase()

        // 1. Offline SQLite directory FIRST (instant ~5 ms, zero network dependency!)
        if (!forceRefresh) {
            val local = runCatching { OfflinePincodeDb.lookupPinOrArea(clean, aliases) }.getOrDefault(emptyList())
            if (local.isNotEmpty()) {
                return@withContext ApiResult(local, fromCache = true, sourceLabel = "Offline DB")
            }
            lookupCache.getWithMeta(cacheKey, allowStale = allowStaleOffline)?.let {
                return@withContext ApiResult(it.value, fromCache = it.isStale, sourceLabel = "Cache")
            }
            DiskJsonCache.getInstance()?.get("pin_live:$cacheKey", TTL_MS, allowStale = allowStaleOffline)?.let { hit ->
                val parsed = runCatching { parseResponse(hit.payload) }.getOrDefault(emptyList())
                if (parsed.isNotEmpty()) {
                    lookupCache.put(cacheKey, parsed)
                    return@withContext ApiResult(parsed, fromCache = true, sourceLabel = "Cache")
                }
            }
        }

        // 2. Live India Post API with bidirectional alias fallback
        val live = try {
            lookupWithAliases(clean, aliases) { term -> fetchLiveSingle(term, forceRefresh) }
        } catch (e: Exception) {
            // Fall back to local DB / stale disk cache before surfacing error
            val local = runCatching { OfflinePincodeDb.lookupPinOrArea(clean, aliases) }.getOrDefault(emptyList())
            if (local.isNotEmpty()) {
                return@withContext ApiResult(local, fromCache = true, sourceLabel = "Offline DB")
            }
            DiskJsonCache.getInstance()?.get("pin_live:$cacheKey", STALE_MS, allowStale = true)?.let { hit ->
                val parsed = runCatching { parseResponse(hit.payload) }.getOrDefault(emptyList())
                if (parsed.isNotEmpty()) return@withContext ApiResult(parsed, fromCache = true, sourceLabel = "Cache")
            }
            lookupCache.getWithMeta(cacheKey, allowStale = true)?.let {
                return@withContext ApiResult(it.value, fromCache = true, sourceLabel = "Cache")
            }
            throw e
        }

        if (live.isNotEmpty()) {
            lookupCache.put(cacheKey, live)
            return@withContext ApiResult(live, fromCache = false, sourceLabel = "India Post Live")
        }

        // 3. Even on forceRefresh, if live returned 0, check offline DB
        val localFallback = runCatching { OfflinePincodeDb.lookupPinOrArea(clean, aliases) }.getOrDefault(emptyList())
        if (localFallback.isNotEmpty()) {
            ApiResult(localFallback, fromCache = true, sourceLabel = "Offline DB")
        } else {
            ApiResult(emptyList(), fromCache = false, sourceLabel = "India Post Live")
        }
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
        val stateEntry = GeoRepository.findState(cleanState)
        val aliases = stateEntry?.let { GeoRepository.aliasCandidates(it, cleanDist) }?.drop(1).orEmpty()
        val key = "${cleanState.lowercase()}|${cleanDist.lowercase()}"

        if (!forceRefresh) {
            districtCache.getWithMeta(key, allowStale = allowStaleOffline)?.let {
                return@withContext it.value.copy(fromCache = it.isStale)
            }
            // Instant Offline SQLite directory FIRST!
            if (stateEntry != null) {
                // Pass canonical stateEntry.nameEn (with (UT)/(NCT) intact) so the DB state
                // lookup can normalize properly; never pass the stripped cleanState.
                val local = runCatching { OfflinePincodeDb.localitiesForDistrict(stateEntry, cleanDist) }.getOrNull()
                if (local != null && local.items.isNotEmpty() &&
                    local.matchScope != LocalityMatchScope.NONE
                ) {
                    val sorted = local.copy(
                        items = local.items.sortedWith(compareBy({ groupLabel(it) }, { it.name })),
                        sourceLabel = "Offline DB"
                    )
                    districtCache.put(key, sorted)
                    return@withContext sorted
                }
            }
        }

        // Live API with bidirectional district alias fallback
        val liveResult = try {
            val raw = lookupDetailed(cleanDist, forceRefresh = forceRefresh, allowStaleOffline = allowStaleOffline, extraAliases = aliases)
            val filtered = filterLocalitiesWithScope(raw.data, cleanState, cleanDist, aliases)
            filtered.copy(
                items = filtered.items.sortedWith(compareBy({ groupLabel(it) }, { it.name })),
                fromCache = raw.fromCache,
                sourceLabel = raw.sourceLabel
            )
        } catch (e: Exception) {
            if (stateEntry != null) {
                val local = runCatching { OfflinePincodeDb.localitiesForDistrict(stateEntry, cleanDist) }.getOrNull()
                if (local != null && local.items.isNotEmpty()) {
                    return@withContext local.copy(
                        items = local.items.sortedWith(compareBy({ groupLabel(it) }, { it.name })),
                        fromCache = true,
                        sourceLabel = "Offline DB"
                    )
                }
            }
            throw e
        }

        if (liveResult.items.isNotEmpty()) {
            districtCache.put(key, liveResult)
        }
        liveResult
    }

    suspend fun localitiesForDistrict(
        stateNameEn: String,
        districtNameEn: String,
        forceRefresh: Boolean = false
    ): List<PostOfficeItem> =
        localitiesForDistrictDetailed(stateNameEn, districtNameEn, forceRefresh = forceRefresh).items
}

// ---------------- 2. All-India Bank IFSC (LIVE NATIVE JSON API + Disk Cache) ----------------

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
    private const val TTL_MS = 7 * 24 * 60 * 60 * 1000L
    private val cache = TtlCache<IfscDetails>(TTL_MS, maxEntries = 128)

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
        val diskKey = "ifsc:$clean"
        if (!forceRefresh) {
            cache.getWithMeta(clean, allowStale = allowStaleOffline)?.let {
                return@withContext ApiResult(it.value, fromCache = it.isStale, sourceLabel = "Cache")
            }
            DiskJsonCache.getInstance()?.get(diskKey, TTL_MS, allowStale = allowStaleOffline)?.let { hit ->
                val parsed = runCatching { parseResponse(hit.payload) }.getOrNull()
                if (parsed != null) {
                    cache.put(clean, parsed)
                    return@withContext ApiResult(parsed, fromCache = hit.isStale, sourceLabel = "Cache")
                }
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
            if (e.message == "IFSC not found") throw e
            DiskJsonCache.getInstance()?.get(diskKey, TTL_MS, allowStale = true)?.let { hit ->
                val parsed = runCatching { parseResponse(hit.payload) }.getOrNull()
                if (parsed != null) return@withContext ApiResult(parsed, fromCache = true, sourceLabel = "Cache")
            }
            cache.getWithMeta(clean, allowStale = true)?.let {
                return@withContext ApiResult(it.value, fromCache = true, sourceLabel = "Cache")
            }
            throw e
        }
        val parsed = parseResponse(body)
        cache.put(clean, parsed)
        DiskJsonCache.getInstance()?.put(diskKey, body)
        ApiResult(parsed, fromCache = allowStaleOffline, sourceLabel = "Razorpay IFSC")
    }

    suspend fun lookup(ifscCode: String, forceRefresh: Boolean = false): IfscDetails =
        lookupDetailed(ifscCode, forceRefresh = forceRefresh).data
}

// ---------------- 3. All-India Live Weather (Open-Meteo PRIMARY + wttr.in FALLBACK + Disk Cache) ----------------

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
    val daily: List<DailyForecast>,
    val provider: String = "Open-Meteo"
)

object WeatherApi {
    private const val TTL_MS = 30 * 60 * 1000L
    private val cache = TtlCache<WeatherReport>(TTL_MS, maxEntries = 64)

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

    /** Maps wttr.in WorldWeatherOnline numeric codes to WMO codes used by weatherDescription(). */
    fun wttrCodeToWmo(wttrCode: Int): Int = when (wttrCode) {
        113 -> 0
        116, 119, 122 -> 2
        143, 149, 248, 260 -> 45
        176, 263, 266, 281, 284, 353 -> 51
        179, 182, 185, 227, 230, 323, 326, 329, 332, 335, 338, 368, 371 -> 71
        293, 296, 299, 302, 305, 308, 311, 314, 317, 320, 350, 362, 365 -> 61
        356, 359 -> 80
        200, 386, 389, 392, 395 -> 95
        else -> 1
    }

    fun pickBestPlace(results: JSONArray, stateHint: String?): JSONObject? {
        if (results.length() == 0) return null
        val target = stateHint?.let { normalizeStateForMatch(it) }.orEmpty()
        if (target.isNotBlank()) {
            for (i in 0 until results.length()) {
                val candidate = results.optJSONObject(i) ?: continue
                val admin1 = normalizeStateForMatch(candidate.optString("admin1"))
                if (admin1.isNotBlank() && admin1 == target) return candidate
            }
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
            daily = days,
            provider = "Open-Meteo"
        )
    }

    fun parseWttrForecast(fallbackLabel: String, jsonText: String): WeatherReport {
        if (jsonText.isBlank()) throw IllegalStateException("Empty wttr.in response")
        val root = try {
            JSONObject(jsonText.trim())
        } catch (_: JSONException) {
            throw IllegalStateException("Malformed wttr.in response")
        }
        val curArr = root.optJSONArray("current_condition")
        val cur = curArr?.optJSONObject(0) ?: throw IllegalStateException("Missing current_condition")
        val area = root.optJSONArray("nearest_area")?.optJSONObject(0)
        val areaName = area?.optJSONArray("areaName")?.optJSONObject(0)?.optString("value").orEmpty().trim()
        val regionName = area?.optJSONArray("region")?.optJSONObject(0)?.optString("value").orEmpty().trim()
        val label = listOf(areaName, regionName).filter { it.isNotBlank() }.joinToString(", ")
            .ifBlank { fallbackLabel }
        val wArr = root.optJSONArray("weather") ?: JSONArray()
        val days = ArrayList<DailyForecast>(wArr.length())
        for (i in 0 until wArr.length()) {
            val w = wArr.optJSONObject(i) ?: continue
            val hourly = w.optJSONArray("hourly") ?: JSONArray()
            var maxRain = 0
            var midCode = 0
            for (h in 0 until hourly.length()) {
                val ho = hourly.optJSONObject(h) ?: continue
                val rc = ho.optString("chanceofrain").toIntOrNull() ?: 0
                if (rc > maxRain) maxRain = rc
                if (h == hourly.length() / 2) {
                    midCode = ho.optString("weatherCode").toIntOrNull() ?: 0
                }
            }
            days.add(
                DailyForecast(
                    date = w.optString("date"),
                    maxTemp = w.optString("maxtempC").toDoubleOrNull() ?: 0.0,
                    minTemp = w.optString("mintempC").toDoubleOrNull() ?: 0.0,
                    rainChance = maxRain,
                    weatherCode = wttrCodeToWmo(midCode)
                )
            )
        }
        return WeatherReport(
            locationLabel = label,
            currentTemp = cur.optString("temp_C").toDoubleOrNull() ?: 0.0,
            windSpeed = cur.optString("windspeedKmph").toDoubleOrNull() ?: 0.0,
            currentCode = wttrCodeToWmo(cur.optString("weatherCode").toIntOrNull() ?: 0),
            daily = days,
            provider = "wttr.in"
        )
    }

    private fun serializeReport(report: WeatherReport): String = JSONObject().apply {
        put("locationLabel", report.locationLabel)
        put("currentTemp", report.currentTemp)
        put("windSpeed", report.windSpeed)
        put("currentCode", report.currentCode)
        put("provider", report.provider)
        put("daily", JSONArray().apply {
            report.daily.forEach { d ->
                put(JSONObject().apply {
                    put("date", d.date)
                    put("maxTemp", d.maxTemp)
                    put("minTemp", d.minTemp)
                    put("rainChance", d.rainChance)
                    put("weatherCode", d.weatherCode)
                })
            }
        })
    }.toString()

    private fun deserializeReport(raw: String): WeatherReport? = runCatching {
        val o = JSONObject(raw)
        val arr = o.optJSONArray("daily") ?: JSONArray()
        val days = (0 until arr.length()).mapNotNull { i ->
            val d = arr.optJSONObject(i) ?: return@mapNotNull null
            DailyForecast(
                date = d.optString("date"),
                maxTemp = d.optDouble("maxTemp", 0.0),
                minTemp = d.optDouble("minTemp", 0.0),
                rainChance = d.optInt("rainChance", 0),
                weatherCode = d.optInt("weatherCode", 0)
            )
        }
        WeatherReport(
            locationLabel = o.optString("locationLabel"),
            currentTemp = o.optDouble("currentTemp", 0.0),
            windSpeed = o.optDouble("windSpeed", 0.0),
            currentCode = o.optInt("currentCode", 0),
            daily = days,
            provider = o.optString("provider", "Open-Meteo")
        )
    }.getOrNull()

    /** Testable fallback runner: tries Open-Meteo primary, automatically falls back to wttr.in. */
    suspend fun fetchWithFallback(
        primary: suspend () -> WeatherReport,
        fallback: suspend () -> WeatherReport
    ): WeatherReport {
        return try {
            primary()
        } catch (_: Exception) {
            fallback()
        }
    }

    private fun fetchOpenMeteo(cleanCity: String, stateHint: String?, forceRefresh: Boolean): WeatherReport {
        val q = URLEncoder.encode(cleanCity, "UTF-8")
        val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=$q&count=5&countryCode=IN"
        val geoReq = HttpPool.applyCachePolicy(
            Request.Builder().url(geoUrl).header("Accept", "application/json"),
            forceRefresh,
            preferCache = false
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
            preferCache = false
        ).build()
        val fcBody = HttpPool.client.newCall(fcReq).execute().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("Weather HTTP ${r.code}")
            r.body?.string().orEmpty()
        }
        return parseForecast(label, fcBody)
    }

    private fun fetchWttr(cleanCity: String, stateHint: String?, forceRefresh: Boolean): WeatherReport {
        val queryLabel = listOfNotNull(
            cleanCity,
            stateHint?.let { normalizeGeoName(it) }?.takeIf { it.isNotBlank() }
        ).joinToString(", ")
        val enc = URLEncoder.encode(cleanCity, "UTF-8")
        val url = "https://wttr.in/$enc?format=j1"
        val req = HttpPool.applyCachePolicy(
            Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "curl/8.0"),
            forceRefresh,
            preferCache = false
        ).build()
        val body = HttpPool.client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("wttr.in HTTP ${r.code}")
            r.body?.string().orEmpty()
        }
        return parseWttrForecast(queryLabel, body)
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
        val diskKey = "weather:$key"

        if (!forceRefresh) {
            cache.getWithMeta(key, allowStale = allowStaleOffline)?.let {
                return@withContext ApiResult(it.value, fromCache = it.isStale, sourceLabel = it.value.provider)
            }
            DiskJsonCache.getInstance()?.get(diskKey, TTL_MS, allowStale = allowStaleOffline)?.let { hit ->
                val saved = deserializeReport(hit.payload)
                if (saved != null) {
                    cache.put(key, saved)
                    return@withContext ApiResult(saved, fromCache = hit.isStale, sourceLabel = saved.provider)
                }
            }
        }

        try {
            val report = fetchWithFallback(
                primary = { fetchOpenMeteo(cleanCity, stateHint, forceRefresh) },
                fallback = { fetchWttr(cleanCity, stateHint, forceRefresh) }
            )
            cache.put(key, report)
            DiskJsonCache.getInstance()?.put(diskKey, serializeReport(report))
            ApiResult(report, fromCache = false, sourceLabel = report.provider)
        } catch (e: Exception) {
            DiskJsonCache.getInstance()?.get(diskKey, TTL_MS, allowStale = true)?.let { hit ->
                val saved = deserializeReport(hit.payload)
                if (saved != null) return@withContext ApiResult(saved, fromCache = true, sourceLabel = saved.provider)
            }
            cache.getWithMeta(key, allowStale = true)?.let {
                return@withContext ApiResult(it.value, fromCache = true, sourceLabel = it.value.provider)
            }
            throw e
        }
    }

    suspend fun fetchForCity(cityQuery: String, stateHint: String? = null): WeatherReport =
        fetchForCityDetailed(cityQuery, stateHint).data
}

// ---------------- 4. UP Bhulekh Live Encrypted Native Client (PublicBhuApi/api, 2026) ----------------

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

data class UpOwner(
    val name: String,
    val father: String
)

data class UpKhasraEntry(
    val khasraNo: String,
    val areaHectare: String,
    val year: String = ""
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

/**
 * Ported from Vrbx84/up-info-hub (`BhulekhApi.kt`).
 * Replaces the dead `/WS_bhulekh/api` (HTTP 404) with the live 2026
 * `https://upbhulekh.gov.in/PublicBhuApi/api` encrypted protocol:
 *  1. POST `/edata` with AES-256-CBC guest-login payload -> Bearer JWT (cached 1h on disk).
 *  2. All calls send `Authorization: Bearer <jwt>` and `{"edata": encryptText1(innerJson)}`
 *     where each field value inside `innerJson` is AES-128-CBC encrypted using `hashOf(jwt)`.
 *  3. Responses are `{"edata": "..."}` decrypted with `decryptText1`.
 *  4. Dedupes identical in-flight requests, retries transient 5xx, caches results on disk.
 *  5. All data is an uncertified extract (अप्रमाणित प्रति) — info only.
 */
object UpBhulekhNativeApi {
    private const val BASE = "https://upbhulekh.gov.in/PublicBhuApi/api"
    private const val PREFS_NAME = "bharat_bhulekh_api"
    private val JSON_MEDIA = "application/json".toMediaType()
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"

    private const val HOUR = 60L * 60 * 1000
    private const val DAY = 24 * HOUR

    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val loginMutex = Mutex()
    private val inFlight = ConcurrentHashMap<String, Deferred<String>>()

    @Volatile private var appContext: Context? = null
    @Volatile private var jwt: String? = null
    @Volatile private var jwtExpMs: Long = 0L
    @Volatile private var hashed: String = ""

    private val tehsilCache = TtlCache<List<UpTehsil>>(7 * DAY, maxEntries = 80)
    private val villageCache = TtlCache<List<UpVillage>>(7 * DAY, maxEntries = 128)
    private val ownerListCache = TtlCache<List<UpOwner>>(6 * HOUR, maxEntries = 32)
    private val ownerRecordsCache = TtlCache<List<UpRecordRow>>(2 * HOUR, maxEntries = 64)
    private val searchCache = TtlCache<List<UpRecordRow>>(2 * HOUR, maxEntries = 64)
    private val rorCache = TtlCache<UpRorSummary>(2 * HOUR, maxEntries = 64)

    // Dedicated shorter-timeout client for fast picker loads (tehsils/villages)
    private var fastClient: OkHttpClient? = null
    private fun getFastClient(): OkHttpClient = fastClient ?: synchronized(this) {
        fastClient ?: OkHttpClient.Builder()
            .cache(Cache(File(appContext?.cacheDir ?: File("/tmp"), "bharat_fast_cache"), 2L * 1024L * 1024L))
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build().also { fastClient = it }
    }

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedJwt = prefs.getString("jwt", null)
        val savedExp = prefs.getLong("jwt_exp", 0L)
        if (!savedJwt.isNullOrBlank() && savedExp > System.currentTimeMillis() + 5 * 60 * 1000) {
            jwt = savedJwt
            jwtExpMs = savedExp
            hashed = hashOf(savedJwt)
        }
    }

    fun warmUp() {
        bgScope.launch { runCatching { ensureLogin() } }
    }

    // ---- AES crypto (matches PublicBhuApi frontend protocol) ----
    private val key1 = "12345678901234567890123456789012".toByteArray(Charsets.US_ASCII)
    private val iv1 = "1234567890123456".toByteArray(Charsets.US_ASCII)

    private fun aesEncrypt(key: ByteArray, iv: ByteArray, plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(plain)
    }

    private fun aesDecrypt(key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(data)
    }

    internal fun encryptText1(plain: String): String =
        Base64Codec.encode(aesEncrypt(key1, iv1, plain.toByteArray(Charsets.UTF_8)), urlSafe = false, pad = true)

    internal fun decryptText1(encoded: String): String =
        String(aesDecrypt(key1, iv1, Base64Codec.decode(encoded)), Charsets.UTF_8)

    internal fun hashOf(token: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.substring(2, 9)
    }

    internal fun encryptField(value: String, hashedSnapshot: String): String {
        val key = ByteArray(16)
        val hb = hashedSnapshot.toByteArray(Charsets.US_ASCII)
        System.arraycopy(hb, 0, key, 0, minOf(hb.size, 16))
        val encrypted = aesEncrypt(key, key, value.toByteArray(Charsets.UTF_8))
        return Base64Codec.encode(encrypted, urlSafe = true, pad = false)
    }

    internal fun decryptField(encodedUrlSafe: String, hashedSnapshot: String): String {
        val key = ByteArray(16)
        val hb = hashedSnapshot.toByteArray(Charsets.US_ASCII)
        System.arraycopy(hb, 0, key, 0, minOf(hb.size, 16))
        val decrypted = aesDecrypt(key, key, Base64Codec.decode(encodedUrlSafe))
        return String(decrypted, Charsets.UTF_8)
    }

    private fun genCustomString(secret: String): String {
        val date = SimpleDateFormat("dd/MM/yy", Locale.US).format(Date())
        return "${Random.nextInt(1_000_000)}:$secret:$date"
    }

    private fun jwtExpiryMs(token: String): Long = try {
        val payload = token.split(".")[1]
        val json = JSONObject(String(Base64Codec.decode(payload), Charsets.UTF_8))
        json.optLong("exp") * 1000
    } catch (_: Exception) {
        System.currentTimeMillis() + 50 * 60 * 1000
    }

    private fun rawPost(path: String, bodyJson: String, token: String?): Pair<Int, String> {
        val builder = Request.Builder()
            .url(BASE + path)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .post(bodyJson.toRequestBody(JSON_MEDIA))
            .header("Origin", "https://upbhulekh.gov.in")
            .header("Referer", "https://upbhulekh.gov.in/")
            .header("User-Agent", UA)
        if (token != null) builder.header("Authorization", "Bearer $token")
        HttpPool.client.newCall(builder.build()).execute().use { resp ->
            return resp.code to (resp.body?.string().orEmpty())
        }
    }

    private fun jwtValid(): Boolean =
        jwt != null && jwtExpMs > System.currentTimeMillis() + 60 * 1000

    private suspend fun loginLocked() {
        var lastError: Exception? = null
        repeat(6) { attempt ->
            try {
                val payload = JSONObject()
                    .put("userName", genCustomString("fgfgsdfiutrgkdfgdhgkdfkgkjgdh"))
                    .put("passWord", genCustomString("fghkjfghuyrtigvxcvbjgfghdgsdgdfg"))
                    .put("userTypeId", "")
                    .toString()
                val body = JSONObject().put("edata", encryptText1(payload)).toString()
                val (code, text) = rawPost("/edata", body, token = null)
                if (code == 200) {
                    val token = JSONObject(decryptText1(JSONObject(text).getString("edata"))).getString("jwt")
                    jwt = token
                    jwtExpMs = jwtExpiryMs(token)
                    hashed = hashOf(token)
                    appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        ?.edit()?.putString("jwt", token)?.putLong("jwt_exp", jwtExpMs)?.apply()
                    return
                }
                lastError = IllegalStateException("UP Bhulekh login failed (HTTP $code)")
                if (code in 400..499) throw lastError!!
            } catch (e: IllegalStateException) {
                if (e.message?.contains("HTTP 4") == true) throw e
                lastError = e
            } catch (e: Exception) {
                lastError = e
            }
            if (attempt < 5) delay(200L + Random.nextLong(200))
        }
        throw lastError ?: IllegalStateException("UP Bhulekh login failed")
    }

    private suspend fun ensureLogin(force: Boolean = false) {
        if (!force && jwtValid()) return
        loginMutex.withLock {
            if (!force && jwtValid()) return
            if (force) {
                jwt = null
                jwtExpMs = 0L
            }
            loginLocked()
        }
    }

    private class NonRetryable(message: String) : Exception(message)

    private fun requestKey(path: String, fields: Map<String, String>): String =
        path + "|" + fields.entries.sortedBy { it.key }.joinToString("&") { "${it.key}=${it.value}" }

    private suspend fun deduped(key: String, block: suspend () -> String): String {
        inFlight[key]?.let { return it.await() }
        val deferred = bgScope.async { block() }
        val existing = inFlight.putIfAbsent(key, deferred)
        if (existing != null) {
            deferred.cancel()
            return existing.await()
        }
        try {
            return deferred.await()
        } finally {
            inFlight.remove(key, deferred)
        }
    }

    private suspend fun callEncrypted(
        path: String,
        fields: Map<String, String>,
        maxAttempts: Int = 10,
        onAttempt: ((Int, Int) -> Unit)? = null
    ): String =
        deduped(requestKey(path, fields)) {
            withContext(Dispatchers.IO) {
                var lastError: Exception? = null
                var relogins = 0
                repeat(maxAttempts) { attempt ->
                    onAttempt?.invoke(attempt + 1, maxAttempts)
                    try {
                        ensureLogin()
                        val token = jwt
                        val hashedSnapshot = hashed
                        val inner = JSONObject()
                        for ((k, v) in fields) inner.put(k, encryptField(v, hashedSnapshot))
                        val body = JSONObject().put("edata", encryptText1(inner.toString())).toString()
                        val (code, text) = rawPost(path, body, token)
                        when {
                            code == 200 -> return@withContext decryptText1(JSONObject(text).getString("edata"))
                            code == 401 || code == 403 -> {
                                if (relogins >= 2) throw NonRetryable("UP Bhulekh auth error HTTP $code")
                                relogins++
                                ensureLogin(force = true)
                            }
                            code in 500..599 -> lastError = IllegalStateException("UP Bhulekh HTTP $code")
                            else -> throw NonRetryable("UP Bhulekh HTTP $code")
                        }
                    } catch (e: NonRetryable) {
                        throw e
                    } catch (e: Exception) {
                        lastError = e
                    }
                    if (attempt < maxAttempts - 1) delay(200L + Random.nextLong(200))
                }
                throw lastError ?: IllegalStateException("UP Bhulekh request failed")
            }
        }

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

    private fun parseJsonArraySafe(raw: String, label: String): JSONArray {
        if (raw.isBlank()) return JSONArray()
        return try {
            JSONArray(raw.trim())
        } catch (_: JSONException) {
            throw IllegalStateException("Malformed UP Bhulekh $label response")
        }
    }

    private fun parseTehsils(raw: String): List<UpTehsil> {
        val arr = parseJsonArraySafe(raw, "tehsils")
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            UpTehsil(
                code = o.optString("tehsil_code_census").trim(),
                hi = o.optString("tname").trim(),
                en = o.optString("tname_eng").trim()
            )
        }.sortedBy { it.hi }
    }

    private fun parseVillages(raw: String): List<UpVillage> {
        val arr = parseJsonArraySafe(raw, "villages")
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            UpVillage(
                code = o.optString("village_code_census").trim(),
                hi = o.optString("vname").trim(),
                en = o.optString("vname_eng").trim(),
                pargana = o.optString("pname").trim()
            )
        }.sortedBy { it.hi }
    }

    suspend fun tehsils(
        districtCode: String,
        forceRefresh: Boolean = false,
        allowStaleOffline: Boolean = false,
        onAttempt: ((Int, Int) -> Unit)? = null
    ): List<UpTehsil> = withContext(Dispatchers.IO) {
        val diskKey = "up_tehsils:$districtCode"
        if (!forceRefresh) {
            tehsilCache.getWithMeta(districtCode, allowStale = allowStaleOffline)?.let { return@withContext it.value }
            DiskJsonCache.getInstance()?.get(diskKey, 30 * DAY, allowStale = allowStaleOffline)?.let { hit ->
                val list = runCatching { parseTehsils(hit.payload) }.getOrDefault(emptyList())
                if (list.isNotEmpty()) {
                    tehsilCache.put(districtCode, list)
                    return@withContext list
                }
            }
        }
        val raw = try {
            callEncrypted(
                path = "/tehsils",
                fields = mapOf("districtCode" to districtCode),
                maxAttempts = 4,
                onAttempt = onAttempt
            )
        } catch (e: Exception) {
            DiskJsonCache.getInstance()?.get(diskKey, 90 * DAY, allowStale = true)?.let { hit ->
                val list = runCatching { parseTehsils(hit.payload) }.getOrDefault(emptyList())
                if (list.isNotEmpty()) return@withContext list
            }
            tehsilCache.getWithMeta(districtCode, allowStale = true)?.let { return@withContext it.value }
            throw e
        }
        val list = parseTehsils(raw)
        if (list.isNotEmpty()) {
            tehsilCache.put(districtCode, list)
            DiskJsonCache.getInstance()?.put(diskKey, raw)
        }
        list
    }

    suspend fun villages(
        districtCode: String,
        tehsilCode: String,
        forceRefresh: Boolean = false,
        allowStaleOffline: Boolean = false,
        onAttempt: ((Int, Int) -> Unit)? = null
    ): List<UpVillage> = withContext(Dispatchers.IO) {
        val key = "$districtCode|$tehsilCode"
        val diskKey = "up_villages:$key"
        if (!forceRefresh) {
            villageCache.getWithMeta(key, allowStale = allowStaleOffline)?.let { return@withContext it.value }
            DiskJsonCache.getInstance()?.get(diskKey, 30 * DAY, allowStale = allowStaleOffline)?.let { hit ->
                val list = runCatching { parseVillages(hit.payload) }.getOrDefault(emptyList())
                if (list.isNotEmpty()) {
                    villageCache.put(key, list)
                    return@withContext list
                }
            }
        }
        val raw = try {
            callEncrypted(
                path = "/villagesRtk",
                fields = mapOf("districtCode" to districtCode, "tehsilCode" to tehsilCode),
                maxAttempts = 4,
                onAttempt = onAttempt
            )
        } catch (e: Exception) {
            DiskJsonCache.getInstance()?.get(diskKey, 90 * DAY, allowStale = true)?.let { hit ->
                val list = runCatching { parseVillages(hit.payload) }.getOrDefault(emptyList())
                if (list.isNotEmpty()) return@withContext list
            }
            villageCache.getWithMeta(key, allowStale = true)?.let { return@withContext it.value }
            throw e
        }
        val list = parseVillages(raw)
        if (list.isNotEmpty()) {
            villageCache.put(key, list)
            DiskJsonCache.getInstance()?.put(diskKey, raw)
        }
        list
    }

    internal fun parseRecords(raw: String): List<UpRecordRow> {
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
    ): ApiResult<List<UpRecordRow>> = withContext(Dispatchers.IO) {
        val q = query.trim()
        val key = "$districtCode|$villageCode|$mode|$q"
        val diskKey = "up_search:$key"
        if (!forceRefresh) {
            searchCache.getWithMeta(key, allowStale = allowStaleOffline)?.let {
                return@withContext ApiResult(it.value, fromCache = it.isStale, sourceLabel = "Cache")
            }
            DiskJsonCache.getInstance()?.get(diskKey, 2 * HOUR, allowStale = allowStaleOffline)?.let { hit ->
                val list = runCatching { parseRecords(hit.payload) }.getOrDefault(emptyList())
                if (list.isNotEmpty()) {
                    searchCache.put(key, list)
                    return@withContext ApiResult(list, fromCache = hit.isStale, sourceLabel = "Cache")
                }
            }
        }
        val (path, fields) = when (mode) {
            "gata" -> "/uniqueCode" to mapOf("villageCodeCensus" to villageCode, "khataNumber" to q, "eDCC" to districtCode)
            "khata" -> "/uniqueCodek" to mapOf("villageCode" to villageCode, "khataNumber" to q.padStart(5, '0'), "districtCode" to districtCode)
            else -> "/uniqueCoden" to mapOf("villageCode" to villageCode, "name" to q, "districtCode" to districtCode)
        }
        val raw = try {
            callEncrypted(path, fields)
        } catch (e: Exception) {
            DiskJsonCache.getInstance()?.get(diskKey, 30 * DAY, allowStale = true)?.let { hit ->
                val list = runCatching { parseRecords(hit.payload) }.getOrDefault(emptyList())
                if (list.isNotEmpty()) return@withContext ApiResult(list, fromCache = true, sourceLabel = "Cache")
            }
            searchCache.getWithMeta(key, allowStale = true)?.let {
                return@withContext ApiResult(it.value, fromCache = true, sourceLabel = "Cache")
            }
            throw e
        }
        val res = parseRecords(raw)
        if (res.isNotEmpty()) {
            searchCache.put(key, res)
            DiskJsonCache.getInstance()?.put(diskKey, raw)
        }
        ApiResult(res, fromCache = false, sourceLabel = "UP Bhulekh Live")
    }

    suspend fun search(
        districtCode: String,
        villageCode: String,
        query: String,
        mode: String,
        forceRefresh: Boolean = false
    ): List<UpRecordRow> = searchDetailed(districtCode, villageCode, query, mode, forceRefresh).data

    internal fun parseOwners(raw: String): List<UpOwner> {
        val arr = parseJsonArraySafe(raw, "owners")
        val seen = LinkedHashSet<Pair<String, String>>()
        val out = ArrayList<UpOwner>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name").trim()
            if (name.isEmpty()) continue
            val father = o.optString("father").trim()
            if (seen.add(name to father)) {
                out.add(UpOwner(name = name, father = father))
            }
        }
        return out
    }

    /** Whole-village khatedaar directory (`/ownerMasterDetails`), cached 6h fresh / 7d stale. */
    suspend fun allOwners(
        districtCode: String,
        villageCode: String,
        forceRefresh: Boolean = false,
        allowStaleOffline: Boolean = false
    ): ApiResult<List<UpOwner>> = withContext(Dispatchers.IO) {
        val key = "$districtCode|$villageCode"
        val diskKey = "up_owners:$key"
        if (!forceRefresh) {
            ownerListCache.getWithMeta(key, allowStale = allowStaleOffline)?.let {
                return@withContext ApiResult(it.value, fromCache = it.isStale, sourceLabel = "Cache")
            }
            DiskJsonCache.getInstance()?.get(diskKey, 6 * HOUR, allowStale = allowStaleOffline)?.let { hit ->
                val list = runCatching { parseOwners(hit.payload) }.getOrDefault(emptyList())
                if (list.isNotEmpty()) {
                    ownerListCache.put(key, list)
                    return@withContext ApiResult(list, fromCache = hit.isStale, sourceLabel = "Cache")
                }
            }
        }
        val raw = try {
            callEncrypted(
                path = "/ownerMasterDetails",
                fields = mapOf("villageCode" to villageCode, "districtCode" to districtCode),
                maxAttempts = 12
            )
        } catch (e: Exception) {
            DiskJsonCache.getInstance()?.get(diskKey, 7 * DAY, allowStale = true)?.let { hit ->
                val list = runCatching { parseOwners(hit.payload) }.getOrDefault(emptyList())
                if (list.isNotEmpty()) {
                    return@withContext ApiResult(list, fromCache = true, sourceLabel = "Cache")
                }
            }
            ownerListCache.getWithMeta(key, allowStale = true)?.let {
                return@withContext ApiResult(it.value, fromCache = true, sourceLabel = "Cache")
            }
            throw e
        }
        val owners = parseOwners(raw)
        if (owners.isNotEmpty()) {
            ownerListCache.put(key, owners)
            DiskJsonCache.getInstance()?.put(diskKey, raw)
        }
        ApiResult(owners, fromCache = false, sourceLabel = "UP Bhulekh Live")
    }

    /** Matches English (Roman) or Hindi (Devanagari) query against all village owners via [HindiMatcher]. */
    suspend fun searchOwnersByName(
        districtCode: String,
        villageCode: String,
        query: String,
        forceRefresh: Boolean = false,
        allowStaleOffline: Boolean = false,
        limit: Int = 60
    ): ApiResult<List<UpOwner>> {
        val q = query.trim()
        val ownersRes = allOwners(districtCode, villageCode, forceRefresh, allowStaleOffline)
        if (q.isEmpty()) return ApiResult(ownersRes.data.take(limit), ownersRes.fromCache, ownersRes.sourceLabel)
        val matched = ownersRes.data
            .mapNotNull { owner ->
                val score = HindiMatcher.matchScore(q, owner.name, owner.father)
                if (score > 0) owner to score else null
            }
            .sortedWith(compareByDescending<Pair<UpOwner, Int>> { it.second }.thenBy { it.first.name })
            .take(limit)
            .map { it.first }
        return ApiResult(
            data = matched,
            fromCache = ownersRes.fromCache,
            sourceLabel = if (ownersRes.fromCache) "Cache (HindiMatcher)" else "UP Bhulekh (HindiMatcher)"
        )
    }

    /** All gata records for one exact Hindi owner name (`/getOwnerDetails`), cached 2h fresh / 30d stale. */
    suspend fun ownerRecords(
        districtCode: String,
        villageCode: String,
        ownerName: String,
        forceRefresh: Boolean = false,
        allowStaleOffline: Boolean = false
    ): ApiResult<List<UpRecordRow>> = withContext(Dispatchers.IO) {
        val key = "$districtCode|$villageCode|$ownerName"
        val diskKey = "up_owner_recs:$key"
        if (!forceRefresh) {
            ownerRecordsCache.getWithMeta(key, allowStale = allowStaleOffline)?.let {
                return@withContext ApiResult(it.value, fromCache = it.isStale, sourceLabel = "Cache")
            }
            DiskJsonCache.getInstance()?.get(diskKey, 2 * HOUR, allowStale = allowStaleOffline)?.let { hit ->
                val list = runCatching { parseRecords(hit.payload) }.getOrDefault(emptyList())
                if (list.isNotEmpty()) {
                    ownerRecordsCache.put(key, list)
                    return@withContext ApiResult(list, fromCache = hit.isStale, sourceLabel = "Cache")
                }
            }
        }
        val raw = try {
            callEncrypted(
                path = "/getOwnerDetails",
                fields = mapOf(
                    "ownerName" to ownerName,
                    "villageCode" to villageCode,
                    "districtCode" to districtCode
                ),
                maxAttempts = 10
            )
        } catch (e: Exception) {
            DiskJsonCache.getInstance()?.get(diskKey, 30 * DAY, allowStale = true)?.let { hit ->
                val list = runCatching { parseRecords(hit.payload) }.getOrDefault(emptyList())
                if (list.isNotEmpty()) return@withContext ApiResult(list, fromCache = true, sourceLabel = "Cache")
            }
            ownerRecordsCache.getWithMeta(key, allowStale = true)?.let {
                return@withContext ApiResult(it.value, fromCache = true, sourceLabel = "Cache")
            }
            throw e
        }
        val rows = parseRecords(raw)
        if (rows.isNotEmpty()) {
            ownerRecordsCache.put(key, rows)
            DiskJsonCache.getInstance()?.put(diskKey, raw)
        }
        ApiResult(rows, fromCache = false, sourceLabel = "UP Bhulekh Live")
    }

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
                        areaHectare = o.optString("area").trim(),
                        year = o.optString("yr_co_ten").trim()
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
        for (k in listOf("remark", "remark1", "remarkCompliance", "remarksNotRelated", "oldOrder", "oldOrder1", "oldOrder2", "allOldOrder")) {
            obj.optJSONObject(k)?.optJSONArray("data")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val t = arr.optJSONObject(i)?.optString("remark_desc")?.trim().orEmpty()
                    if (t.isNotBlank() && t !in remarks) remarks.add(t)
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
    ): ApiResult<UpRorSummary> = withContext(Dispatchers.IO) {
        val key = "$districtCode|$tehsilCode|$villageCode|$khata|$uniqueCode"
        val diskKey = "up_ror:$key"
        if (!forceRefresh) {
            rorCache.getWithMeta(key, allowStale = allowStaleOffline)?.let {
                return@withContext ApiResult(it.value, fromCache = it.isStale, sourceLabel = "Cache")
            }
            DiskJsonCache.getInstance()?.get(diskKey, 2 * HOUR, allowStale = allowStaleOffline)?.let { hit ->
                val parsed = runCatching { parseRorJson(khata, uniqueCode, hit.payload) }.getOrNull()
                if (parsed != null) {
                    rorCache.put(key, parsed)
                    return@withContext ApiResult(parsed, fromCache = hit.isStale, sourceLabel = "Cache")
                }
            }
        }
        val raw = try {
            callEncrypted(
                "/ror",
                mapOf(
                    "districtCode" to districtCode,
                    "tehsilCode" to tehsilCode,
                    "villageCode" to villageCode,
                    "khataNumber" to khata,
                    "uniqueCode" to uniqueCode
                )
            )
        } catch (e: Exception) {
            DiskJsonCache.getInstance()?.get(diskKey, 30 * DAY, allowStale = true)?.let { hit ->
                val parsed = runCatching { parseRorJson(khata, uniqueCode, hit.payload) }.getOrNull()
                if (parsed != null) return@withContext ApiResult(parsed, fromCache = true, sourceLabel = "Cache")
            }
            rorCache.getWithMeta(key, allowStale = true)?.let {
                return@withContext ApiResult(it.value, fromCache = true, sourceLabel = "Cache")
            }
            throw e
        }
        val parsed = parseRorJson(khata, uniqueCode, raw)
        rorCache.put(key, parsed)
        DiskJsonCache.getInstance()?.put(diskKey, raw)
        DiskJsonCache.getInstance()?.put("up_last_ror", raw)
        ApiResult(parsed, fromCache = false, sourceLabel = "UP Bhulekh Live")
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
