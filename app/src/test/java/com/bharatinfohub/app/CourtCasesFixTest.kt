package com.bharatinfohub.app

import com.bharatinfohub.app.data.EcourtsNativeApi
import com.bharatinfohub.app.data.UpVaadApi
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class CourtCasesFixTest {

    @Test
    fun ecourtsExtractsComponentsJsPathAndRotatedHeaders() {
        val html = """
            <script src="/ecourtindia_v6/js/components.js?v=1798781407"></script>
        """.trimIndent()
        assertEquals(
            "/ecourtindia_v6/js/components.js?v=1798781407",
            EcourtsNativeApi.extractComponentsJsPath(html)
        )

        val js1 = """
            var delimeter="wedg88e2ed";
            $.ajax({ headers: { "delimeter": delimeter, "Zuhf793gtf":delimeter } });
        """.trimIndent()
        val h1 = EcourtsNativeApi.extractAjaxSecurityHeaders(js1)
        assertEquals("wedg88e2ed", h1?.delimeter)
        assertEquals("Zuhf793gtf", h1?.companionHeader)

        val js2 = """
            var delimeter="fvtfrg5trye";
            headers: {
              "delimeter": delimeter,
              "R24r7fcfg":delimeter
            }
        """.trimIndent()
        val h2 = EcourtsNativeApi.extractAjaxSecurityHeaders(js2)
        assertEquals("fvtfrg5trye", h2?.delimeter)
        assertEquals("R24r7fcfg", h2?.companionHeader)
    }

    @Test
    fun ecourtsSessionRefreshesRotatedHeadersOnLoadAndReset() = runBlocking {
        var generation = 1
        val appliedHeaders = mutableListOf<EcourtsNativeApi.AjaxSecurityHeaders>()
        val fake = object : EcourtsNativeApi.Transport {
            override fun getHomeHtml(): String = """
                <input id="app_token" value="tok_$generation" />
                <script src="/ecourtindia_v6/js/components.js?v=$generation"></script>
            """.trimIndent()

            override fun getComponentsJs(path: String): String =
                if (path.contains("v=1")) {
                    """var delimeter="del_one"; headers: { "delimeter": delimeter, "HdrOne": delimeter }"""
                } else {
                    """var delimeter="del_two"; headers: { "delimeter": delimeter, "HdrTwo": delimeter }"""
                }

            override fun setAjaxSecurityHeaders(headers: EcourtsNativeApi.AjaxSecurityHeaders) {
                appliedHeaders.add(headers)
            }

            override fun postAjax(path: String, fields: Map<String, String>, appToken: String): String =
                when (path) {
                    "casestatus/getCaptcha" ->
                        """{"div_captcha":"<img src='securimage_show.php?id=$generation'>","app_token":"rot_$generation"}"""
                    "cnr_status/searchByCNR/" -> {
                        generation = 2
                        """{"errormsg":"Invalid Request...!Try once again","app_token":""}"""
                    }
                    else -> "{}"
                }

            override fun downloadCaptcha(pathOrFragment: String): ByteArray = ByteArray(32) { 1 }
            override fun clearCookies() {}
        }

        val session = EcourtsNativeApi.Session(fake)
        session.loadCaptcha()
        assertEquals("del_one", session.ajaxHeaders?.delimeter)
        assertEquals("HdrOne", session.ajaxHeaders?.companionHeader)

        val outcome = session.searchByCnr("UPPR010012342025", "abc12")
        assertTrue(outcome.sessionWasReset)
        assertNotNull(outcome.nextCaptcha)
        assertEquals("del_two", session.ajaxHeaders?.delimeter)
        assertEquals("HdrTwo", session.ajaxHeaders?.companionHeader)
        assertEquals(2, appliedHeaders.size)
    }

    @Test
    fun upVaadNormalizesConnectionAndTimeoutErrors() {
        val refused = UpVaadApi.normalizeNetworkError(ConnectException("Failed to connect to vaad.up.gov.in/164.100.230.10:443"))
        assertEquals(UpVaadApi.OFFLINE_MESSAGE, refused.message)
        assertTrue(UpVaadApi.isOfflineErrorMessage(refused.message))

        val timeout = UpVaadApi.normalizeNetworkError(SocketTimeoutException("timeout"))
        assertEquals(UpVaadApi.OFFLINE_MESSAGE, timeout.message)

        val dns = UpVaadApi.normalizeNetworkError(UnknownHostException("vaad.up.gov.in"))
        assertEquals(UpVaadApi.OFFLINE_MESSAGE, dns.message)

        assertTrue(UpVaadApi.isOfflineErrorMessage("Connection refused"))
        assertFalse(UpVaadApi.isOfflineErrorMessage("District list empty"))
    }
}
