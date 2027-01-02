package dev.mint.mobile

import androidx.compose.material3.Text
import androidx.compose.runtime.*
import dev.mint.ledger.*

@Composable fun Subscriptions(vm: MintModel, b: Book, review: () -> Unit, close: () -> Unit) {
    var create by remember { mutableStateOf(false) }
    val services = b.rules.filter { it.subscription }
    val today = now().toLocalDate()
    Sheet(close) {
        Heading("Subscriptions")
        if (create) {
            NewService(vm, b) { create = false }
            MintGhostButton("Back to services", { create = false }, full)
        } else {
            MintButton("Add subscription", { create = true }, full)
            Small("Projections use the next renewal price. Only posted payments affect spending.")
            if (services.isEmpty()) Small("Start a trial or set the first renewal without entering a past expense.")
            services.sortedBy { it.next()?.toEpochDay() ?: Long.MAX_VALUE }.forEach { r ->
                key(r.id) {
                    var more by remember { mutableStateOf(false) }
                    val next = r.next()
                    val waiting = b.dues.count { it.rule == r.id && it.waiting }
                    MintDivider()
                    PairRow(r.name, money(r.nextAmount())) { more = !more }
                    Small(b.account(r.template.account).name + " · " + b.label(r.template.category) + " · " + r.mode.pretty())
                    when {
                        r.cancelled -> Small("Cancelled")
                        r.paused -> Small("Paused")
                        next == null -> Small("Finished")
                        else -> {
                            Small((if (next.toEpochDay() == r.trialEnd) "Trial ends " else "Next payment ") + next.pretty())
                            r.renewalNotice(today)?.let { Text(it, color = mint.pending) }
                            Small(money(r.monthly()) + " monthly equivalent · " + money(r.annual()) + " annualized")
                        }
                    }
                    if (waiting > 0) MintTonalButton("Review $waiting pending", review, full)
                    MintGhostButton(if (more) "Hide details" else "Prices and history", { more = !more })
                    if (more) {
                        if (r.template.note.isNotBlank()) Small(r.template.note)
                        PairRow("Original price", money(r.template.amount))
                        r.prices.forEach { PairRow(it.day.date().pretty(), money(it.amount)) }
                        if (next != null && r.template.split.isEmpty()) {
                            var price by remember { mutableStateOf("") }
                            var from by remember { mutableLongStateOf(maxOf(today, next).toEpochDay()) }
                            Field("New price", price) { price = it }
                            Small("Effective from")
                            DateButton(from) { from = it }
                            MintButton(
                                "Save future price",
                                {
                                    vm.change({
                                        require(it.sequence == b.sequence) { "Reopen to check the latest prices" }
                                        it.reprice(r.id, calculate(price), from.date())
                                    }, { more = false })
                                },
                                full,
                                enabled = !vm.busy && price.isNotBlank()
                            )
                        }
                        b.dues.filter { it.rule == r.id }.asReversed().forEach { d ->
                            val paid = b.posted.find { it.id == d.entry }
                            Small(d.day.date().pretty() + " · " + d.outcome.pretty() + " · " + money(paid?.amount ?: r.price(d.day)))
                        }
                    }
                }
            }
            MintOutlineButton("Manage renewals and pending payments", review, full)
        }
        if (vm.error.isNotBlank()) Small(vm.error)
    }
}

@Composable private fun NewService(vm: MintModel, b: Book, done: () -> Unit) {
    val sources = b.accounts.filter { !it.archived }
    val groups = b.categories.filter { it.type == Type.EXPENSE && !it.archived }
    if (sources.isEmpty() || groups.isEmpty()) {
        Small("Add an account and an expense category first.")
        return
    }
    var name by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var source by remember { mutableStateOf(sources.first().id) }
    var category by remember { mutableStateOf(groups.first().id) }
    var day by remember { mutableLongStateOf(now().toLocalDate().plusMonths(1).toEpochDay()) }
    var trial by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("3") }
    var interval by remember { mutableStateOf(Cadence.MONTHLY) }
    var mode by remember { mutableStateOf(Posting.REVIEW) }
    var consent by remember { mutableStateOf(false) }
    Field("Service", name) { name = it }
    Field("Renewal price in taka", price) { price = it }
    Pills(sources.map { it.name }, sources.indexOfFirst { it.id == source }) { source = sources[it].id }
    Pills(groups.map { b.label(it.id) }, groups.indexOfFirst { it.id == category }) { category = groups[it].id }
    Pills(Cadence.entries.map { it.pretty() }, interval.ordinal) { interval = Cadence.entries[it] }
    Check("Free trial until first payment", trial) { trial = it }
    Small("First payment · 09:00 Dhaka time")
    DateButton(day) { day = it }
    Field("In-app notice days (0–90)", notice) { notice = it }
    Field("Note (optional)", note) { note = it }
    MintSegmentControl(Posting.entries.map { it.pretty() }, mode.ordinal, onSelect = { mode = Posting.entries[it]; consent = false })
    if (mode == Posting.AUTOMATIC) Check("Automatically post renewals including missed dates", consent) { consent = it }
    MintButton(
        text = "Save subscription",
        onClick = {
            vm.change({
                it.subscribe(
                    name, source, category, calculate(price), day.date(), interval, mode, trial,
                    notice.toIntOrNull() ?: -1, note
                ).catchUp()
            }, done)
        },
        enabled = !vm.busy && name.isNotBlank() && price.isNotBlank() && (mode != Posting.AUTOMATIC || consent),
        modifier = full
    )
}
