package dev.mint.mobile

import androidx.compose.runtime.*
import dev.mint.ledger.*

@Composable fun Installments(vm: MintModel, b: Book, close: () -> Unit) {
    val today = now().toLocalDate().toEpochDay()
    val ledger = b.posted.associateBy { it.id }
    val assets = b.accounts.filter { !it.archived && !it.kind.liability }
    val purchases = ledger.values.filter { e ->
        e.type == Type.EXPENSE && e.day <= today && b.account(e.account).let { it.kind.liability && !it.archived } &&
            b.installments.none { it.purchase == e.id }
    }.sortedByDescending { it.day }
    var selected by remember { mutableStateOf("") }
    val plan = b.installments.find { it.purchase == selected }
    val sale = purchases.find { it.id == selected }
    Sheet(close) {
        Heading("Installments")
        if (selected.isNotEmpty()) MintGhostButton("All plans", { selected = "" })
        if (plan != null) key(plan) {
            val state = b.progress(plan)
            val purchase = ledger.getValue(plan.purchase)
            Small(b.account(purchase.account).name + " · " + b.title(purchase) + " · " + purchase.date.pretty())
            Panel {
                PairRow("Purchase", money(purchase.amount))
                PairRow("Down payment", money(purchase.amount - state.financed))
                PairRow("Principal paid", money(state.paid))
                PairRow("Refunds", money(state.refunded))
                PairRow("Remaining", money(state.remaining))
            }
            val due = state.upcoming.firstOrNull()
            if (due != null) {
                Small("Payment from " + b.account(plan.source).name + " to " + b.account(purchase.account).name)
                var day by remember { mutableLongStateOf(today) }
                var amount by remember { mutableStateOf(decimal(due.amount)) }
                var fee by remember { mutableStateOf("0") }
                DateButton(day) { day = it }
                Field("Principal", amount) { amount = it }
                Field("Extra fee", fee) { fee = it }
                MintOutlineButton("Fill remaining amount", { amount = decimal(state.remaining) }, full)
                MintButton(
                    text = "Record payment",
                    onClick = { vm.change({ it.payPrincipal(plan, calculate(amount), day, calculate(fee)) }) },
                    enabled = !vm.busy,
                    modifier = full
                )
                Small("Upcoming principal")
                state.upcoming.forEach { PairRow(it.date.pretty(), money(it.amount)) }
            } else Small("Settled")
            if (plan.payments.isNotEmpty()) Small("Payment history")
            plan.payments.map { ledger.getValue(it) }.forEach {
                PairRow(it.date.pretty(), money(it.received))
                if (it.fee > 0) Small("Fee " + money(it.fee))
            }
        } else if (sale != null && assets.isNotEmpty()) key(sale.id) {
            Small(b.title(sale) + " · " + money(sale.amount) + " · " + sale.date.pretty())
            var source by remember { mutableStateOf(assets.first().id) }
            var first by remember { mutableLongStateOf(sale.date.plusMonths(1).toEpochDay()) }
            var months by remember { mutableStateOf("12") }
            var down by remember { mutableStateOf("0") }
            Small("Pay from")
            Pills(assets.map { it.name }, assets.indexOfFirst { it.id == source }) { source = assets[it].id }
            Field("Down payment", down) { down = it }
            Field("Monthly payments", months) { months = it }
            Small("First due date")
            DateButton(first) { first = it }
            val price = runCatching { calculate(down) }.getOrNull()
            val term = months.toIntOrNull()
            if (price != null && price in 0 until sale.amount && term != null && term in 1..360) {
                val financed = sale.amount - price
                Panel {
                    PairRow("Financed", money(financed))
                    PairRow("Regular principal", money(financed / term))
                    PairRow("Final principal", money(financed / term + financed % term))
                }
            }
            Small("A down payment creates a transfer on the purchase date. Future payments require confirmation. Use only purchases without prior repayments or refunds.")
            MintButton(
                text = "Create plan",
                onClick = {
                    vm.change({
                        require(it.sequence == b.sequence) { "Ledger changed. Review the plan again." }
                        it.finance(sale.id, source, first, months.toIntOrNull() ?: 0, calculate(down))
                    }, { selected = "" })
                },
                enabled = !vm.busy && ledger.values.none { it.purchase == sale.id },
                modifier = full
            )
        } else {
            b.installments.forEach {
                val e = ledger.getValue(it.purchase)
                PairRow(b.title(e) + " · " + e.date.pretty(), money(b.progress(it).remaining)) { selected = e.id }
            }
            Small("Start from a purchase already recorded on a credit card or debt account. You also need a payment account.")
            if (assets.isNotEmpty()) purchases.forEach { e ->
                if (ledger.values.none { it.purchase == e.id }) {
                    MintDivider()
                    PairRow(b.title(e) + " · " + b.account(e.account).name, money(e.amount)) { selected = e.id }
                    Small(e.date.pretty() + " " + e.note)
                }
            }
        }
    }
}
