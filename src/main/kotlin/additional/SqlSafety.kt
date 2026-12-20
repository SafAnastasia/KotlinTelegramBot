package org.example.additional

object SqlSafety {
    const val MAX_TEXT_LENGTH = 80

    private val safeText = Regex("""^[\p{L}\p{N} _\-]+$""")
    private val sqlMeta = Regex("""['"`;\\]|--|/\*|\*/""")
    private val sqlKeyword = Regex(
        """\b(union|select|insert|update|delete|drop|alter|exec)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val sqlTautology = Regex(
        """\b(or|and)\b\s+\d+\s*=\s*\d+""",
        RegexOption.IGNORE_CASE,
    )

    val suspiciousEvents = mutableListOf<String>()

    fun logSuspiciousActivity(source: String, input: String) {
        val line = "Подозрительная активность [$source]: $input"
        synchronized(suspiciousEvents) {
            suspiciousEvents += line
        }
        println(line)
    }

    fun isSafeUserText(value: String): Boolean {
        if (value.isEmpty() || value.length > MAX_TEXT_LENGTH) return false
        if (sqlMeta.containsMatchIn(value)) return false
        if (sqlKeyword.containsMatchIn(value)) return false
        if (sqlTautology.containsMatchIn(value)) return false
        return safeText.matches(value)
    }

    fun validateUserText(source: String, raw: String?): String? {
        if (raw == null) return null
        val value = raw.trim()
        if (value.isEmpty()) return null
        if (isSafeUserText(value)) return value
        logSuspiciousActivity(source, value)
        return null
    }
}

