package com.bharatinfohub.app.data

/**
 * Thread-safe bounded LRU cache with TTL expiry and optional stale reads for offline mode.
 */
internal class TtlCache<V : Any>(
    private val ttlMs: Long,
    private val maxEntries: Int = 64,
    private val clockMs: () -> Long = System::currentTimeMillis
) {
    init {
        require(ttlMs > 0L) { "ttlMs must be positive" }
        require(maxEntries > 0) { "maxEntries must be positive" }
    }

    private data class Entry<V>(val value: V, val savedAt: Long)
    data class CacheHit<V>(val value: V, val isStale: Boolean)

    private val lock = Any()
    private val map = LinkedHashMap<String, Entry<V>>(16, 0.75f, true)

    fun get(key: String): V? = synchronized(lock) {
        val entry = map[key] ?: return null
        if (isExpired(entry, clockMs())) {
            map.remove(key)
            return null
        }
        entry.value
    }

    fun getWithMeta(key: String, allowStale: Boolean = false): CacheHit<V>? = synchronized(lock) {
        val entry = map[key] ?: return null
        val expired = isExpired(entry, clockMs())
        if (!expired) return CacheHit(entry.value, isStale = false)
        if (allowStale) return CacheHit(entry.value, isStale = true)
        map.remove(key)
        return null
    }

    fun put(key: String, value: V) = synchronized(lock) {
        val now = clockMs()
        purgeExpiredLocked(now)
        map[key] = Entry(value, now)
        while (map.size > maxEntries) {
            val eldest = map.entries.iterator()
            if (eldest.hasNext()) {
                eldest.next()
                eldest.remove()
            } else {
                break
            }
        }
    }

    fun clear() = synchronized(lock) {
        map.clear()
    }

    fun size(): Int = synchronized(lock) {
        purgeExpiredLocked(clockMs())
        map.size
    }

    private fun isExpired(entry: Entry<V>, now: Long): Boolean =
        now - entry.savedAt > ttlMs

    private fun purgeExpiredLocked(now: Long) {
        val it = map.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next().value
            if (isExpired(entry, now)) it.remove()
        }
    }
}
