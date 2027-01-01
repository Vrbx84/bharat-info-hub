package com.bharatinfohub.app

import com.bharatinfohub.app.data.AndamanDweepBhoomiApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AndamanDweepBhoomiApiTest {
    @Test fun parseOptionsSkipsSelectPlaceholder() {
        val html = """<select><option value="">Select District</option>
            <option value="1">South Andaman</option>
            <option value="2">Nicobar</option></select>"""
        val options = AndamanDweepBhoomiApi.parseOptions(html)
        assertEquals(2, options.size)
        assertEquals("South Andaman", options[0].label)
    }

    @Test fun stripHtmlKeepsReadableLines() {
        val text = AndamanDweepBhoomiApi.stripHtml(
            "<table><tr><td>Holder</td><td>Ram</td></tr></table>"
        )
        assertTrue(text.contains("Holder"))
        assertTrue(text.contains("Ram"))
    }
}
