package com.flowsync.app.engine

import com.flowsync.app.data.ConditionEntity
import com.flowsync.app.data.Field
import com.flowsync.app.data.Logic
import com.flowsync.app.data.Op

/** Pure matching logic: no Android, no I/O. */
object RuleEvaluator {

    private const val MAX_INPUT = 5_000

    /** A rule with no conditions matches every message. */
    fun matches(logic: String, conditions: List<ConditionEntity>, sender: String, body: String): Boolean {
        if (conditions.isEmpty()) return true
        return if (logic == Logic.OR) {
            conditions.any { evaluate(it, sender, body) }
        } else {
            conditions.all { evaluate(it, sender, body) }
        }
    }

    fun evaluate(c: ConditionEntity, sender: String, body: String): Boolean {
        val target = (if (c.field == Field.SENDER) sender else body).take(MAX_INPUT)
        val ignoreCase = !c.caseSensitive
        val value = c.value
        return when (c.operator) {
            Op.EQUALS ->
                if (c.field == Field.SENDER) target.trim().equals(value.trim(), ignoreCase) || samePhone(target, value)
                else target.equals(value, ignoreCase)
            Op.CONTAINS -> target.contains(value, ignoreCase)
            Op.NOT_CONTAINS -> !target.contains(value, ignoreCase)
            Op.STARTS_WITH -> target.startsWith(value, ignoreCase)
            Op.ENDS_WITH -> target.endsWith(value, ignoreCase)
            Op.REGEX -> regexFind(value, target, ignoreCase)
            else -> false
        }
    }

    fun isValidRegex(pattern: String): Boolean =
        pattern.isNotEmpty() && pattern.length <= 500 && try {
            Regex(pattern)
            true
        } catch (e: Exception) {
            false
        }

    private fun regexFind(pattern: String, target: String, ignoreCase: Boolean): Boolean =
        try {
            val options = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
            Regex(pattern, options).containsMatchIn(target)
        } catch (e: Exception) {
            false
        }

    /** +8801712345678, 01712345678 and 8801712345678 are the same number. */
    fun samePhone(a: String, b: String): Boolean {
        val da = a.filter { it.isDigit() }
        val db = b.filter { it.isDigit() }
        if (da.length < 6 || db.length < 6) return false
        return da.takeLast(10) == db.takeLast(10)
    }
}
