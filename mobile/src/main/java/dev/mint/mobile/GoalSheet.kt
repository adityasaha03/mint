package dev.mint.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.mint.ledger.*

@Composable fun GoalSheet(vm: MintModel, b: Book, close: () -> Unit) {
    val accounts = b.accounts.filter { !it.kind.liability && !it.archived && b.fx.unit(it.id) == "BDT" }
    var selected by remember { mutableStateOf("") }
    val old = b.goals.find { it.id == selected }
    val today = now().toLocalDate()
    Sheet(close) {
        Heading("Savings goals")
        Small("Reserved funds stay in your account. Releasing a reservation creates no income.")
        if (accounts.isEmpty()) Small("Create a payment account first.")
        if (selected.isNotEmpty() && accounts.isNotEmpty()) {
            val rev = remember { b.sequence }
            var name by remember { mutableStateOf(old?.name ?: "") }
            var target by remember { mutableStateOf(old?.let { decimal(it.target) } ?: "") }
            var account by remember { mutableStateOf(old?.account ?: accounts.first().id) }
            var dated by remember { mutableStateOf(old?.deadline != null) }
            var deadline by remember { mutableLongStateOf(old?.deadline ?: today.plusYears(1).toEpochDay()) }
            var monthly by remember { mutableStateOf(old?.let { decimal(it.monthly) } ?: "0") }
            var funding by remember { mutableStateOf(old?.funding) }
            var next by remember { mutableLongStateOf(old?.next ?: today.plusMonths(1).toEpochDay()) }
            Field("Goal name", name) { name = it }
            Field("Target in taka", target) { target = it }
            Pills(accounts.map { it.name }, accounts.indexOfFirst { it.id == account }) { account = accounts[it].id; if (funding == account) funding = null }
            Small("Free now " + money(b.available(account)) + ". Changing the account moves the reservation only.")
            Check("Set deadline", dated) { dated = it }
            if (dated) DateButton(deadline) { deadline = it }
            Field("Automatic monthly reservation (0 disables)", monthly) { monthly = it }
            if (monthly != "0") {
                Small("First or next automatic reservation, including missed dates")
                val sources = accounts.filter { it.id != account }
                Pills(listOf("Reserve only") + sources.map { "From " + it.name }, 1 + sources.indexOfFirst { it.id == funding }) {
                    funding = sources.getOrNull(it - 1)?.id
                }
                if (funding != null) Small("Saving authorizes monthly transfers in Mint, including missed dates. No bank payment is sent.")
                DateButton(next) { next = it }
            }
            MintButton(
                text = "Save goal",
                onClick = {
                    vm.change({
                        require(it.sequence == rev) { "Reopen to review changes" }
                        val amount = calculate(monthly)
                        it.saveGoal(
                            Goal(
                                name.trim(), calculate(target), account, if (dated) deadline else null,
                                paused = old?.paused ?: false, monthly = amount, funding = funding.takeIf { amount > 0 }, next = if (amount > 0) next else null, id = old?.id ?: id()
                            )
                        ).catchUp()
                    }, { selected = "" })
                },
                enabled = !vm.busy,
                modifier = full
            )
            MintGhostButton("Back", { selected = "" }, full)
        } else {
            if (accounts.isNotEmpty()) MintButton("Create goal", { selected = "new" }, full)
            b.goals.forEach { g ->
                key(g.id, b.sequence) {
                    val sources = accounts.filter { it.id != g.account }
                    var expanded by remember { mutableStateOf(false) }
                    var cancel by remember { mutableStateOf(false) }
                    var amount by remember { mutableStateOf("") }
                    var source by remember { mutableStateOf<String?>(null) }
                    MintDivider()
                    PairRow(g.name, if (g.cancelled) "Cancelled" else if (g.paused) "Paused" else if (g.left == 0L) "Reached" else money(g.left) + " left")
                    if (!g.cancelled) {
                        val pct = if (g.target > 0) (g.saved.toFloat() / g.target).coerceIn(0f, 1f) else 0f
                        MintProgressBar(progress = pct, color = mint.savings)
                        Small(b.account(g.account).name + " · " + money(g.saved) + " of " + money(g.target))
                        g.needed(today)?.let { Small("Required monthly " + money(it) + " · due " + requireNotNull(g.deadline).date().pretty()) }
                        g.finish()?.let { Small("Projected finish " + it.pretty()) }
                        if (b.available(g.account) < 0) Small("Reservations exceed available balance.")
                    }
                    MintGhostButton(if (expanded) "Hide details" else "Manage and view history", { expanded = !expanded })
                    if (expanded) {
                        if (!g.cancelled) {
                            Field("Amount", amount) { amount = it }
                            Pills(listOf("Earmark") + sources.map { "From " + it.name }, sources.indexOfFirst { it.id == source } + 1) {
                                source = sources.getOrNull(it - 1)?.id
                            }
                            MintButton(
                                if (source == null) "Reserve funds" else "Transfer and reserve",
                                { vm.change({ it.goalMove(g.id, calculate(amount).also { v -> require(v > 0) }, today.toEpochDay(), source) }) },
                                full,
                                enabled = !vm.busy && !g.paused
                            )
                            Row(full, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MintOutlineButton(
                                    "Release funds",
                                    { vm.change({ it.goalMove(g.id, -calculate(amount).also { v -> require(v > 0) }, today.toEpochDay()) }) },
                                    Modifier.weight(1f),
                                    enabled = !vm.busy && g.saved > 0 && source == null
                                )
                                MintOutlineButton("Edit", { selected = g.id }, Modifier.weight(1f))
                            }
                            Row(full, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MintOutlineButton(if (g.paused) "Resume" else "Pause", { vm.change({ it.goalState(g.id, if (g.paused) "resume" else "pause") }) }, Modifier.weight(1f))
                                MintOutlineButton(
                                    if (cancel) "Confirm release" else "Cancel goal",
                                    { if (cancel) vm.change({ it.goalState(g.id, "cancel") }) else cancel = true },
                                    Modifier.weight(1f),
                                    danger = true
                                )
                            }
                        }
                        g.moves.asReversed().forEach { m -> Small(m.day.date().pretty() + " · " + m.note + " · " + b.account(m.account).name + " · " + money(m.delta)) }
                    }
                }
            }
        }
        if (vm.error.isNotBlank()) Small(vm.error)
    }
}
