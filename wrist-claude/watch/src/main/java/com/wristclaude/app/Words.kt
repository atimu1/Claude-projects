package com.wristclaude.app

/** Small text jobs, kept free of Android so they can be tested on a computer. */
object Words {
    private val CALL = Regex("^\\W*(hey|hay|hi|he|okay|ok|a)\\W+(claude|clode|claud|clod|clouds?|clawed|clawd|claw|clyde|claudia|clad|quad|klaud|klod|laude|clot)\\b[\\s,.!?:;-]*", RegexOption.IGNORE_CASE)
    private val LATE = Regex("\\b(hey|hay|hi)\\W+claude\\b[\\s,.!?:;-]*", RegexOption.IGNORE_CASE)
    private val STOP = setOf("stop", "never mind", "nevermind", "cancel", "that's all", "thats all", "that is all", "nothing",
        "no thanks", "no thank you", "thanks", "thank you", "thanks claude", "thank you claude", "stop listening", "be quiet", "quiet", "goodbye", "bye")
    private val FRESH = setOf("new conversation", "start over", "new chat", "forget that", "clear the conversation")

    private fun plain(s: String) = s.lowercase().replace('’', '\'').replace(Regex("[^a-z' ]"), " ").trim().replace(Regex(" +"), " ")

    /** "Hey Claude, what's 5 times 6?" becomes "what's 5 times 6?" */
    fun withoutCall(s: String): String {
        val t = s.trim()
        if (CALL.containsMatchIn(t)) return t.replace(CALL, "").trim()
        // The recording can begin with the end of other talk: "...see you then. Hey Claude, how far is it?"
        val m = LATE.find(t) ?: return t
        return if (m.range.first < 60) t.substring(m.range.last + 1).trim() else t
    }

    /** Second opinion after the detector woke up: was somebody calling Claude, or was it other talk? */
    fun wasCalled(s: String): Boolean {
        val w = plain(s).split(" ")
        return w.indices.any { i -> w[i].startsWith("claude") || w[i] in NAMES && i > 0 && w[i - 1] in HEYS }
    }
    private val HEYS = setOf("hey", "hay", "hi", "he", "a", "ok", "okay", "hate", "hey's", "the")
    private val NAMES = setOf("claud", "clode", "clod", "cloud", "clouds", "clawed", "clawd", "claw", "clyde", "clad", "glad", "klaud", "klod", "claudia", "quad", "clot", "cod", "god", "laude", "lod")

    fun isStop(s: String) = plain(s) in STOP
    fun isFresh(s: String) = plain(s) in FRESH

    /** What a voice should read: no stars, hashes, links or code marks. */
    fun speakable(s: String) = s
        .replace(Regex("\\[([^\\]]*)]\\([^)]*\\)"), "$1")
        .replace(Regex("https?://\\S+"), "")
        .replace(Regex("(?m)^\\s*(#+|[-*•])\\s+"), "")
        .replace(Regex("[*_`#]{1,3}"), "")
        .replace(Regex("\\s+"), " ").trim()

    /**
     * Takes finished sentences off the front of text that is still arriving, so speaking can start early.
     * Returns how many characters are ready to be read out; 0 when no sentence has ended yet.
     */
    fun ready(s: String): Int {
        for (m in Regex("[.!?:][\"')\\]]*\\s|\\n").findAll(s)) {
            val end = m.range.last + 1
            val before = s.substring(0, m.range.first)
            if (m.value[0] == '.' && Regex("(^|\\s)(Mr|Mrs|Ms|Dr|St|vs|etc|No|Jr|Sr|e\\.g|i\\.e|[A-Za-z]|\\d+)$").containsMatchIn(before)) {
                // "Dr. Smith" and "1. Boil" go on, but "it is 5. Then" ends a sentence.
                if (!Regex("[a-z]\\s\\d+$").containsMatchIn(before)) continue
            }
            if (before.trim().length >= 12) return end
        }
        return 0
    }
}
