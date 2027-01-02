package com.bharatinfohub.app

import com.bharatinfohub.app.data.AssamDharitreeApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AssamDharitreeApiTest {

    @Test
    fun parseHtmlOptions_scopedToDistCode() {
        val html = """
            <select name="dist_code">
              <option value="">Select District</option>
              <option value="10">Chirang</option>
              <option value="27">Udalguri</option>
            </select>
            <select name="type">
              <option value="P">By Patta No</option>
              <option value="D">By Dag no</option>
            </select>
        """.trimIndent()
        val opts = AssamDharitreeApi.parseHtmlOptions(html, "dist_code")
        assertEquals(2, opts.size)
        assertEquals("Chirang", opts.first { it.value == "10" }.label)
    }

    @Test
    fun extractCaptchaUrl_returnsExactSessionImageUrl() {
        val html = """<img src="https://landhub.assam.gov.in/jamabandiLanguage/captcha/1798880766.2742.jpg" alt=" " />"""
        assertEquals(
            "https://landhub.assam.gov.in/jamabandiLanguage/captcha/1798880766.2742.jpg",
            AssamDharitreeApi.extractCaptchaUrl(html)
        )
    }

    @Test
    fun parseJsonOptions_handlesPlainArrayAndNestedTestObject() {
        val subdivJson = """[{"dist_code":"10","subdiv_code":"01","loc_name":"Kajalgaon"}]"""
        val subdivs = AssamDharitreeApi.parseJsonOptions(subdivJson, "subdiv_code", "loc_name")
        assertEquals(1, subdivs.size)
        assertEquals("01", subdivs[0].value)
        assertEquals("Kajalgaon", subdivs[0].label)

        val villJson = """{"test":[{"vill_townprt_code":"10001","loc_name":"Shyamthaibari"}]}"""
        val vills = AssamDharitreeApi.parseJsonOptions(villJson, "vill_townprt_code", "loc_name")
        assertEquals(1, vills.size)
        assertEquals("10001", vills[0].value)

        val pattaTypeJson = """[{"type_code":"0201","patta_type":"Kheraj Myadi"}]"""
        val types = AssamDharitreeApi.parseJsonOptions(pattaTypeJson, "type_code", "patta_type")
        assertEquals(1, types.size)
        assertEquals("0201", types[0].value)
    }

    @Test
    fun parsePattaDagLists_parsesNestedArrays() {
        val json = """{"test":[[{"patta_no":"12"},{"patta_no":"15"}],[{"dag_no":"101"},{"dag_no":"102"}]]}"""
        val lists = AssamDharitreeApi.parsePattaDagLists(json)
        assertEquals(2, lists.pattaNumbers.size)
        assertEquals("12", lists.pattaNumbers[0].value)
        assertEquals(2, lists.dagNumbers.size)
        assertEquals("101", lists.dagNumbers[0].value)
    }

    @Test
    fun stripHtml_cleansTagsAndScripts() {
        val text = AssamDharitreeApi.stripHtml("<p>Hello <b>World</b></p><script>bad()</script>")
        assertTrue(text.contains("Hello"))
        assertTrue(text.contains("World"))
        assertTrue(!text.contains("script"))
    }
}
