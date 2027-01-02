package dev.mint.mobile

import androidx.compose.runtime.*
import dev.mint.ledger.*

@Composable fun BudgetSheet(vm: MintModel, b: Book, close: () -> Unit) {
    val today = now().toLocalDate()
    var selected by remember { mutableLongStateOf(today.toEpochDay()) }
    var edit by remember { mutableStateOf("") }
    Sheet(close) {
        Heading("Budgets")
        if (edit.isNotEmpty()) {
            BudgetForm(vm, b, b.budgets.find { it.id == edit }, selected) { edit = "" }
            MintGhostButton("Back", { edit = "" }, full)
        } else {
            Small("Select a date to see its financial period. Future carry is provisional.")
            DateButton(selected) { selected = it }
            MintButton("New budget", { edit = "new" }, full)
            b.budgets.forEach { p ->
                key(p.id, selected, b.sequence) {
                    val period = remember { b.budgetPeriod(p, selected) }
                    MintDivider()
                    PairRow(p.category?.let { b.label(it) } ?: "Overall", "Edit") { edit = p.id }
                    if (period == null) Small("Starts " + p.start.date().pretty()) else {
                        Small(period.start.date().pretty() + " – " + (period.end - 1).date().pretty())
                        val ratio = if (period.limit > 0) (period.spent.toFloat() / period.limit).coerceIn(0f, 1f) else 0f
                        MintProgressBar(progress = ratio, color = if (period.warning) mint.error else mint.primary)
                        PairRow("Spent", money(period.spent) + " / " + money(period.limit))
                        if (period.warning) Small("Threshold reached · " + (period.utilization?.plus("%") ?: "zero allocation"))
                        PairRow("Carried", money(period.carry))
                        PairRow("Remaining", money(period.remaining))
                        PairRow("Daily allowance", money(period.daily))
                        Small(period.daysLeft.toString() + " days left · " + money(period.pace) + " average per day")
                        var open by remember { mutableStateOf(false) }
                        MintGhostButton(if (open) "Hide override" else "Change this period", { open = !open })
                        if (open) {
                            var amount by remember { mutableStateOf(decimal(period.base)) }
                            Field("Period allocation (blank resets)", amount) { amount = it }
                            val change = runCatching {
                                b.overrideBudget(p.id, selected, if (amount.isBlank()) null else calculate(amount))
                            }.getOrNull()
                            if (change != null) {
                                val revised = change.budgets.single { it.id == p.id }
                                val updated = change.budgetPeriod(revised, selected)!!
                                val next = change.budgetPeriod(revised, period.end)!!
                                Small("New limit " + money(updated.limit) + " · next period " + money(next.limit))
                                MintButton("Confirm override", { vm.change({ require(it.sequence == b.sequence); change }) }, full)
                            }
                        }
                    }
                }
            }
            b.categories.filter { it.parent == null }.forEach { c ->
                b.childTotals(c.id, selected)?.let { (limit, spent) -> PairRow(c.name + " · children", money(spent) + " / " + money(limit)) }
            }
        }
        if (vm.error.isNotBlank()) Small(vm.error)
    }
}

@Composable private fun BudgetForm(vm: MintModel, b: Book, old: Budget?, selected: Long, done: () -> Unit) {
    val groups = b.categories.filter { !it.archived && it.type == Type.EXPENSE }
    var category by remember { mutableStateOf(old?.category) }
    var start by remember { mutableLongStateOf(old?.start ?: selected.date().withDayOfMonth(1).toEpochDay()) }
    var amount by remember { mutableStateOf(old?.let { decimal(it.allocation) } ?: "") }
    var interval by remember { mutableStateOf((old?.days ?: 0).toString()) }
    var carry by remember { mutableStateOf(old?.rollover ?: false) }
    var cap by remember { mutableStateOf(old?.cap?.toString() ?: "") }
    var warn by remember { mutableStateOf((old?.warn ?: 80).toString()) }
    var remove by remember { mutableStateOf(false) }
    val id = remember { old?.id ?: id() }
    val rev = remember { b.sequence }
    if (old == null) Pills(listOf("Overall") + groups.map { b.label(it.id) }, groups.indexOfFirst { it.id == category } + 1) {
        category = groups.getOrNull(it - 1)?.id
    }
    Field("Base allocation in taka", amount) { amount = it }
    Small("First day of the first period")
    DateButton(start) { start = it }
    Field("Days (0 monthly, 7 weekly)", interval) { interval = it }
    Field("Warn at percentage", warn) { warn = it }
    Check("Carry unused balance", carry) { carry = it }
    if (carry) Field("Cap % of next allocation (optional)", cap) { cap = it }
    val plan = runCatching {
        Budget(
            category, start, calculate(amount), interval.toInt(), carry,
            if (carry && cap.isNotBlank()) cap.toInt() else null, warn.toInt(), old?.overrides ?: emptyMap(), id
        )
    }.getOrNull()
    if (plan != null) {
        val preview = b.budgetPeriod(plan, maxOf(selected, start))!!
        Small("Projected limit " + money(preview.limit) + " · spent " + money(preview.spent))
        Small("Changes recalculate all periods from the first day.")
        MintButton("Save budget", { vm.change({ require(it.sequence == rev); it.saveBudget(plan) }, done) }, full, enabled = !vm.busy)
    } else Small("Check amount, dates and percentages. Reset conflicting period overrides before changing the calendar.")
    if (old != null) {
        MintOutlineButton(
            if (remove) "Confirm removal including overrides" else "Remove budget",
            { if (remove) vm.change({ require(it.sequence == rev); it.copy(budgets = it.budgets - old) }, done) else remove = true },
            full,
            danger = true
        )
    }
}
