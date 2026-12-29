package com.bharatinfohub.app

import com.bharatinfohub.app.data.Base64Codec
import com.bharatinfohub.app.data.EcourtsNativeApi
import com.bharatinfohub.app.data.GeoRepository
import com.bharatinfohub.app.data.MandiNativeApi
import com.bharatinfohub.app.data.MandiRow
import com.bharatinfohub.app.data.PostOfficeItem
import com.bharatinfohub.app.data.PostalPinApi
import com.bharatinfohub.app.data.UpBhulekhNativeApi
import com.bharatinfohub.app.data.UpBhunakshaApi
import com.bharatinfohub.app.data.UpVaadApi
import com.bharatinfohub.app.data.WeatherApi
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NativeFixesTest {

    @Test
    fun bidirectionalDistrictAliasesForPinAndMandi() = runBlocking {
        val states = GeoRepository.parseStatesJson(
            File("src/main/assets/states_districts.json").readText(Charsets.UTF_8)
        )
        val up = states.first { it.nameEn == "Uttar Pradesh" }
        val mh = states.first { it.nameEn == "Maharashtra" }
        val mp = states.first { it.nameEn == "Madhya Pradesh" }

        // Forward AND reverse alias lookup
        assertTrue(GeoRepository.aliasCandidates(up, "Prayagraj").contains("Allahabad"))
        assertTrue(GeoRepository.aliasCandidates(up, "Allahabad").contains("Prayagraj"))
        assertTrue(GeoRepository.aliasCandidates(up, "Ayodhya").contains("Faizabad"))
        assertTrue(GeoRepository.aliasCandidates(mh, "Chhatrapati Sambhajinagar").contains("Aurangabad"))
        assertTrue(GeoRepository.aliasCandidates(mh, "Aurangabad").contains("Chhatrapati Sambhajinagar"))
        assertTrue(GeoRepository.aliasCandidates(mh, "Ahilyanagar").contains("Ahmednagar"))
        assertTrue(GeoRepository.aliasCandidates(mh, "Dharashiv").contains("Osmanabad"))
        assertTrue(GeoRepository.aliasCandidates(mp, "Narmadapuram").contains("Hoshangabad"))

        // PostalPinApi retries legacy name when modern returns 0 and deduplicates
        val pinTried = mutableListOf<String>()
        val pinResults = PostalPinApi.lookupWithAliases(
            primary = "Prayagraj",
            aliases = GeoRepository.aliasCandidates(up, "Prayagraj").drop(1)
        ) { term ->
            pinTried.add(term)
            if (term == "Allahabad") {
                listOf(
                    PostOfficeItem("Allahabad Kutchery", "SO", "Delivery", "Sadar", "Allahabad", "Allahabad", "Allahabad", "Uttar Pradesh", "211002"),
                    PostOfficeItem("Allahabad Kutchery", "SO", "Delivery", "Sadar", "Allahabad", "Allahabad", "Allahabad", "Uttar Pradesh", "211002")
                )
            } else emptyList()
        }
        assertEquals(listOf("Prayagraj", "Allahabad"), pinTried)
        assertEquals(1, pinResults.size)
        assertEquals("211002", pinResults[0].pincode)

        // MandiNativeApi retries legacy name when modern returns 0 and reports matched alias
        val mandiTried = mutableListOf<String>()
        val (mandiRows, aliasUsed) = MandiNativeApi.fetchWithDistrictAliases(
            primaryDistrict = "Chhatrapati Sambhajinagar",
            aliases = GeoRepository.aliasCandidates(mh, "Chhatrapati Sambhajinagar").drop(1)
        ) { dist ->
            mandiTried.add(dist)
            if (dist == "Aurangabad") {
                listOf(
                    MandiRow("Maharashtra", "Aurangabad", "Aurangabad", "Onion", "Red", "29/12/2026", 1100, 2200, 1700),
                    MandiRow("Maharashtra", "Aurangabad", "Aurangabad", "Onion", "Red", "29/12/2026", 1100, 2200, 1700)
                )
            } else emptyList()
        }
        assertEquals(listOf("Chhatrapati Sambhajinagar", "Aurangabad"), mandiTried)
        assertEquals("Aurangabad", aliasUsed)
        assertEquals(1, mandiRows.size)
        assertEquals(1700, mandiRows[0].modalPrice)
    }

    @Test
    fun weatherFallbackWttrParserAndProviderLabel() = runBlocking {
        val wttrSample = """
            {
              "nearest_area": [{"areaName": [{"value": "Lucknow"}], "region": [{"value": "Uttar Pradesh"}]}],
              "current_condition": [{"temp_C": "18", "windspeedKmph": "12", "weatherCode": "116"}],
              "weather": [
                {"date": "2026-12-30", "maxtempC": "22", "mintempC": "10",
                 "hourly": [{"chanceofrain": "5", "weatherCode": "113"}, {"chanceofrain": "25", "weatherCode": "116"}]}
              ]
            }
        """.trimIndent()
        val parsed = WeatherApi.parseWttrForecast("Lucknow, Uttar Pradesh", wttrSample)
        assertEquals("wttr.in", parsed.provider)
        assertEquals("Lucknow, Uttar Pradesh", parsed.locationLabel)
        assertEquals(18.0, parsed.currentTemp, 0.01)
        assertEquals(12.0, parsed.windSpeed, 0.01)
        assertEquals(2, parsed.currentCode)
        assertEquals(1, parsed.daily.size)
        assertEquals(25, parsed.daily[0].rainChance)

        // Open-Meteo 429 automatically falls back to wttr.in
        val report = WeatherApi.fetchWithFallback(
            primary = { throw IllegalStateException("Weather HTTP 429") },
            fallback = { parsed }
        )
        assertEquals("wttr.in", report.provider)
        assertEquals(18.0, report.currentTemp, 0.01)
    }

    @Test
    fun upBhulekhPublicBhuApiCryptoRoundtripAndParsing() {
        val rawBytes = "hello-भिवनी-123".toByteArray(Charsets.UTF_8)
        assertArrayEquals(rawBytes, Base64Codec.decode(Base64Codec.encode(rawBytes)))
        assertArrayEquals(rawBytes, Base64Codec.decode(Base64Codec.encode(rawBytes, urlSafe = true, pad = false)))

        val outerPlain = """{"districtCode":"173","tehsilCode":"00826"}"""
        val outerEnc = UpBhulekhNativeApi.encryptText1(outerPlain)
        assertFalse(outerEnc.contains("173"))
        assertEquals(outerPlain, UpBhulekhNativeApi.decryptText1(outerEnc))

        val hash = UpBhulekhNativeApi.hashOf("header.payload.signature")
        assertEquals(7, hash.length)
        val fieldEnc = UpBhulekhNativeApi.encryptField("159132", hash)
        assertFalse(fieldEnc.contains("="))
        assertFalse(fieldEnc.contains("+"))
        assertEquals("159132", UpBhulekhNativeApi.decryptField(fieldEnc, hash))

        val rows = UpBhulekhNativeApi.parseRecords(
            """[{"name":"असगर अली","father":"बाबू","khata_number":"00152","khasra_no":"551","area":"0.6030","unique_code":"1591320551000012"}]"""
        )
        assertEquals(1, rows.size)
        assertEquals("00152", rows[0].khata)
        assertEquals("551", rows[0].khasra)
    }

    @Test
    fun ecourtsInvalidRequestAutoResetsSessionAndRotatesTokens() = runBlocking {
        val seenTokens = mutableListOf<String>()
        var clearedCount = 0
        var homeCalls = 0
        val fake = object : EcourtsNativeApi.Transport {
            override fun getHomeHtml(): String {
                homeCalls++
                val tok = if (homeCalls == 1) "tok_home_1" else "tok_home_2"
                return """<input type="hidden" id="app_token" value="$tok" /><img src="vendor/securimage/securimage_show.php?sid=home$homeCalls">"""
            }

            override fun postAjax(path: String, fields: Map<String, String>, appToken: String): String {
                seenTokens.add("$path:$appToken")
                return when {
                    path == "casestatus/getCaptcha" && homeCalls == 1 ->
                        """{"div_captcha":"securimage_show.php?sid=cap1","app_token":"tok_cap_1"}"""
                    path == "casestatus/getCaptcha" && homeCalls >= 2 ->
                        """{"div_captcha":"securimage_show.php?sid=cap2","app_token":"tok_cap_2"}"""
                    path == "cnr_status/searchByCNR/" && appToken == "tok_cap_1" ->
                        """{"errormsg":"<strong>Oops!</strong> Invalid Request...!Try once again","app_token":""}"""
                    else ->
                        """{"casetype_list":"<table><tr><td>Status</td><td>Pending</td></tr></table>","app_token":"tok_final"}"""
                }
            }

            override fun downloadCaptcha(pathOrFragment: String): ByteArray =
                ByteArray(32) { 0x42 }

            override fun clearCookies() {
                clearedCount++
            }
        }

        val session = EcourtsNativeApi.Session(fake)
        val cap1 = session.loadCaptcha()
        assertEquals(32, cap1.size)
        assertEquals("tok_cap_1", session.appToken)

        // First search hits "Invalid Request" -> session auto-resets ONCE & fetches fresh captcha + rotated token
        val outcome = session.searchByCnr("UPPR010012342025", "ABCDE")
        assertTrue(outcome.sessionWasReset)
        assertNull(outcome.result)
        assertTrue(outcome.nextCaptcha != null && outcome.nextCaptcha!!.size == 32)
        assertEquals("tok_cap_2", session.appToken)
        assertEquals(2, clearedCount)
        assertEquals(2, homeCalls)

        // Retry with fresh captcha succeeds and rotates token to tok_final
        val okOutcome = session.searchByCnr("UPPR010012342025", "FGHIJ")
        assertFalse(okOutcome.sessionWasReset)
        assertNull(okOutcome.errorMessage)
        assertEquals("Pending", okOutcome.result?.pairs?.first()?.second)
        assertEquals("tok_final", session.appToken)
    }

    @Test
    fun bhunakshaAndVaadParsersHandleValidHtmlAndJson() {
        val nakshaJson = """
            [
              {"code":"173","value":"प्रतापगढ़","extraParams":{"nameEn":"Pratapgarh","hasData":true}},
              {"code":"999","value":"खाली","extraParams":{"nameEn":"Empty","hasData":false}}
            ]
        """.trimIndent()
        val places = UpBhunakshaApi.parsePlaces(nakshaJson)
        assertEquals(1, places.size)
        assertEquals("173", places[0].code)

        val vaadHtml = """
            <html><body>
              <input type="hidden" name="__VIEWSTATE" value="abc123" />
              <table id="DBGrid">
                <tr><th>Case No</th><th>Party</th></tr>
                <tr><td><a href="case_all_detail.aspx?id=42">T201902570400123</a></td><td>राम बनाम श्याम</td></tr>
              </table>
              <div>कुल प्रविष्टियाँ : 1</div>
            </body></html>
        """.trimIndent()
        assertEquals("abc123", UpVaadApi.hiddenFields(vaadHtml)["__VIEWSTATE"])
        val parsed = UpVaadApi.parseResult(vaadHtml)
        assertEquals(1, parsed.rows.size)
        assertEquals("case_all_detail.aspx?id=42", parsed.rows[0].detailUrl)
        assertEquals("कुल प्रविष्टियाँ : 1", parsed.totalText)
    }
}
