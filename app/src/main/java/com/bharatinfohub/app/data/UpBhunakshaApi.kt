package com.bharatinfohub.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

data class NakshaPlace(val code: String, val name: String, val nameEn: String)

/**
 * Native in-app UP Bhunaksha client (`upbhunaksha.gov.in`, no login, no captcha).
 * Ported from Vrbx84/up-info-hub (`NakshaApi.kt`) with thread-safe CookieJar & disk cache.
 */
object UpBhunakshaApi {
    private const val HOME = "https://upbhunaksha.gov.in/"
    private const val BASE = "https://upbhunaksha.gov.in/bhunakshaserver"
    private val JSON_MEDIA = "application/json".toMediaType()
    private const val DAY = 24L * 60 * 60 * 1000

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

        @Volatile
        private var primed = false

        private suspend fun prime() {
            if (primed) return
            runCatching { execute(Request.Builder().url(HOME).build(), acceptEmpty = true) }
            primed = true
        }

        private suspend fun execute(request: Request, acceptEmpty: Boolean = false): String =
            withContext(Dispatchers.IO) {
                var lastError: Exception? = null
                repeat(5) { attempt ->
                    try {
                        client.newCall(request).execute().use { resp ->
                            val text = resp.body?.string().orEmpty()
                            if (resp.isSuccessful && (acceptEmpty || text.isNotBlank())) {
                                return@withContext text
                            }
                        }
                    } catch (e: Exception) {
                        lastError = e
                    }
                    if (attempt < 4) delay(550)
                }
                throw lastError ?: IllegalStateException("UP Bhunaksha returned empty reply")
            }

        private fun reqBuilder(url: String): Request.Builder = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"
            )
            .header("Referer", HOME)

        suspend fun levelValues(level: Int, codes: String): List<NakshaPlace> {
            val cacheKey = "naksha_lvl:$level:$codes"
            DiskJsonCache.getInstance()?.get(cacheKey, 14 * DAY, allowStale = false)?.let { hit ->
                val list = runCatching { parsePlaces(hit.payload) }.getOrDefault(emptyList())
                if (list.isNotEmpty()) return list
            }
            return try {
                prime()
                val body = FormBody.Builder()
                    .add("level", level.toString())
                    .add("codes", codes)
                    .build()
                val text = execute(reqBuilder("$BASE/masterdata/levelvalue").post(body).build())
                val parsed = parsePlaces(text)
                if (parsed.isNotEmpty()) DiskJsonCache.getInstance()?.put(cacheKey, text)
                parsed
            } catch (e: Exception) {
                DiskJsonCache.getInstance()?.get(cacheKey, 90 * DAY, allowStale = true)?.let { hit ->
                    val list = runCatching { parsePlaces(hit.payload) }.getOrDefault(emptyList())
                    if (list.isNotEmpty()) return list
                }
                throw e
            }
        }

        suspend fun plotInfo(gisCode: String, plotNo: String): String {
            val cleanPlot = plotNo.trim()
            val cacheKey = "naksha_info:$gisCode:$cleanPlot"
            return try {
                prime()
                val json = JSONObject().put("gisCode", gisCode).put("plotNo", cleanPlot)
                val text = execute(
                    reqBuilder("$BASE/MapInfo/getPlotInfo")
                        .post(json.toString().toRequestBody(JSON_MEDIA))
                        .build()
                ).trim()
                if (text.isNotBlank()) DiskJsonCache.getInstance()?.put(cacheKey, text)
                text
            } catch (e: Exception) {
                DiskJsonCache.getInstance()?.get(cacheKey, 30 * DAY, allowStale = true)?.payload ?: throw e
            }
        }

        suspend fun plotImageBase64(gisCode: String, plotNo: String): String? {
            val cleanPlot = plotNo.trim()
            val cacheKey = "naksha_img:$gisCode:$cleanPlot"
            return try {
                prime()
                val url = HttpUrl.Builder()
                    .scheme("https").host("upbhunaksha.gov.in")
                    .addPathSegments("bhunakshaserver/api/plots")
                    .addQueryParameter("gisCode", gisCode)
                    .addQueryParameter("plotNo", cleanPlot)
                    .addQueryParameter("type", "plot")
                    .build()
                val text = execute(reqBuilder(url.toString()).build())
                val b64 = runCatching { JSONObject(text).optString("imageBase64") }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                if (b64 != null) DiskJsonCache.getInstance()?.put(cacheKey, b64)
                b64
            } catch (e: Exception) {
                DiskJsonCache.getInstance()?.get(cacheKey, 30 * DAY, allowStale = true)?.payload ?: throw e
            }
        }
    }

    fun parsePlaces(text: String): List<NakshaPlace> {
        val trimmed = text.trimStart()
        if (trimmed.isEmpty()) return emptyList()
        val array: JSONArray = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            else -> {
                val obj = JSONObject(trimmed)
                var found: JSONArray? = null
                val keys = obj.keys()
                while (keys.hasNext() && found == null) {
                    found = obj.optJSONArray(keys.next())
                }
                found ?: JSONArray()
            }
        }
        val places = mutableListOf<NakshaPlace>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val extra = item.optJSONObject("extraParams")
            if (extra != null && extra.has("hasData") && !extra.optBoolean("hasData")) continue
            val code = item.optString("code").trim()
            val name = item.optString("value").trim()
            if (code.isBlank() || name.isBlank()) continue
            places.add(NakshaPlace(code, name, extra?.optString("nameEn").orEmpty().trim()))
        }
        return places
    }
}
