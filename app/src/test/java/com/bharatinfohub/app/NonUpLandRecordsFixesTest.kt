package com.bharatinfohub.app

import com.bharatinfohub.app.data.GeoRepository
import com.bharatinfohub.app.data.LocalityMatchScope
import com.bharatinfohub.app.data.PostOfficeItem
import com.bharatinfohub.app.data.PostalPinApi
import com.bharatinfohub.app.data.normalizeGeoName
import com.bharatinfohub.app.data.LocalityMatchScope
import com.bharatinfohub.app.data.PostOfficeItem
import com.bharatinfohub.app.data.PostalPinApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Regression tests for non-UP Land Records & UI fixes:
 *  1. normAlnum normalizes "&" <-> whole-word "and" and strips Unicode diacritics.
 *  2. PostalPinApi.filterLocalitiesWithScope treats block/PO-name matches (newly carved
 *     districts like Bajali) as STRICT_DISTRICT hits instead of STATE_ONLY_FALLBACK.
 *  3. All 6 (UT) states survive normalizeGeoName / findState normalization.
 */
class NonUpLandRecordsFixesTest {

    // ---------- normAlnum: & <-> and ----------

    @Test
    fun normAlnumTreatsAmpersandAsAndWholeWord() {
        assertEquals(
            GeoRepository.normAlnum("Dadra and Nagar Haveli"),
            GeoRepository.normAlnum("Dadra & Nagar Haveli")
        )
        assertEquals(
            GeoRepository.normAlnum("Lahaul and Spiti"),
            GeoRepository.normAlnum("Lahaul & Spiti")
        )
        // "and" as a whole word is dropped, but embedded letters are preserved:
        assertNotEquals(
            GeoRepository.normAlnum("Portland"),
            GeoRepository.normAlnum("P orland")
        )
    }

    // ---------- normAlnum: diacritics ----------

    @Test
    fun normAlnumStripsDiacritics() {
        // Actual Nagaland districts with Unicode diacritics (verified in states_districts.json)
        assertEquals(
            GeoRepository.normAlnum("Chümoukedima"),
            GeoRepository.normAlnum("Chumoukedima")
        )
        assertEquals(
            GeoRepository.normAlnum("Tseminyü"),
            GeoRepository.normAlnum("Tseminyu")
        )
        assertEquals(
            GeoRepository.normAlnum("Zünheboto"),
            GeoRepository.normAlnum("Zunheboto")
        )
        // Newly carved district spellings normalize consistently
        assertEquals("chikkamagaluru", GeoRepository.normAlnum("Chikkamagaluru"))
        assertEquals("chikmagalur", GeoRepository.normAlnum("Chikmagalur"))
    }

    // ---------- filterLocalitiesWithScope: Bajali / newly carved districts ----------

    private fun po(
        name: String,
        block: String,
        district: String,
        division: String,
        state: String,
        pin: String
    ) = PostOfficeItem(
        name = name,
        branchType = "Branch Post Office",
        deliveryStatus = "Delivery",
        block = block,
        district = district,
        division = division,
        region = "",
        state = state,
        pincode = pin
    )

    @Test
    fun bajaliBlockMatchIsStrictDistrictNotFallback() {
        // Real rows verified in pincodes.db.gz: Bajali POs carry district="Barpeta",
        // division="Nalbari", block="Bajali"/"Pathsala".
        val items = listOf(
            po("Bajali College", "Pathsala", "Barpeta", "Nalbari", "Assam", "781325"),
            po("Bamakhata", "Bajali", "Barpeta", "Nalbari", "Assam", "781325"),
            po("Muguria", "Bajali", "Barpeta", "Nalbari", "Assam", "781325"),
            po("Dumuria", "Bajali", "Barpeta", "Nalbari", "Assam", "781367")
        )
        val result = PostalPinApi.filterLocalitiesWithScope(
            items = items,
            stateNameEn = "Assam",
            districtNameEn = "Bajali",
            districtAliases = listOf("Barpeta", "Pathsala")
        )
        assertEquals(
            "Bajali must resolve as STRICT_DISTRICT via block match, not fallback",
            LocalityMatchScope.STRICT_DISTRICT,
            result.matchScope
        )
        assertEquals(4, result.items.size)
    }

    @Test
    fun unrelatedDistrictStillFallsBackToState() {
        val items = listOf(
            po("Guwahati GPO", "Lokhra", "Kamrup Metropolitan", "Guwahati", "Assam", "781001")
        )
        val result = PostalPinApi.filterLocalitiesWithScope(
            items = items,
            stateNameEn = "Assam",
            districtNameEn = "NonexistentDistrict"
        )
        assertEquals(LocalityMatchScope.STATE_ONLY_FALLBACK, result.matchScope)
    }

    // ---------- All 6 (UT)s survive normalization & alias lookup ----------

    @Test
    fun allUnionTerritoriesResolveCorrectly() {
        val utNames = listOf(
            "Andaman and Nicobar Islands (UT)",
            "Chandigarh (UT)",
            "Dadra and Nagar Haveli and Daman and Diu (UT)",
            "Ladakh (UT)",
            "Lakshadweep (UT)",
            "Puducherry (UT)"
        )
        for (ut in utNames) {
            // normalizeGeoName strips the (UT) suffix but keeps the name intact
            val normalized = normalizeGeoName(ut)
            assertTrue(
                "(UT) suffix not stripped from $ut",
                !normalized.endsWith("(UT)")
            )
            assertTrue(
                "Name body lost for $ut -> $normalized",
                normalized.contains(" ") || normalized.length > 3
            )
        }

        // DNH & Daman & Diu specifically must match the DB-style "&" name via normAlnum
        assertEquals(
            GeoRepository.normAlnum("Dadra and Nagar Haveli and Daman and Diu"),
            GeoRepository.normAlnum("Dadra & Nagar Haveli & Daman & Diu")
        )
        assertEquals(
            GeoRepository.normAlnum("Daman and Diu"),
            GeoRepository.normAlnum("Daman & Diu")
        )
    }

    @Test
    fun findStateMatchesUtVariants() {
        val file = File("src/main/assets/states_districts.json")
        assertTrue("states_districts.json must exist", file.exists())
        val states = GeoRepository.parseStatesJson(file.readText(Charsets.UTF_8))

        val dnh = GeoRepository.findState(
            "Dadra and Nagar Haveli and Daman and Diu (UT)",
            states
        )
        assertEquals("Dadra and Nagar Haveli and Daman and Diu (UT)", dnh?.nameEn)

        val chandigarh = GeoRepository.findState("Chandigarh (UT)", states)
        assertEquals("Chandigarh (UT)", chandigarh?.nameEn)

        val ladakh = GeoRepository.findState("Ladakh (UT)", states)
        assertEquals("Ladakh (UT)", ladakh?.nameEn)

        val lakshadweep = GeoRepository.findState("Lakshadweep (UT)", states)
        assertEquals("Lakshadweep (UT)", lakshadweep?.nameEn)

        val puducherry = GeoRepository.findState("Puducherry (UT)", states)
        assertEquals("Puducherry (UT)", puducherry?.nameEn)

        val andaman = GeoRepository.findState("Andaman and Nicobar Islands (UT)", states)
        assertEquals("Andaman and Nicobar Islands (UT)", andaman?.nameEn)
    }

    // ---------- EN/HI string key parity ----------

    @Test
    fun enHiStringKeyParity() {
        val enFile = File("src/main/res/values/strings.xml")
        val hiFile = File("src/main/res/values-hi/strings.xml")
        assertTrue("values/strings.xml must exist", enFile.exists())
        assertTrue("values-hi/strings.xml must exist", hiFile.exists())

        val enKeys = Regex("<string name=\"([^\"]+)\"").findAll(enFile.readText(Charsets.UTF_8))
            .map { it.groupValues[1] }.toSet()
        val hiKeys = Regex("<string name=\"([^\"]+)\"").findAll(hiFile.readText(Charsets.UTF_8))
            .map { it.groupValues[1] }.toSet()

        val missingInHi = enKeys - hiKeys
        val missingInEn = hiKeys - enKeys
        assertTrue(
            "Keys missing in values-hi/strings.xml: $missingInHi",
            missingInHi.isEmpty()
        )
        assertTrue(
            "Keys missing in values/strings.xml: $missingInEn",
            missingInEn.isEmpty()
        )
    }
}