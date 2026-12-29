package com.bharatinfohub.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class OfflineGuideItem(
    val id: String,
    val titleEn: String,
    val titleHi: String,
    val summaryEn: String,
    val summaryHi: String,
    val eligibilityEn: List<String>,
    val eligibilityHi: List<String>,
    val documentsEn: List<String>,
    val documentsHi: List<String>,
    val feesTimelineEn: String,
    val feesTimelineHi: String,
    val stepsEn: List<String>,
    val stepsHi: List<String>,
    val helpline: String,
    val altHelpline: String,
    val statusTipEn: String,
    val statusTipHi: String,
    val url: String
)

data class OfflineSchemesBoards(
    val schemesById: Map<String, OfflineGuideItem>,
    val boardsById: Map<String, OfflineGuideItem>
)

data class OfflineBankInfo(
    val name: String,
    val prefixes: List<String>,
    val branches: Int,
    val helpline: String,
    val altHelpline: String,
    val balanceCheck: String,
    val url: String
)

object OfflineDataRepository {
    @Volatile
    private var cachedGuides: OfflineSchemesBoards? = null

    @Volatile
    private var cachedBanks: List<OfflineBankInfo>? = null

    @Volatile
    private var cachedNcert: List<NcertBookItem>? = null

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { optString(it).trim().takeIf { s -> s.isNotEmpty() } }
    }

    fun parseSchemesAndBoardsJson(raw: String): OfflineSchemesBoards {
        val root = JSONObject(raw.trimStart('\uFEFF'))
        val schemesMap = LinkedHashMap<String, OfflineGuideItem>()
        val sArr = root.optJSONArray("schemes") ?: JSONArray()
        for (i in 0 until sArr.length()) {
            val o = sArr.optJSONObject(i) ?: continue
            val id = o.optString("id").trim()
            if (id.isEmpty()) continue
            schemesMap[id] = OfflineGuideItem(
                id = id,
                titleEn = o.optString("titleEn").trim(),
                titleHi = o.optString("titleHi").trim(),
                summaryEn = o.optString("summaryEn").trim(),
                summaryHi = o.optString("summaryHi").trim(),
                eligibilityEn = o.optJSONArray("eligibilityEn").toStringList(),
                eligibilityHi = o.optJSONArray("eligibilityHi").toStringList(),
                documentsEn = o.optJSONArray("documentsEn").toStringList(),
                documentsHi = o.optJSONArray("documentsHi").toStringList(),
                feesTimelineEn = o.optString("feesTimelineEn").trim(),
                feesTimelineHi = o.optString("feesTimelineHi").trim(),
                stepsEn = o.optJSONArray("stepsEn").toStringList(),
                stepsHi = o.optJSONArray("stepsHi").toStringList(),
                helpline = o.optString("helpline").trim(),
                altHelpline = o.optString("altHelpline").trim(),
                statusTipEn = o.optString("statusTipEn").trim(),
                statusTipHi = o.optString("statusTipHi").trim(),
                url = o.optString("url").trim()
            )
        }
        val boardsMap = LinkedHashMap<String, OfflineGuideItem>()
        val bArr = root.optJSONArray("boards") ?: JSONArray()
        for (i in 0 until bArr.length()) {
            val o = bArr.optJSONObject(i) ?: continue
            val id = o.optString("id").trim()
            if (id.isEmpty()) continue
            boardsMap[id] = OfflineGuideItem(
                id = id,
                titleEn = o.optString("nameEn").trim(),
                titleHi = o.optString("nameHi").trim(),
                summaryEn = o.optString("summaryEn").trim(),
                summaryHi = o.optString("summaryHi").trim(),
                eligibilityEn = o.optJSONArray("eligibilityEn").toStringList(),
                eligibilityHi = o.optJSONArray("eligibilityHi").toStringList(),
                documentsEn = o.optJSONArray("documentsEn").toStringList(),
                documentsHi = o.optJSONArray("documentsHi").toStringList(),
                feesTimelineEn = o.optString("feesTimelineEn").trim(),
                feesTimelineHi = o.optString("feesTimelineHi").trim(),
                stepsEn = o.optJSONArray("stepsEn").toStringList(),
                stepsHi = o.optJSONArray("stepsHi").toStringList(),
                helpline = o.optString("helpline").trim(),
                altHelpline = o.optString("altHelpline").trim(),
                statusTipEn = o.optString("summaryEn").trim(),
                statusTipHi = o.optString("summaryHi").trim(),
                url = o.optString("url").trim()
            )
        }
        return OfflineSchemesBoards(schemesMap, boardsMap)
    }

    fun parseBanksJson(raw: String): List<OfflineBankInfo> {
        val root = JSONObject(raw.trimStart('\uFEFF'))
        val arr = root.optJSONArray("banks") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name").trim()
            if (name.isEmpty()) return@mapNotNull null
            OfflineBankInfo(
                name = name,
                prefixes = o.optJSONArray("prefixes").toStringList(),
                branches = o.optInt("branches", 0),
                helpline = o.optString("helpline").trim(),
                altHelpline = o.optString("altHelpline").trim(),
                balanceCheck = o.optString("balanceCheck").trim(),
                url = o.optString("url").trim()
            )
        }
    }

    fun parseNcertCatalogJson(raw: String): List<NcertBookItem> {
        val root = JSONObject(raw.trimStart('\uFEFF'))
        val arr = root.optJSONArray("books") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val c = o.optInt("c", -1)
            val s = o.optString("s").trim()
            val t = o.optString("t").trim()
            val k = o.optString("k").trim()
            val a = o.optInt("a", 0)
            val b = o.optInt("b", 0)
            if (c <= 0 || k.isEmpty() || b <= 0) return@mapNotNull null
            NcertBookItem(
                classValue = c,
                classLabel = NcertNativeApi.classLabelFor(c),
                subject = s,
                title = t,
                bookCode = k,
                startChapter = a,
                endChapter = b
            )
        }
    }

    suspend fun loadSchemesAndBoards(context: Context): OfflineSchemesBoards {
        cachedGuides?.let { return it }
        return withContext(Dispatchers.IO) {
            cachedGuides ?: run {
                val raw = context.applicationContext.assets
                    .open("schemes_and_boards.json")
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
                parseSchemesAndBoardsJson(raw).also { cachedGuides = it }
            }
        }
    }

    suspend fun loadBanks(context: Context): List<OfflineBankInfo> {
        cachedBanks?.let { return it }
        return withContext(Dispatchers.IO) {
            cachedBanks ?: run {
                val raw = context.applicationContext.assets
                    .open("banks_directory.json")
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
                parseBanksJson(raw).also { cachedBanks = it }
            }
        }
    }

    suspend fun loadBundledNcert(context: Context): List<NcertBookItem> {
        cachedNcert?.let { return it }
        return withContext(Dispatchers.IO) {
            cachedNcert ?: run {
                val raw = context.applicationContext.assets
                    .open("ncert_catalog.json")
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
                parseNcertCatalogJson(raw).also { cachedNcert = it }
            }
        }
    }
}
