package com.flowsync.app.engine

/** Small, pure text helpers used by rules. */
object TextTools {

    private val keyword = Regex("(otp|code|pin|verification|password|কোড|ওটিপি|পিন)", RegexOption.IGNORE_CASE)
    // 4–8 digits that are not part of a longer number or an amount like 2,500 / 12.50.
    private val number = Regex("(?<!\\d)(?<!\\d[.,])\\d{4,8}(?!\\d)(?![.,]\\d)")

    /** Bengali digits (০-৯) to ASCII so codes written in Bangla are found too. */
    private fun asciiDigits(text: String): String =
        buildString(text.length) { text.forEach { ch -> append(if (ch in '০'..'৯') '0' + (ch - '০') else ch) } }

    /**
     * Finds a one-time code: a 4–8 digit number, preferring the one closest after a word like
     * "OTP" or "code". Returns null when the message has no such number.
     */
    fun extractOtp(raw: String): String? {
        val text = asciiDigits(raw)
        val numbers = number.findAll(text).toList()
        if (numbers.isEmpty()) return null
        val hits = keyword.findAll(text).toList()
        if (hits.isEmpty()) return if (numbers.size == 1) numbers[0].value else null
        // Pick the number nearest to any keyword.
        return numbers.minByOrNull { n -> hits.minOf { k -> kotlin.math.abs(n.range.first - k.range.first) } }?.value
    }

    fun matchesSender(sender: String, pattern: String): Boolean {
        val p = pattern.trim()
        if (p.isEmpty()) return false
        return sender.trim().equals(p, ignoreCase = true) || RuleEvaluator.samePhone(sender, p)
    }
}
