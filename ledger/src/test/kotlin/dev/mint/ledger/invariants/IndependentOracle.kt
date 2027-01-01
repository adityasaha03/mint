package dev.mint.ledger.invariants

import dev.mint.ledger.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/**
 * Independent accounting oracle built strictly from first principles (opening balances +
 * posted entry fields) without delegating to Book.balances(), Entry.legs(), or Entry.totals().
 */
internal object IndependentOracle {

    data class AccountingSnapshot(
        val balances: Map<String, Long>,
        val worth: Long,
        val openingTotal: Long,
        val totalIncome: Long,
        val totalSpending: Long,
        val totalAdjustments: Long
    )

    fun evaluate(book: Book, throughDay: Long = Long.MAX_VALUE): AccountingSnapshot {
        val balances = LinkedHashMap<String, Long>()
        var openingTotal = 0L
        for (account in book.accounts) {
            val open = if (account.day <= throughDay) account.opening else 0L
            balances[account.id] = open
            openingTotal = Math.addExact(openingTotal, open)
        }

        // Latest version per entry id from history
        val latestById = LinkedHashMap<String, Entry>()
        for (entry in book.history) {
            latestById[entry.id] = entry
        }

        var income = 0L
        var spending = 0L
        var adjustments = 0L

        for (entry in latestById.values) {
            if (entry.status != Status.POSTED || entry.day > throughDay) continue
            when (entry.type) {
                Type.EXPENSE -> {
                    balances[entry.account] = Math.subtractExact(balances.getValue(entry.account), entry.amount)
                    spending = Math.addExact(spending, entry.amount)
                }
                Type.INCOME -> {
                    balances[entry.account] = Math.addExact(balances.getValue(entry.account), entry.amount)
                    income = Math.addExact(income, entry.amount)
                }
                Type.REFUND -> {
                    balances[entry.account] = Math.addExact(balances.getValue(entry.account), entry.amount)
                    spending = Math.subtractExact(spending, entry.amount)
                }
                Type.TRANSFER -> {
                    val dest = requireNotNull(entry.destination) { "Transfer missing destination: ${entry.id}" }
                    val debit = if (entry.deducted) entry.amount else Math.addExact(entry.amount, entry.fee)
                    val credit = if (entry.deducted) Math.subtractExact(entry.amount, entry.fee) else entry.amount
                    balances[entry.account] = Math.subtractExact(balances.getValue(entry.account), debit)
                    balances[dest] = Math.addExact(balances.getValue(dest), credit)
                    spending = Math.addExact(spending, entry.fee)
                }
                Type.ADJUSTMENT -> {
                    val signed = if (entry.decrease) Math.negateExact(entry.amount) else entry.amount
                    balances[entry.account] = Math.addExact(balances.getValue(entry.account), signed)
                    adjustments = Math.addExact(adjustments, signed)
                }
            }
        }

        val worth = balances.values.fold(0L, Math::addExact)
        return AccountingSnapshot(
            balances = balances,
            worth = worth,
            openingTotal = openingTotal,
            totalIncome = income,
            totalSpending = spending,
            totalAdjustments = adjustments
        )
    }

    fun assertAllInvariants(book: Book, context: String) {
        val snap = evaluate(book)
        assertEquals("[$context] Account balances diverged from independent oracle", snap.balances, book.balances())
        assertEquals("[$context] Net worth diverged from independent oracle", snap.worth, book.worth())

        val totals = book.posted.totals()
        assertEquals("[$context] Total income mismatch", snap.totalIncome, totals.income)
        assertEquals("[$context] Total spending mismatch", snap.totalSpending, totals.spending)

        // Fundamental accounting conservation identity:
        // NetWorth - Openings == Income - Spending + Adjustments
        val lhs = Math.subtractExact(snap.worth, snap.openingTotal)
        val rhs = Math.addExact(Math.subtractExact(snap.totalIncome, snap.totalSpending), snap.totalAdjustments)
        assertEquals("[$context] Conservation equation failed: worth-openings != surplus+adjustments", rhs, lhs)

        // Revision monotonicity & unique operation identities
        val seenOps = HashSet<String>()
        val versions = HashMap<String, Int>()
        for (entry in book.history) {
            assertTrue("[$context] Duplicate operation ID ${entry.operation}", seenOps.add(entry.operation))
            val expectedVersion = (versions[entry.id] ?: -1) + 1
            assertEquals("[$context] Non-monotonic revision for ${entry.id}", expectedVersion, entry.version)
            versions[entry.id] = entry.version
            if (entry.split.isNotEmpty()) {
                assertEquals(
                    "[$context] Split allocations do not sum to expense amount for ${entry.id}",
                    entry.amount,
                    entry.split.values.fold(0L, Math::addExact)
                )
            }
        }

        // Active refund cap invariant
        val latest = book.current.associateBy { it.id }
        val refundedByPurchase = HashMap<String, Long>()
        for (entry in latest.values) {
            if (entry.status != Status.TRASH && entry.type == Type.REFUND) {
                val pId = requireNotNull(entry.purchase)
                val purchase = requireNotNull(latest[pId])
                val acc = Math.addExact(refundedByPurchase[pId] ?: 0L, entry.amount)
                assertTrue("[$context] Refunds ($acc) exceed purchase (${purchase.amount}) for $pId", acc <= purchase.amount)
                refundedByPurchase[pId] = acc
            }
        }
    }
}
