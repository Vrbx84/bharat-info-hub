package com.bharatinfohub.app

import com.bharatinfohub.app.data.IfscApi
import com.bharatinfohub.app.data.LocalityMatchScope
import com.bharatinfohub.app.data.PostalPinApi
import com.bharatinfohub.app.data.WeatherApi
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PostalPinIfscWeatherTest {

    @Test
    fun parsePostalPinResponseAndHandleEmptyOrMalformed() {
        val sample = """
            [{"Message":"Number of pincode(s) found:1","Status":"Success","PostOffice":[
              {"Name":"Patti SO","BranchType":"Sub Post Office","DeliveryStatus":"Delivery",
               "Block":"Patti","District":"Pratapgarh","Division":"Pratapgarh",
               "Region":"Allahabad","State":"Uttar Pradesh","Pincode":"230135"}
            ]}]
        """.trimIndent()
        val items = PostalPinApi.parseResponse(sample)
        assertEquals(1, items.size)
        assertEquals("Patti SO", items[0].name)
        assertEquals("230135", items[0].pincode)
        assertEquals("Uttar Pradesh", items[0].state)

        assertTrue(PostalPinApi.parseResponse("").isEmpty())
        assertTrue(PostalPinApi.parseResponse("   ").isEmpty())
        assertTrue(PostalPinApi.parseResponse("""[{"Status":"Error","PostOffice":null}]""").isEmpty())
    }

    @Test(expected = IllegalStateException::class)
    fun postalPinThrowsOnMalformedJson() {
        PostalPinApi.parseResponse("{not-valid-json")
    }

    @Test
    fun postalPinNormalizationAndScopePreventSilentWrongDistricts() {
        assertEquals("East Champaran", PostalPinApi.normalizeQuery("East Champaran (Motihari)"))
        assertEquals("North East Delhi", PostalPinApi.normalizeQuery("North East   Delhi "))

        val sample = """
            [{"Message":"ok","Status":"Success","PostOffice":[
              {"Name":"Patna GPO","BranchType":"Head Post Office","DeliveryStatus":"Delivery",
               "Block":"Patna","District":"Patna","Division":"Patna GPO",
               "Region":"Patna","State":"Bihar","Pincode":"800001"},
              {"Name":"Anolipatna","BranchType":"Branch Post Office","DeliveryStatus":"Delivery",
               "Block":"NA","District":"Jagatsinghapur","Division":"Cuttack",
               "Region":"Bhubaneswar","State":"Odisha","Pincode":"754140"}
            ]}]
        """.trimIndent()
        val parsed = PostalPinApi.parseResponse(sample)

        val strict = PostalPinApi.filterLocalitiesWithScope(parsed, "Bihar", "Patna (Capital)")
        assertEquals(LocalityMatchScope.STRICT_DISTRICT, strict.matchScope)
        assertEquals(1, strict.items.size)
        assertEquals("Patna GPO", strict.items[0].name)
        assertEquals("Patna", PostalPinApi.groupLabel(strict.items[0]))

        // Strict mismatch returns empty from filterLocalities and explicit STATE_ONLY_FALLBACK from scoped API
        assertTrue(PostalPinApi.filterLocalities(parsed, "Bihar", "Nalanda").isEmpty())
        val fallback = PostalPinApi.filterLocalitiesWithScope(parsed, "Bihar", "Nalanda")
        assertEquals(LocalityMatchScope.STATE_ONLY_FALLBACK, fallback.matchScope)
        assertEquals(1, fallback.items.size)

        // Blank state guard must never match everything
        val blankState = PostalPinApi.filterLocalitiesWithScope(parsed, "   ", "Patna")
        assertEquals(LocalityMatchScope.NONE, blankState.matchScope)
        assertTrue(blankState.items.isEmpty())
    }

    @Test
    fun parseIfscValidAndRejectMalformedOrEmpty() {
        val sample = """
            {"IFSC":"SBIN0001234","BANK":"State Bank of India","BRANCH":"HAJIGANJ",
             "ADDRESS":"PATNA","CITY":"PATNA","DISTRICT":"PATNA","STATE":"BIHAR",
             "MICR":"800002011","CONTACT":"0612","UPI":true,"IMPS":true,"NEFT":true,"RTGS":true}
        """.trimIndent()
        val d = IfscApi.parseResponse(sample)
        assertEquals("SBIN0001234", d.ifsc)
        assertEquals("State Bank of India", d.bank)
        assertTrue(d.upi && d.neft && d.rtgs && d.imps)
    }

    @Test(expected = IllegalStateException::class)
    fun ifscRejectsEmptyResponse() {
        IfscApi.parseResponse("")
    }

    @Test(expected = IllegalStateException::class)
    fun ifscRejectsMalformedJson() {
        IfscApi.parseResponse("<html>502 Bad Gateway</html>")
    }

    @Test
    fun weatherDisambiguatesDuplicateCityNamesByState() {
        val pratapgarhResults = JSONArray(
            """
            [
              {"name":"Pratapgarh","admin1":"Rajasthan","latitude":24.03,"longitude":74.78},
              {"name":"Pratapgarh","admin1":"Uttar Pradesh","latitude":25.89,"longitude":81.94}
            ]
            """.trimIndent()
        )
        val upPick = WeatherApi.pickBestPlace(pratapgarhResults, "Uttar Pradesh")
        assertNotNull(upPick)
        assertEquals("Uttar Pradesh", upPick!!.getString("admin1"))

        val rjPick = WeatherApi.pickBestPlace(pratapgarhResults, "Rajasthan")
        assertNotNull(rjPick)
        assertEquals("Rajasthan", rjPick!!.getString("admin1"))

        val bilaspurResults = JSONArray(
            """
            [
              {"name":"Bilaspur","admin1":"Chhattisgarh","latitude":22.08,"longitude":82.15},
              {"name":"Bilaspur","admin1":"Himachal Pradesh","latitude":31.33,"longitude":76.76}
            ]
            """.trimIndent()
        )
        assertEquals("Himachal Pradesh", WeatherApi.pickBestPlace(bilaspurResults, "Himachal Pradesh")!!.getString("admin1"))
        assertEquals("Chhattisgarh", WeatherApi.pickBestPlace(bilaspurResults, "Chhattisgarh")!!.getString("admin1"))

        val delhiResults = JSONArray(
            """
            [
              {"name":"New Delhi","admin1":"Delhi","latitude":28.61,"longitude":77.21}
            ]
            """.trimIndent()
        )
        assertEquals("Delhi", WeatherApi.pickBestPlace(delhiResults, "Delhi (NCT)")!!.getString("admin1"))
    }

    @Test
    fun parseWeatherForecast() {
        val sample = """
            {"current_weather":{"temperature":24.5,"windspeed":9.2,"weathercode":1},
             "daily":{"time":["2026-12-29"],"temperature_2m_max":[27.0],
                      "temperature_2m_min":[12.5],"precipitation_probability_max":[10],"weathercode":[1]}}
        """.trimIndent()
        val r = WeatherApi.parseForecast("Lucknow, Uttar Pradesh", sample)
        assertEquals(24.5, r.currentTemp, 0.01)
        assertEquals(1, r.daily.size)
        assertEquals(10, r.daily[0].rainChance)
    }

    @Test(expected = IllegalStateException::class)
    fun weatherRejectsMalformedJson() {
        WeatherApi.parseForecast("Test", "{broken")
    }
}
