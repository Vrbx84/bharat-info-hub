package com.bharatinfohub.app

import com.bharatinfohub.app.data.EcourtsNativeApi
import com.bharatinfohub.app.data.GeoRepository
import com.bharatinfohub.app.data.IfscApi
import com.bharatinfohub.app.data.LandUnit
import com.bharatinfohub.app.data.LandUnitConverter
import com.bharatinfohub.app.data.MandiNativeApi
import com.bharatinfohub.app.data.NcertNativeApi
import com.bharatinfohub.app.data.PostalPinApi
import com.bharatinfohub.app.data.StatePortals
import com.bharatinfohub.app.data.WeatherApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BharatLogicTest {

    @Test
    fun parsePostalPinResponse() {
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
    }

    @Test
    fun parseIfscResponse() {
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

    @Test
    fun convertLandUnits() {
        val acres = LandUnitConverter.convert(1.0, LandUnit.HECTARE, LandUnit.ACRE)
        assertEquals(2.47105, acres, 0.001)
        val bigha = LandUnitConverter.convert(1.0, LandUnit.HECTARE, LandUnit.UP_BIGHA)
        assertEquals(3.95368, bigha, 0.001)
        assertEquals(0.0, LandUnitConverter.convert(-5.0, LandUnit.HECTARE, LandUnit.ACRE), 0.0)
    }

    @Test
    fun filterLocalitiesPreventsCrossStateLeaks() {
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
        val filtered = PostalPinApi.filterLocalities(parsed, "Bihar", "Patna")
        assertEquals(1, filtered.size)
        assertEquals("Patna GPO", filtered[0].name)
        assertEquals("Patna", PostalPinApi.groupLabel(filtered[0]))
    }

    @Test
    fun parseMandiNcertAndEcourts() {
        val mandiJson = """
            {"records":[{"state":"Maharashtra","district":"Pune","market":"Pune",
             "commodity":"Onion","variety":"Red","arrival_date":"29/12/2026",
             "min_price":"1200","max_price":"2400","modal_price":1800}]}
        """.trimIndent()
        val mRows = MandiNativeApi.parseResponse(mandiJson)
        assertEquals(1, mRows.size)
        assertEquals(1800, mRows[0].modalPrice)

        val ncertHtml = """
            <script>
            function change1(sind) {
              if ((document.test.tclass.value == 10) && (document.test.tsubject.options[sind].text == "Mathematics")) {
                document.test.tbook.options[1].text = "Mathematics";
                document.test.tbook.options[1].value = "textbook.php?jemh1=0-14";
              }
            }
            </script>
        """.trimIndent()
        val books = NcertNativeApi.parseCatalog(ncertHtml)
        assertEquals(1, books.size)
        assertEquals("jemh1", books[0].bookCode)
        assertEquals(14, books[0].endChapter)

        val ecourtsHtml = "<table><tr><td>Case Type</td><td>CIVIL SUIT</td></tr><tr><td>Status</td><td>Pending</td></tr></table>"
        val ec = EcourtsNativeApi.parseCaseHtml(ecourtsHtml)
        assertEquals(2, ec.pairs.size)
        assertEquals("UPPR010012342025", EcourtsNativeApi.normalizeCnr("uppr-01-001234-2025"))
    }

    @Test
    fun geoJsonContainsAll36StatesAndPortalCoverage() {
        val file = java.io.File("src/main/assets/states_districts.json")
        assertTrue("states_districts.json must exist", file.exists())
        val states = GeoRepository.parseStatesJson(file.readText(Charsets.UTF_8))
        assertEquals(36, states.size)
        for (s in states) {
            assertTrue("Missing portal entry for ${s.nameEn}", StatePortals.byState.containsKey(s.nameEn))
            assertTrue("Empty districts for ${s.nameEn}", s.districts.isNotEmpty())
        }
    }
}
