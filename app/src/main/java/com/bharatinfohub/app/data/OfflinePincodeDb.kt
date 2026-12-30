package com.bharatinfohub.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.GZIPInputStream

/**
 * Offline All-India Pincode SQLite database (154,787 post offices / 19,100 unique PINs /
 * all 36 States & UTs). Bundled compressed in `assets/pincodes.db.gz` (~4.3 MB) and
 * extracted once atomically into `filesDir/pincodes.db` on Dispatchers.IO.
 */
object OfflinePincodeDb {
    private const val ASSET_NAME = "pincodes.db.gz"
    private const val DB_FILE_NAME = "pincodes.db"
    private const val VERSION_MARKER = "pincodes_v1"
    private const val PREFS_NAME = "offline_pincode_db"
    private const val KEY_VERSION = "version"

    private val extractMutex = Mutex()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var dbRef: SQLiteDatabase? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun isReady(context: Context? = appContext): Boolean {
        val ctx = context ?: return false
        val dbFile = File(ctx.filesDir, DB_FILE_NAME)
        val ver = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_VERSION, null)
        return ver == VERSION_MARKER && dbFile.exists() && dbFile.length() > 1_000_000L
    }

    /** Ensures `filesDir/pincodes.db` is extracted and opened read-only. Safe to call repeatedly. */
    suspend fun ensureReady(
        context: Context? = appContext,
        onProgress: ((Float) -> Unit)? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val ctx = context?.applicationContext ?: return@withContext false
        if (dbRef?.isOpen == true && isReady(ctx)) return@withContext true

        extractMutex.withLock {
            if (dbRef?.isOpen == true && isReady(ctx)) return@withLock true
            val dbFile = File(ctx.filesDir, DB_FILE_NAME)
            val tmpFile = File(ctx.filesDir, "$DB_FILE_NAME.tmp")
            if (!isReady(ctx)) {
                runCatching {
                    dbRef?.close()
                    dbRef = null
                    val estBytes = 12_255_232L
                    var written = 0L
                    var lastPct = -1
                    ctx.assets.open(ASSET_NAME).use { rawIn ->
                        GZIPInputStream(rawIn, 64 * 1024).use { gzIn ->
                            FileOutputStream(tmpFile).use { out ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    val n = gzIn.read(buf)
                                    if (n <= 0) break
                                    out.write(buf, 0, n)
                                    written += n
                                    val pct = ((written * 100L) / estBytes).toInt().coerceIn(0, 99)
                                    if (pct != lastPct && (pct - lastPct >= 5 || pct == 99)) {
                                        lastPct = pct
                                        onProgress?.invoke(pct / 100f)
                                    }
                                }
                                out.flush()
                            }
                        }
                    }
                    if (dbFile.exists()) dbFile.delete()
                    if (!tmpFile.renameTo(dbFile)) {
                        tmpFile.copyTo(dbFile, overwrite = true)
                        tmpFile.delete()
                    }
                    ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit().putString(KEY_VERSION, VERSION_MARKER).apply()
                    onProgress?.invoke(1f)
                }.onFailure {
                    runCatching { tmpFile.delete() }
                    return@withLock false
                }
            }
            return@withLock runCatching {
                dbRef = SQLiteDatabase.openDatabase(
                    dbFile.absolutePath,
                    null,
                    SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
                )
                true
            }.getOrDefault(false)
        }
    }

    private fun branchTypeLabel(code: Int): String = when (code) {
        0 -> "Head Post Office"
        1 -> "Sub Post Office"
        2 -> "Branch Post Office"
        else -> "Post Office"
    }

    private const val SELECT_COLS = """
        SELECT printf('%06d', p.pin), p.name, p.btype, p.deliv,
               b.name, d.name, v.name, s.name
        FROM post_offices p
        JOIN blocks b ON p.block_id = b.id
        JOIN districts d ON p.dist_id = d.id
        JOIN divisions v ON p.div_id = v.id
        JOIN states s ON p.state_id = s.id
    """

    private fun readCursorRows(db: SQLiteDatabase, sql: String, args: Array<String>): List<PostOfficeItem> {
        val out = ArrayList<PostOfficeItem>(32)
        db.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                out.add(
                    PostOfficeItem(
                        pincode = c.getString(0).orEmpty(),
                        name = c.getString(1).orEmpty(),
                        branchType = branchTypeLabel(c.getInt(2)),
                        deliveryStatus = if (c.getInt(3) == 1) "Delivery" else "Non-Delivery",
                        block = c.getString(4).orEmpty(),
                        district = c.getString(5).orEmpty(),
                        division = c.getString(6).orEmpty(),
                        region = c.getString(6).orEmpty(),
                        state = c.getString(7).orEmpty()
                    )
                )
            }
        }
        return out
    }

    suspend fun lookupPinOrArea(
        query: String,
        aliasCandidates: List<String> = emptyList(),
        limit: Int = 200
    ): List<PostOfficeItem> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        if (!ensureReady()) return@withContext emptyList()
        val db = dbRef ?: return@withContext emptyList()

        if (clean.matches(Regex("^\\d{6}$"))) {
            return@withContext readCursorRows(
                db,
                "$SELECT_COLS WHERE p.pin = ? ORDER BY p.name LIMIT $limit",
                arrayOf(clean.toInt().toString())
            )
        }

        val candidates = (listOf(clean) + aliasCandidates).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val seen = LinkedHashSet<String>()
        val merged = ArrayList<PostOfficeItem>()
        for (term in candidates) {
            val like = "%$term%"
            // 1. Exact/prefix post office name match first (hits idx_po_name)
            val prefixRows = readCursorRows(
                db,
                "$SELECT_COLS WHERE p.name LIKE ? COLLATE NOCASE ORDER BY p.name LIMIT $limit",
                arrayOf("$term%")
            )
            // 2. Fallback contains on name / district / block
            val rows = if (prefixRows.size >= 15) prefixRows else {
                prefixRows + readCursorRows(
                    db,
                    "$SELECT_COLS WHERE (p.name LIKE ? COLLATE NOCASE OR d.name LIKE ? COLLATE NOCASE OR b.name LIKE ? COLLATE NOCASE) ORDER BY p.name LIMIT $limit",
                    arrayOf(like, like, like)
                )
            }
            for (r in rows) {
                val key = "${r.pincode}|${r.name.lowercase()}|${r.district.lowercase()}|${r.state.lowercase()}"
                if (seen.add(key)) merged.add(r)
                if (merged.size >= limit) return@withContext merged
            }
            if (merged.isNotEmpty()) break
        }
        merged
    }

    suspend fun localitiesForDistrict(
        stateEntry: StateEntry,
        districtNameEn: String,
        limit: Int = 500
    ): LocalityFilterResult = withContext(Dispatchers.IO) {
        if (!ensureReady()) return@withContext LocalityFilterResult(emptyList(), LocalityMatchScope.NONE)
        val db = dbRef ?: return@withContext LocalityFilterResult(emptyList(), LocalityMatchScope.NONE)

        // Find state row id: exact match first, then normAlnum fallback so
        // "Dadra and Nagar Haveli and Daman and Diu (UT)" matches DB "Dadra & Nagar Haveli",
        // "Lahaul and Spiti" matches "Lahaul & Spiti", "(UT)/(NCT)" suffixes ignored.
        val stateId: Int? = db.rawQuery(
            "SELECT id FROM states WHERE name = ? COLLATE NOCASE LIMIT 1",
            arrayOf(stateEntry.nameEn)
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else null }
            ?: run {
                val targetNorm = GeoRepository.normAlnum(stateEntry.nameEn)
                if (targetNorm.isBlank()) null
                else db.rawQuery(
                    "SELECT id, name FROM states",
                    emptyArray()
                ).use { c ->
                    var found: Int? = null
                    while (c.moveToNext() && found == null) {
                        val sName = c.getString(1).orEmpty()
                        if (GeoRepository.normAlnum(sName) == targetNorm) found = c.getInt(0)
                    }
                    found
                }
            }
            ?: return@withContext LocalityFilterResult(emptyList(), LocalityMatchScope.NONE)

        val candidates = GeoRepository.aliasCandidates(stateEntry, districtNameEn)
            .map { normalizeGeoName(it) }
            .filter { it.isNotBlank() }
            .distinct()
        val candidateNorms = candidates.map { GeoRepository.normAlnum(it) }.filter { it.isNotBlank() }.toSet()

        // Load distinct district ids/names present for this state (~15-75 rows) and match alphanumerically
        // so "Ahmednagar" matches "Ahmed Nagar", "Raebareli" matches "Rae Bareli", "Prayagraj" -> "Allahabad".
        val distIdHits = ArrayList<Int>()
        db.rawQuery(
            "SELECT DISTINCT d.id, d.name FROM post_offices p JOIN districts d ON p.dist_id = d.id WHERE p.state_id = ?",
            arrayOf(stateId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getInt(0)
                val dName = c.getString(1).orEmpty()
                val dNorm = GeoRepository.normAlnum(dName)
                if (dNorm in candidateNorms || candidateNorms.any { cn ->
                        cn.length >= 4 && dNorm.length >= 4 && (dNorm.contains(cn) || cn.contains(dNorm))
                    }
                ) {
                    distIdHits.add(id)
                }
            }
        }

        if (distIdHits.isNotEmpty()) {
            val placeholders = distIdHits.joinToString(",") { "?" }
            val args = arrayOf(stateId.toString()) + distIdHits.map { it.toString() }.toTypedArray()
            val rows = readCursorRows(
                db,
                "$SELECT_COLS WHERE p.state_id = ? AND p.dist_id IN ($placeholders) ORDER BY b.name, p.name LIMIT $limit",
                args
            )
            if (rows.isNotEmpty()) {
                return@withContext LocalityFilterResult(rows, LocalityMatchScope.STRICT_DISTRICT, fromCache = true)
            }
        }

        // Newly carved 2020-2026 districts (e.g., Tirupati, Kakinada, Eluru, Nandyal, Majuli, Bajali):
        // match by post office name / block / division within the same state!
        // When clean matches are found here, return STRICT_DISTRICT (NOT a scary yellow warning!)
        // and prefer rows where block matches the district name first so "Bajali" shows
        // "Bajali"/"Pathsala" instead of postal division "Nalbari".
        val matched = ArrayList<PostOfficeItem>()
        val seen = LinkedHashSet<String>()
        for (term in candidates) {
            val like = "%$term%"
            val rows = readCursorRows(
                db,
                "$SELECT_COLS WHERE p.state_id = ? AND (b.name LIKE ? COLLATE NOCASE OR v.name LIKE ? COLLATE NOCASE OR p.name LIKE ? COLLATE NOCASE) ORDER BY b.name, p.name LIMIT $limit",
                arrayOf(stateId.toString(), like, like, like)
            )
            for (r in rows) {
                val key = "${r.pincode}|${r.name.lowercase()}|${r.district.lowercase()}"
                if (seen.add(key)) matched.add(r)
            }
            if (matched.isNotEmpty()) {
                // Prefer block names that match the requested district, then division, then PO name.
                val targetNorm = GeoRepository.normAlnum(districtNameEn)
                val sorted = matched.sortedWith(
                    compareByDescending<PostOfficeItem> {
                        val b = GeoRepository.normAlnum(it.block)
                        b.isNotBlank() && targetNorm.isNotBlank() &&
                            (b == targetNorm || b.contains(targetNorm) || targetNorm.contains(b))
                    }.thenBy { PostalPinApi.groupLabel(it) }.thenBy { it.name }
                )
                return@withContext LocalityFilterResult(sorted, LocalityMatchScope.STRICT_DISTRICT, fromCache = true)
            }
        }

        // Final safe fallback: sample of state-level localities
        val fallbackRows = readCursorRows(
            db,
            "$SELECT_COLS WHERE p.state_id = ? ORDER BY d.name, b.name, p.name LIMIT 200",
            arrayOf(stateId.toString())
        )
        if (fallbackRows.isNotEmpty()) {
            LocalityFilterResult(fallbackRows, LocalityMatchScope.STATE_ONLY_FALLBACK, fromCache = true)
        } else {
            LocalityFilterResult(emptyList(), LocalityMatchScope.NONE, fromCache = true)
        }
    }
}
