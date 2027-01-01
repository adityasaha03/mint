package dev.mint.ledger.invariants

import dev.mint.ledger.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class AccountingConservationInvariantTest {

    private val baseDay = LocalDate.of(2026, 6, 1).toEpochDay()

    private fun fixtureBook(): Book {
        val cash = Account("Cash", Kind.CASH, 200_000, baseDay - 90, id = "syn-cash")
        val bkash = Account("bKash", Kind.WALLET, 450_000, baseDay - 90, id = "syn-bkash")
        val dbbl = Account("DBBL", Kind.BANK, 3_000_000, baseDay - 90, id = "syn-dbbl")
        val card = Account("Visa", Kind.CARD, -800_000, baseDay - 90, id = "syn-card")
        return Book.initial().save(cash).save(bkash).save(dbbl).save(card)
    }

    @Test
    fun transferConservationAddedAndDeductedFees() {
        val start = fixtureBook()
        val addedFee = Entry("syn-dbbl", Type.TRANSFER, 500_000, baseDay, 540, destination = "syn-bkash", fee = 1_000, deducted = false)
        val afterAdded = start.post(addedFee)
        IndependentOracle.assertAllInvariants(afterAdded, "transfer-added-fee")
        assertEquals(2_499_000L, afterAdded.balances()["syn-dbbl"])
        assertEquals(950_000L, afterAdded.balances()["syn-bkash"])
        assertEquals(start.worth() - 1_000L, afterAdded.worth())

        val deductedFee = Entry("syn-dbbl", Type.TRANSFER, 200_000, baseDay, 600, destination = "syn-cash", fee = 500, deducted = true)
        val afterDeducted = afterAdded.post(deductedFee)
        IndependentOracle.assertAllInvariants(afterDeducted, "transfer-deducted-fee")
        assertEquals(2_299_000L, afterDeducted.balances()["syn-dbbl"])
        assertEquals(399_500L, afterDeducted.balances()["syn-cash"])
        assertEquals(afterAdded.worth() - 500L, afterDeducted.worth())

        // Exact replay is idempotent; altered payload with same op ID is rejected without mutating book
        assertEquals(afterDeducted, afterDeducted.post(deductedFee))
        assertThrows(IllegalArgumentException::class.java) {
            afterDeducted.post(deductedFee.copy(amount = 200_100))
        }
    }

    @Test
    fun splitsPartialRefundsAndCapRejection() {
        val start = fixtureBook()
        val food = start.categories.first { it.name == "Food" }.id
        val shopping = start.categories.first { it.name == "Shopping" }.id
        val purchase = Entry(
            account = "syn-card",
            type = Type.EXPENSE,
            amount = 100_000,
            day = baseDay,
            minute = 720,
            category = food,
            split = mapOf(food to 60_000L, shopping to 40_000L)
        )
        val b1 = start.post(purchase)
        val refund1 = Entry("syn-card", Type.REFUND, 35_000, baseDay + 1, 780, category = food, purchase = purchase.id)
        val refund2 = Entry("syn-card", Type.REFUND, 65_000, baseDay + 2, 780, category = food, purchase = purchase.id)
        val b2 = b1.post(refund1).post(refund2)
        IndependentOracle.assertAllInvariants(b2, "full-split-refund")
        assertEquals(0L, b2.posted.totals().spending)
        assertEquals(start.worth(), b2.worth())

        // Over-refund must be rejected and leave b2 intact
        val overRefund = Entry("syn-card", Type.REFUND, 1, baseDay + 3, 780, category = food, purchase = purchase.id)
        assertThrows(IllegalArgumentException::class.java) { b2.post(overRefund) }
        IndependentOracle.assertAllInvariants(b2, "after-rejected-over-refund")
    }

    @Test
    fun largeAmountsAndNegativeBalanceOverrides() {
        val megaBank = Account("Mega", Kind.BANK, 900_000_000_000L, baseDay - 10, id = "syn-mega")
        val start = Book.initial().save(megaBank)
        val cat = start.categories.first { it.type == Type.EXPENSE }.id
        val bigExpense = Entry("syn-mega", Type.EXPENSE, 950_000_000_000L, baseDay, 500, category = cat)

        // Rejected without explicit override
        assertThrows(IllegalArgumentException::class.java) { start.post(bigExpense, allowNegative = false) }
        IndependentOracle.assertAllInvariants(start, "after-rejected-overdraft")

        // Accepted with explicit override
        val allowed = start.post(bigExpense, allowNegative = true)
        IndependentOracle.assertAllInvariants(allowed, "allowed-large-overdraft")
        assertEquals(-50_000_000_000L, allowed.balances()["syn-mega"])
    }

    @Test
    fun foreignCurrencyPreservationAndRateHistory() {
        val cash = Account("Cash", Kind.CASH, 500_000, baseDay - 30, id = "syn-fx-cash")
        val usdAcc = Account("USD Bank", Kind.BANK, 0, baseDay - 30, id = "syn-fx-usd")
        val start = Book.initial()
            .save(cash)
            .save(usdAcc)
            .denominate(usdAcc.id, "USD")
            .copy(
                fx = Currencies(units = mapOf(usdAcc.id to "USD"))
                    .add(Quote("USD", baseDay - 5, "120"), 2)
            )
        val food = start.categories.first { it.name == "Food" }.id
        val fxPurchase = start.foreign(Foreign(cash.id, "USD", "10.00", baseDay, Type.EXPENSE, category = food))
        val booked = start.post(fxPurchase)
        IndependentOracle.assertAllInvariants(booked, "fx-booked")
        assertEquals(120_000L, booked.posted.totals().spending)

        // Refreshing FX quote later must not alter historical booked spending
        val refreshed = booked.copy(fx = booked.fx.add(Quote("USD", baseDay + 5, "135"), 2))
        IndependentOracle.assertAllInvariants(refreshed, "fx-after-rate-refresh")
        assertEquals(120_000L, refreshed.posted.totals().spending)
        assertEquals(1_000L, refreshed.fx.convert(120_000L, baseDay, "USD"))
    }

    @Test
    fun loansMultiPayerBillsRoundingAndWriteOffs() {
        val start = fixtureBook()
        val food = start.categories.first { it.name == "Food" }.id
        val incomeCat = start.categories.first { it.type == Type.INCOME }.id

        // Uneven 3-way split of 100.01 BDT (10,001 poisha) verifies deterministic largest-remainder conservation
        val people = listOf(
            PersonShare(SELF, paid = 6_000, weight = 1),
            PersonShare("Member A", paid = 4_001, weight = 1),
            PersonShare("Member B", paid = 0, weight = 1)
        )
        val split = distribute(10_001, people, Division.EQUAL)
        assertEquals(10_001L, split.shares.sum())
        assertEquals(listOf(3_334L, 3_334L, 3_333L), split.shares)

        val shared = start.shareBill("Dinner", "Study", 10_001, people, Division.EQUAL, "syn-cash", food, baseDay)
        IndependentOracle.assertAllInvariants(shared, "multi-payer-shared-bill")

        // Personal loan + partial settlement with separate interest + write-off
        val lent = shared.lend("Partner", true, 150_000, "syn-dbbl", baseDay, baseDay + 30)
        val loan = lent.loans.last()
        val settled = lent.settle(loan, 50_000, "syn-cash", baseDay + 5, interest = 2_500, category = incomeCat)
        IndependentOracle.assertAllInvariants(settled, "loan-partial-settlement-with-interest")

        val writtenOff = settled.settle(
            settled.loans.last(),
            100_000,
            "syn-cash",
            baseDay + 10,
            category = food,
            writeOff = true
        )
        IndependentOracle.assertAllInvariants(writtenOff, "loan-write-off")
        assertEquals(0L, writtenOff.loans.last().remaining)
    }
}
