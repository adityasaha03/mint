package dev.mint.ledger.invariants

import dev.mint.ledger.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

/**
 * Deterministic seeded state-machine generator exercising valid and invalid ledger operations.
 * Keeps default CI execution fast (120 steps x 5 seeds); supports opt-in extended runs via
 * -Dmint.invariants.steps=<N> -Dmint.invariants.seeds=<M>.
 */
class SeededSequenceInvariantTest {

    private val startDay = LocalDate.of(2026, 1, 1).toEpochDay()

    private fun initialBook(): Book {
        return Book.initial()
            .save(Account("Cash", Kind.CASH, 500_000, startDay - 30, id = "syn-acc-cash"))
            .save(Account("Wallet", Kind.WALLET, 800_000, startDay - 30, id = "syn-acc-wallet"))
            .save(Account("Bank", Kind.BANK, 5_000_000, startDay - 30, id = "syn-acc-bank"))
            .save(Account("Card", Kind.CARD, -200_000, startDay - 30, id = "syn-acc-card"))
            .saveGoal(Goal("Reserve", 1_000_000, "syn-acc-bank", id = "syn-goal-res"))
    }

    @Test
    fun seededOperationSequencesPreserveAccountingAndVaultInvariants() {
        val stepsPerSeed = Integer.getInteger("mint.invariants.steps", 120)
        val seedCount = Integer.getInteger("mint.invariants.seeds", 5)
        val baseSeed = java.lang.Long.getLong("mint.invariants.seed", 20261231L)

        for (s in 0 until seedCount) {
            runSeed(baseSeed + s * 7919L, stepsPerSeed)
        }
    }

    private fun runSeed(seed: Long, steps: Int) {
        val rng = Random(seed)
        var book = initialBook()
        val accountIds = listOf("syn-acc-cash", "syn-acc-wallet", "syn-acc-bank", "syn-acc-card")
        val expenseCats = book.categories.filter { it.type == Type.EXPENSE }.map { it.id }
        val incomeCats = book.categories.filter { it.type == Type.INCOME }.map { it.id }
        val backupPassword = "seed-$seed-password".toCharArray()

        IndependentOracle.assertAllInvariants(book, "seed=$seed step=0")

        var acceptedCount = 0
        var rejectedCount = 0

        for (step in 1..steps) {
            val ctx = "seed=$seed step=$step"
            val day = startDay + rng.nextInt(0, 90)
            val minute = rng.nextInt(0, 1440)
            val opId = "op-$seed-$step"
            val action = rng.nextInt(0, 11)

            val previous = book
            val mutated = when (action) {
                0 -> { // Expense (sometimes split)
                    val acc = accountIds[rng.nextInt(accountIds.size)]
                    val cat1 = expenseCats[rng.nextInt(expenseCats.size)]
                    val cat2 = expenseCats[(expenseCats.indexOf(cat1) + 1) % expenseCats.size]
                    val amt = rng.nextLong(100, 45_000)
                    val split = if (rng.nextBoolean() && amt >= 200) {
                        val part1 = amt / 2
                        mapOf(cat1 to part1, cat2 to (amt - part1))
                    } else emptyMap()
                    val entry = Entry(acc, Type.EXPENSE, amt, day, minute, category = cat1, split = split, operation = opId)
                    runCatching { book.post(entry, allowNegative = acc == "syn-acc-card") }
                }
                1 -> { // Income
                    val acc = accountIds[rng.nextInt(3)] // cash/wallet/bank
                    val cat = incomeCats[rng.nextInt(incomeCats.size)]
                    val amt = rng.nextLong(500, 90_000)
                    val entry = Entry(acc, Type.INCOME, amt, day, minute, category = cat, operation = opId)
                    runCatching { book.post(entry) }
                }
                2 -> { // Transfer with added or deducted fee
                    val from = accountIds[rng.nextInt(3)]
                    val to = accountIds.filter { it != from }[rng.nextInt(accountIds.size - 1)]
                    val amt = rng.nextLong(1_000, 30_000)
                    val fee = rng.nextLong(0, 500)
                    val deducted = rng.nextBoolean()
                    val entry = Entry(from, Type.TRANSFER, amt, day, minute, destination = to, fee = fee, deducted = deducted, operation = opId)
                    runCatching { book.post(entry) }
                }
                3 -> { // Partial refund on an existing posted expense
                    val eligible = book.posted.filter { it.type == Type.EXPENSE }
                    if (eligible.isEmpty()) Result.success(book)
                    else {
                        val target = eligible[rng.nextInt(eligible.size)]
                        val alreadyRefunded = book.posted
                            .filter { it.type == Type.REFUND && it.purchase == target.id }
                            .sumOf { it.amount }
                        val remaining = target.amount - alreadyRefunded
                        if (remaining <= 0L) Result.success(book)
                        else {
                            val refAmt = rng.nextLong(1, remaining + 1)
                            val refDay = maxOf(target.day, day)
                            val ref = Entry(target.account, Type.REFUND, refAmt, refDay, minute, category = target.category, purchase = target.id, operation = opId)
                            runCatching { book.post(ref) }
                        }
                    }
                }
                4 -> { // Edit existing unlinked posted expense/income (date/note/amount)
                    val editable = book.posted.filter { e ->
                        (e.type == Type.EXPENSE || e.type == Type.INCOME) &&
                            e.split.isEmpty() &&
                            book.current.none { it.purchase == e.id && it.status != Status.TRASH }
                    }
                    if (editable.isEmpty()) Result.success(book)
                    else {
                        val target = editable[rng.nextInt(editable.size)]
                        val revised = target.next().copy(
                            day = day,
                            amount = rng.nextLong(100, 25_000),
                            note = "edited-$step",
                            operation = opId
                        )
                        runCatching { book.post(revised, allowNegative = true) }
                    }
                }
                5 -> { // Trash & restore cycle
                    val candidates = book.posted.filter { e ->
                        e.type == Type.EXPENSE &&
                            book.current.none { it.purchase == e.id && it.status != Status.TRASH }
                    }
                    if (candidates.isEmpty()) Result.success(book)
                    else {
                        val target = candidates[rng.nextInt(candidates.size)]
                        runCatching {
                            val trashed = book.post(target.next().copy(status = Status.TRASH, operation = "$opId-trash"))
                            if (rng.nextBoolean()) {
                                val latest = trashed.current.first { it.id == target.id }
                                trashed.post(latest.next().copy(status = Status.POSTED, operation = "$opId-restore"), allowNegative = true)
                            } else trashed
                        }
                    }
                }
                6 -> { // Reconciliation adjustment
                    val acc = accountIds[rng.nextInt(3)]
                    val currentBal = book.balances(day).getValue(acc)
                    val delta = rng.nextLong(-5_000, 5_001)
                    runCatching { book.reconcile(acc, day, currentBal + delta, "audit-$step", confirmed = true) }
                }
                7 -> { // Goal earmark or release
                    val g = book.goals.single()
                    val delta = if (rng.nextBoolean()) rng.nextLong(1_000, 25_000) else -rng.nextLong(1_000, 25_000)
                    runCatching { book.goalMove(g.id, delta, day) }
                }
                8 -> { // Deliberately invalid: zero amount or same-account transfer -> MUST reject
                    val invalid = if (rng.nextBoolean()) {
                        Entry("syn-acc-cash", Type.EXPENSE, 0, day, minute, category = expenseCats.first(), operation = opId)
                    } else {
                        Entry("syn-acc-cash", Type.TRANSFER, 500, day, minute, destination = "syn-acc-cash", operation = opId)
                    }
                    val res = runCatching { book.post(invalid) }
                    assertTrue("[$ctx] Expected invalid entry to fail", res.isFailure)
                    res
                }
                9 -> { // Deliberately invalid: over-refund or stale revision -> MUST reject
                    val target = book.posted.firstOrNull { it.type == Type.EXPENSE }
                    if (target == null) Result.success(book)
                    else {
                        val bad = if (rng.nextBoolean()) {
                            Entry(target.account, Type.REFUND, target.amount + 1, target.day, minute, category = target.category, purchase = target.id, operation = opId)
                        } else {
                            target.copy(version = target.version, amount = target.amount + 100, operation = opId)
                        }
                        val res = runCatching { book.post(bad) }
                        assertTrue("[$ctx] Expected over-refund or stale revision to fail", res.isFailure)
                        res
                    }
                }
                else -> { // Deliberately invalid: pre-opening date -> MUST reject
                    val tooEarly = Entry("syn-acc-cash", Type.EXPENSE, 500, startDay - 40, minute, category = expenseCats.first(), operation = opId)
                    val res = runCatching { book.post(tooEarly) }
                    assertTrue("[$ctx] Expected pre-opening entry to fail", res.isFailure)
                    res
                }
            }

            if (mutated.isSuccess) {
                book = mutated.getOrThrow()
                acceptedCount++
            } else {
                // Rejected operations must preserve the previous book unchanged
                assertSame("[$ctx] Failed operation mutated reference", previous, book)
                rejectedCount++
            }

            IndependentOracle.assertAllInvariants(book, ctx)

            // Periodic encrypted backup round-trip checkpoint
            if (step % 30 == 0 || step == steps) {
                val encrypted = Vault.export(book, backupPassword)
                val restored = Vault.inspect(encrypted, backupPassword)
                assertEquals("[$ctx] Vault backup round-trip mismatch", book, restored)
                IndependentOracle.assertAllInvariants(restored, "$ctx vault-restored")
            }
        }

        assertTrue("seed=$seed expected valid operations to execute", acceptedCount > 0)
        assertTrue("seed=$seed expected invalid operations to be rejected", rejectedCount > 0)
    }
}
