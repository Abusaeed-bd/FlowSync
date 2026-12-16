package com.flowsync.app.ledger

/** What a parsed money SMS contains. Pure Kotlin, no Android, so it is easy to test. */
data class ParsedMoney(
    val provider: String,
    val kind: String,
    val amount: Double,
    val fee: Double?,
    val balance: Double?,
    val trxId: String?,
    val counterparty: String?,
)

object Kind {
    const val CASH_IN = "CASH_IN"
    const val CASH_OUT = "CASH_OUT"
    const val RECEIVED = "RECEIVED"
    const val SENT = "SENT"
    const val PAYMENT = "PAYMENT"
    const val RECHARGE = "RECHARGE"
    const val OTHER = "OTHER"
    val ALL = listOf(CASH_IN, CASH_OUT, RECEIVED, SENT, PAYMENT, RECHARGE, OTHER)
}

/**
 * Reads amount, fee, balance and transaction id from mobile-money style SMS. Formats differ
 * between providers, so it looks for common words ("Tk", "BDT", "Fee", "Balance", "TrxID")
 * instead of fixed templates. Returns null when no amount is found.
 */
object LedgerParser {

    private const val NUM = "([0-9][0-9,]*(?:\\.[0-9]+)?)"
    private val MONEY_BEFORE = Regex("(?:Tk\\.?|BDT|৳|Taka)\\s*$NUM", RegexOption.IGNORE_CASE)
    private val MONEY_AFTER = Regex("$NUM\\s*(?:Tk|BDT|Taka|৳)\\b", RegexOption.IGNORE_CASE)
    private val FEE = Regex("(?:Fee|Charge)\\s*(?:is|:)?\\s*(?:Tk\\.?|BDT|৳)?\\s*$NUM", RegexOption.IGNORE_CASE)
    private val BALANCE = Regex("Balance\\s*(?:is|:)?\\s*(?:Tk\\.?|BDT|৳)?\\s*$NUM", RegexOption.IGNORE_CASE)
    private val TRX = Regex("(?:TrxID|TxnID|Trx\\s*ID|Txn\\s*ID|Transaction\\s*ID|TxID)\\s*[:.]?\\s*([A-Z0-9]{6,})", RegexOption.IGNORE_CASE)
    private val PARTY = Regex("(?:to|from)\\s*:?\\s*(\\+?88)?(01[3-9][0-9]{8})", RegexOption.IGNORE_CASE)

    fun provider(sender: String, body: String): String {
        val s = (sender + " " + body).lowercase()
        return when {
            "bkash" in s -> "bKash"
            "nagad" in s -> "Nagad"
            "16216" in sender || "rocket" in s -> "Rocket"
            "upay" in s -> "Upay"
            "flexiload" in s || "flexi load" in s -> "FlexiLoad"
            else -> sender.trim().take(30)
        }
    }

    fun kind(body: String): String {
        val b = body.lowercase()
        return when {
            "cash in" in b || "cash-in" in b || "cashin" in b -> Kind.CASH_IN
            "cash out" in b || "cash-out" in b || "cashout" in b -> Kind.CASH_OUT
            "recharge" in b || "flexiload" in b && "transfer" !in b -> Kind.RECHARGE
            "received" in b || "you have got" in b || "credited" in b -> Kind.RECEIVED
            "payment" in b || "paid" in b -> Kind.PAYMENT
            "send money" in b || "sent" in b || "transferred" in b || "debited" in b -> Kind.SENT
            else -> Kind.OTHER
        }
    }

    private fun num(s: String?): Double? = s?.replace(",", "")?.toDoubleOrNull()

    fun parse(sender: String, body: String): ParsedMoney? {
        // The amount is the first money value that is not the fee or the balance.
        val skip = mutableSetOf<IntRange>()
        FEE.find(body)?.groups?.get(1)?.range?.let { skip += it }
        BALANCE.find(body)?.groups?.get(1)?.range?.let { skip += it }
        val candidates = (MONEY_BEFORE.findAll(body) + MONEY_AFTER.findAll(body))
            .mapNotNull { it.groups[1] }
            .filter { g -> skip.none { it.first == g.range.first } }
            .sortedBy { it.range.first }
            .toList()
        val amount = num(candidates.firstOrNull()?.value) ?: return null
        if (amount <= 0) return null
        return ParsedMoney(
            provider = provider(sender, body),
            kind = kind(body),
            amount = amount,
            fee = num(FEE.find(body)?.groupValues?.get(1)),
            balance = num(BALANCE.find(body)?.groupValues?.get(1)),
            trxId = TRX.find(body)?.groupValues?.get(1)?.uppercase(),
            counterparty = PARTY.find(body)?.groupValues?.get(2),
        )
    }

    /** True when [sender] is one of the ledger senders (same rules as the ignore list). */
    fun isLedgerSender(sender: String, senders: List<String>): Boolean = senders.any { p ->
        val a = sender.trim()
        val b = p.trim()
        if (b.isEmpty()) return@any false
        if (a.equals(b, ignoreCase = true) || a.contains(b, ignoreCase = true)) return@any true
        val da = a.filter { it.isDigit() }
        val db = b.filter { it.isDigit() }
        da.length >= 5 && da == db
    }
}
