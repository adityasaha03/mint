package dev.mint.mobile

import dev.mint.ledger.*
import org.junit.Assert.assertEquals
import org.junit.Test

/** Verifies Accounts Net Worth card breakdown reconciles exactly with Book.worth(). */
class NetWorthSummaryTest {

    @Test
    fun reconcilesCashCardLiabilityAndPersonalBorrowing() {
        val d = now().toLocalDate().minusDays(2).toEpochDay()
        val cash = Account("Cash", Kind.CASH, 10_000L, d - 10)
        val card = Account("Visa", Kind.CARD, -1_000L, d - 10)
        // Exact review example: ৳100 cash, ৳10 card liability, ৳20 personal borrowing
        val b = Book.initial()
            .save(cash)
            .save(card)
            .lend("Friend", lent = false, principal = 2_000L, account = cash.id, day = d, due = null, note = "Short loan")

        // Cash becomes ৳120, card is -৳10, hidden loan payable is -৳20 -> net worth ৳90
        val summary = computeNetWorthSummary(b)
        assertEquals(9_000L, b.worth())
        assertEquals(9_000L, summary.netWorth)
        assertEquals(12_000L, summary.assets)
        assertEquals(-3_000L, summary.liabilities)
        assertEquals(-2_000L, summary.loansNet)
        assertEquals(0L, summary.archivedNet)
        assertEquals(summary.netWorth, summary.assets + summary.liabilities)
    }

    @Test
    fun reconcilesReceivablesPayablesAndNonZeroArchivedAccounts() {
        val d = now().toLocalDate().minusDays(5).toEpochDay()
        val cash = Account("Cash", Kind.CASH, 50_000L, d - 10)
        val oldWallet = Account("Old Wallet", Kind.WALLET, 15_000L, d - 10, archived = true)
        val oldDebt = Account("Old Card", Kind.CARD, -4_000L, d - 10, archived = true)
        val b = Book.initial()
            .save(cash)
            .save(oldWallet)
            .save(oldDebt)
            .lend("Alice", lent = true, principal = 12_000L, account = cash.id, day = d, due = null, note = "Receivable")
            .lend("Bob", lent = false, principal = 3_000L, account = cash.id, day = d + 1, due = null, note = "Payable")

        // Cash: 500 - 120 + 30 = 410 (41,000)
        // Assets: Cash (41,000) + Old Wallet (15,000) + Alice receivable (12,000) = 68,000
        // Liabilities: Old Card (-4,000) + Bob payable (-3,000) = -7,000
        // Net worth: 68,000 - 7,000 = 61,000
        val summary = computeNetWorthSummary(b)
        assertEquals(61_000L, b.worth())
        assertEquals(61_000L, summary.netWorth)
        assertEquals(68_000L, summary.assets)
        assertEquals(-7_000L, summary.liabilities)
        assertEquals(9_000L, summary.loansNet) // +12,000 receivable - 3,000 payable
        assertEquals(11_000L, summary.archivedNet) // +15,000 - 4,000
        assertEquals(summary.netWorth, summary.assets + summary.liabilities)
    }
}
