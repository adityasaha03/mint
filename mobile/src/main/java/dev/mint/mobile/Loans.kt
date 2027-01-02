package dev.mint.mobile

import androidx.compose.runtime.*
import dev.mint.ledger.*

@Composable fun Loans(vm: MintModel, b: Book, close: () -> Unit) {
    val today = now().toLocalDate().toEpochDay()
    val sources = b.accounts.filter { !it.archived && !it.kind.liability }
    var selected by remember { mutableStateOf("") }
    val old = b.loans.find { it.id == selected }
    Sheet(close) {
        Heading("Personal loans")
        if (selected.isEmpty()) {
            Panel {
                PairRow("Receivable", money(b.loans.filter { it.lent }.sumOf { it.remaining }))
                MintDivider()
                PairRow("Payable", money(b.loans.filterNot { it.lent }.sumOf { it.remaining }))
            }
            if (sources.isEmpty()) Small("Add a cash or bank account first.")
            else MintButton("New loan", { selected = "new" }, full)
            b.loans.asReversed().forEach { loan ->
                MintDivider()
                PairRow(loan.person, if (loan.remaining == 0L) "Settled" else money(loan.remaining)) { selected = loan.id }
                Small((if (loan.lent) "Lent" else "Borrowed") + " · " + loan.day.date().pretty() + " · " + loan.note)
                loan.due?.let { if (loan.remaining > 0) Small((if (it < today) "Overdue · " else "Due ") + it.date().pretty()) }
            }
        } else key(selected, b.sequence) {
            var person by remember { mutableStateOf("") }
            var lent by remember { mutableStateOf(old?.lent ?: true) }
            var day by remember { mutableLongStateOf(today) }
            var due by remember { mutableLongStateOf(today.date().plusMonths(1).toEpochDay()) }
            var dated by remember { mutableStateOf(false) }
            var note by remember { mutableStateOf("") }
            var amount by remember { mutableStateOf(old?.let { decimal(it.remaining) } ?: "") }
            var interest by remember { mutableStateOf("0") }
            var writeOff by remember { mutableStateOf(false) }
            var cash by remember { mutableStateOf(sources.firstOrNull()?.id) }
            val kind = if (lent == writeOff) Type.EXPENSE else Type.INCOME
            val groups = b.categories.filter { it.type == kind && !it.archived }
            var category by remember(kind) { mutableStateOf(groups.firstOrNull()?.id) }
            MintGhostButton("All loans", { selected = "" })
            if (old == null) {
                MintSegmentControl(listOf("I lent", "I borrowed"), if (lent) 0 else 1, onSelect = { lent = it == 0 })
                val contacts = b.loans.map { it.person }.distinct()
                if (contacts.isNotEmpty()) Pills(contacts, contacts.indexOf(person)) { person = contacts[it] }
                Field("Person", person) { person = it }
                Field("Terms or note", note) { note = it }
                Check("Set due date", dated) { dated = it }
                if (dated) DateButton(due) { due = it }
            } else {
                Panel {
                    PairRow(old.person, money(old.remaining))
                    if (old.note.isNotBlank()) Small(old.note)
                    Small((if (lent) "Lent " else "Borrowed ") + money(old.principal) + " · " + b.account(old.cash).name)
                }
                old.payments.forEach { p ->
                    Small(p.day.date().pretty() + " · " + money(p.principal) + (if (p.writeOff) " written off" else " · interest " + money(p.interest)))
                }
                if (old.remaining > 0) Check("Write off or forgive principal", writeOff) { writeOff = it; interest = "0" }
            }
            if (old == null || old.remaining > 0) {
                Field("Principal in taka", amount) { amount = it }
                Small("Transaction date")
                DateButton(day) { day = it }
                if (!writeOff) Pills(sources.map { it.name }, sources.indexOfFirst { it.id == cash }) { cash = sources[it].id }
                if (old != null && !writeOff) Field("Interest paid separately", interest) { interest = it }
                if (writeOff || interest != "0") {
                    Small(if (writeOff) "Principal becomes " + kind.pretty() + " without moving cash." else "Interest category")
                    Pills(groups.map { b.label(it.id) }, groups.indexOfFirst { it.id == category }) { category = groups[it].id }
                }
                val n = runCatching { calculate(amount) }.getOrNull()
                if (n != null && old != null && n in 1..old.remaining) PairRow("Remaining after", money(old.remaining - n))
                MintButton(
                    text = if (old == null) "Save loan" else if (writeOff) "Confirm write-off" else "Record settlement",
                    onClick = {
                        vm.change({
                            require(it.sequence == b.sequence) { "Review the updated balance" }
                            if (old == null) it.lend(person, lent, calculate(amount), requireNotNull(cash), day, if (dated) due else null, note)
                            else it.settle(old, calculate(amount), cash ?: old.cash, day, calculate(interest), category, writeOff)
                        }, { selected = "" })
                    },
                    enabled = !vm.busy && (cash != null || writeOff),
                    modifier = full
                )
            }
        }
        if (vm.error.isNotBlank()) Small(vm.error)
    }
}
