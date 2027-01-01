package dev.mint.ledger.invariants

import dev.mint.ledger.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ScheduleBudgetGoalInvariantTest {

    @Test
    fun jan31AndLeapDayRecurrencePauseAndIdempotence() {
        val jan31 = LocalDate.of(2024, 1, 31)
        val bank = Account("Bank", Kind.BANK, 2_000_000, jan31.minusMonths(2).toEpochDay(), id = "syn-sched-bank")
        val base = Book.initial().save(bank)
        val bills = base.categories.first { it.name == "Bills" }.id
        val seed = Entry(bank.id, Type.EXPENSE, 15_000, jan31.minusDays(15).toEpochDay(), 540, category = bills)
        val scheduled = base.post(seed).schedule(
            seed.id,
            "Anchored monthly",
            jan31,
            Cadence.MONTHLY,
            1,
            Posting.AUTOMATIC
        )
        val rule = scheduled.rules.single()
        // 2024 is a leap year: Jan 31 -> Feb 29 -> Mar 31 -> Apr 30; 2025 Feb -> Feb 28
        assertEquals(LocalDate.of(2024, 1, 31), rule.next(0))
        assertEquals(LocalDate.of(2024, 2, 29), rule.next(1))
        assertEquals(LocalDate.of(2024, 3, 31), rule.next(2))
        assertEquals(LocalDate.of(2024, 4, 30), rule.next(3))
        assertEquals(LocalDate.of(2025, 2, 28), rule.next(13))

        // Catch up through April, pause in Feb, resume before April
        val afterJan = scheduled.catchUp(jan31.atTime(12, 0))
        val paused = afterJan.ruleState(rule.id, "pause", LocalDate.of(2024, 2, 10).atTime(9, 0))
        val resumed = paused.ruleState(rule.id, "resume", LocalDate.of(2024, 3, 20).atTime(9, 0))
        val afterApr = resumed.catchUp(LocalDate.of(2024, 4, 30).atTime(18, 0))
        IndependentOracle.assertAllInvariants(afterApr, "recurrence-leap-pause-resume")

        // Unique occurrence keys & strict idempotence on repeated catchUp
        assertEquals(afterApr.dues.size, afterApr.dues.map { it.key }.toSet().size)
        assertEquals(afterApr, afterApr.catchUp(LocalDate.of(2024, 4, 30).atTime(18, 0)))

        // Encrypted backup round-trip + repeated catchUp must never duplicate occurrences
        val pwd = "invariant-backup-pass".toCharArray()
        val restored = Vault.inspect(Vault.export(afterApr, pwd), pwd)
        assertEquals(afterApr, restored.catchUp(LocalDate.of(2024, 4, 30).atTime(18, 0)))
    }

    @Test
    fun cappedBudgetRolloverAndBackdatedCorrectionPropagation() {
        val apr1 = LocalDate.of(2026, 4, 1).toEpochDay()
        val wallet = Account("Wallet", Kind.WALLET, 5_000_000, apr1 - 60, id = "syn-bud-wallet")
        val start = Book.initial().save(wallet)
        val food = start.categories.first { it.name == "Food" }.id
        val capped = Budget(category = food, start = apr1, allocation = 500_000, rollover = true, cap = 10)
        val b0 = start.saveBudget(capped)

        // Spend 350,000 in April -> 150,000 unused; 10% cap on May's 500,000 limits carry to 50,000 -> May limit = 550,000
        val aprSpend = Entry(wallet.id, Type.EXPENSE, 350_000, apr1 + 5, 600, category = food)
        val b1 = b0.post(aprSpend)
        assertEquals(550_000L, b1.budgetPeriod(capped, apr1 + 30)!!.limit)

        // Backdate an extra 120,000 expense into April -> only 30,000 unused (< 50,000 cap) -> May limit drops to 530,000
        val backdated = Entry(wallet.id, Type.EXPENSE, 120_000, apr1 + 2, 600, category = food)
        val b2 = b1.post(backdated)
        IndependentOracle.assertAllInvariants(b2, "budget-backdated-expense")
        assertEquals(530_000L, b2.budgetPeriod(capped, apr1 + 30)!!.limit)
    }

    @Test
    fun goalReservationsPreserveNetWorthAndBlockOverSpend() {
        val d = LocalDate.of(2026, 5, 1).toEpochDay()
        val bank = Account("Bank", Kind.BANK, 1_000_000, d - 10, id = "syn-goal-bank")
        val savings = Account("Savings", Kind.SAVINGS, 200_000, d - 10, id = "syn-goal-sav")
        val goal = Goal("Emergency", 800_000, savings.id, id = "syn-goal-1")
        val start = Book.initial().save(bank).save(savings).saveGoal(goal)

        // Transfer & reserve 300,000 from Bank into Savings: net worth & spending unchanged
        val funded = start.goalMove(goal.id, 300_000, d, source = bank.id)
        IndependentOracle.assertAllInvariants(funded, "goal-transfer-and-reserve")
        assertEquals(start.worth(), funded.worth())
        assertEquals(0L, funded.posted.totals().spending)
        assertEquals(300_000L, funded.reserved(savings.id))
        assertEquals(200_000L, funded.available(savings.id))

        // Spending into reserved savings is rejected unless explicitly overridden
        val food = funded.categories.first { it.name == "Food" }.id
        val spendReserved = Entry(savings.id, Type.EXPENSE, 250_000, d + 1, 600, category = food)
        assertThrows(IllegalArgumentException::class.java) { funded.post(spendReserved, allowNegative = false) }
        IndependentOracle.assertAllInvariants(funded, "after-rejected-reserved-spend")

        // Cancelling releases reservation without creating income
        val cancelled = funded.goalState(goal.id, "cancel")
        IndependentOracle.assertAllInvariants(cancelled, "goal-cancelled")
        assertEquals(0L, cancelled.reserved(savings.id))
        assertEquals(500_000L, cancelled.available(savings.id))
        assertEquals(0L, cancelled.posted.totals().income)
    }
}
