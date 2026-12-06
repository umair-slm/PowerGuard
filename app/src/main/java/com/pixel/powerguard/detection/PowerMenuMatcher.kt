package com.pixel.powerguard.detection

/**
 * Pure matcher deciding whether an accessibility event / set of node texts
 * belongs to the system power menu. No Android imports — unit-testable.
 *
 * Scoring model:
 *  - A SystemUI package match alone is NOT enough (SystemUI also owns the
 *    shade, heads-up notifications, QS tiles …).
 *  - Each visible text or content description that contains a keyword scores:
 *      strong keyword = +2, weak keyword = +1. Any keyword from the language
 *      `text` map that is not classified strong/weak also scores +2, so the
 *      user-editable keyword list fully participates in detection.
 *  - A window-title match adds +3, but only when the package is SystemUI.
 *  - The event is a power menu when the total score >= [threshold] (default 2:
 *    one strong keyword, or two weak ones, or a title match alone).
 */
class PowerMenuMatcher(
    private val rules: DetectionRules,
    private val threshold: Int = DEFAULT_THRESHOLD,
) {
    companion object {
        const val DEFAULT_THRESHOLD = 2
        const val TITLE_SCORE = 3
        const val STRONG_SCORE = 2
        const val WEAK_SCORE = 1
    }

    /** Result with a little diagnostic info for the event log. */
    data class MatchResult(val isMatch: Boolean, val score: Int, val matchedKeywords: List<String>)

    /** True when events from this package should be inspected at all. */
    fun isRelevantPackage(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        return rules.packages.any { it.equals(pkg, ignoreCase = true) }
    }

    /**
     * Scores a window-state change: package + window title, optionally backed
     * by node texts gathered by the service.
     */
    fun matchWindow(pkg: String?, windowTitle: String?, nodeTexts: List<String> = emptyList()): MatchResult {
        if (!isRelevantPackage(pkg)) return MatchResult(false, 0, emptyList())
        var score = 0
        val matched = mutableListOf<String>()

        val normalizedTitle = windowTitle?.let { DetectionRules.normalize(it) }
        if (normalizedTitle != null && rules.windowTitles.any { normalizedTitle.contains(DetectionRules.normalize(it)) }) {
            score += TITLE_SCORE
            matched.add("title:$windowTitle")
        }
        val nodeResult = matchTexts(nodeTexts)
        return MatchResult(
            isMatch = score + nodeResult.score >= threshold,
            score = score + nodeResult.score,
            matchedKeywords = matched + nodeResult.matchedKeywords,
        )
    }

    /** Scores collected node texts/content descriptions against the keyword lists. */
    fun matchTexts(texts: List<String>): MatchResult {
        var score = 0
        val matched = mutableListOf<String>()
        val strong = rules.strongKeywords.map { DetectionRules.normalize(it) }
        val weak = rules.weakKeywords.map { DetectionRules.normalize(it) }
        // Every keyword from the language map scores as strong unless it is
        // explicitly a weak keyword: the text map is the authoritative,
        // user-editable list ("Power off", "रीस्टार्ट", "دوبارہ چالیں" …).
        val otherText = rules.allTextKeywords.filterNot { kw ->
            kw in strong || kw in weak
        }
        for (raw in texts) {
            if (raw.isBlank()) continue
            val t = DetectionRules.normalize(raw)
            when {
                strong.any { it.isNotEmpty() && t.contains(it) } -> {
                    score += STRONG_SCORE
                    matched.add(raw)
                }
                weak.any { it.isNotEmpty() && t.contains(it) } -> {
                    score += WEAK_SCORE
                    matched.add(raw)
                }
                otherText.any { it.isNotEmpty() && t.contains(it) } -> {
                    score += STRONG_SCORE
                    matched.add(raw)
                }
            }
        }
        return MatchResult(score >= threshold, score, matched.distinct())
    }
}
