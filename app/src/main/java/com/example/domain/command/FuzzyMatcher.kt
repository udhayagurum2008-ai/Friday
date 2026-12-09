package com.example.domain.command

import kotlin.math.max
import kotlin.math.min

object FuzzyMatcher {

    private val wordSynonyms = mapOf(
        "torch" to "flashlight",
        "flash" to "flashlight",
        "light" to "flashlight",
        "vol" to "volume",
        "sound" to "volume",
        "loudness" to "volume",
        "awaaz" to "volume",
        "awaz" to "volume",
        "launch" to "open",
        "start" to "open",
        "run" to "open",
        "kholo" to "open",
        "khol" to "open",
        "ring" to "call",
        "phone" to "call",
        "dial" to "call",
        "countdown" to "timer",
        "wakeup" to "alarm",
        "wake" to "alarm",
        "gaana" to "music",
        "paatu" to "music",
        "banao" to "set",
        "lagao" to "set",
        "chalao" to "play",
        "badhao" to "up",
        "kootu" to "up",
        "korai" to "down"
    )

    private val multilingualPhraseMap = listOf(
        "mani enna" to "what time is it",
        "time enna" to "what time is it",
        "samay kya hai" to "what time is it",
        "time kya hua" to "what time is it",
        "torch podu" to "turn on flashlight",
        "light podu" to "turn on flashlight",
        "torch on pannu" to "turn on flashlight",
        "torch off pannu" to "turn off flashlight",
        "light off pannu" to "turn off flashlight",
        "torch chalao" to "turn on flashlight",
        "flashlight jalao" to "turn on flashlight",
        "torch band karo" to "turn off flashlight",
        "flashlight band karo" to "turn off flashlight",
        "volume kootu" to "volume up",
        "volume korai" to "volume down",
        "awaaz badhao" to "volume up",
        "awaaz kam karo" to "volume down",
        "battery evlo" to "check battery level",
        "battery kitni hai" to "check battery level",
        "screen read pannu" to "read this screen",
        "screen padho" to "read this screen",
        "back po" to "go back",
        "peeche jao" to "go back",
        "home po" to "go home",
        "scroll pannu" to "scroll down",
        "neeche scroll karo" to "scroll down"
    )

    fun normalize(input: String): String {
        return input
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{N}\\s:+\\-*/.%]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun normalizeWithSynonyms(input: String): String {
        var cleaned = normalize(input)
        // Rewrite common Tanglish / Hinglish phrase orders before token-level substitution
        for ((src, dst) in multilingualPhraseMap) {
            if (cleaned == src || cleaned.contains(src)) {
                cleaned = cleaned.replace(src, dst)
            }
        }
        // Tanglish suffix patterns: "<app> open pannu" -> "open <app>", "<contact> call pannu" -> "call <contact>"
        Regex("^(.+?)\\s+open\\s+pannu$").find(cleaned)?.let { m ->
            cleaned = "open ${m.groupValues[1].trim()}"
        }
        Regex("^(.+?)\\s+kholo$").find(cleaned)?.let { m ->
            cleaned = "open ${m.groupValues[1].trim()}"
        }
        Regex("^(.+?)\\s+(?:ku\\s+)?call\\s+pannu$").find(cleaned)?.let { m ->
            cleaned = "call ${m.groupValues[1].trim()}"
        }
        Regex("^(.+?)\\s+(?:ko\\s+)?(?:call|phone)\\s+(?:karo|lagao)$").find(cleaned)?.let { m ->
            cleaned = "call ${m.groupValues[1].trim()}"
        }

        return cleaned.split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { token -> wordSynonyms[token] ?: token }
    }

    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost
                )
            }
            curr.copyInto(prev)
        }
        return prev[b.length]
    }

    /**
     * Returns a normalized similarity score in [0f, 1f] combining edit distance,
     * prefix match bonus, and token containment.
     */
    fun similarity(query: String, target: String): Float {
        val q = query.lowercase().trim()
        val t = target.lowercase().trim()
        if (q.isEmpty() || t.isEmpty()) return 0f
        if (q == t) return 1f

        val maxLen = max(q.length, t.length)
        val dist = levenshtein(q, t)
        val editSim = (1f - dist.toFloat() / maxLen.toFloat()).coerceIn(0f, 1f)

        val prefixBoost = when {
            t.startsWith(q) && q.length >= 3 -> 0.88f
            q.startsWith(t) && t.length >= 3 -> 0.84f
            t.contains(q) && q.length >= 4 -> 0.82f
            else -> 0f
        }

        val qTokens = q.split(" ").filter { it.isNotBlank() }.toSet()
        val tTokens = t.split(" ").filter { it.isNotBlank() }.toSet()
        val tokenSim = if (qTokens.isNotEmpty() && tTokens.isNotEmpty()) {
            val overlap = qTokens.intersect(tTokens).size.toFloat()
            (overlap / max(qTokens.size, tTokens.size).toFloat()) * 0.9f
        } else {
            0f
        }

        return max(editSim, max(prefixBoost, tokenSim)).coerceIn(0f, 1f)
    }

    fun <T> findBestMatch(
        query: String,
        candidates: List<T>,
        labelSelector: (T) -> String
    ): Pair<T, Float>? {
        if (query.isBlank() || candidates.isEmpty()) return null
        var bestItem: T? = null
        var bestScore = 0f
        for (item in candidates) {
            val score = similarity(query, labelSelector(item))
            if (score > bestScore) {
                bestScore = score
                bestItem = item
            }
        }
        return bestItem?.let { it to bestScore }
    }
}
