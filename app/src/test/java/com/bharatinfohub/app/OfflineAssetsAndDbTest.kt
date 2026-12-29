package com.bharatinfohub.app

import com.bharatinfohub.app.data.DiskJsonCache
import com.bharatinfohub.app.data.GeoRepository
import com.bharatinfohub.app.data.OfflineDataRepository
import com.bharatinfohub.app.data.StatePortals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.sql.DriverManager
import java.util.zip.GZIPInputStream

class OfflineAssetsAndDbTest {

    @Test
    fun bundledNcertCatalogIntegrity() {
        val file = File("src/main/assets/ncert_catalog.json")
        assertTrue("ncert_catalog.json must exist", file.exists())
        assertTrue("ncert_catalog.json should be compact (< 250 KB)", file.length() in 20_000..250_000)

        val books = OfflineDataRepository.parseNcertCatalogJson(file.readText(Charsets.UTF_8))
        assertTrue("Expected 500+ NCERT books, got ${books.size}", books.size >= 500)
        val classes = books.map { it.classValue }.toSet()
        for (c in 1..12) assertTrue("Missing NCERT Class $c", c in classes)
        assertTrue(books.all { it.bookCode.matches(Regex("[A-Za-z0-9]+")) && it.endChapter >= 1 })
        assertTrue(books.any { it.chapterPdfUrl(1).startsWith("https://ncert.nic.in/textbook/pdf/") })
    }

    @Test
    fun bundledSchemesAndBoardsIntegrity() {
        val file = File("src/main/assets/schemes_and_boards.json")
        assertTrue("schemes_and_boards.json must exist", file.exists())
        val guides = OfflineDataRepository.parseSchemesAndBoardsJson(file.readText(Charsets.UTF_8))

        assertEquals(StatePortals.govtSchemes.size, guides.schemesById.size)
        for (s in StatePortals.govtSchemes) {
            val g = guides.schemesById[s.id]
            assertTrue("Missing offline guide for scheme ${s.id}", g != null)
            assertTrue("Missing EN eligibility for ${s.id}", g!!.eligibilityEn.isNotEmpty())
            assertTrue("Missing HI eligibility for ${s.id}", g.eligibilityHi.isNotEmpty())
            assertTrue("Missing EN steps for ${s.id}", g.stepsEn.isNotEmpty())
            assertTrue("Missing HI steps for ${s.id}", g.stepsHi.isNotEmpty())
            assertTrue("Missing helpline for ${s.id}", g.helpline.isNotBlank())
            assertTrue("Scheme URL must be HTTPS: ${g.url}", g.url.startsWith("https://"))
            assertTrue("Scheme URL must pass allowlist: ${g.url}", StatePortals.isAllowedPortalUrl(g.url))
        }

        assertEquals(StatePortals.educationBoards.size, guides.boardsById.size)
        for (b in StatePortals.educationBoards) {
            val g = guides.boardsById[b.id]
            assertTrue("Missing offline guide for board ${b.id}", g != null)
            assertTrue("Missing docs for board ${b.id}", g!!.documentsEn.isNotEmpty())
            assertTrue("Missing helpline for board ${b.id}", g.helpline.isNotBlank())
            assertTrue("Board URL must be HTTPS: ${g.url}", g.url.startsWith("https://"))
            assertTrue("Board URL must pass allowlist: ${g.url}", StatePortals.isAllowedPortalUrl(g.url))
        }
    }

    @Test
    fun bundledBanksDirectoryIntegrity() {
        val file = File("src/main/assets/banks_directory.json")
        assertTrue("banks_directory.json must exist", file.exists())
        val banks = OfflineDataRepository.parseBanksJson(file.readText(Charsets.UTF_8))
        assertTrue("Expected 30+ major banks, got ${banks.size}", banks.size >= 30)
        assertTrue(banks.any { it.prefixes.contains("SBIN") && it.helpline.isNotBlank() })
        assertTrue(banks.any { it.prefixes.contains("HDFC") && it.helpline.isNotBlank() })
        assertTrue(banks.all { it.url.startsWith("https://") })
    }

    @Test
    fun bundledOfflinePincodeDbExtractsAndQueriesAccurately() {
        val gzFile = File("src/main/assets/pincodes.db.gz")
        assertTrue("pincodes.db.gz must exist", gzFile.exists())
        assertTrue("pincodes.db.gz size should be 1.5MB..5.5MB", gzFile.length() in 1_500_000L..5_500_000L)

        val tmpDb = Files.createTempFile("bharat_pin_test_", ".db").toFile()
        try {
            GZIPInputStream(gzFile.inputStream()).use { inp ->
                FileOutputStream(tmpDb).use { out -> inp.copyTo(out) }
            }
            Class.forName("org.sqlite.JDBC")
            DriverManager.getConnection("jdbc:sqlite:${tmpDb.absolutePath}").use { conn ->
                conn.createStatement().use { st ->
                    val total = st.executeQuery("SELECT COUNT(*) FROM post_offices").use { rs ->
                        rs.next(); rs.getInt(1)
                    }
                    assertTrue("Expected 150,000+ post offices, got $total", total >= 150_000)

                    val pins = st.executeQuery("SELECT COUNT(DISTINCT pin) FROM post_offices").use { rs ->
                        rs.next(); rs.getInt(1)
                    }
                    assertTrue("Expected 18,500+ unique PINs, got $pins", pins >= 18_500)

                    val states = st.executeQuery("SELECT COUNT(*) FROM states").use { rs ->
                        rs.next(); rs.getInt(1)
                    }
                    assertEquals(36, states)

                    // Specific PIN 230135 (Patti, Pratapgarh, UP)
                    val pattiRows = st.executeQuery(
                        "SELECT p.name, b.name, d.name, s.name FROM post_offices p " +
                            "JOIN blocks b ON p.block_id=b.id JOIN districts d ON p.dist_id=d.id " +
                            "JOIN states s ON p.state_id=s.id WHERE p.pin=230135"
                    ).use { rs ->
                        val list = mutableListOf<String>()
                        while (rs.next()) list.add("${rs.getString(1)}|${rs.getString(2)}|${rs.getString(3)}|${rs.getString(4)}")
                        list
                    }
                    assertTrue("PIN 230135 should return post offices", pattiRows.isNotEmpty())
                    assertTrue(pattiRows.any { it.contains("Pratapgarh") && it.contains("Uttar Pradesh") })

                    // Legacy district coverage for Allahabad, Aurangabad, Osmanabad, Ahmed Nagar, Leh
                    for (legacyDist in listOf("Allahabad", "Aurangabad", "Osmanabad", "Ahmed Nagar", "Leh", "Kargil")) {
                        val cnt = conn.prepareStatement(
                            "SELECT COUNT(*) FROM post_offices p JOIN districts d ON p.dist_id=d.id WHERE d.name = ? COLLATE NOCASE"
                        ).use { ps ->
                            ps.setString(1, legacyDist)
                            ps.executeQuery().use { rs -> rs.next(); rs.getInt(1) }
                        }
                        assertTrue("Expected rows for $legacyDist, got $cnt", cnt > 0)
                    }
                }
            }
        } finally {
            tmpDb.delete()
        }
    }

    @Test
    fun diskJsonCacheTtlStaleAndPruningWork() {
        var now = 1_000L
        val dir = Files.createTempDirectory("bharat_disk_cache_").toFile()
        try {
            val cache = DiskJsonCache(dir, maxEntries = 2, clockMs = { now })
            cache.put("k1", "{\"a\":1}")
            assertEquals("{\"a\":1}", cache.get("k1", ttlMs = 500L)?.payload)
            assertFalse(cache.get("k1", ttlMs = 500L)!!.isStale)

            now = 2_000L
            assertEquals(null, cache.get("k1", ttlMs = 500L, allowStale = false))
            val stale = cache.get("k1", ttlMs = 500L, allowStale = true)
            assertTrue(stale != null && stale.isStale)

            cache.put("k2", "{\"a\":2}")
            Thread.sleep(15)
            cache.put("k3", "{\"a\":3}")
            val remaining = dir.listFiles()?.count { it.name.endsWith(".jsoncache") } ?: 0
            assertTrue("Expected pruning to keep <= 2 files, got $remaining", remaining <= 2)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun portalAllowlistEnforcesHttpsOfficialDomains() {
        assertTrue(StatePortals.isAllowedPortalUrl("https://upbhulekh.gov.in/"))
        assertTrue(StatePortals.isAllowedPortalUrl("https://services.ecourts.gov.in/ecourtindia_v6/"))
        assertTrue(StatePortals.isAllowedPortalUrl("https://ncert.nic.in/textbook/pdf/jemh101.pdf"))
        assertTrue(StatePortals.isAllowedPortalUrl("https://www.cbse.gov.in/"))
        assertTrue(StatePortals.isAllowedPortalUrl("https://nta.ac.in/"))
        assertTrue(StatePortals.isAllowedPortalUrl("https://sbi.co.in/"))

        assertFalse(StatePortals.isAllowedPortalUrl("http://upbhulekh.gov.in/"))
        assertFalse(StatePortals.isAllowedPortalUrl("file:///etc/passwd"))
        assertFalse(StatePortals.isAllowedPortalUrl("javascript:alert(1)"))
        assertFalse(StatePortals.isAllowedPortalUrl("https://evil-phishing.example.com/login"))
        assertFalse(StatePortals.isAllowedPortalUrl("https://gov.in.evil.com/"))

        // Verify all 36 state portals pass the allowlist
        val states = GeoRepository.parseStatesJson(File("src/main/assets/states_districts.json").readText(Charsets.UTF_8))
        for (s in states) {
            val portal = StatePortals.byState.getValue(s.nameEn)
            assertTrue("Blocked state landUrl: ${portal.landUrl}", StatePortals.isAllowedPortalUrl(portal.landUrl))
        }
    }
}
