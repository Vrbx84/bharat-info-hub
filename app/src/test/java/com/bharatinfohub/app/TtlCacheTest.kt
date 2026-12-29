package com.bharatinfohub.app

import com.bharatinfohub.app.data.TtlCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TtlCacheTest {

    @Test
    fun returnsValueBeforeExpiryAndExpiresAfterTtl() {
        var now = 1_000L
        val cache = TtlCache<String>(ttlMs = 500L, maxEntries = 4, clockMs = { now })
        cache.put("a", "alpha")
        assertEquals("alpha", cache.get("a"))
        assertFalse(cache.getWithMeta("a", allowStale = true)!!.isStale)

        now = 1_500L
        assertEquals("alpha", cache.get("a"))

        now = 1_501L
        assertNull(cache.get("a"))

        // Re-populate and test stale read for offline mode
        cache.put("b", "beta")
        now = 2_500L
        val stale = cache.getWithMeta("b", allowStale = true)
        assertNotNull(stale)
        assertEquals("beta", stale!!.value)
        assertTrue(stale.isStale)
        assertNull(cache.get("b"))
    }

    @Test
    fun evictsLeastRecentlyUsedEntriesWhenBounded() {
        val cache = TtlCache<Int>(ttlMs = 60_000L, maxEntries = 3)
        cache.put("k1", 1)
        cache.put("k2", 2)
        cache.put("k3", 3)

        // Touch k1 so k2 becomes least recently used
        assertEquals(1, cache.get("k1"))

        cache.put("k4", 4)
        assertEquals(3, cache.size())
        assertNull(cache.get("k2"))
        assertEquals(1, cache.get("k1"))
        assertEquals(3, cache.get("k3"))
        assertEquals(4, cache.get("k4"))
    }

    @Test
    fun clearRemovesAllEntriesAndHandlesConcurrentAccess() {
        val cache = TtlCache<String>(ttlMs = 60_000L, maxEntries = 16)
        val threads = (0 until 8).map { t ->
            Thread {
                for (i in 0 until 50) {
                    val key = "t${t}_$i"
                    cache.put(key, "v$i")
                    cache.get(key)
                }
            }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        assertTrue(cache.size() <= 16)
        cache.clear()
        assertEquals(0, cache.size())
    }
}
