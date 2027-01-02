package dev.mint.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.mint.ledger.*

@Composable fun BankSheet(vm: MintModel, b: Book, close: () -> Unit) {
    var create by remember { mutableStateOf(false) }
    Sheet(close) {
        Heading("Interest and fees")
        if (create) {
            BankSetup(vm, b) { create = false }
            MintGhostButton("Back", { create = false }, full)
        } else {
            MintButton("New bank plan", { create = true }, full)
            MintOutlineButton("Check due postings", { vm.change({ it.catchUp() }) }, full)
            b.agreements.forEach { p ->
                key(p.id) {
                    val events = b.bankEvents.filter { it.plan == p.id }
                    val preview = remember(p, b) { runCatching { b.bankPreview(p) }.getOrNull() }
                    var edit by remember { mutableStateOf(false) }
                    MintDivider()
                    PairRow(p.name, b.account(p.account).name) { edit = !edit }
                    Small(p.kind.pretty().replace('_', ' ') + " · every " + p.months + " month(s) · " + b.label(p.category))
                    if (preview != null) {
                        Small("Estimated on " + preview.day.date().pretty() + " · " + money(preview.net))
                        Small("Future deposits and withdrawals can change this amount.")
                    }
                    MintGhostButton(if (edit) "Hide plan" else "Rates and history", { edit = !edit })
                    if (edit) {
                        Small("From " + p.start.date().pretty() + " · " + p.basis.pretty() + " · " + (if (p.compound) "compound" else "simple") + " · " + p.withholding + "% withheld")
                        Small(if (p.automatic) "Automatic" else "Confirmation required")
                        p.rates.toSortedMap().forEach { (d, v) -> PairRow(d.date().pretty(), "$v%") }
                        if (p.closed == null) {
                            var day by remember { mutableLongStateOf(now().toLocalDate().toEpochDay()) }
                            var rate by remember { mutableStateOf("") }
                            var confirm by remember { mutableStateOf(false) }
                            Small("Effective date")
                            DateButton(day) { day = it; confirm = false }
                            if (p.kind != BankKind.FIXED_FEE) {
                                Field("New rate (%)", rate) { rate = it }
                                MintButton("Add rate", { vm.change({ it.amendBank(p.id, day, rate).catchUp() }, { rate = "" }) }, full)
                            }
                            Small("Closing prorates the final interest period and drops incomplete fees.")
                            MintOutlineButton(
                                if (confirm) "Confirm closing" else "Close on selected date",
                                { if (confirm) vm.change({ it.amendBank(p.id, day).catchUp() }) else confirm = true },
                                full,
                                danger = true
                            )
                        } else Small("Closed on " + requireNotNull(p.closed).date().pretty())
                    }
                    events.asReversed().filter { edit || it.pending }.forEach { e ->
                        key(e.key) { BankReview(vm, b, e) }
                    }
                }
            }
        }
        if (vm.error.isNotBlank()) Small(vm.error)
    }
}

@Composable private fun BankReview(vm: MintModel, b: Book, e: BankEvent) {
    val row = b.posted.find { it.id == e.entry }
    Panel {
        Small(e.day.date().pretty() + " · " + e.reason)
        PairRow("Gross", money(e.gross))
        PairRow("Withheld", money(e.tax))
        PairRow("Net estimate", money(e.net))
        if (!e.skipped) {
            var actual by remember(row, e) { mutableStateOf(decimal(row?.amount ?: e.net)) }
            if (e.pending) b.bankMatches(e).forEach { match ->
                MintOutlineButton("Link " + money(match.amount) + " · " + match.note, { vm.change({ it.resolveBank(e.key, link = match.id) }) }, full)
            }
            Field("Bank amount", actual) { actual = it }
            val revision = remember(row, e) { b.sequence }
            Row(full, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MintButton(
                    if (e.pending) "Confirm posting" else "Correct posting",
                    {
                        vm.change({
                            require(it.sequence == revision) { "Reopen to review changes" }
                            it.resolveBank(e.key, calculate(actual))
                        })
                    },
                    Modifier.weight(1f),
                    enabled = !vm.busy
                )
                if (e.pending) MintOutlineButton("Skip", { vm.change({ it.resolveBank(e.key, skip = true) }) })
            }
        }
    }
}

@Composable private fun BankSetup(vm: MintModel, b: Book, done: () -> Unit) {
    val accounts = b.accounts.filter { !it.archived }
    var account by remember { mutableStateOf(accounts.firstOrNull()?.id) }
    var kind by remember { mutableStateOf(BankKind.EARNED) }
    var name by remember { mutableStateOf("") }
    var start by remember { mutableLongStateOf(now().toLocalDate().toEpochDay()) }
    var months by remember { mutableStateOf("1") }
    var value by remember { mutableStateOf("") }
    var tax by remember { mutableStateOf("0") }
    var compound by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(false) }
    var basis by remember { mutableStateOf(Basis.MONTHLY) }
    val categories = b.categories.filter { !it.archived && it.type == (if (kind == BankKind.EARNED) Type.INCOME else Type.EXPENSE) }
    var category by remember(kind) { mutableStateOf(categories.firstOrNull()?.id) }
    if (accounts.isEmpty()) { Small("Create an account first."); return }
    Field("Plan name", name) { name = it }
    MintSegmentControl(listOf("Earned", "Owed", "Fixed fee", "% fee"), kind.ordinal, onSelect = { kind = BankKind.entries[it]; auto = false; value = "" })
    Pills(accounts.map { it.name }, accounts.indexOfFirst { it.id == account }) { account = accounts[it].id }
    Pills(categories.map { b.label(it.id) }, categories.indexOfFirst { it.id == category }) { category = categories[it].id }
    Small("Accrual starts · first posting is one interval later")
    DateButton(start) { start = it }
    Field("Months between postings", months) { months = it }
    val fixed = kind == BankKind.FIXED_FEE
    val interest = kind == BankKind.EARNED || kind == BankKind.OWED
    Field(if (fixed) "Fee in taka" else if (interest) "Annual rate (%)" else "Closing balance (%)", value) { value = it }
    if (interest) {
        Small(if (kind == BankKind.EARNED) "Positive daily balances" else "Daily debt and overdraft balances")
        Pills(listOf("Monthly", "Actual year", "365", "360"), basis.ordinal) { basis = Basis.entries[it] }
        Check("Compound monthly within period", compound) { compound = it }
    }
    if (kind == BankKind.EARNED) Field("Withholding (%)", tax) { tax = it }
    Check("Automatically post eligible amounts including missed periods", auto) { auto = it }
    MintButton(
        text = "Save bank plan",
        onClick = {
            vm.change({
                it.addBank(
                    BankPlan(
                        name.trim(), requireNotNull(account), requireNotNull(category), kind, start,
                        months.toIntOrNull() ?: 0, basis, interest && compound, if (fixed) emptyMap() else mapOf(start to value),
                        if (fixed) calculate(value) else 0, if (kind == BankKind.EARNED) tax else "0", auto
                    )
                ).catchUp()
            }, done)
        },
        enabled = name.isNotBlank() && category != null && account != null && !vm.busy,
        modifier = full
    )
}
