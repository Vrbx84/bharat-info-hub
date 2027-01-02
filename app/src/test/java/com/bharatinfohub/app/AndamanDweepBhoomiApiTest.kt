package com.bharatinfohub.app

import com.bharatinfohub.app.data.AndamanDweepBhoomiApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AndamanDweepBhoomiApiTest {
    @Test fun parseOptionsSkipsSelectAndChoosePlaceholders() {
        val html = """<select id="dist"><option value="">Select District</option>
            <option value="0">Choose...</option>
            <option value="01">South Andaman</option>
            <option value="03">North &amp; Middle Andaman</option>
            <option value="02">Nicobar</option></select>"""
        val options = AndamanDweepBhoomiApi.parseSelectOptions(html, "dist")
        assertEquals(3, options.size)
        assertEquals("South Andaman", options[0].label)
        assertEquals("North & Middle Andaman", options[1].label)
    }

    @Test fun buildFormFUrlsAreValidHttpsWithQueryParams() {
        val surveyUrl = AndamanDweepBhoomiApi.buildSurveyFormFUrl("01", "04", "902", "1", "1", "-")
        assertTrue(surveyUrl.startsWith("https://dweepbhoomi.andamannicobar.gov.in/form_f_v.php?"))
        assertTrue(surveyUrl.contains("dist=01"))
        assertTrue(surveyUrl.contains("survey_no=1"))
        assertTrue(surveyUrl.contains("subdiv_no=1"))
        assertTrue(surveyUrl.contains("comp_no=-"))

        val holdUrl = AndamanDweepBhoomiApi.buildHoldingFormFUrl("01", "04", "902", "12")
        assertTrue(holdUrl.contains("hollno=12"))
    }

    @Test fun parseFormFHtmlExtractsMetadataRowsRemarksAndTotals() {
        val html = """
            <table class="formf-meta-table"><tr>
              <td>P.C.No:<b> 04</b></td>
              <td>R.I.Circle No:<b> 02</b></td>
              <td>Village:<b> Aberdeen</b></td>
              <td>Tehsil:<b> Sri Vijaya Puram</b></td>
              <td>District:<b> South Andaman</b></td>
            </tr></table>
            <table class="formf-main-table"><tbody>
              <tr>
                <td>2815</td>
                <td>NANDA RANI DAS<br>&nbsp;&nbsp;W/O&nbsp;&nbsp;LATE GORA CHAND</td>
                <td>Abadi</td>
                <td>1 /1</td>
                <td>0.0223</td>
                <td>6.02</td>
                <td>House Site</td>
                <td>House</td>
                <td></td><td></td><td></td>
              </tr>
              <tr class="formf-remarks-row">
                <td></td><td></td><td><b>Remarks:</b></td>
                <td colspan="8">Mutation allowed vide MR Sl.No. 137.</td>
              </tr>
            </tbody></table>
            <table><tr class="formf-total-row">
              <td></td><td><b>Total:</b></td><td><b>1</b></td><td><b>0.0223</b></td><td><b>6.02</b></td>
            </tr></table>
        """.trimIndent()
        val parsed = AndamanDweepBhoomiApi.parseFormFHtml(
            html = html,
            fallbackDistrict = "FallbackDist",
            fallbackTehsil = "FallbackTeh",
            fallbackVillage = "FallbackVill",
            surveyOrHolding = "1/1",
            sourceUrl = AndamanDweepBhoomiApi.FORM_F_PAGE
        )
        assertEquals("South Andaman", parsed.district)
        assertEquals("Sri Vijaya Puram", parsed.tehsil)
        assertEquals("Aberdeen", parsed.village)
        assertEquals("04", parsed.pcNo)
        assertEquals("02", parsed.riCircleNo)
        assertEquals(1, parsed.rows.size)
        assertEquals("2815", parsed.rows[0].holdingNo)
        assertEquals("0.0223", parsed.rows[0].areaHectare)
        assertEquals("6.02", parsed.rows[0].landRevenue)
        assertTrue(parsed.rows[0].remarks.contains("Mutation allowed"))
        assertEquals("1", parsed.totalHoldings)
        assertEquals("0.0223", parsed.totalArea)
        assertEquals("6.02", parsed.totalRevenue)
    }

    @Test fun stripHtmlKeepsReadableLines() {
        val text = AndamanDweepBhoomiApi.stripHtml(
            "<table><tr><td>Holder</td><td>Ram</td></tr></table>"
        )
        assertTrue(text.contains("Holder"))
        assertTrue(text.contains("Ram"))
    }
}
