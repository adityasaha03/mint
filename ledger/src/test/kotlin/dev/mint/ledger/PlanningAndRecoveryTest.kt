package dev.mint.ledger

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Independent hand-calculated tests for installment changes/settlement, third-party bill refunds, and trash retention. */
class PlanningAndRecoveryTest {

    @Test
    fun installmentTermChangeEarlySettlementAndCancellationPreserveHistoryAndSeparatePrincipalFromSpending() {
        val today = now().toLocalDate()
        val d = today.minusDays(10).toEpochDay()
        val bank = Account("DBBL", Kind.BANK, 10_000_000L, d - 30)
        val card = Account("Visa", Kind.CARD, 0L, d - 30)
        var b = Book.initial().save(bank).save(card)
        val shopping = b.categories.first { it.name == "Shopping" }.id
        val feesCat = b.categories.first { it.name == "Bills" }.id

        // AT04 fixture: ৳60,000 purchase on card, ৳12,000 down, 12 monthly installments of ৳4,000
        val purchase = Entry(card.id, Type.EXPENSE, 6_000_000L, d, 600, shopping, note = "Laptop")
        b = b.post(purchase).finance(purchase.id, bank.id, d, months = 12, down = 1_200_000L)
        val plan0 = b.installments.single()
        assertEquals(4_800_000L, b.progress(plan0).remaining)
        assertEquals(12, b.progress(plan0).upcoming.size)

        // Pay 1 installment of ৳4,000 -> remaining ৳44,000, spending stays ৳60,000 (principal is NOT new spending)
        b = b.payPrincipal(plan0, 400_000L, d + 1)
        val plan1 = b.installments.single()
        assertEquals(4_400_000L, b.progress(plan1).remaining)
        assertEquals(6_000_000L, b.posted.totals().spending)

        // Change remaining term from 12 to 6 months; changing funding source after settled payments is rejected
        assertThrows(IllegalArgumentException::class.java) {
            val otherBank = Account("City", Kind.BANK, 5_000_000L, d - 30)
            b.save(otherBank).changeInstallmentTerms(plan1, newMonths = 6, newSource = otherBank.id)
        }
        b = b.changeInstallmentTerms(plan1, newMonths = 6)
        val plan2 = b.installments.single()
        assertEquals(6, plan2.months)
        assertEquals(4_400_000L, b.progress(plan2).remaining)

        // Early settlement of remaining ৳44,000 + distinct ৳500 accrued interest + ৳200 settlement fee
        val settled = b.settleInstallment(plan2, d + 2, accruedInterest = 50_000L, settlementFee = 20_000L, chargeCategory = feesCat)
        val settledPlan = settled.installments.single()
        assertEquals(0L, settled.progress(settledPlan).remaining)
        assertTrue(settled.progress(settledPlan).upcoming.isEmpty())
        // Spending = original ৳60,000 + ৳500 interest + ৳200 fee = ৳60,700 (principal repayments NOT counted as spending!)
        assertEquals(6_070_000L, settled.posted.totals().spending)
        // Card balance = -60,000 + 12,000 + 4,000 + 44,000 = 0
        assertEquals(0L, settled.balances().getValue(card.id))
        // Bank balance = 100,000 - 12,000 - 4,000 - 44,000 - 500 - 200 = 39,300
        assertEquals(3_930_000L, settled.balances().getValue(bank.id))

        // Cancelling an active plan stops upcoming dues while preserving settled payments
        val cancelled = b.cancelInstallment(plan2)
        val cPlan = cancelled.installments.single()
        assertTrue(cPlan.cancelled)
        assertTrue(cancelled.progress(cPlan).upcoming.isEmpty())
        assertEquals(400_000L, cancelled.progress(cPlan).paid)
        assertEquals(4_400_000L, cancelled.progress(cPlan).remaining)
        assertThrows(IllegalArgumentException::class.java) { cancelled.payPrincipal(cPlan, 100_000L, d + 2) }
    }

    @Test
    fun thirdPartySharedBillRefundReconcilesOwnerCashReceivableSpendingAndPeerObligations() {
        val today = now().toLocalDate()
        val d = today.minusDays(2).toEpochDay()
        val cash = Account("Cash", Kind.CASH, 500_000L, d - 10)
        var b = Book.initial().save(cash)
        val food = b.categories.first { it.name == "Food" }.id

        // AT07 base: ৳2,000 dinner split equally among Me, Alice, Bob, Carol (Me paid all ৳2,000)
        val parts = listOf(
            PersonShare(SELF, 200_000L),
            PersonShare("Alice", 0L),
            PersonShare("Bob", 0L),
            PersonShare("Carol", 0L)
        )
        b = b.shareBill("Group Dinner", "Friends", 200_000L, parts, Division.EQUAL, cash.id, food, d)
        assertEquals(50_000L, b.posted.totals().spending) // Me's share = ৳500
        assertEquals(300_000L, b.balances().getValue(cash.id)) // Cash 5000 - 2000 = 3000
        assertEquals(450_000L, b.worth()) // 5000 - 500 spending = 4500 net worth

        // Alice settles her original ৳500 debt first (refund after settlement!)
        val origAliceLoan = b.loans.single { it.person == "Alice" }
        b = b.settle(origAliceLoan, 50_000L, cash.id, d + 1)
        assertEquals(350_000L, b.balances().getValue(cash.id)) // Cash 3500
        assertEquals(450_000L, b.worth())

        // Now Alice (third-party participant!) receives a ৳400 merchant refund (৳100 per person)
        val bill = b.bills.single()
        b = b.refundBill(bill, 40_000L, d + 2, recipient = "Alice")
        // Hand-calculated verification:
        // 1. Me's Cash MUST stay ৳3,500 (Alice received the refund cash, not Me!)
        assertEquals(350_000L, b.balances().getValue(cash.id))
        // 2. Me's net spending drops from ৳500 to ৳400
        assertEquals(40_000L, b.posted.totals().spending)
        // 3. Me's net worth rises by ৳100 from ৳4,500 to ৳4,600 (via new ৳100 receivable from Alice!)
        assertEquals(460_000L, b.worth())
        val updatedBill = b.bills.single()
        // 4. Alice now owes Me ৳100 (loan-backed), Bob ৳100 (peer), and Carol ৳100 (peer)
        val aliceToMe = updatedBill.debts.single { it.from == "Alice" && it.to == SELF && it.amount == 10_000L }
        assertNotNull(aliceToMe.loan)
        assertEquals(10_000L, aliceToMe.remaining(b))
        val aliceToBob = updatedBill.debts.single { it.from == "Alice" && it.to == "Bob" }
        val aliceToCarol = updatedBill.debts.single { it.from == "Alice" && it.to == "Carol" }
        assertEquals(10_000L, aliceToBob.remaining(b))
        assertEquals(10_000L, aliceToCarol.remaining(b))
        assertTrue(b.settlementSummary(updatedBill).contains("Refund received by Alice"))

        // When Alice repays Me ৳100, Cash rises to ৳3,600 and Net Worth stays ৳4,600
        val aliceRefundLoan = b.loans.single { it.id == aliceToMe.loan }
        b = b.settle(aliceRefundLoan, 10_000L, cash.id, d + 2)
        assertEquals(360_000L, b.balances().getValue(cash.id))
        assertEquals(460_000L, b.worth())
        assertEquals(40_000L, b.posted.totals().spending)
    }

    @Test
    fun configurableTrashRetentionPurgesOnlyExpiredUnreferencedEntries() {
        val today = LocalDate.of(2026, 12, 31)
        val zone = ZoneId.of("Asia/Dhaka")
        val oldMs = today.minusDays(45).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val recentMs = today.minusDays(5).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val d = today.minusDays(50).toEpochDay()

        val cash = Account("Cash", Kind.CASH, 100_000L, d - 10)
        var b = Book.initial().save(cash).copy(display = DisplayOptions(trashRetentionDays = 30))
        val food = b.categories.first { it.name == "Food" }.id

        val oldEntry = Entry(cash.id, Type.EXPENSE, 5_000L, d, 600, food, note = "Old trashed")
        val recentEntry = Entry(cash.id, Type.EXPENSE, 3_000L, d + 1, 600, food, note = "Recent trashed")
        val activeEntry = Entry(cash.id, Type.EXPENSE, 2_000L, d + 2, 600, food, note = "Active")
        b = b.post(oldEntry).post(recentEntry).post(activeEntry)
        b = b.post(oldEntry.next().copy(status = Status.TRASH, recorded = oldMs))
        b = b.post(recentEntry.next().copy(status = Status.TRASH, recorded = recentMs))

        // With 30-day retention: only oldEntry is expired
        assertEquals(listOf(oldEntry.id), b.expiredTrash(today).map { it.id })
        val purged = b.purgeExpiredTrash(today)
        assertTrue(purged.history.none { it.id == oldEntry.id })
        assertTrue(purged.current.any { it.id == recentEntry.id && it.status == Status.TRASH })
        assertTrue(purged.posted.any { it.id == activeEntry.id })
        assertEquals(98_000L, purged.balances().getValue(cash.id))

        // With retention == 0 (keep forever): nothing is expired or purged
        val neverExpire = b.copy(display = DisplayOptions(trashRetentionDays = 0))
        assertTrue(neverExpire.expiredTrash(today).isEmpty())
        assertEquals(neverExpire, neverExpire.purgeExpiredTrash(today))

        // Invalid retention (>365 or <0) rejected cleanly
        assertThrows(IllegalArgumentException::class.java) { DisplayOptions(trashRetentionDays = -1) }
        assertThrows(IllegalArgumentException::class.java) { DisplayOptions(trashRetentionDays = 400) }
    }

    @Test
    fun installmentTermChangeSpreadsRemainingPrincipalOverRequestedTermWithRoundingPartialAndRefunds() {
        val today = now().toLocalDate()
        val purchaseDate = today.minusDays(40)
        val d = purchaseDate.toEpochDay()
        val bank = Account("DBBL", Kind.BANK, 500_000L, d - 30)
        val card = Account("Visa", Kind.CARD, 0L, d - 30)
        var b = Book.initial().save(bank).save(card)
        val shopping = b.categories.first { it.name == "Shopping" }.id

        // Exact review reproduction: ৳1,200 plan over 12 months, pay ৳200, then reschedule over 10 periods
        val purchase = Entry(card.id, Type.EXPENSE, 120_000L, d, 600, shopping, note = "Headphones")
        b = b.post(purchase).finance(purchase.id, bank.id, d, months = 12, down = 0L)
        val plan0 = b.installments.single()
        val payDay = purchaseDate.plusDays(10).toEpochDay()
        b = b.payPrincipal(plan0, 20_000L, payDay)

        val newFirst = today.plusDays(5)
        b = b.changeInstallmentTerms(b.installments.single(), newMonths = 10, newFirst = newFirst.toEpochDay())
        val revised = b.installments.single()
        val prog = b.progress(revised)

        // Past payment and date are preserved; remaining ৳1,000 is spread evenly across 10 periods of ৳100
        assertEquals(120_000L, prog.financed)
        assertEquals(20_000L, prog.paid)
        assertEquals(100_000L, prog.remaining)
        assertEquals(1, revised.payments.size)
        assertEquals(payDay, b.posted.single { it.id == revised.payments.single() }.day)
        assertEquals(10, prog.upcoming.size)
        assertEquals(List(10) { 10_000L }, prog.upcoming.map { it.amount })
        assertEquals(newFirst, prog.upcoming.first().date)
        assertEquals(newFirst.plusMonths(9), prog.upcoming.last().date)
        assertEquals(120_000L, b.posted.totals().spending) // principal payment is NOT new spending

        // Rounding case: reschedule remaining ৳1,000 over 3 periods -> ৳333.33, ৳333.33, ৳333.34
        val rounded = b.changeInstallmentTerms(revised, newMonths = 3, newFirst = newFirst.toEpochDay())
        val roundProg = rounded.progress(rounded.installments.single())
        assertEquals(listOf(33_333L, 33_333L, 33_334L), roundProg.upcoming.map { it.amount })
        assertEquals(100_000L, roundProg.upcoming.sumOf { it.amount })

        // Partial payment after reschedule: pay ৳150 against 10 x ৳100 -> covers period 1 (৳100) + ৳50 of period 2
        val afterPartial = b.payPrincipal(revised, 15_000L, today.toEpochDay())
        val partProg = afterPartial.progress(afterPartial.installments.single())
        assertEquals(35_000L, partProg.paid)
        assertEquals(85_000L, partProg.remaining)
        assertEquals(9, partProg.upcoming.size)
        assertEquals(listOf(5_000L) + List(8) { 10_000L }, partProg.upcoming.map { it.amount })
        assertEquals(120_000L, afterPartial.posted.totals().spending)

        // Refund after reschedule: ৳250 refund shortens schedule from the end (remaining ৳850 - ৳250 = ৳600)
        val refund = Entry(card.id, Type.REFUND, 25_000L, today.toEpochDay(), 610, shopping, purchase = purchase.id)
        val afterRefund = afterPartial.post(refund)
        val refProg = afterRefund.progress(afterRefund.installments.single())
        assertEquals(25_000L, refProg.refunded)
        assertEquals(60_000L, refProg.remaining)
        assertEquals(60_000L, refProg.upcoming.sumOf { it.amount })
        assertEquals(listOf(5_000L, 10_000L, 10_000L, 10_000L, 10_000L, 10_000L, 5_000L), refProg.upcoming.map { it.amount })
        assertEquals(95_000L, afterRefund.posted.totals().spending) // ৳1,200 - ৳250 refund
    }

    @Test
    fun removingRefundAfterReschedulingKeepsAllRemainingPrincipalInSchedule() {
        val day = now().toLocalDate().minusDays(3).toEpochDay()
        val bank = Account("Bank", Kind.BANK, 500_000L, day - 1)
        val card = Account("Card", Kind.CARD, 0L, day - 1)
        var b = Book.initial().save(bank).save(card)
        val category = b.categories.first { it.name == "Shopping" }.id
        val purchase = Entry(card.id, Type.EXPENSE, 120_000L, day, 600, category)
        b = b.post(purchase).finance(purchase.id, bank.id, day, 12)
        val refund = Entry(card.id, Type.REFUND, 20_000L, day + 1, 600, category, purchase = purchase.id)
        b = b.post(refund)
        b = b.changeInstallmentTerms(b.installments.single(), 10)
        b = b.bulk(setOf(refund.id), trash = true)
        val progress = b.progress(b.installments.single())
        assertEquals(120_000L, progress.remaining)
        assertEquals(progress.remaining, progress.upcoming.sumOf { it.amount })
    }
}
