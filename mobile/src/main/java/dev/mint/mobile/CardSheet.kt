package dev.mint.mobile

import androidx.compose.runtime.*
import dev.mint.ledger.*

@Composable fun CardSheet(vm: MintModel, b: Book, a: Account, close: () -> Unit) {
    val terms = b.cards.find { it.account == a.id }
    var editing by remember { mutableStateOf(terms == null) }
    val view = remember(b, a) { terms?.let { b.cardView(a.id) } }
    Sheet(close) {
        Heading(a.name)
        if (editing || view == null) {
            CardSetup(vm, b, a, terms) { editing = false }
        } else {
            val t = view.terms
            Panel {
                PairRow("Outstanding", money(view.outstanding))
                if (view.credit > 0) PairRow("Card credit", money(view.credit))
                PairRow(if (t.pool.isEmpty()) "Credit limit" else t.pool + " · shared", money(t.limit))
                MintProgressBar(
                    progress = view.utilization.toFloatOrNull()?.let { (it / 100f).coerceIn(0f, 1f) } ?: 0f,
                    color = if (view.available < 0) mint.error else mint.primary
                )
                PairRow("Used · " + view.utilization + "%", money(view.used))
                if (view.available >= 0) PairRow("Available", money(view.available))
                else PairRow("Over limit", money(-view.available))
                if (t.target > 0) {
                    Small(if (t.window == SpendWindow.PREVIOUS_MONTH) "Previous month" else "30-day average over 90 days")
                    PairRow("Net spend", money(view.spend) + " / " + money(t.target))
                }
            }
            MintOutlineButton("Edit card settings", { editing = true }, full)
            if (view.reviews.isEmpty()) Small("No completed cycle since account opening.")
            view.reviews.forEach { review ->
                key(review.statement.day) { StatementPanel(vm, b, review) }
            }
            Small("Payment history · transfers received")
            view.cashFlow.forEach { PairRow(it.date.pretty() + " · " + b.account(it.account).name, money(it.received)) }
        }
        if (vm.error.isNotBlank()) Small(vm.error)
    }
}

@Composable private fun CardSetup(vm: MintModel, b: Book, a: Account, t: CardTerms?, done: () -> Unit) {
    var limit by remember { mutableStateOf(t?.let { decimal(it.limit) } ?: "") }
    var pool by remember { mutableStateOf(t?.pool.orEmpty()) }
    var closing by remember { mutableStateOf((t?.closingDay ?: 31).toString()) }
    var cutoff by remember { mutableIntStateOf(t?.cutoff ?: 1439) }
    var due by remember { mutableStateOf((t?.dueDay ?: 15).toString()) }
    var minimum by remember { mutableStateOf(decimal(t?.minimum ?: 0L)) }
    var target by remember { mutableStateOf(decimal(t?.target ?: 0L)) }
    var window by remember { mutableStateOf(t?.window ?: SpendWindow.PREVIOUS_MONTH) }
    val revision = remember { b.sequence }
    Field("Credit limit", limit) { limit = it }
    Field("Shared limit name (optional)", pool) { pool = it }
    Small("Use the same name and limit for cards sharing one credit line.")
    Field("Closing day (1–31)", closing) { closing = it }
    Small("Include transactions through this minute, Dhaka time")
    TimeButton(cutoff) { cutoff = it }
    Field("Due day (1–31)", due) { due = it }
    Field("Estimated minimum", minimum) { minimum = it }
    Field("Spend target (0 to disable)", target) { target = it }
    MintSegmentControl(listOf("Previous month", "90-day average"), window.ordinal, onSelect = { window = SpendWindow.entries[it] })
    MintButton(
        text = "Save card settings",
        onClick = {
            vm.change({
                require(it.sequence == revision) { "Ledger changed. Reopen card settings." }
                it.configureCard(
                    CardTerms(
                        a.id, calculate(limit), closing.toIntOrNull() ?: 0, cutoff, due.toIntOrNull() ?: 0,
                        calculate(minimum), pool.trim(), calculate(target), window
                    )
                )
            }, done)
        },
        enabled = !vm.busy,
        modifier = full
    )
}

@Composable private fun StatementPanel(vm: MintModel, b: Book, r: StatementReview) {
    val s = r.statement
    Panel {
        Small((if (r.saved) "Recorded" else "Estimate") + " · " + s.day.date().pretty() + " · " + s.cutoff.time())
        PairRow("Closing debt", money(s.amount))
        PairRow("Payments since", money(r.paid))
        if (r.refunded > 0) PairRow("Eligible refunds", money(r.refunded))
        PairRow(if (r.overdue) "Overdue" else "Remaining", money(r.remaining))
        PairRow("Minimum left", money(r.minimumLeft))
        Small("Due " + s.due.date().pretty())
        if (r.changed) Small("Recorded statement differs from the ledger. Check earlier transactions.")
        if (!r.saved) {
            var show by remember { mutableStateOf(false) }
            if (!show) MintOutlineButton("Record issued statement", { show = true }, full)
            else {
                val revision = remember { b.sequence }
                var amount by remember { mutableStateOf(decimal(s.amount)) }
                var minimum by remember { mutableStateOf(decimal(s.minimum)) }
                Field("Issued debt", amount) { amount = it }
                Field("Issued minimum", minimum) { minimum = it }
                Small("Saves a permanent statement snapshot. No transfer is created.")
                MintButton(
                    text = "Confirm statement",
                    onClick = {
                        vm.change({
                            require(it.sequence == revision) { "Ledger changed. Reopen this card." }
                            it.recordStatement(s.account, s.day, calculate(amount), calculate(minimum))
                        })
                    },
                    enabled = !vm.busy,
                    modifier = full
                )
            }
        }
    }
}
