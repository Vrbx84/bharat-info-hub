package com.bharatinfohub.app

import com.bharatinfohub.app.data.GeoRepository
import com.bharatinfohub.app.data.LandUnit
import com.bharatinfohub.app.data.LandUnitConverter
import com.bharatinfohub.app.data.StatePortals
import com.bharatinfohub.app.data.UpBhulekhNativeApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LandAndGeoTest {

    @Test
    fun landConverterSupportsAllUnitsNegativesNanAndSmartFormatting() {
        assertEquals(16, LandUnit.entries.size)
        assertEquals(2.47105, LandUnitConverter.convert(1.0, LandUnit.HECTARE, LandUnit.ACRE), 0.001)
        assertEquals(3.95368, LandUnitConverter.convert(1.0, LandUnit.HECTARE, LandUnit.UP_BIGHA), 0.001)
        assertEquals(11959.90046, LandUnitConverter.convert(1.0, LandUnit.HECTARE, LandUnit.SQ_YARD), 0.01)
        assertEquals(247.10538, LandUnitConverter.convert(1.0, LandUnit.HECTARE, LandUnit.DISMIL), 0.01)
        assertEquals(100.0, LandUnitConverter.convert(1.0, LandUnit.ACRE, LandUnit.DISMIL), 0.001)

        // Edge cases
        assertEquals(0.0, LandUnitConverter.convert(-5.0, LandUnit.HECTARE, LandUnit.ACRE), 0.0)
        assertEquals(0.0, LandUnitConverter.convert(Double.NaN, LandUnit.HECTARE, LandUnit.ACRE), 0.0)
        assertEquals(0.0, LandUnitConverter.convert(Double.POSITIVE_INFINITY, LandUnit.HECTARE, LandUnit.ACRE), 0.0)

        // Smart formatting removes trailing zeros
        assertEquals("10000", LandUnitConverter.formatArea(10_000.0))
        assertEquals("1", LandUnitConverter.formatArea(1.0))
        assertEquals("2.4711", LandUnitConverter.formatArea(2.4710538))
        assertEquals("0", LandUnitConverter.formatArea(Double.NaN))
        assertEquals("0", LandUnitConverter.formatArea(-1.0))
    }

    @Test
    fun geoJson2026InvariantsAndPortalCoverage() {
        val file = File("src/main/assets/states_districts.json")
        assertTrue("states_districts.json must exist", file.exists())
        val states = GeoRepository.parseStatesJson(file.readText(Charsets.UTF_8))
        assertEquals(36, states.size)

        val byName = states.associateBy { it.nameEn }
        for (s in states) {
            assertTrue("Missing portal entry for ${s.nameEn}", StatePortals.byState.containsKey(s.nameEn))
            assertTrue("Empty districts for ${s.nameEn}", s.districts.isNotEmpty())
            assertEquals("Duplicate districts in ${s.nameEn}", s.districts.size, s.districts.toSet().size)
            for (d in s.districts) {
                assertFalse("Parentheses left in district name: ${s.nameEn} / $d", d.contains("(") || d.contains(")"))
                assertFalse("HTML entity left in district name: ${s.nameEn} / $d", d.contains("&amp;"))
                assertEquals("Extra whitespace in district name: $d", d.trim(), d)
                assertFalse("Double space in district name: $d", d.contains("  "))
            }
            val portal = StatePortals.byState.getValue(s.nameEn)
            assertTrue("landUrl must be https: ${portal.landUrl}", portal.landUrl.startsWith("https://"))
        }

        // Key 2026 LGD/IGOD invariants
        val jk = byName.getValue("Jammu and Kashmir")
        assertEquals(20, jk.districts.size)
        assertFalse(jk.districts.contains("Leh"))
        assertFalse(jk.districts.contains("Kargil"))
        assertEquals(2, byName.getValue("Ladakh (UT)").districts.size)
        assertEquals(listOf("Lakshadweep"), byName.getValue("Lakshadweep (UT)").districts)

        assertEquals(28, byName.getValue("Andhra Pradesh").districts.size)
        assertEquals(28, byName.getValue("Arunachal Pradesh").districts.size)
        assertEquals(35, byName.getValue("Assam").districts.size)
        assertEquals(33, byName.getValue("Chhattisgarh").districts.size)
        assertEquals(13, byName.getValue("Delhi (NCT)").districts.size)
        assertEquals(34, byName.getValue("Gujarat").districts.size)
        assertEquals(23, byName.getValue("Haryana").districts.size)
        assertEquals(31, byName.getValue("Karnataka").districts.size)
        assertEquals(55, byName.getValue("Madhya Pradesh").districts.size)
        assertEquals(12, byName.getValue("Meghalaya").districts.size)
        assertEquals(11, byName.getValue("Mizoram").districts.size)
        assertEquals(17, byName.getValue("Nagaland").districts.size)
        assertEquals(23, byName.getValue("Punjab").districts.size)
        assertEquals(41, byName.getValue("Rajasthan").districts.size)
        assertEquals(6, byName.getValue("Sikkim").districts.size)
        assertEquals(38, byName.getValue("Tamil Nadu").districts.size)
        assertEquals(33, byName.getValue("Telangana").districts.size)
        assertEquals(75, byName.getValue("Uttar Pradesh").districts.size)
        assertEquals(23, byName.getValue("West Bengal").districts.size)

        // Modernized district names & alias search
        val up = byName.getValue("Uttar Pradesh")
        assertTrue(up.districts.contains("Prayagraj"))
        assertTrue(up.districts.contains("Ayodhya"))
        assertTrue(up.districts.contains("Shamli"))
        assertTrue(GeoRepository.districtMatches(up, "Prayagraj", "Allahabad"))
        assertEquals(
            UpBhulekhNativeApi.districts.map { it.en }.toSet(),
            up.districts.toSet()
        )

        val mp = byName.getValue("Madhya Pradesh")
        assertTrue(mp.districts.contains("Narmadapuram"))
        assertTrue(GeoRepository.districtMatches(mp, "Narmadapuram", "Hoshangabad"))

        val mh = byName.getValue("Maharashtra")
        assertTrue(mh.districts.contains("Chhatrapati Sambhajinagar"))
        assertTrue(mh.districts.contains("Dharashiv"))
        assertTrue(mh.districts.contains("Ahilyanagar"))

        val tg = byName.getValue("Telangana")
        assertTrue(tg.districts.contains("Hanumakonda"))

        // Audited portals & sources
        assertEquals("https://webgis2.mpbhulekh.gov.in/", StatePortals.byState.getValue("Madhya Pradesh").landUrl)
        assertTrue(StatePortals.officialDataSources.any { it.contains("https://api.data.gov.in/") })
    }
}
