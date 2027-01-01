package com.bharatinfohub.app.data

import com.bharatinfohub.app.data.AssamDharitreeApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssamDharitreeApiTest {

    @Test
    fun parseHtmlOptions_returnsOptions() {
        val html = """
            <option value="">Select District</option>
            <option value="1">Kamrup Metro</option>
            <option value="2">Dibrugarh</option>
        """.trimIndent()
        val opts = AssamDharitreeApi.parseHtmlOptions(html)
        assertTrue(opts.isNotEmpty())
        assertEquals("Kamrup Metro", opts.first { it.value == "1" }.label)
    }

    @Test
    fun parseJsonOptions_returnsOptions() {
        val json = """
            [{"subdiv_code":"10","loc_name":"Sadar"},{"subdiv_code":"11","loc_name":"Other"}]
        """.trimIndent()
        val opts = AssamDharitreeApi.parseJsonOptions(json)
        assertTrue(opts.isNotEmpty())
        assertEquals("Sadar", opts.first { it.value == "10" }.label)
    }

    @Test
    fun stripHtml_cleansTags() {
        val text = AssamDharitreeApi.stripHtml("<p>Hello <b>World</b></p><script>bad()</script>")
        assertTrue(text.contains("Hello"))
        assertTrue(text.contains("World"))
        assertTrue(text.indexOf("script") < 0)
    }

    @Test
    fun endpoints_areNonBlank() {
        assertNotNull(AssamDharitreeApi.BASE)
        assertNotNull(AssamDharitreeApi.JAMABANDI_PAGE)
        assertTrue(AssamDharitreeApi.BASE.isNotBlank())
    }
}
