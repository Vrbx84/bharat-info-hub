package com.bharatinfohub.app

import com.bharatinfohub.app.data.OdishaBhulekhApi
import com.bharatinfohub.app.data.PunjabJamabandiApi
import com.bharatinfohub.app.data.StatePortals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OdishaAndPunjabLandApiTest {

    @Test
    fun extractHiddenFieldsHandlesBothAttributeOrders() {
        val html = """
            <input type="hidden" name="__VIEWSTATE" id="__VIEWSTATE" value="abc123==" />
            <input value="xyz" type="hidden" name="__EVENTVALIDATION" />
            <input type="text" name="ignored" value="nope" />
        """.trimIndent()
        val fields = OdishaBhulekhApi.extractHiddenFields(html)
        assertEquals("abc123==", fields["__VIEWSTATE"])
        assertEquals("xyz", fields["__EVENTVALIDATION"])
        assertFalse(fields.containsKey("ignored"))
    }

    @Test
    fun odishaSelectOptionsFilterPlaceholder() {
        val html = """
            <select name="ctl00${'$'}ContentPlaceHolder1${'$'}ddlDistrict">
              <option value="Select District">Select District</option>
              <option value="3">କଟକ</option>
              <option value="14">ଅନୁଗୋଳ</option>
            </select>
        """.trimIndent()
        val opts = OdishaBhulekhApi.parseSelectOptions(html, "ctl00\$ContentPlaceHolder1\$ddlDistrict")
        assertEquals(2, opts.size)
        assertEquals("3", opts[0].value)
    }

    @Test
    fun punjabCaptchaAndOptionsExtraction() {
        val html = """
            <select name="ctl00${'$'}ContentPlaceHolder1${'$'}SelectRegionF${'$'}ddlDistrict">
              <option value="">ਜ਼ਿਲ੍ਹਾ ਚੁਣੋ/Choose District</option>
              <option value="7">ਅੰਮ੍ਰਿਤਸਰ/Amritsar</option>
            </select>
            <img id="ContentPlaceHolder1_imgCaptchaKhasra" src="GenerateCaptcha.aspx?639344974241355396" />
        """.trimIndent()
        val dists = PunjabJamabandiApi.parseSelectOptions(html, "ctl00\$ContentPlaceHolder1\$SelectRegionF\$ddlDistrict")
        assertEquals(1, dists.size)
        assertEquals("7", dists[0].value)
        assertEquals(
            "https://jamabandi.punjab.gov.in/GenerateCaptcha.aspx?639344974241355396",
            PunjabJamabandiApi.extractCaptchaUrl(html)
        )
    }

    @Test
    fun statePortalsAll36ValidAndNoTypos() {
        assertEquals(36, StatePortals.byState.size)
        StatePortals.byState.forEach { (key, info) ->
            assertEquals("State key must match stateEn", key, info.stateEn)
            assertFalse("stateEn must not contain code snippet", info.stateEn.contains("hasNativeLandApi"))
            assertTrue("landUrl must be HTTPS for $key", info.landUrl.startsWith("https://"))
            assertTrue("landUrl must be allowlisted for $key", StatePortals.isAllowedPortalUrl(info.landUrl))
        }
        val native = StatePortals.byState.filterValues { it.hasNativeLandApi }.keys
        assertEquals(
            setOf(
                "Andaman and Nicobar Islands (UT)",
                "Assam",
                "Odisha",
                "Punjab",
                "Uttar Pradesh"
            ),
            native
        )
    }
}
