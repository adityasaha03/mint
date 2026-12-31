package dev.mint.probe

import java.time.LocalDate
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/** Disposable accounting oracle. Amounts are BDT minor units. */
data class Effect(val account: String, val delta: Long)
data class Event(
    val key: String, val effective: LocalDate, val legs: List<Effect>,
    val income: Long = 0, val expense: Long = 0, val adjustment: Long = 0
) {
    init {
        require(key.isNotBlank() && legs.isNotEmpty())
        val total = legs.fold(0L) { sum, leg -> Math.addExact(sum, leg.delta) }
        require(total == Math.addExact(Math.subtractExact(income, expense), adjustment))
    }
    fun reversal(id: String, day: LocalDate) = Event(id, day,
        legs.map { Effect(it.account, Math.negateExact(it.delta)) },
        Math.negateExact(income), Math.negateExact(expense), Math.negateExact(adjustment))
}

fun transfer(key: String, date: LocalDate, from: String, to: String, amount: Long, fee: Long): Event {
    require(from != to && amount > 0 && fee >= 0)
    return Event(key, date, listOf(Effect(from, -Math.addExact(amount, fee)), Effect(to, amount)), expense=fee)
}

fun minorUnits(value: String) = BigDecimal(value).setScale(2, RoundingMode.UNNECESSARY)
    .movePointRight(2).longValueExact().also { require(it > 0) }

fun occurrence(anchor: LocalDate, months: Long): LocalDate {
    require(months >= 0)
    return anchor.plusMonths(months)
}

enum class Decision { IGNORE, REVIEW, SUGGEST }
data class Proposal(val decision: Decision, val reference: String? = null, val amount: Long? = null)

/** Recognizes synthetic lab alerts only. Never logs, persists or forwards a message body. */
object AlertRule {
    private val sensitive = Regex("""(?i)\b(otp|code|pin|password|verification|promo|offer|failed)\b""")
    private val payment = Regex("""PAY BDT ([0-9]{1,12}(?:\.[0-9]{1,2})?) REF (LAB[A-Z0-9]{1,16})""")
    fun parse(sender: String, body: String, enabled: Boolean): Proposal {
        val ignored = Proposal(Decision.IGNORE)
        if (!enabled || sender.trim().uppercase(Locale.ROOT) != "MINTLAB" ||
            body.length > 160 || sensitive.containsMatchIn(body)) return ignored
        val normalized = body.trim().map { if (it in '০'..'৯') '0' + (it - '০') else it }.joinToString("")
        val match = payment.matchEntire(normalized)
            ?: return if (normalized.startsWith("PAY BDT ")) Proposal(Decision.REVIEW) else ignored
        val amount = runCatching { minorUnits(match.groupValues[1]) }.getOrNull()
            ?: return Proposal(Decision.REVIEW)
        return Proposal(Decision.SUGGEST, match.groupValues[2], amount)
    }
}
