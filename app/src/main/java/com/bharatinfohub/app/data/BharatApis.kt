package com.bharatinfohub.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object HttpPool {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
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
    fun parseResponse(jsonText: String): List<PostOfficeItem> {
        val root = JSONArray(jsonText)
        if (root.length() == 0) return emptyList()
        val first = root.getJSONObject(0)
        if (!first.optString("Status").equals("Success", ignoreCase = true)) return emptyList()
        val arr = first.optJSONArray("PostOffice") ?: return emptyList()
        val out = ArrayList<PostOfficeItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                PostOfficeItem(
                    name = o.optString("Name"),
                    branchType = o.optString("BranchType"),
                    deliveryStatus = o.optString("DeliveryStatus"),
                    block = o.optString("Block"),
                    district = o.optString("District"),
                    division = o.optString("Division"),
                    region = o.optString("Region"),
                    state = o.optString("State"),
                    pincode = o.optString("Pincode")
                )
            )
        }
        return out
    }

    suspend fun lookup(query: String): List<PostOfficeItem> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        require(clean.isNotEmpty()) { "Query cannot be empty" }
        val url = if (clean.matches(Regex("^\\d{6}$"))) {
            "https://api.postalpincode.in/pincode/$clean"
        } else {
            val enc = URLEncoder.encode(clean, "UTF-8")
            "https://api.postalpincode.in/postoffice/$enc"
        }
        val req = Request.Builder().url(url).header("Accept", "application/json").build()
        val body = HttpPool.client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        parseResponse(body)
    }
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
    fun parseResponse(jsonText: String): IfscDetails {
        val o = JSONObject(jsonText)
        return IfscDetails(
            ifsc = o.optString("IFSC"),
            bank = o.optString("BANK"),
            branch = o.optString("BRANCH"),
            address = o.optString("ADDRESS"),
            city = o.optString("CITY"),
            district = o.optString("DISTRICT"),
            state = o.optString("STATE"),
            micr = o.optString("MICR"),
            contact = o.optString("CONTACT"),
            upi = o.optBoolean("UPI", false),
            imps = o.optBoolean("IMPS", false),
            neft = o.optBoolean("NEFT", false),
            rtgs = o.optBoolean("RTGS", false)
        )
    }

    suspend fun lookup(ifscCode: String): IfscDetails = withContext(Dispatchers.IO) {
        val clean = ifscCode.trim().uppercase()
        require(clean.matches(Regex("^[A-Z]{4}0[A-Z0-9]{6}$"))) { "Invalid IFSC format" }
        val req = Request.Builder()
            .url("https://ifsc.razorpay.com/$clean")
            .header("Accept", "application/json")
            .build()
        val body = HttpPool.client.newCall(req).execute().use { resp ->
            if (resp.code == 404) throw IllegalStateException("IFSC not found")
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        parseResponse(body)
    }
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
    fun weatherDescription(code: Int, isHindi: Boolean): String = when (code) {
        0 -> if (isHindi) "साफ़ आसमान" else "Clear sky"
        1, 2, 3 -> if (isHindi) "हल्के बादल" else "Partly cloudy"
        45, 48 -> if (isHindi) "कोहरा" else "Fog"
        51, 53, 55 -> if (isHindi) "बूंदाबांदी" else "Drizzle"
        61, 63, 65 -> if (isHindi) "बारिश" else "Rain"
        80, 81, 82 -> if (isHindi) "तेज़ बौछारें" else "Rain showers"
        95, 96, 99 -> if (isHindi) "आंधी-तूफ़ान" else "Thunderstorm"
        else -> if (isHindi) "सामान्य मौसम" else "Normal"
    }

    fun parseForecast(locationLabel: String, jsonText: String): WeatherReport {
        val root = JSONObject(jsonText)
        val cur = root.getJSONObject("current_weather")
        val dailyObj = root.getJSONObject("daily")
        val dates = dailyObj.getJSONArray("time")
        val maxArr = dailyObj.getJSONArray("temperature_2m_max")
        val minArr = dailyObj.getJSONArray("temperature_2m_min")
        val rainArr = dailyObj.optJSONArray("precipitation_probability_max")
        val codeArr = dailyObj.optJSONArray("weathercode")
        val days = ArrayList<DailyForecast>(dates.length())
        for (i in 0 until dates.length()) {
            days.add(
                DailyForecast(
                    date = dates.getString(i),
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

    suspend fun fetchForCity(cityQuery: String): WeatherReport = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(cityQuery.trim(), "UTF-8")
        val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=$q&count=1&countryCode=IN"
        val geoBody = HttpPool.client.newCall(Request.Builder().url(geoUrl).build()).execute().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("Geocoding HTTP ${r.code}")
            r.body?.string().orEmpty()
        }
        val results = JSONObject(geoBody).optJSONArray("results")
            ?: throw IllegalStateException("Location not found in India")
        if (results.length() == 0) throw IllegalStateException("Location not found in India")
        val place = results.getJSONObject(0)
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
        val fcBody = HttpPool.client.newCall(Request.Builder().url(fcUrl).build()).execute().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("Weather HTTP ${r.code}")
            r.body?.string().orEmpty()
        }
        parseForecast(label, fcBody)
    }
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

data class UpRorSummary(
    val khata: String,
    val uniqueCode: String,
    val landTypes: List<String>,
    val khasras: List<String>,
    val owners: List<String>,
    val orders: List<String>,
    val remarks: List<String>,
    val revenue: String
)

object UpBhulekhNativeApi {
    private const val BASE = "https://upbhulekh.gov.in/WS_bhulekh/api"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36"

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
        UpDistrict("153", "खीरी", "Lakhimpur Kheri"),
        UpDistrict("189", "कुशीनगर", "Kushinagar"),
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

    private suspend fun postJson(path: String, fields: Map<String, String>): String =
        withContext(Dispatchers.IO) {
            val payload = JSONObject()
            fields.forEach { (k, v) -> payload.put(k, v) }
            val req = Request.Builder()
                .url("$BASE$path")
                .header("User-Agent", UA)
                .header("Origin", "https://upbhulekh.gov.in")
                .header("Referer", "https://upbhulekh.gov.in/")
                .header("Accept", "application/json")
                .post(payload.toString().toRequestBody(JSON_MEDIA))
                .build()
            HttpPool.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("UP Bhulekh HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }
        }

    suspend fun tehsils(districtCode: String): List<UpTehsil> {
        val arr = JSONArray(postJson("/tehsils", mapOf("districtCode" to districtCode)))
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            UpTehsil(
                code = o.optString("tehsil_code_census"),
                hi = o.optString("tname"),
                en = o.optString("tname_eng")
            )
        }.sortedBy { it.hi }
    }

    suspend fun villages(districtCode: String, tehsilCode: String): List<UpVillage> {
        val arr = JSONArray(
            postJson("/villagesRtk", mapOf("districtCode" to districtCode, "tehsilCode" to tehsilCode))
        )
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            UpVillage(
                code = o.optString("village_code_census"),
                hi = o.optString("vname"),
                en = o.optString("vname_eng"),
                pargana = o.optString("pname")
            )
        }.sortedBy { it.hi }
    }

    private fun parseRecords(raw: String): List<UpRecordRow> {
        val arr = JSONArray(raw)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            UpRecordRow(
                name = o.optString("name"),
                father = o.optString("father"),
                khata = o.optString("khata_number"),
                khasra = o.optString("khasra_no"),
                area = o.optString("area"),
                uniqueCode = o.optString("unique_code")
            )
        }
    }

    suspend fun search(
        districtCode: String,
        villageCode: String,
        query: String,
        mode: String
    ): List<UpRecordRow> {
        val q = query.trim()
        return when (mode) {
            "gata" -> parseRecords(
                postJson(
                    "/uniqueCode",
                    mapOf("villageCodeCensus" to villageCode, "khataNumber" to q, "eDCC" to districtCode)
                )
            )
            "khata" -> parseRecords(
                postJson(
                    "/uniqueCodek",
                    mapOf("villageCode" to villageCode, "khataNumber" to q.padStart(5, '0'), "districtCode" to districtCode)
                )
            )
            else -> parseRecords(
                postJson(
                    "/uniqueCoden",
                    mapOf("villageCode" to villageCode, "name" to q, "districtCode" to districtCode)
                )
            )
        }
    }

    suspend fun rorDetail(
        districtCode: String,
        tehsilCode: String,
        villageCode: String,
        khata: String,
        uniqueCode: String
    ): UpRorSummary {
        val raw = postJson(
            "/ror",
            mapOf(
                "districtCode" to districtCode,
                "tehsilCode" to tehsilCode,
                "villageCode" to villageCode,
                "khataNumber" to khata,
                "uniqueCode" to uniqueCode
            )
        )
        val obj = JSONObject(raw)
        val landTypes = mutableListOf<String>()
        obj.optJSONArray("landDesc")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val s = "${o.optString("land_type")} ${o.optString("land_type_desc")}".trim()
                if (s.isNotEmpty()) landTypes.add(s)
            }
        }
        val khasras = mutableListOf<String>()
        obj.optJSONArray("khasra")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                khasras.add("${o.optString("khasra_no")} — ${o.optString("area")} हे०")
            }
        }
        val owners = mutableListOf<String>()
        obj.optJSONObject("response1")?.optJSONArray("data")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val main = listOf(o.optString("name"), o.optString("father"), o.optString("address"))
                    .filter { it.isNotBlank() }.joinToString(" / ")
                val share = o.optString("share").takeIf { it.isNotBlank() && it != "-" }
                val hissa = o.optString("hissa").takeIf { it.isNotBlank() && it != "0" }
                val extra = listOfNotNull(
                    share?.let { "अंश: $it" },
                    hissa?.let { "$it हे०" }
                ).joinToString(" | ")
                owners.add(if (extra.isNotEmpty()) "${i + 1}) $main ($extra)" else "${i + 1}) $main")
            }
        }
        val orders = mutableListOf<String>()
        obj.optJSONObject("cnameResponse1")?.optJSONArray("data")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val line = listOf(
                    o.optString("designation"),
                    o.optString("order_no"),
                    o.optString("order_date"),
                    o.optString("transfer_type_desc")
                ).filter { it.isNotBlank() }.joinToString(" / ")
                if (line.isNotBlank()) orders.add(line)
            }
        }
        val remarks = mutableListOf<String>()
        for (k in listOf("remark", "remark1", "remarkCompliance", "remarksNotRelated")) {
            obj.optJSONObject(k)?.optJSONArray("data")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val t = arr.getJSONObject(i).optString("remark_desc").trim()
                    if (t.isNotBlank()) remarks.add(t)
                }
            }
        }
        var rev = ""
        obj.optJSONArray("lr_payblexDTOs")?.let { arr ->
            if (arr.length() > 0) rev = arr.getJSONObject(0).optString("land_revenue_payable")
        }
        return UpRorSummary(khata, uniqueCode, landTypes, khasras, owners, orders, remarks, rev)
    }
}
