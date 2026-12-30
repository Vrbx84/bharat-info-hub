package com.bharatinfohub.app

import com.bharatinfohub.app.data.HindiMatcher
import com.bharatinfohub.app.data.OfflineDataRepository
import com.bharatinfohub.app.data.SchemeSearch
import com.bharatinfohub.app.data.StatePortals
import com.bharatinfohub.app.data.UpBhulekhNativeApi
import com.bharatinfohub.app.data.UpOwner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.charset.Charsets

class HindiMatcherAndGovtTest {

    @Test
    fun hindiMatcherMatchesCommonEnglishToDevanagariNames() {
        val cases = listOf(
            "ram" to "राम प्रसाद",
            "ramesh" to "रमेश कुमार",
            "suresh" to "सुरेश यादव",
            "mohd" to "मोहम्मद अली",
            "md" to "मो० हनीफ",
            "muhammad" to "मोहम्मद इस्लाम",
            "sharma" to "राकेश शर्मा",
            "yadav" to "राजेश यादव",
            "singh" to "विक्रम सिंह",
            "mishra" to "अमित मिश्र",
            "shukla" to "दिनेश शुक्ल",
            "verma" to "संजय वर्मा",
            "devi" to "सुनीता देवी",
            "prasad" to "राम प्रसाद",
            "ahmad" to "इमरान अहमद",
            "abdul" to "अब्दुल रहमान",
            "ram prasad" to "राम प्रसाद"
        )
        for ((query, hindi) in cases) {
            assertTrue(
                "Expected '$query' to match '$hindi' (roman='${HindiMatcher.toRomanPhonetic(hindi)}')",
                HindiMatcher.matches(query, hindi)
            )
        }
    }

    @Test
    fun hindiMatcherMatchesDevanagariAndFatherSecondary() {
        assertTrue(HindiMatcher.containsDevanagari("राम"))
        assertFalse(HindiMatcher.containsDevanagari("Ram"))
        assertTrue(HindiMatcher.matches("राम", "राम प्रकाश"))
        assertTrue(HindiMatcher.matches("sharma", "रोहित", "दिनेश शर्मा"))
        assertTrue(HindiMatcher.matchScore("राम", "राम") > HindiMatcher.matchScore("ram", "राम प्रकाश"))
    }

    @Test
    fun hindiMatcherRejectsUnrelatedNames() {
        assertFalse(HindiMatcher.matches("ramesh", "अब्दुल रहमान"))
        assertFalse(HindiMatcher.matches("yadav", "सुनीता देवी"))
        assertFalse(HindiMatcher.matches("passport", "राम सिंह"))
    }

    @Test
    fun parseOwnersDeduplicatesAndDropsBlankNames() {
        val raw = """
            [
              {"name": "राम प्रसाद", "father": "श्याम लाल"},
              {"name": "राम प्रसाद", "father": "श्याम लाल"},
              {"name": "   ", "father": "कोई"},
              {"name": "सीता देवी", "father": "मोहन सिंह"}
            ]
        """.trimIndent()
        val parsed = UpBhulekhNativeApi.parseOwners(raw)
        assertEquals(
            listOf(
                UpOwner("राम प्रसाद", "श्याम लाल"),
                UpOwner("सीता देवी", "मोहन सिंह")
            ),
            parsed
        )
    }

    @Test
    fun schemeSearchMatchesEnglishHindiHinglishAndHelplines() {
        val assetFile = File("src/main/assets/schemes_and_boards.json").takeIf { it.exists() }
            ?: File("app/src/main/assets/schemes_and_boards.json")
        val guides = OfflineDataRepository.parseSchemesAndBoardsJson(assetFile.readText(Charsets.UTF_8)).schemesById
        val schemes = StatePortals.govtSchemes

        assertEquals("ration", SchemeSearch.filterSchemes("ration", schemes, guides).firstOrNull()?.id)
        assertEquals("ration", SchemeSearch.filterSchemes("rasan", schemes, guides).firstOrNull()?.id)
        assertEquals("ration", SchemeSearch.filterSchemes("राशन", schemes, guides).firstOrNull()?.id)
        assertEquals("pmkisan", SchemeSearch.filterSchemes("kisan", schemes, guides).firstOrNull()?.id)
        assertEquals("pmkisan", SchemeSearch.filterSchemes("किसान", schemes, guides).firstOrNull()?.id)
        assertEquals("pmkisan", SchemeSearch.filterSchemes("155261", schemes, guides).firstOrNull()?.id)
        assertEquals("epfo", SchemeSearch.filterSchemes("pf", schemes, guides).firstOrNull()?.id)
        assertEquals("nsp", SchemeSearch.filterSchemes("chhatravritti", schemes, guides).firstOrNull()?.id)
        assertEquals("voter", SchemeSearch.filterSchemes("वोटर", schemes, guides).firstOrNull()?.id)
        assertEquals("passport", SchemeSearch.filterSchemes("passport", schemes, guides).firstOrNull()?.id)

        // Multi-scheme keyword search returns multiple relevant guides
        assertTrue(SchemeSearch.filterSchemes("aadhaar", schemes, guides).size >= 3)

        // Empty query returns all schemes
        assertEquals(schemes.size, SchemeSearch.filterSchemes("", schemes, guides).size)

        // Unrelated text returns empty
        assertTrue(SchemeSearch.filterSchemes("zzxxqq", schemes, guides).isEmpty())
    }

    @Test
    fun referenceIdDetectionWorks() {
        assertTrue(SchemeSearch.looksLikeReferenceId("UP2026001234"))
        assertTrue(SchemeSearch.looksLikeReferenceId("9876543210"))
        assertTrue(SchemeSearch.looksLikeReferenceId("ABC/2026/123"))
        assertFalse(SchemeSearch.looksLikeReferenceId("ration"))
        assertFalse(SchemeSearch.looksLikeReferenceId("pm kisan"))
        assertFalse(SchemeSearch.looksLikeReferenceId("pf"))
    }
}