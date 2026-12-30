package com.bharatinfohub.app.data

import com.bharatinfohub.app.data.HindiMatcher
import com.bharatinfohub.app.data.NcertBookItem
import com.bharatinfohub.app.data.OfflineGuideItem
import com.bharatinfohub.app.data.StatePortals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pure Kotlin education search engine (zero Android dependencies).
 * Handles NCERT book search, Board/Exam search, and Roll Number validation.
 */
object EducationSearch {

    /** Result of a roll number validation. */
    data class RollValidation(
        val isValid: Boolean,
        val message: String,
        val boardId: String? = null
    )

    /** NCERT search result wrapper. */
    data class NcertSearchResult(
        val books: List<NcertBookItem>,
        val query: String,
        val matchType: MatchType
    )

    /** Board/Exam search result wrapper. */
    data class BoardSearchResult(
        val boards: List<EducationBoardMatch>,
        val query: String
    )

    /** Matched board with relevance score. */
    data class EducationBoardMatch(
        val board: EducationBoard,
        val score: Int,
        val matchReasons: List<String>
    )

    enum class MatchType {
        EXACT_TITLE,
        SUBJECT_CLASS,
        PHONETIC_HINDI,
        BOOK_CODE
    }

    // Roll number patterns for major boards
    private val ROLL_PATTERNS = mapOf(
        "upmsp" to Regex("^\\d{10}$"),           // UP Board 10 digits
        "cbse" to Regex("^\\d{7,8}$"),           // CBSE 7-8 digits
        "bseb" to Regex("^\\d{7,8}$"),           // Bihar Board 7-8 digits
        "mpbse" to Regex("^\\d{8,9}$"),          // MP Board 8-9 digits
        "rbse" to Regex("^\\d{10}$"),            // Rajasthan 10 digits
        "msbshse" to Regex("^\\d{7,10}$"),       // Maharashtra 7-10 digits
        "ssc" to Regex("^\\d{6,8}$"),            // SSC 6-8 digits
        "upsc" to Regex("^\\d{6,10}$"),          // UPSC 6-10 digits
        "rrb" to Regex("^\\d{12,15}$"),          // Railway 12-15 digits
        "nta" to Regex("^\\d{12,16}$"),          // NTA JEE/NEET 12-16 digits
        "ibps" to Regex("^\\d{11,13}$"),         // IBPS 11-13 digits
        "prsu" to Regex("^\\d{8,12}$"),          // PRSU 8-12 digits
        "aktu" to Regex("^\\d{13}$"),            // AKTU 13 digits
        "du" to Regex("^\\d{7,10}$"),            // Delhi University 7-10 digits
        "ignou" to Regex("^\\d{9,11}$"),         // IGNOU 9-11 digits
        "ncert" to Regex("^\\d{5,10}$")          // NCERT generic
    )

    /** Board aliases for keyword search. */
    private val BOARD_ALIASES = mapOf(
        "upmsp" to listOf("up board", "upmsp", "उत्तर प्रदेश", "यूपी बोर्ड", "up board 10th", "up board 12th", "10th up", "12th up"),
        "cbse" to listOf("cbse", "central board", "सीबीएसई", "cbse 10th", "cbse 12th"),
        "bseb" to listOf("bseb", "bihar board", "बिहार बोर्ड", "bihar"),
        "mpbse" to listOf("mpbse", "mp board", "madhya pradesh", "मध्य प्रदेश"),
        "rbse" to listOf("rbse", "rajasthan board", "राजस्थान बोर्ड", "rajasthan"),
        "msbshse" to listOf("msbshse", "maharashtra board", "maharashtra", "महाराष्ट्र", "ssc board", "hsc board"),
        "ssc" to listOf("ssc", "staff selection", "एसएससी", "ssc cgl", "ssc chsl", "ssc gd"),
        "upsc" to listOf("upsc", "ias", "upsc cse", "civil services", "आईएएस", "यूपीएससी"),
        "rrb" to listOf("rrb", "railway", "रेलवे", "railway recruitment"),
        "nta" to listOf("nta", "jee", "neet", "cuet", "जेईई", "नीट", "सीयूईटी"),
        "ibps" to listOf("ibps", "bank po", "bank clerk", "आईबीपीएस"),
        "prsu" to listOf("prsu", "pandit ravi shankar", "prsu result"),
        "aktu" to listOf("aktu", "abdul kalam technical", "aktu result"),
        "du" to listOf("du", "delhi university", "डीयू", "दिल्ली यूनिवर्सिटी"),
        "ignou" to listOf("ignou", "इग्नू", "open university"),
        "ncert" to listOf("ncert", "एनसीईआरटी", "textbook", "पाठ्यपुस्तक")
    )

    /** NCERT subject keywords for Hindi/English mapping. */
    private val SUBJECT_KEYWORDS = mapOf(
        "math" to listOf("math", "mathematics", "ganit", "गणित", "maths"),
        "science" to listOf("science", "vigyan", "विज्ञान", "physics", "chemistry", "biology", "भौतिकी", "रसायन", "जीव विज्ञान"),
        "hindi" to listOf("hindi", "हिंदी", "हिन्दी"),
        "english" to listOf("english", "अंग्रेजी"),
        "sanskrit" to listOf("sanskrit", "संस्कृत"),
        "history" to listOf("history", "itihas", "इतिहास"),
        "geography" to listOf("geography", "bhugol", "भूगोल"),
        "political" to listOf("political", "civics", "rajneeti", "राजनीति", "नागरिक शास्त्र"),
        "economics" to listOf("economics", "arthashastra", "अर्थशास्त्र"),
        "accountancy" to listOf("accountancy", "accounts", "lekhashastra", "लेखाशास्त्र"),
        "business" to listOf("business", "vyapar", "व्यवसाय"),
        "computer" to listOf("computer", "informatics", "computer science", "कंप्यूटर"),
        "home science" to listOf("home science", "grih vigyan", "गृह विज्ञान"),
        "psychology" to listOf("psychology", "manovigyan", "मनोविज्ञान"),
        "sociology" to listOf("sociology", "samajshastra", "समाजशास्त्र")
    )

    /**
     * Search NCERT catalog by query across title, subject, class, bookCode with HindiMatcher support.
     */
    suspend fun searchNcert(
        catalog: List<NcertBookItem>,
        query: String,
        isHindi: Boolean
    ): NcertSearchResult = withContext(Dispatchers.IO) {
        if (query.isBlank()) NcertSearchResult(catalog, "", MatchType.EXACT_TITLE) else {
            val q = query.trim().lowercase()
            val results = mutableListOf<Pair<NcertBookItem, Int>>()

            for (book in catalog) {
                var score = 0
                var matchType = MatchType.EXACT_TITLE

                // Exact title match
                if (book.title.lowercase().contains(q)) {
                    score += 100
                    matchType = MatchType.EXACT_TITLE
                }

                // Subject match
                if (book.subject.lowercase().contains(q)) {
                    score += 50
                    if (score < 50) matchType = MatchType.SUBJECT_CLASS
                }

                // Class label match (e.g., "10", "class 10", "कक्षा 10")
                val classLabel = NcertNativeApi.classLabelFor(book.classValue).lowercase()
                if (classLabel.contains(q) || q.contains(classLabel)) {
                    score += 60
                    if (score < 60) matchType = MatchType.SUBJECT_CLASS
                }

                // Book code match
                if (book.bookCode.lowercase().contains(q)) {
                    score += 80
                    if (score < 80) matchType = MatchType.BOOK_CODE
                }

                // Phonetic Hindi matching via HindiMatcher
                if (HindiMatcher.containsDevanagari(q) || isHindi) {
                    val titleMatch = HindiMatcher.matchScore(q, book.title)
                    if (titleMatch > 0) {
                        score += titleMatch * 2
                        matchType = MatchType.PHONETIC_HINDI
                    }
                    val subjectMatch = HindiMatcher.matchScore(q, book.subject)
                    if (subjectMatch > 0) {
                        score += subjectMatch
                    }
                }

                // Subject keyword matching (e.g., "math" → "mathematics", "ganit")
                for ((subject, keywords) in SUBJECT_KEYWORDS) {
                    if (keywords.any { it.lowercase() == q || q.contains(it.lowercase()) }) {
                        if (book.subject.lowercase().contains(subject)) {
                            score += 40
                            matchType = MatchType.SUBJECT_CLASS
                        }
                    }
                }

                if (score > 0) {
                    results.add(book to score)
                }
            }

            val sorted = results
                .sortedByDescending { it.second }
                .map { it.first }
                .distinct()

            NcertSearchResult(sorted, q, sorted.firstOrNull()?.let { MatchType.EXACT_TITLE } ?: MatchType.EXACT_TITLE)
        }
    }

    /**
     * Search education boards by keyword across names, aliases, and guide content.
     */
    suspend fun searchBoards(
        query: String,
        boards: List<EducationBoard>,
        guides: Map<String, OfflineGuideItem>,
        isHindi: Boolean
    ): BoardSearchResult = withContext(Dispatchers.IO) {
        if (query.isBlank()) BoardSearchResult(emptyList(), "") else {
            val q = query.trim().lowercase()
            val results = mutableListOf<EducationBoardMatch>()

            for (board in boards) {
                var score = 0
                val reasons = mutableListOf<String>()

                // Board ID match
                if (board.id.lowercase().contains(q)) {
                    score += 100
                    reasons.add("Board ID")
                }

                // English name match
                if (board.nameEn.lowercase().contains(q)) {
                    score += 90
                    reasons.add("English name")
                }

                // Hindi name match
                if (board.nameHi.lowercase().contains(q)) {
                    score += 90
                    reasons.add("Hindi name")
                }

                // Alias match
                BOARD_ALIASES[board.id]?.forEach { alias ->
                    if (alias.lowercase().contains(q) || q.contains(alias.lowercase())) {
                        score += 80
                        reasons.add("Alias: $alias")
                    }
                }

                // Guide content match
                guides[board.id]?.let { guide ->
                    val text = if (isHindi) {
                        "${guide.titleHi} ${guide.summaryHi} ${guide.eligibilityHi.joinToString(" ")} ${guide.documentsHi.joinToString(" ")}"
                    } else {
                        "${guide.titleEn} ${guide.summaryEn} ${guide.eligibilityEn.joinToString(" ")} ${guide.documentsEn.joinToString(" ")}"
                    }
                    if (text.lowercase().contains(q)) {
                        score += 60
                        reasons.add("Guide content")
                    }
                }

                // Phonetic Hindi matching
                if (HindiMatcher.containsDevanagari(q) || isHindi) {
                    val nameMatch = HindiMatcher.matchScore(q, board.nameEn)
                    if (nameMatch > 0) {
                        score += nameMatch
                        reasons.add("Hindi phonetic")
                    }
                    val nameMatchHi = HindiMatcher.matchScore(q, board.nameHi)
                    if (nameMatchHi > 0) {
                        score += nameMatchHi
                        reasons.add("Devanagari")
                    }
                }

                if (score > 0) {
                    results.add(EducationBoardMatch(board, score, reasons.distinct()))
                }
            }

            BoardSearchResult(
                results.sortedByDescending { it.score },
                q
            )
        }
    }

    /**
     * Validate roll number format for a given board.
     * Returns validation result with clear message.
     */
    fun validateRollNumber(boardId: String, input: String): RollValidation {
        val clean = input.trim()
        if (clean.isEmpty()) {
            return RollValidation(false, "Roll number cannot be empty", boardId)
        }

        val pattern = ROLL_PATTERNS[boardId.lowercase()] ?: ROLL_PATTERNS["ncert"] ?: Regex("^\\d{5,}$")

        val isValid = clean.matches(pattern)
        val boardName = StatePortals.educationBoards.firstOrNull { it.id == boardId }?.nameEn ?: boardId

        if (isValid) {
            return RollValidation(
                true,
                "Valid $boardName Roll No. format ($clean)",
                boardId
            )
        } else {
            val expectedFormat = when (boardId.lowercase()) {
                "upmsp" -> "10 digits"
                "cbse" -> "7-8 digits"
                "bseb" -> "7-8 digits"
                "mpbse" -> "8-9 digits"
                "rbse" -> "10 digits"
                "msbshse" -> "7-10 digits"
                "ssc" -> "6-8 digits"
                "upsc" -> "6-10 digits"
                "rrb" -> "12-15 digits"
                "nta" -> "12-16 digits"
                "ibps" -> "11-13 digits"
                "prsu" -> "8-12 digits"
                "aktu" -> "13 digits"
                "du" -> "7-10 digits"
                "ignou" -> "9-11 digits"
                else -> "5+ characters"
            }
            return RollValidation(
                false,
                "Invalid Roll No. — $boardName requires $expectedFormat",
                boardId
            )
        }
    }

    /**
     * Detect if input looks like a roll/application/reference number.
     */
    fun looksLikeRollNumber(input: String): Boolean {
        val clean = input.trim()
        return clean.matches(Regex("^[A-Z0-9/\\-]{5,}$"))
    }

    /**
     * Auto-detect board from query keywords.
     */
    fun detectBoardFromQuery(query: String): String? {
        val q = query.trim().lowercase()
        for ((boardId, aliases) in BOARD_ALIASES) {
            if (aliases.any { q.contains(it.lowercase()) }) {
                return boardId
            }
        }
        return null
    }
}