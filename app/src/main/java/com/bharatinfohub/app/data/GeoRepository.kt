package com.bharatinfohub.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.Normalizer

data class StateEntry(
    val nameEn: String,
    val nameHi: String,
    val districts: List<String>,
    val searchAliases: Map<String, List<String>> = emptyMap()
)

object GeoRepository {
    private val hindiStateNames: Map<String, String> = mapOf(
        "Andaman and Nicobar Islands (UT)" to "अंडमान और निकोबार द्वीप समूह",
        "Andhra Pradesh" to "आंध्र प्रदेश",
        "Arunachal Pradesh" to "अरुणाचल प्रदेश",
        "Assam" to "असम",
        "Bihar" to "बिहार",
        "Chandigarh (UT)" to "चंडीगढ़",
        "Chhattisgarh" to "छत्तीसगढ़",
        "Dadra and Nagar Haveli and Daman and Diu (UT)" to "दादरा और नगर हवेली एवं दमन और दीव",
        "Delhi (NCT)" to "दिल्ली (NCT)",
        "Goa" to "गोवा",
        "Gujarat" to "गुजरात",
        "Haryana" to "हरियाणा",
        "Himachal Pradesh" to "हिमाचल प्रदेश",
        "Jammu and Kashmir" to "जम्मू और कश्मीर",
        "Jharkhand" to "झारखंड",
        "Karnataka" to "कर्नाटक",
        "Kerala" to "केरल",
        "Ladakh (UT)" to "लद्दाख",
        "Lakshadweep (UT)" to "लक्षद्वीप",
        "Madhya Pradesh" to "मध्य प्रदेश",
        "Maharashtra" to "महाराष्ट्र",
        "Manipur" to "मणिपुर",
        "Meghalaya" to "मेघालय",
        "Mizoram" to "मिज़ोरम",
        "Nagaland" to "नागालैंड",
        "Odisha" to "ओडिशा",
        "Puducherry (UT)" to "पुदुचेरी",
        "Punjab" to "पंजाब",
        "Rajasthan" to "राजस्थान",
        "Sikkim" to "सिक्किम",
        "Tamil Nadu" to "तमिलनाडु",
        "Telangana" to "तेलंगाना",
        "Tripura" to "त्रिपुरा",
        "Uttar Pradesh" to "उत्तर प्रदेश",
        "Uttarakhand" to "उत्तराखंड",
        "West Bengal" to "पश्चिम बंगाल"
    )

    private val lock = Any()

    @Volatile
    private var cached: List<StateEntry>? = null

    /** Collapses spaces/punctuation/case so "Ahmednagar" == "Ahmed Nagar" and "Rae Bareli" == "Raebareli".
     * Also normalizes "&" <-> whole-word "and" and strips Unicode diacritics (NFKD) so
     * "Dadra and Nagar Haveli" == "Dadra & Nagar Haveli" and "Chümoukedima" == "Chumoukedima". */
    fun normAlnum(raw: String): String {
        val nfd = Normalizer.normalize(raw, Normalizer.Form.NFKD)
        val stripped = nfd.replace(Regex("\\p{M}+"), "")
        return stripped.lowercase()
            .replace("&", " and ")
            .replace(Regex("\\s+"), " ")
            .replace(Regex("\\band\\b"), "")
            .filter { it.isLetterOrDigit() }
    }

    fun parseStatesJson(jsonText: String): List<StateEntry> {
        val clean = jsonText.trimStart('\uFEFF')
        val root = JSONObject(clean)
        val arr = root.getJSONArray("states")
        val list = ArrayList<StateEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val en = obj.getString("state").trim()
            val dArr = obj.getJSONArray("districts")
            val districts = ArrayList<String>(dArr.length())
            for (j in 0 until dArr.length()) {
                val d = dArr.getString(j).trim()
                if (d.isNotEmpty()) districts.add(d)
            }
            val aliasesObj = obj.optJSONObject("searchAliases")
            val aliasesMap = mutableMapOf<String, List<String>>()
            if (aliasesObj != null) {
                val keys = aliasesObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val vArr = aliasesObj.optJSONArray(k) ?: continue
                    val vals = (0 until vArr.length())
                        .map { vArr.optString(it).trim() }
                        .filter { it.isNotEmpty() }
                    if (vals.isNotEmpty()) aliasesMap[k] = vals
                }
            }
            list.add(
                StateEntry(
                    nameEn = en,
                    nameHi = hindiStateNames[en] ?: en,
                    districts = districts.distinct().sorted(),
                    searchAliases = aliasesMap
                )
            )
        }
        return list.sortedBy { it.nameEn }
    }

    /** Loads states_districts.json on Dispatchers.IO with proper synchronization. */
    suspend fun loadAllAsync(context: Context): List<StateEntry> =
        cached ?: withContext(Dispatchers.IO) {
            loadAll(context.applicationContext)
        }

    fun loadAll(context: Context): List<StateEntry> {
        cached?.let { return it }
        synchronized(lock) {
            cached?.let { return it }
            val text = context.applicationContext.assets
                .open("states_districts.json")
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            val parsed = parseStatesJson(text)
            cached = parsed
            return parsed
        }
    }

    fun cachedStates(): List<StateEntry> = cached.orEmpty()

    fun findState(stateNameEn: String, states: List<StateEntry> = cachedStates()): StateEntry? {
        val target = normalizeGeoName(stateNameEn).lowercase()
        if (target.isBlank()) return null
        // Exact normalized match first, then normAlnum match (handles &/and + diacritics),
        // so "Dadra and Nagar Haveli and Daman and Diu (UT)" finds "Dadra & Nagar Haveli and Daman and Diu".
        states.firstOrNull { normalizeGeoName(it.nameEn).lowercase() == target }?.let { return it }
        val targetNorm = normAlnum(stateNameEn)
        states.firstOrNull { normAlnum(it.nameEn) == targetNorm }?.let { return it }
        return if (target == "nct of delhi" || target == "delhi") {
            states.firstOrNull { it.nameEn.equals("Delhi (NCT)", ignoreCase = true) }
        } else null
    }

    /**
     * Bidirectional alias list for a district (primary first, followed by legacy/modern
     * equivalents). E.g.:
     *   "Prayagraj" <-> "Allahabad"
     *   "Chhatrapati Sambhajinagar" <-> "Aurangabad"
     *   "Narmadapuram" <-> "Hoshangabad"
     *   "Ahilyanagar" <-> "Ahmednagar"
     *   "Dharashiv" <-> "Osmanabad"
     *   "Ayodhya" <-> "Faizabad"
     */
    fun aliasCandidates(entry: StateEntry, districtOrAlias: String): List<String> {
        val clean = normalizeGeoName(districtOrAlias)
        if (clean.isEmpty()) return emptyList()
        val norm = normAlnum(clean)
        val out = LinkedHashSet<String>()
        out.add(clean)

        // Forward lookup: district -> aliases
        entry.searchAliases.entries.forEach { (canonical, aliases) ->
            val canNorm = normAlnum(canonical)
            val aliasNorms = aliases.map { normAlnum(it) }
            if (canNorm == norm || norm in aliasNorms) {
                out.add(canonical)
                aliases.forEach { out.add(it) }
            }
        }
        return out.toList()
    }

    /** Global bidirectional alias lookup (when user searches "Prayagraj" or "Allahabad" in Area PIN box). */
    fun globalDistrictAliases(query: String, states: List<StateEntry> = cachedStates()): List<String> {
        val clean = normalizeGeoName(query)
        if (clean.length < 3) return emptyList()
        val norm = normAlnum(clean)
        val out = LinkedHashSet<String>()
        for (st in states) {
            for ((canonical, aliases) in st.searchAliases) {
                if (normAlnum(canonical) == norm || aliases.any { normAlnum(it) == norm }) {
                    if (!canonical.equals(clean, ignoreCase = true)) out.add(canonical)
                    aliases.filter { !it.equals(clean, ignoreCase = true) }.forEach { out.add(it) }
                }
            }
        }
        return out.toList()
    }

    fun displayName(entry: StateEntry, isHindi: Boolean): String =
        if (isHindi) entry.nameHi else entry.nameEn

    fun isUttarPradesh(stateNameEn: String): Boolean =
        stateNameEn.equals("Uttar Pradesh", ignoreCase = true)

    fun isAndaman(stateNameEn: String): Boolean =
        stateNameEn.startsWith("Andaman", ignoreCase = true)

    fun isAssam(stateNameEn: String): Boolean =
        stateNameEn.equals("Assam", ignoreCase = true)

    fun isOdisha(stateNameEn: String): Boolean =
        stateNameEn.equals("Odisha", ignoreCase = true)

    fun isPunjab(stateNameEn: String): Boolean =
        stateNameEn.equals("Punjab", ignoreCase = true)

    fun hasNativeLandRecords(stateNameEn: String): Boolean =
        StatePortals.byState[stateNameEn]?.hasNativeLandApi == true

    fun isNonUpNativeLand(stateNameEn: String): Boolean =
        !isUttarPradesh(stateNameEn) && hasNativeLandRecords(stateNameEn)

    fun districtMatches(entry: StateEntry, districtName: String, filter: String): Boolean {
        val f = filter.trim()
        if (f.isEmpty()) return true
        if (districtName.contains(f, ignoreCase = true)) return true
        return entry.searchAliases[districtName].orEmpty().any { it.contains(f, ignoreCase = true) }
    }

    fun resolveDistrictName(entry: StateEntry, rawName: String): String {
        val clean = rawName.trim()
        if (clean.isEmpty()) return entry.districts.firstOrNull().orEmpty()
        entry.districts.firstOrNull { it.equals(clean, ignoreCase = true) }?.let { return it }
        entry.searchAliases.entries.firstOrNull { (_, aliases) ->
            aliases.any { it.equals(clean, ignoreCase = true) }
        }?.let { return it.key }
        return entry.districts.firstOrNull().orEmpty()
    }
}
