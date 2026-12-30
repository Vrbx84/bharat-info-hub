package com.bharatinfohub.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.TimeUnit
import java.util.concurrent.ConcurrentHashMap

data class VaadOption(val value: String, val label: String, val selected: Boolean = false)
data class VaadRow(val cells: List<String>, val detailUrl: String?)
data class VaadResult(
    val headers: List<String>,
    val rows: List<VaadRow>,
    val totalText: String?,
    val message: String?
)
data class VaadDetail(
    val pairs: List<Pair<String, String>>,
    val text: String
)

/**
 * Native UP RCCMS / Vaad (`vaad.up.gov.in`) revenue court client (no captcha).
 * Ported from Vrbx84/up-info-hub (`VaadApi.kt`) with thread-safe CookieJar & DiskJsonCache.
 */
object UpVaadApi {
    private const val BASE = "https://vaad.up.gov.in/"
    private const val P = "ctl00\$ContentPlaceHolder_revcourt\$"
    private const val Q = P + "loc_Details_ltrl\$"

    const val MODE_CASE = 0
    const val MODE_GATA = 1
    const val MODE_PARTY = 2

    val PARTY_LEVELS = listOf(
        VaadOption("1", "Division / मण्डल"),
        VaadOption("2", "District / जनपद"),
        VaadOption("3", "Tehsil / तहसील")
    )
    private val RADIO_DOM_ORDER = listOf("4", "5", "6", "7", "1", "2", "3")

    class Session {
        private val cookies = ConcurrentHashMap<String, Cookie>()
        private val client = HttpPool.client.newBuilder()
            .cache(null)
            .cookieJar(object : CookieJar {
                override fun saveFromResponse(url: HttpUrl, newCookies: List<Cookie>) {
                    val now = System.currentTimeMillis()
                    for (c in newCookies) {
                        val k = "${c.domain}|${c.path}|${c.name}"
                        if (c.expiresAt < now) cookies.remove(k) else cookies[k] = c
                    }
                }

                override fun loadForRequest(url: HttpUrl): List<Cookie> {
                    val now = System.currentTimeMillis()
                    val out = ArrayList<Cookie>()
                    val it = cookies.entries.iterator()
                    while (it.hasNext()) {
                        val c = it.next().value
                        if (c.expiresAt < now) it.remove()
                        else if (c.matches(url)) out.add(c)
                    }
                    return out
                }
            })
            .build()

        private var page: String = ""
        private val placeholders = mutableMapOf<String, String>()

        private val gataSel = linkedMapOf(
            P + "ddl_district" to "0",
            P + "ddl_tehsil" to "0",
            P + "ddl_pargana" to "0",
            P + "ddl_village" to "0"
        )
        private var partyLevel = "3"
        private val partySel = linkedMapOf(
            Q + "dropdown_mandal" to "0",
            Q + "dropdown_dist" to "0",
            Q + "DropDown_Tehsil" to "0",
            Q + "Dropdown_Court" to ""
        )

        private fun notePlaceholders(html: String, names: Collection<String>) {
            for (name in names) {
                selectOptions(html, name).firstOrNull()?.let { placeholders[name] = it.value }
            }
        }

        private fun placeholder(name: String, fallback: String): String =
            placeholders[name] ?: fallback

        private suspend fun request(url: String, fields: Map<String, String>?): String =
            withContext(Dispatchers.IO) {
                var lastError: Exception? = null
                // Use shorter timeout for vaad.up.gov.in (fast fail on dead host)
                val fastClient = OkHttpClient.Builder()
                    .cache(null)
                    .cookieJar(object : CookieJar {
                        override fun saveFromResponse(url: HttpUrl, newCookies: List<Cookie>) {
                            val now = System.currentTimeMillis()
                            for (c in newCookies) {
                                val k = "${c.domain}|${c.path}|${c.name}"
                                if (c.expiresAt < now) cookies.remove(k) else cookies[k] = c
                            }
                        }

                        override fun loadForRequest(url: HttpUrl): List<Cookie> {
                            val now = System.currentTimeMillis()
                            val out = ArrayList<Cookie>()
                            val it = cookies.entries.iterator()
                            while (it.hasNext()) {
                                val c = it.next().value
                                if (c.expiresAt < now) it.remove()
                                else if (c.matches(url)) out.add(c)
                            }
                            return out
                        }
                    })
                    .connectTimeout(6, TimeUnit.SECONDS)
                    .readTimeout(8, TimeUnit.SECONDS)
                    .writeTimeout(10, TimeUnit.SECONDS)
                    .build()

                var responseText = ""
                var shouldBreak = false
                repeat(2) { attempt ->
                    try {
                        val builder = Request.Builder()
                            .url(url)
                            .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36")
                            .header("Accept", "text/html,application/xhtml+xml")
                            .header("Accept-Language", "hi-IN,hi;q=0.9,en;q=0.8")
                            .header("Referer", BASE)
                        if (fields != null) {
                            val body = FormBody.Builder()
                            for ((k, v) in fields) body.add(k, v)
                            builder.post(body.build())
                        }
                        fastClient.newCall(builder.build()).execute().use { resp ->
                            val text = resp.body?.string().orEmpty()
                            // Detect connection refused or login redirect to rccms.up.gov.in
                            if (resp.code == 404 || resp.code == 503 || text.contains("rccms.up.gov.in", ignoreCase = true) || text.contains("dashboard/login", ignoreCase = true)) {
                                throw IllegalStateException("UP RCCMS server (vaad.up.gov.in) is currently offline or migrated to rccms.up.gov.in/dashboard/login")
                            }
                            if (text.contains("</html>", ignoreCase = true) &&
                                !text.contains("Something Bad Happened")
                            ) {
                                page = text
                                responseText = text
                                shouldBreak = true
                            }
                        }
                    } catch (e: IllegalStateException) {
                        throw e
                    } catch (e: Exception) {
                        lastError = e
                    }
                    if (shouldBreak) break
                    if (attempt < 1) delay(500)
                }
                if (responseText.isNotEmpty()) responseText
                else throw lastError ?: IllegalStateException("UP RCCMS server (vaad.up.gov.in) is currently offline or migrated to rccms.up.gov.in/dashboard/login")
            }

        private fun formFields(overrides: Map<String, String>): Map<String, String> {
            val fields = LinkedHashMap(hiddenFields(page))
            fields.putIfAbsent("__EVENTTARGET", "")
            fields.putIfAbsent("__EVENTARGUMENT", "")
            fields.putAll(overrides)
            return fields
        }

        private fun submitButton(): Pair<String, String> =
            findSubmitButton(page) ?: (P + "btn_submit" to "प्रदर्शित करें")

        suspend fun searchByCaseNo(caseNo: String): VaadResult {
            val clean = caseNo.trim()
            val cacheKey = "vaad_case:${clean.lowercase()}"
            return try {
                request(BASE + "Search_CaseAutoNo.aspx", null)
                val (btnName, btnValue) = submitButton()
                val html = request(
                    BASE + "Search_CaseAutoNo.aspx",
                    formFields(
                        mapOf(
                            "__EVENTTARGET" to "",
                            "__EVENTARGUMENT" to "",
                            P + "txt_autono" to clean,
                            P + "hdn_autono" to "",
                            btnName to btnValue
                        )
                    )
                )
                val parsed = parseResult(html)
                if (parsed.rows.isNotEmpty()) DiskJsonCache.getInstance()?.put(cacheKey, html)
                parsed
            } catch (e: Exception) {
                val cached = DiskJsonCache.getInstance()?.get(cacheKey, 30L * 24 * 60 * 60 * 1000, allowStale = true)
                if (cached != null) runCatching { parseResult(cached.payload) }.getOrElse { throw e }
                else throw e
            }
        }

        suspend fun startGata(): List<VaadOption> {
            val html = request(BASE + "Search_Gata_Wise.aspx", null)
            notePlaceholders(html, gataSel.keys)
            for (name in gataSel.keys) gataSel[name] = selectedValue(selectOptions(html, name))
            val districts = realOptions(selectOptions(html, P + "ddl_district"))
            if (districts.isEmpty()) throw IllegalStateException("District list empty")
            return districts
        }

        suspend fun gataCascade(level: Int, value: String): List<VaadOption> {
            val names = gataSel.keys.toList()
            gataSel[names[level]] = value
            for (i in level + 1 until names.size) {
                gataSel[names[i]] = placeholder(names[i], gataSel[names[i]] ?: "0")
            }
            val overrides = LinkedHashMap<String, String>()
            overrides["__EVENTTARGET"] = names[level]
            overrides["__EVENTARGUMENT"] = ""
            overrides.putAll(gataSel)
            overrides[P + "txt_gata_sankhya"] = ""
            val html = request(BASE + "Search_Gata_Wise.aspx", formFields(overrides))
            notePlaceholders(html, names)
            for (name in names) {
                val opts = selectOptions(html, name)
                if (opts.isNotEmpty()) gataSel[name] = selectedValue(opts)
            }
            if (level >= 3) return emptyList()
            val next = realOptions(selectOptions(html, names[level + 1]))
            if (next.isEmpty()) throw IllegalStateException("Cascade list empty")
            return next
        }

        fun setGataVillage(value: String) {
            gataSel[P + "ddl_village"] = value
        }

        suspend fun searchByGata(gataNo: String): VaadResult {
            val (btnName, btnValue) = submitButton()
            val overrides = LinkedHashMap<String, String>()
            overrides["__EVENTTARGET"] = ""
            overrides["__EVENTARGUMENT"] = ""
            overrides.putAll(gataSel)
            overrides[P + "txt_gata_sankhya"] = gataNo.trim()
            overrides[btnName] = btnValue
            return parseResult(request(BASE + "Search_Gata_Wise.aspx", formFields(overrides)))
        }

        suspend fun startParty(level: String = "3"): Pair<List<VaadOption>, List<VaadOption>> {
            request(BASE + "Search_Party_Wise.aspx", null)
            val html = partyPostback(Q + "Checkbox_Select_Level\$" + RADIO_DOM_ORDER.indexOf(level), level)
            val years = selectOptions(html, P + "dropdown_caseyear")
                .map { if (it.value == "0") VaadOption("0", "All Years / सभी वर्ष") else it }
            val mandals = realOptions(selectOptions(html, Q + "dropdown_mandal"))
            if (mandals.isEmpty()) throw IllegalStateException("Division list empty")
            return mandals to years
        }

        suspend fun partyLevelChange(level: String): List<VaadOption> {
            for (name in partySel.keys) partySel[name] = placeholder(name, partySel[name] ?: "0")
            val html = partyPostback(Q + "Checkbox_Select_Level\$" + RADIO_DOM_ORDER.indexOf(level), level)
            val mandals = realOptions(selectOptions(html, Q + "dropdown_mandal"))
            if (mandals.isEmpty()) throw IllegalStateException("Division list empty")
            return mandals
        }

        suspend fun partyCascade(level: Int, value: String): List<VaadOption> {
            val names = partySel.keys.toList()
            partySel[names[level]] = value
            for (i in level + 1 until names.size) {
                partySel[names[i]] = placeholder(names[i], partySel[names[i]] ?: "0")
            }
            val html = partyPostback(names[level], partyLevel)
            for (name in names) {
                val opts = selectOptions(html, name)
                if (opts.isNotEmpty()) partySel[name] = selectedValue(opts)
            }
            if (level >= 3) return emptyList()
            val next = realOptions(selectOptions(html, names[level + 1]))
            if (next.isEmpty()) throw IllegalStateException("Cascade list empty")
            return next
        }

        fun setPartyCourt(value: String) {
            partySel[Q + "Dropdown_Court"] = value
        }

        suspend fun searchByParty(petType: String, caseYear: String, name: String): VaadResult {
            val (btnName, btnValue) = submitButton()
            val overrides = partyFields(partyLevel)
            overrides["__EVENTTARGET"] = ""
            overrides["__EVENTARGUMENT"] = ""
            overrides[P + "pet_type"] = petType
            overrides[P + "dropdown_caseyear"] = caseYear
            overrides[P + "txtname"] = name.trim()
            overrides[btnName] = btnValue
            return parseResult(request(BASE + "Search_Party_Wise.aspx", formFields(overrides)))
        }

        private fun partyFields(level: String): LinkedHashMap<String, String> = linkedMapOf(
            Q + "Checkbox_Select_Level" to level,
            *partySel.entries.map { it.key to it.value }.toTypedArray(),
            P + "pet_type" to "P",
            P + "dropdown_caseyear" to "0",
            P + "txtname" to ""
        )

        private suspend fun partyPostback(target: String, level: String): String {
            partyLevel = level
            val overrides = partyFields(level)
            overrides["__EVENTTARGET"] = target
            overrides["__EVENTARGUMENT"] = ""
            val html = request(BASE + "Search_Party_Wise.aspx", formFields(overrides))
            notePlaceholders(html, partySel.keys)
            for (name in partySel.keys) {
                val opts = selectOptions(html, name)
                if (opts.isNotEmpty()) partySel[name] = selectedValue(opts)
            }
            return html
        }

        suspend fun caseDetail(detailUrl: String): VaadDetail {
            val url = when {
                detailUrl.startsWith("http", ignoreCase = true) -> detailUrl
                detailUrl.startsWith("/") -> "https://vaad.up.gov.in$detailUrl"
                else -> BASE + detailUrl
            }
            return parseDetail(request(url, null))
        }
    }

    private val INPUT_TAG = Regex("""<input\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val ATTR = Regex("""(\w[\w-]*)\s*=\s*("[^"]*"|'[^']*'|[^\s>]+)""")
    private val SCRIPT_STYLE = Regex("""<(script|style)\b.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val TAG = Regex("""<[^>]+>""")
    private val DETAIL_HREF = Regex("""href\s*=\s*["']([^"']*case_all_detail\.aspx[^"']*)["']""", RegexOption.IGNORE_CASE)
    private val TOTAL = Regex("""कुल\s*प्रविष्टि[याँ]*\s*[:\-]?\s*(\d+)""")

    private fun attrs(tag: String): Map<String, String> =
        ATTR.findAll(tag).associate { it.groupValues[1].lowercase() to it.groupValues[2].trim('"', '\'') }

    fun hiddenFields(html: String): Map<String, String> {
        val fields = LinkedHashMap<String, String>()
        for (m in INPUT_TAG.findAll(html)) {
            val a = attrs(m.value)
            if (a["type"]?.equals("hidden", ignoreCase = true) == true) {
                val name = a["name"] ?: continue
                fields[name] = decodeEntities(a["value"].orEmpty())
            }
        }
        return fields
    }

    fun findSubmitButton(html: String): Pair<String, String>? {
        var fallback: Pair<String, String>? = null
        for (m in INPUT_TAG.findAll(html)) {
            val a = attrs(m.value)
            if (a["type"]?.equals("submit", ignoreCase = true) != true) continue
            val name = a["name"] ?: continue
            val pair = name to decodeEntities(a["value"].orEmpty())
            val lower = name.lowercase()
            if ("btn_submit" in lower || "btn_search" in lower || "btn_show" in lower || "btn_display" in lower) return pair
            if (fallback == null && "btn" in lower) fallback = pair
        }
        return fallback
    }

    fun selectOptions(html: String, selectName: String): List<VaadOption> {
        val selectRegex = Regex(
            """<select\b[^>]*\bname\s*=\s*["']${Regex.escape(selectName)}["'][^>]*>(.*?)</select>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val body = selectRegex.find(html)?.groupValues?.get(1) ?: return emptyList()
        val optionRegex = Regex("""<option\b([^>]*)>(.*?)</option>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        return optionRegex.findAll(body).map { m ->
            val a = attrs("<option" + m.groupValues[1] + ">")
            val label = cleanText(m.groupValues[2])
            VaadOption(
                decodeEntities(a["value"] ?: label),
                label,
                selected = a.containsKey("selected") || m.groupValues[1].contains("selected", ignoreCase = true)
            )
        }.toList()
    }

    private fun selectedValue(options: List<VaadOption>): String =
        (options.firstOrNull { it.selected } ?: options.firstOrNull())?.value ?: ""

    private fun realOptions(options: List<VaadOption>): List<VaadOption> =
        options.filter {
            it.value.isNotBlank() && it.value != "0" &&
                !it.label.contains("चुनें") && !it.label.contains("चुने") &&
                !it.label.contains("Select", ignoreCase = true)
        }

    fun decodeEntities(text: String): String = EcourtsNativeApi.decodeEntities(text)

    fun cleanText(fragment: String): String =
        decodeEntities(TAG.replace(SCRIPT_STYLE.replace(fragment, " "), " "))
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun cleanLines(html: String): String {
        var s = SCRIPT_STYLE.replace(html, " ")
        s = Regex("""(?i)<br\s*/?>""").replace(s, "\n")
        s = Regex("""(?i)</(tr|p|div|li|h[1-6]|table)>""").replace(s, "\n")
        s = Regex("""(?i)</t[dh]>""").replace(s, "  ")
        s = decodeEntities(TAG.replace(s, ""))
        return s.lines().map { it.replace(Regex("""[ \t]+"""), " ").trim() }.filter { it.isNotBlank() }.joinToString("\n")
    }

    private fun tableFragment(html: String, start: Int): String {
        val tagRegex = Regex("""<table\b|</table>""", RegexOption.IGNORE_CASE)
        var depth = 0
        for (m in tagRegex.findAll(html, start)) {
            if (m.value.startsWith("</")) {
                depth--
                if (depth == 0) return html.substring(start, m.range.last + 1)
            } else depth++
        }
        return html.substring(start)
    }

    private fun gridFragment(html: String): String? {
        val gridTable = Regex("""<table\b[^>]*\bid\s*=\s*["'][^"']*(?:DBGrid|Grid)[^"']*["'][^>]*>""", RegexOption.IGNORE_CASE).find(html)
        if (gridTable != null) return tableFragment(html, gridTable.range.first)
        val tableStart = Regex("""<table\b[^>]*>""", RegexOption.IGNORE_CASE)
        for (m in tableStart.findAll(html)) {
            val fragment = tableFragment(html, m.range.first)
            if (DETAIL_HREF.containsMatchIn(fragment)) return fragment
        }
        return null
    }

    fun parseResult(html: String): VaadResult {
        val text = cleanLines(html)
        val total = TOTAL.find(text)?.let { "कुल प्रविष्टियाँ : ${it.groupValues[1]}" }
        if (text.contains("वाद संख्या मौजूद नहीं है")) {
            return VaadResult(emptyList(), emptyList(), total, "वाद संख्या मौजूद नहीं है")
        }
        val grid = gridFragment(html)
        if (grid == null) {
            return VaadResult(emptyList(), emptyList(), total, meaningfulText(text).ifBlank { "No case found." })
        }
        val rowRegex = Regex("""<tr\b[^>]*>(.*?)</tr>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val cellRegex = Regex("""<t[dh]\b[^>]*>(.*?)</t[dh]>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        var headers: List<String> = emptyList()
        val rows = mutableListOf<VaadRow>()
        for (rowMatch in rowRegex.findAll(grid)) {
            val rowHtml = rowMatch.groupValues[1]
            val cells = cellRegex.findAll(rowHtml).map { cleanText(it.groupValues[1]) }.toList()
            if (cells.isEmpty() || cells.all { it.isBlank() }) continue
            val detailUrl = DETAIL_HREF.find(rowHtml)?.groupValues?.get(1)?.let { decodeEntities(it) }
            if (cells.joinToString(" ").contains("कुल प्रविष्टि")) continue
            if (cells.size == 1 && detailUrl == null && cells[0].replace(Regex("""[\d\s.…]+"""), "").isEmpty()) continue
            val isHeaderRow = rowHtml.contains("<th", ignoreCase = true) ||
                (headers.isEmpty() && rows.isEmpty() && detailUrl == null && cells.size >= 3 && cells.none { it.any(Char::isDigit) })
            if (isHeaderRow && headers.isEmpty()) {
                headers = cells
                continue
            }
            rows.add(VaadRow(cells, detailUrl))
        }
        val message = if (rows.isEmpty()) "कोई वाद नहीं मिला (No cases found)." else null
        return VaadResult(headers, rows, total, message)
    }

    fun parseDetail(html: String): VaadDetail {
        val rowRegex = Regex("""<tr\b[^>]*>(.*?)</tr>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val cellRegex = Regex("""<t[dh]\b[^>]*>(.*?)</t[dh]>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val pairs = mutableListOf<Pair<String, String>>()
        for (rowMatch in rowRegex.findAll(html)) {
            val cells = cellRegex.findAll(rowMatch.groupValues[1]).map { cleanText(it.groupValues[1]) }.filter { it.isNotBlank() }.toList()
            if (cells.size == 2) {
                val (label, value) = cells
                if (label.length in 2..80 && value.isNotBlank() && pairs.lastOrNull() != (label to value)) {
                    pairs.add(label.trimEnd(':').trim() to value)
                }
            }
        }
        return VaadDetail(pairs.take(200), meaningfulText(cleanLines(html)))
    }

    private fun meaningfulText(text: String): String {
        val chrome = listOf("राजस्व परिषद", "उत्तर प्रदेश", "Revenue Council", "Home", "मुख्य पृष्ठ", "Copyright", "सर्वाधिकार", "NIC", "Last Updated", "अंतिम अद्यतन")
        return text.lines().filter { line ->
            line.length > 2 && chrome.none { line == it || (line.startsWith("$it ") && line.length < 60) }
        }.joinToString("\n").trim()
    }
}
