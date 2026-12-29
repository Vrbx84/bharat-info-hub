package com.bharatinfohub.app

import com.bharatinfohub.app.data.EcourtsNativeApi
import com.bharatinfohub.app.data.MandiErrorKind
import com.bharatinfohub.app.data.MandiNativeApi
import com.bharatinfohub.app.data.NcertNativeApi
import com.bharatinfohub.app.data.UpBhulekhNativeApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PanIndiaAndBhulekhTest {

    @Test
    fun mandiPriceParsingErrorMappingAndMalformedJson() {
        assertEquals(1800, MandiNativeApi.parsePrice(1800))
        assertEquals(1800, MandiNativeApi.parsePrice(1800.75))
        assertEquals(2400, MandiNativeApi.parsePrice("2,400.00"))
        assertEquals(0, MandiNativeApi.parsePrice(""))
        assertEquals(0, MandiNativeApi.parsePrice(null))
        assertEquals(0, MandiNativeApi.parsePrice("N/A"))

        val mandiJson = """
            {"records":[{"state":"Maharashtra","district":"Pune","market":"Pune",
             "commodity":"Onion","variety":"Red","arrival_date":"29/12/2026",
             "min_price":"1200","max_price":"2,400","modal_price":1800}]}
        """.trimIndent()
        val mRows = MandiNativeApi.parseResponse(mandiJson)
        assertEquals(1, mRows.size)
        assertEquals(2400, mRows[0].maxPrice)
        assertEquals(1800, mRows[0].modalPrice)
        assertTrue(MandiNativeApi.parseResponse("").isEmpty())

        assertEquals(MandiErrorKind.RATE_LIMITED, MandiNativeApi.mapHttpError(429).kind)
        assertEquals(MandiErrorKind.FORBIDDEN, MandiNativeApi.mapHttpError(403).kind)
        assertEquals(MandiErrorKind.FORBIDDEN, MandiNativeApi.mapHttpError(401).kind)
        assertEquals(MandiErrorKind.SERVER_ERROR, MandiNativeApi.mapHttpError(500).kind)
        assertEquals(MandiErrorKind.SERVER_ERROR, MandiNativeApi.mapHttpError(503).kind)
    }

    @Test(expected = IllegalStateException::class)
    fun mandiRejectsMalformedJson() {
        MandiNativeApi.parseResponse("not json at all")
    }

    @Test
    fun ncertCommentStrippingPreservesStringUrlsAndHandlesChapterRanges() {
        val js = """
            var home = "https://ncert.nic.in/textbook.php"; // trailing comment
            var alt = 'foo // bar'; /* block
            comment */
            var escaped = "quote \" // inside";
            // full line comment
            var kept = "ok";
        """.trimIndent()
        val stripped = NcertNativeApi.stripJsComments(js)
        assertTrue(stripped.contains("\"https://ncert.nic.in/textbook.php\""))
        assertTrue(stripped.contains("'foo // bar'"))
        assertTrue(stripped.contains("\"quote \\\" // inside\""))
        assertTrue(stripped.contains("var kept = \"ok\";"))
        assertFalse(stripped.contains("trailing comment"))
        assertFalse(stripped.contains("full line comment"))
        assertFalse(stripped.contains("block"))

        val ncertHtml = """
            <script>
            function change1(sind) {
              if ((document.test.tclass.value == 13) && (document.test.tsubject.options[sind].text == "Physics // Part II")) {
                /* ignore commented entry
                document.test.tbook.options[1].text = "Fake";
                document.test.tbook.options[1].value = "textbook.php?fake1=0-1";
                */
                document.test.tbook.options[1].text = "Physics Part II";
                document.test.tbook.options[1].value = "textbook.php?leph2=9-14"; // inline comment
              }
              if ((document.test.tclass.value == 14) && (document.test.tsubject.options[sind].text == "Vocational")) {
                document.test.tbook.options[1].text = "IT Skills";
                document.test.tbook.options[1].value = "textbook.php?veit1=0-6";
              }
            }
            </script>
        """.trimIndent()
        val books = NcertNativeApi.parseCatalog(ncertHtml)
        assertEquals(2, books.size)

        val phys = books[0]
        assertEquals("Class 11 & 12", phys.classLabel)
        assertEquals("Physics // Part II", phys.subject)
        assertEquals("leph2", phys.bookCode)
        assertFalse(phys.hasPrelims)
        assertEquals(9..14, phys.chapterRange)

        val voc = books[1]
        assertEquals("Vocational", voc.classLabel)
        assertTrue(voc.hasPrelims)
        assertEquals(1..6, voc.chapterRange)
    }

    @Test
    fun ecourtsDecodesNumericEntitiesValidatesCnrAndKeepsCaptchaOnErrors() {
        assertEquals("A & B – ‘C’ क", EcourtsNativeApi.decodeEntities("A &amp; B &#8211; &#x2018;C&#x2019; &#x0915;"))
        assertEquals("UPPR010012342025", EcourtsNativeApi.validateCnr("uppr-01-001234-2025"))
        assertTrue(EcourtsNativeApi.isValidCnr("UPPR010012342025"))
        assertFalse(EcourtsNativeApi.isValidCnr("UPPR123"))

        val html = "<table><tr><td>Case Type</td><td>CIVIL&#160;SUIT&#32;&#x26; WRIT</td></tr><tr><td>Status</td><td>Pending</td></tr></table>"
        val parsed = EcourtsNativeApi.parseCaseHtml(html)
        assertEquals(2, parsed.pairs.size)
        assertEquals("CIVIL SUIT & WRIT", parsed.pairs[0].second)

        val errJson = """
            {"errormsg":"<b>Invalid Captcha</b>","div_captcha":"<img src='securimage_show.php?sid=abc123'>"}
        """.trimIndent()
        val (outcome, divCaptcha) = EcourtsNativeApi.parseSearchJsonOutcome(errJson)
        assertNull(outcome.result)
        assertEquals("Invalid Captcha", outcome.errorMessage)
        assertNotNull(divCaptcha)
        assertTrue(divCaptcha!!.contains("securimage_show.php?sid=abc123"))

        val (badOutcome, badCap) = EcourtsNativeApi.parseSearchJsonOutcome("{bad")
        assertNull(badCap)
        assertNotNull(badOutcome.errorMessage)
    }

    @Test
    fun upBhulekhBilingualRorAndDistrictAliases() {
        val ror = UpBhulekhNativeApi.parseRorJson(
            khata = "00152",
            uniqueCode = "1591320551000012",
            raw = """
                {
                  "landDesc":[{"land_type":"1क","land_type_desc":"संक्रमणीय भूमिधर"}],
                  "khasra":[{"khasra_no":"551","area":"0.6030"}],
                  "response1":{"data":[{"name":"Ramesh","father":"Suresh","address":"Kansapatti","share":"1/2","hissa":"0.3015"}]},
                  "cnameResponse1":{"data":[]},
                  "lr_payblexDTOs":[{"land_revenue_payable":"12.50"}]
                }
            """.trimIndent()
        )
        val ownerEn = ror.owners(isHindi = false).first()
        val ownerHi = ror.owners(isHindi = true).first()
        assertTrue(ownerEn.contains("Share: 1/2"))
        assertTrue(ownerEn.contains("0.3015 ha"))
        assertFalse(ownerEn.contains("अंश:"))
        assertFalse(ownerEn.contains("हे०"))
        assertTrue(ownerHi.contains("अंश: 1/2"))
        assertTrue(ownerHi.contains("0.3015 हे०"))

        assertEquals("Prayagraj", UpBhulekhNativeApi.findByName("Allahabad")?.en)
        assertEquals("Ayodhya", UpBhulekhNativeApi.findByName("Faizabad")?.en)
        assertEquals("Lakhimpur Kheri", UpBhulekhNativeApi.findByName("Lakhimpur - Kheri")?.en)
        assertEquals(75, UpBhulekhNativeApi.districts.size)
    }
}
