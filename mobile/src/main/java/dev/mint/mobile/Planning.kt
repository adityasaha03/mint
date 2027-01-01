package dev.mint.mobile

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.work.*
import dev.mint.ledger.*
import java.util.concurrent.TimeUnit

class RecoveryWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        if (!applicationContext.ready() || !applicationContext.getDatabasePath("mint.db").exists()) return Result.success()
        return try {
            val store = Storage(applicationContext, true)
            val before = store.read()
            val after = applicationContext.recoverInbox(before).catchUp()
            AutomaticBackup.enqueue(applicationContext, before.sequence)
            if (after === before) Alerts.sync(applicationContext, before)
            if (before !== after) {
                store.commit(before.sequence, after)
                pcUpdated()
                events.tryEmit(Unit)
            }
            Result.success()
        } catch (_: Exception) { if (runAttemptCount < 3) Result.retry() else Result.failure() }
    }
    companion object {
        val events = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        fun register(context: Context) {
            val request = PeriodicWorkRequestBuilder<RecoveryWorker>(6, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("mint-recovery", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

@Composable fun Planning(vm: MintModel, b: Book) {
    var panel by remember { mutableStateOf("") }
    val openReminders = remember(b) { b.reminders().size }
    val waiting = b.dues.filter { it.waiting }

    LaunchedEffect(vm.openAlerts) { if (vm.openAlerts) { panel = "alerts"; vm.openAlerts = false } }
    if (panel == "alerts") AlertSheet(b) { panel = it }
    if (panel == "sms") LaunchedEffect(Unit) { panel = ""; vm.openSms = true }
    if (panel == "installments") Installments(vm, b) { panel = "" }
    if (panel == "subscriptions") Subscriptions(vm, b, { panel = "rules" }) { panel = "" }
    if (panel == "loans") Loans(vm, b) { panel = "" }
    if (panel == "bills") Bills(vm, b) { panel = it }
    if (panel == "goals") GoalSheet(vm, b) { panel = "" }
    if (panel == "budget") BudgetSheet(vm, b) { panel = "" }
    if (panel == "bank") BankSheet(vm, b) { panel = "" }
    if (panel == "interest") Interest(b) { panel = "" }
    if (panel == "new") CreateRule(vm, b) { panel = "rules" }

    MintListRow(
        title = "Reminders",
        badge = openReminders.takeIf { it > 0 }?.let { "$it open" },
        trailing = if (openReminders == 0) "Settings" else null,
        glyph = MintGlyph.BELL,
        onClick = { panel = "alerts" }
    )
    MintDivider(Modifier.padding(horizontal = 14.dp))
    MintListRow(
        title = "Recurring payments",
        badge = waiting.size.takeIf { it > 0 }?.let { "$it due" },
        glyph = MintGlyph.REPEAT,
        onClick = { panel = "rules" }
    )
    MintDivider(Modifier.padding(horizontal = 14.dp))
    MintListRow("Installments", { panel = "installments" }, glyph = MintGlyph.CARD)
    MintDivider(Modifier.padding(horizontal = 14.dp))
    MintListRow("Subscriptions", { panel = "subscriptions" }, glyph = MintGlyph.CALENDAR)
    MintDivider(Modifier.padding(horizontal = 14.dp))
    MintListRow("Personal loans", { panel = "loans" }, glyph = MintGlyph.WALLET)
    MintDivider(Modifier.padding(horizontal = 14.dp))
    MintListRow("Shared bills", { panel = "bills" }, glyph = MintGlyph.TRANSACTIONS)
    MintDivider(Modifier.padding(horizontal = 14.dp))
    MintListRow("Savings goals", { panel = "goals" }, glyph = MintGlyph.SPARK)
    MintDivider(Modifier.padding(horizontal = 14.dp))
    MintListRow("Budgets", { panel = "budget" }, glyph = MintGlyph.STATISTICS)
    MintDivider(Modifier.padding(horizontal = 14.dp))
    MintListRow("Interest and bank fees", { panel = "bank" }, glyph = MintGlyph.BANK)
    MintDivider(Modifier.padding(horizontal = 14.dp))
    MintListRow("Interest calculator", { panel = "interest" }, trailing = "Estimate", glyph = MintGlyph.SLIDERS)

    if (panel == "rules") Sheet({ panel = "" }) {
        Heading("Recurring payments")
        if (vm.error.isNotBlank()) Small(vm.error)
        Small("Runs after unlock and periodically while the device is unlocked. Reminders appear here.")
        MintButton("Repeat a transaction", { panel = "new" }, full)
        MintOutlineButton("Check due payments", { vm.change({ it.catchUp() }) }, full)
        waiting.forEach { d ->
            key(d.key) {
                val rule = b.rules.first { it.id == d.rule }
                val matches = b.matches(rule, d.day)
                var amount by remember { mutableStateOf(decimal(rule.price(d.day))) }
                MintDivider()
                Text(rule.name + " · " + d.day.date().pretty(), color = mint.text, fontWeight = FontWeight.SemiBold)
                Small(d.reason.ifBlank { d.outcome.pretty() })
                matches.forEach { e ->
                    MintOutlineButton("Link " + e.minute.time() + " · " + money(e.amount) + " " + e.note, { vm.change({ it.decideDue(d.key, "link", e.id) }) }, full)
                }
                if (matches.isEmpty() && d.outcome == Outcome.REVIEW) {
                    Field("Confirmed amount", amount) { amount = it }
                    MintButton("Confirm and post", { vm.change({ it.decideDue(d.key, "post", actual = calculate(amount)) }) }, full)
                }
                MintGhostButton("Skip this occurrence", { vm.change({ it.decideDue(d.key, "skip") }) })
            }
        }
        b.rules.forEach { r ->
            key(r.id) {
                var confirm by remember { mutableStateOf(false) }
                MintDivider()
                PairRow(r.name, money(r.nextAmount()))
                Small("Every " + r.every + " · " + r.cadence.pretty() + " · " + r.mode.pretty())
                if (r.cancelled) Small("Cancelled") else {
                    Small(if (r.paused) "Paused" else r.next()?.let { "Next · " + it.pretty() } ?: "Finished")
                    if (r.subscription && !r.paused && r.next() != null) {
                        Small("Annualized cost " + money(r.annual()) + " · monthly average " + money(r.monthly()))
                    }
                    if (r.next() != null) {
                        val next = requireNotNull(r.next()).toEpochDay()
                        if (r.template.split.isEmpty()) {
                            var edit by remember(next) { mutableStateOf(false) }
                            if (r.exceptions[next] == 0L) Small("Next date marked to skip")
                            MintOutlineButton("Edit next payment", { edit = !edit }, full)
                            if (edit) {
                                var price by remember { mutableStateOf(decimal(r.nextAmount())) }
                                var future by remember { mutableStateOf(false) }
                                Field("Amount", price) { price = it }
                                Check("Replace all future prices and exceptions", future) { future = it }
                                Small("Past payments and pending reviews stay unchanged.")
                                MintButton("Apply", { vm.change({ it.reviseNext(r.id, next, calculate(price).also { value -> require(value > 0) }, future) }, { edit = false }) }, full)
                                MintGhostButton("Skip next date", { vm.change({ it.reviseNext(r.id, next, 0, false) }, { edit = false }) })
                            }
                        }
                        Row(full, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MintOutlineButton(if (r.paused) "Resume" else "Pause", { vm.change({ it.ruleState(r.id, if (r.paused) "resume" else "pause") }) }, Modifier.weight(1f))
                            MintOutlineButton(
                                if (confirm) "Confirm cancel" else "Cancel series",
                                { if (confirm) vm.change({ it.ruleState(r.id, "cancel") }) else confirm = true },
                                Modifier.weight(1f),
                                danger = true
                            )
                        }
                    }
                }
                b.dues.filter { it.rule == r.id }.takeLast(3).forEach { d -> Small(d.day.date().pretty() + " · " + d.outcome.pretty()) }
            }
        }
    }
}

@Composable private fun CreateRule(vm: MintModel, b: Book, close: () -> Unit) {
    val entries = b.posted.filter { it.type in listOf(Type.EXPENSE, Type.INCOME, Type.TRANSFER) }.sortedByDescending { it.day }
    var selected by remember { mutableStateOf(entries.firstOrNull()) }
    var title by remember { mutableStateOf("") }
    var first by remember { mutableLongStateOf(now().toLocalDate().plusMonths(1).toEpochDay()) }
    var cadence by remember { mutableStateOf(Cadence.MONTHLY) }
    var mode by remember { mutableStateOf(Posting.REVIEW) }
    var every by remember { mutableStateOf("1") }
    var count by remember { mutableStateOf("") }
    var subscription by remember { mutableStateOf(false) }
    var weekdays by remember { mutableStateOf(emptySet<Int>()) }
    var bounded by remember { mutableStateOf(false) }
    var end by remember { mutableLongStateOf(now().toLocalDate().plusYears(1).toEpochDay()) }
    var last by remember { mutableStateOf(false) }
    var consent by remember { mutableStateOf(false) }
    Sheet(close) {
        Heading("Repeat a transaction")
        if (entries.isEmpty()) Small("Save an expense, income or transfer first.")
        else {
            Pills(entries.map { b.title(it) + " · " + money(it.amount) + " · " + it.date.pretty() }, entries.indexOf(selected)) {
                selected = entries[it]; first = entries[it].date.plusMonths(1).toEpochDay(); consent = false
            }
            selected?.let { e ->
                Small(b.account(e.account).name + " · " + e.minute.time() + " · " + e.note)
                Field("Schedule name", title) { title = it }
                Small("First renewal or payment")
                DateButton(first) { first = it }
                Pills(Cadence.entries.map { it.pretty() }, cadence.ordinal) { cadence = Cadence.entries[it] }
                Field("Interval", every) { every = it }
                Field("Number of occurrences (blank for ongoing)", count) { count = it }
                Check("End by date", bounded) { bounded = it }
                if (bounded) DateButton(end) { end = it }
                if (cadence == Cadence.WEEKLY) java.time.DayOfWeek.entries.forEach { d ->
                    Check(d.pretty(), d.value in weekdays) { on -> weekdays = if (on) weekdays + d.value else weekdays - d.value }
                }
                if (cadence == Cadence.MONTHLY) Check("Last day of month", last) { last = it }
                if (e.type == Type.EXPENSE) Check("Subscription", subscription) { subscription = it }
                Pills(Posting.entries.map { it.pretty() }, mode.ordinal) { mode = Posting.entries[it]; consent = false }
                if (mode == Posting.AUTOMATIC) Check("Post all eligible due payments, including missed dates", consent) { consent = it }
                MintButton(
                    text = "Create schedule",
                    onClick = {
                        vm.change({
                            it.schedule(
                                e.id, title, first.date(), cadence, every.toIntOrNull() ?: 0, mode,
                                if (count.isBlank()) 0 else count.toIntOrNull() ?: -1, subscription && e.type == Type.EXPENSE, last && cadence == Cadence.MONTHLY,
                                if (bounded) end.date() else null, if (cadence == Cadence.WEEKLY) weekdays else emptySet()
                            ).catchUp()
                        }, close)
                    },
                    enabled = title.isNotBlank() && (mode != Posting.AUTOMATIC || consent) && !vm.busy,
                    modifier = full
                )
            }
        }
    }
}

@Composable private fun Interest(b: Book, close: () -> Unit) {
    val accounts = b.accounts.filter { !it.archived }
    val balances = b.balances()
    var principal by remember { mutableStateOf("") }
    var rate by remember { mutableStateOf("") }
    var tax by remember { mutableStateOf("0") }
    var basis by remember { mutableStateOf(Basis.MONTHLY) }
    var compound by remember { mutableStateOf(false) }
    var start by remember { mutableLongStateOf(now().toLocalDate().toEpochDay()) }
    var end by remember { mutableLongStateOf(start.date().plusMonths(1).toEpochDay()) }
    Sheet(close) {
        Heading("Interest estimate")
        Small("Use a current balance or enter a principal. No transaction is created.")
        Pills(accounts.map { it.name }, -1) { principal = decimal(Math.abs(balances.getValue(accounts[it].id))) }
        Field("Principal in taka", principal) { principal = it }
        Field("Annual percentage", rate) { rate = it }
        Field("Withholding percentage", tax) { tax = it }
        Pills(listOf("Annual ÷ 12", "Actual year", "365 days", "360 days"), basis.ordinal) { basis = Basis.entries[it] }
        Row(full.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { DateButton(start) { start = it }; DateButton(end) { end = it } }
        Small("Includes start date and excludes end date.")
        Check("Compound gross interest monthly", compound) { compound = it }
        val value = remember(principal, rate, start, end, basis, tax, compound) {
            runCatching {
                require(rate.matches(Regex("[0-9]{1,3}([.][0-9]{1,6})?")) && tax.matches(Regex("[0-9]{1,3}([.][0-9]{1,6})?")))
                require(end - start in 1..3660)
                forecast(calculate(principal), start.date(), end.date(), listOf(Rate(start.date(), rate.toBigDecimal())), basis, tax.toBigDecimal(), compound)
            }.getOrNull()
        }
        if (value != null) {
            MintCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                PairRow("Gross", money(value.gross))
                MintDivider()
                PairRow("Withheld", money(value.withheld))
                MintDivider()
                PairRow("Net", money(value.net))
            }
        } else Small("Enter valid amounts and a period of up to ten years.")
    }
}
