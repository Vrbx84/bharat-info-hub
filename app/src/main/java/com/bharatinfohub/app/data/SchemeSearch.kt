package com.bharatinfohub.app.data

/**
 * Bilingual search & matching helpers for the Government Schemes tab.
 * Searches across scheme titles, descriptions, offline guide content
 * (eligibility, documents, steps, fees, tips, helplines) in both English & Hindi,
 * including Roman<->Devanagari phonetic matching via [HindiMatcher].
 */
object SchemeSearch {

    private val refIdRegex = Regex("^[A-Za-z0-9/\\-_]{6,}$")

    /** Returns true when input looks like an application/SRN/EPIC/UAN/mobile number. */
    fun looksLikeReferenceId(query: String): Boolean {
        val q = query.trim()
        if (q.contains(' ') || !refIdRegex.matches(q)) return false
        val digitCount = q.count { it.isDigit() }
        return digitCount >= 3
    }

    fun filterSchemes(
        query: String,
        schemes: List<GovtScheme>,
        guidesById: Map<String, OfflineGuideItem>
    ): List<GovtScheme> {
        val q = query.trim()
        if (q.isEmpty()) return schemes
        val qLow = q.lowercase()
        val qCompact = qLow.replace(Regex("[^a-z0-9]"), "")

        return schemes.mapNotNull { scheme ->
            val guide = guidesById[scheme.id]
            val score = scoreScheme(q, qLow, qCompact, scheme, guide)
            if (score > 0) scheme to score else null
        }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    private fun containsSmart(haystack: String, needle: String): Boolean {
        if (haystack.isEmpty() || needle.isEmpty()) return false
        if (HindiMatcher.containsDevanagari(needle) || needle.contains(' ')) {
            return haystack.contains(needle, ignoreCase = true)
        }
        val escaped = Regex.escape(needle)
        val pattern = if (needle.length <= 5) {
            Regex("\\b$escaped\\b", RegexOption.IGNORE_CASE)
        } else {
            Regex("\\b$escaped", RegexOption.IGNORE_CASE)
        }
        return pattern.containsMatchIn(haystack)
    }

    private fun scoreScheme(
        q: String,
        qLow: String,
        qCompact: String,
        scheme: GovtScheme,
        guide: OfflineGuideItem?
    ): Int {
        var best = 0

        // Direct ID & title matches (highest priority)
        if (scheme.id.equals(qLow, ignoreCase = true)) best = maxOf(best, 1200)
        if (scheme.titleEn.contains(qLow, ignoreCase = true)) best = maxOf(best, 950)
        if (scheme.titleHi.contains(qLow, ignoreCase = true)) best = maxOf(best, 950)
        if (containsSmart(scheme.descEn, qLow)) best = maxOf(best, 780)
        if (containsSmart(scheme.descHi, qLow)) best = maxOf(best, 780)

        // Phonetic / bilingual title match (e.g., "rasan" -> "राशन", "kisan" -> "किसान")
        val titleScore = maxOf(
            HindiMatcher.matchScore(q, scheme.titleEn, scheme.titleHi),
            HindiMatcher.matchScore(q, scheme.descEn, scheme.descHi)
        )
        if (titleScore > 0) best = maxOf(best, titleScore)

        if (guide != null) {
            // Helpline match (e.g., "155261", "1967", "1950")
            if (qCompact.length >= 3) {
                val h1 = guide.helpline.replace(Regex("[^0-9]"), "")
                val h2 = guide.altHelpline.replace(Regex("[^0-9]"), "")
                if (h1.contains(qCompact) || h2.contains(qCompact)) {
                    best = maxOf(best, 850)
                }
            }

            // Summary / eligibility / documents / steps / tips
            val bodyEn = buildString {
                append(guide.summaryEn).append(' ')
                append(guide.eligibilityEn.joinToString(" ")).append(' ')
                append(guide.documentsEn.joinToString(" ")).append(' ')
                append(guide.stepsEn.joinToString(" ")).append(' ')
                append(guide.feesTimelineEn).append(' ')
                append(guide.statusTipEn)
            }
            val bodyHi = buildString {
                append(guide.summaryHi).append(' ')
                append(guide.eligibilityHi.joinToString(" ")).append(' ')
                append(guide.documentsHi.joinToString(" ")).append(' ')
                append(guide.stepsHi.joinToString(" ")).append(' ')
                append(guide.feesTimelineHi).append(' ')
                append(guide.statusTipHi)
            }

            if (containsSmart(bodyEn, qLow) || containsSmart(bodyHi, qLow)) {
                best = maxOf(best, 520)
            } else {
                // Multi-word query: require every non-trivial word to match
                val tokens = qLow.split(Regex("\\s+")).filter { it.length >= 2 }
                if (tokens.size >= 2) {
                    val allText = "${scheme.id} ${scheme.titleEn} ${scheme.titleHi} ${scheme.descEn} ${scheme.descHi} $bodyEn $bodyHi"
                    if (tokens.all { containsSmart(allText, it) }) {
                        best = maxOf(best, 480)
                    }
                }
            }

            if (guide.url.contains(qLow, ignoreCase = true) && qLow.length >= 3) {
                best = maxOf(best, 600)
            }
        }

        // Common Hinglish / short keyword aliases
        if (best == 0) {
            val aliases = schemeAliases[scheme.id].orEmpty()
            if (aliases.any { qLow == it || (qLow.length >= 3 && it.startsWith(qLow)) }) {
                best = 420
            }
        }
        return best
    }

    private val schemeAliases = mapOf(
        "pmkisan" to listOf("pm", "pmkisan", "kisan", "kisaan", "samman", "nidhi", "kist", "farmer", "beneficiary", "ekyc", "dbt", "agriculture"),
        "ration" to listOf("ration", "rasan", "rashan", "nfsa", "onorc", "quota", "fps", "antyodaya", "aay", "phh", "food", "pds"),
        "voter" to listOf("voter", "epic", "eci", "election", "matdata", "voting", "form6", "form8", "electoral"),
        "digilocker" to listOf("digi", "digilocker", "locker", "dl", "rc", "marksheet", "certificate", "pan", "license"),
        "nsp" to listOf("nsp", "scholarship", "chhatravritti", "otr", "pfms", "student", "stipend", "matric"),
        "epfo" to listOf("epf", "epfo", "pf", "uan", "passbook", "pension", "salary", "provident", "balance"),
        "passport" to listOf("passport", "psk", "popsk", "visa", "appointment", "tatkaal", "dispatch"),
        "umang" to listOf("umang", "gas", "lpg", "edistrict", "unified"),
        "india_gov" to listOf("india", "govt", "government", "sarkar", "sarkari", "ministry", "yojana", "scheme", "portal", "forms")
    )
}
