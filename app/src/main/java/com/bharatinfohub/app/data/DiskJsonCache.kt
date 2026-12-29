package com.bharatinfohub.app.data

import android.content.Context
import java.io.File
import java.security.MessageDigest

/**
 * Lightweight persistent JSON cache stored under `filesDir/cache_json/`.
 * Each entry is written atomically via `.tmp` rename with a millisecond timestamp
 * on the first line so stale reads still work cleanly in offline mode.
 */
class DiskJsonCache(
    private val cacheDir: File,
    private val maxEntries: Int = 240,
    private val clockMs: () -> Long = System::currentTimeMillis
) {
    data class Hit(val payload: String, val savedAtMs: Long, val isStale: Boolean)

    private val lock = Any()

    fun get(key: String, ttlMs: Long, allowStale: Boolean = false): Hit? = synchronized(lock) {
        val file = fileFor(key)
        if (!file.exists()) return null
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        val nl = text.indexOf('\n')
        if (nl <= 0) {
            runCatching { file.delete() }
            return null
        }
        val savedAt = text.substring(0, nl).toLongOrNull() ?: run {
            runCatching { file.delete() }
            return null
        }
        val payload = text.substring(nl + 1)
        val stale = (clockMs() - savedAt) > ttlMs
        if (stale && !allowStale) return null
        Hit(payload = payload, savedAtMs = savedAt, isStale = stale)
    }

    fun put(key: String, payload: String) = synchronized(lock) {
        if (!cacheDir.exists()) cacheDir.mkdirs()
        val file = fileFor(key)
        val tmp = File(cacheDir, "${file.name}.tmp")
        val content = "${clockMs()}\n$payload"
        runCatching {
            tmp.writeText(content, Charsets.UTF_8)
            if (file.exists()) file.delete()
            if (!tmp.renameTo(file)) {
                file.writeText(content, Charsets.UTF_8)
                tmp.delete()
            }
            pruneIfNeededLocked()
        }.onFailure {
            runCatching { tmp.delete() }
        }
    }

    fun clearAll(): Int = synchronized(lock) {
        if (!cacheDir.exists()) return 0
        var removed = 0
        cacheDir.listFiles()?.forEach { f ->
            if (f.isFile && f.delete()) removed++
        }
        removed
    }

    private fun pruneIfNeededLocked() {
        val files = cacheDir.listFiles()?.filter { it.isFile && it.name.endsWith(".jsoncache") } ?: return
        if (files.size <= maxEntries) return
        files.sortedBy { it.lastModified() }
            .take(files.size - maxEntries)
            .forEach { runCatching { it.delete() } }
    }

    private fun fileFor(key: String): File {
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(cacheDir, "$hash.jsoncache")
    }

    companion object {
        @Volatile
        private var instance: DiskJsonCache? = null

        fun init(context: Context) {
            if (instance != null) return
            synchronized(this) {
                if (instance != null) return
                instance = DiskJsonCache(File(context.applicationContext.filesDir, "cache_json"))
            }
        }

        fun getInstance(): DiskJsonCache? = instance
    }
}
