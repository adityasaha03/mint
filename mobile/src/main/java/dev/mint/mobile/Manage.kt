package dev.mint.mobile

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.mint.ledger.*
import kotlinx.coroutines.*

data class NetWorthSummary(
    val netWorth: Long,
    val assets: Long,
    val liabilities: Long,
    val loansNet: Long,
    val archivedNet: Long
)

/**
 * Computes Assets and Liabilities across the exact same full-book scope as [Book.worth],
 * including active accounts, personal-loan receivables/payables, and archived accounts with
 * non-zero balances so `assets + liabilities == netWorth` always reconciles.
 */
fun computeNetWorthSummary(book: Book): NetWorthSummary {
    val balances = book.balances()
    val loanIds = book.loans.map { it.id }.toSet()
    var assets = 0L
    var liabilities = 0L
    var loansNet = 0L
    var archivedNet = 0L
    for (account in book.accounts) {
        val bal = balances.getValue(account.id)
        if (bal >= 0L) assets = Math.addExact(assets, bal)
        else liabilities = Math.addExact(liabilities, bal)
        if (account.id in loanIds) loansNet = Math.addExact(loansNet, bal)
        else if (account.archived) archivedNet = Math.addExact(archivedNet, bal)
    }
    val netWorth = book.worth()
    check(Math.addExact(assets, liabilities) == netWorth)
    return NetWorthSummary(
        netWorth = netWorth,
        assets = assets,
        liabilities = liabilities,
        loansNet = loansNet,
        archivedNet = archivedNet
    )
}

@Composable fun Accounts(vm: MintModel, b: Book) {
    var filter by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Account?>(null) }
    var show by remember { mutableStateOf(false) }
    var card by remember { mutableStateOf("") }
    val balances = remember(b) { b.balances() }

    Row(full, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Accounts",
            color = mint.text,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        MintIconAction(
            glyph = if (b.display.mask) MintGlyph.EYE_OFF else MintGlyph.EYE,
            contentDescription = if (b.display.mask) "Show amounts" else "Hide amounts",
            active = b.display.mask,
            onClick = { vm.change({ it.copy(display = it.display.copy(mask = !it.display.mask)) }) }
        )
        MintTonalButton(
            text = "Add",
            glyph = MintGlyph.PLUS,
            onClick = { editing = null; show = true }
        )
    }

    val summary = remember(b) { computeNetWorthSummary(b) }

    MintCard(contentPadding = PaddingValues(18.dp)) {
        Text("Net worth", color = mint.secondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(4.dp))
        Box(full.horizontalScroll(rememberScrollState())) {
            Text(
                b.display.amount(summary.netWorth),
                color = mint.text,
                fontSize = 32.sp,
                lineHeight = 38.sp,
                fontWeight = FontWeight.Bold,
                style = amountStyle,
                maxLines = 1,
                softWrap = false
            )
        }
        if (summary.liabilities != 0L || summary.loansNet != 0L || summary.archivedNet != 0L) {
            Spacer(Modifier.height(10.dp))
            MintDivider()
            Spacer(Modifier.height(8.dp))
            Row(full, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Assets", color = mint.secondary, fontSize = 11.5.sp)
                    Box(Modifier.horizontalScroll(rememberScrollState())) {
                        Text(b.display.amount(summary.assets), color = mint.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, style = amountStyle, maxLines = 1, softWrap = false)
                    }
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                    Text("Liabilities", color = mint.secondary, fontSize = 11.5.sp)
                    Box(Modifier.horizontalScroll(rememberScrollState())) {
                        Text(b.display.amount(summary.liabilities), color = mint.expense, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, style = amountStyle, maxLines = 1, softWrap = false)
                    }
                }
            }
            val notes = buildList {
                if (summary.loansNet != 0L) add("personal loans " + b.display.amount(summary.loansNet))
                if (summary.archivedNet != 0L) add("archived accounts " + b.display.amount(summary.archivedNet))
            }
            if (notes.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Small("Includes " + notes.joinToString(" · "))
            }
        }
    }

    MintSegmentControl(
        labels = listOf("All", "Assets", "Liabilities", "Archived"),
        selectedIndex = filter,
        onSelect = { filter = it }
    )

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        val rows = b.accounts.filter { a -> b.loans.none { it.id == a.id } }.filter {
            when (filter) {
                1 -> !it.archived && !it.kind.liability
                2 -> !it.archived && it.kind.liability
                3 -> it.archived
                else -> !it.archived
            }
        }
        if (rows.isEmpty()) item {
            MintCard(contentPadding = PaddingValues(22.dp)) {
                Column(full, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MintIconTile(MintGlyph.WALLET, size = 44.dp, iconSize = 20.dp)
                    Text("No accounts in this view", color = mint.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Small("Switch filters or tap Add to create a cash, bank, wallet or card account.")
                }
            }
        }
        items(rows, key = { it.id }) { a ->
            val bal = balances.getValue(a.id)
            Surface(
                onClick = { editing = a; show = true },
                shape = RoundedCornerShape(18.dp),
                color = mint.surface,
                border = BorderStroke(1.dp, mint.divider),
                modifier = full
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(full, verticalAlignment = Alignment.CenterVertically) {
                        MintIconTile(
                            glyph = accountGlyph(a.kind),
                            size = 42.dp,
                            iconSize = 20.dp,
                            tint = if (a.kind.liability) mint.expense else mint.primary
                        )
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(
                                a.name,
                                color = mint.text,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                listOf(a.kind.pretty(), a.group).filter { it.isNotBlank() }.joinToString(" · "),
                                color = mint.secondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            b.display.amount(bal),
                            color = if (bal < 0) mint.expense else mint.text,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            style = amountStyle,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    if (!b.display.mask && b.fx.unit(a.id) != "BDT") {
                        Small(b.fx.unit(a.id) + " " + b.nativeBalance(a.id) + " · current " + (b.valuation(a.id)?.let(::money) ?: "Missing FX"))
                    }
                    if (a.kind == Kind.CARD && !a.archived) {
                        val view = remember(b, a) { b.cards.find { it.account == a.id }?.let { b.cardView(a.id) } }
                        val active = view?.reviews?.firstOrNull()
                        MintDivider()
                        if (view != null && view.terms.limit > 0) {
                            MintProgressBar(
                                progress = view.utilization.toFloatOrNull()?.let { (it / 100f).coerceIn(0f, 1f) } ?: 0f,
                                color = if (view.available < 0) mint.error else mint.primary,
                                height = 5.dp
                            )
                        }
                        PairRow("Statements", active?.let { b.display.amount(it.remaining) + " due" } ?: "Set up") { card = a.id }
                        if (view != null && view.available < 0) {
                            Text("Over limit by " + b.display.amount(-view.available), color = mint.error, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        }
                        if (active?.overdue == true) {
                            Text("Payment overdue", color = mint.error, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
    if (show) AccountEdit(vm, b, editing) { show = false }
    b.accounts.find { it.id == card && !it.archived && it.kind == Kind.CARD }?.let {
        CardSheet(vm, b, it) { card = "" }
    }
}

@Composable fun AccountEdit(vm: MintModel, b: Book, a: Account?, close: () -> Unit) {
    var name by remember { mutableStateOf(a?.name.orEmpty()) }
    var kind by remember { mutableStateOf(a?.kind ?: Kind.CASH) }
    var reviewOpening by remember { mutableStateOf(false) }
    var group by remember { mutableStateOf(a?.group.orEmpty()) }
    var day by remember { mutableLongStateOf(a?.day ?: now().toLocalDate().toEpochDay()) }
    var amount by remember { mutableStateOf(a?.let { decimal(if (it.kind.liability) -it.opening else it.opening) } ?: "0") }
    var review by remember { mutableStateOf(false) }
    var reported by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    Sheet(close) {
        Heading(if (a == null) "New account" else "Account details")
        Field("Name", name) { name = it }
        Small("Account type")
        Pills(Kind.entries.map { it.pretty() }, kind.ordinal) { kind = Kind.entries[it] }
        Field("Group (optional)", group) { group = it }
        Field(if (kind.liability) "Opening debt" else "Opening balance", amount) { amount = it }
        Small("Opening date")
        DateButton(day) { day = it }
        val changedOpening = a != null && (a.day != day || amount != decimal(if (a.kind.liability) -a.opening else a.opening))
        if (changedOpening) Check("Recalculate balances from this opening value and date", reviewOpening) { reviewOpening = it }
        MintButton(
            text = "Save account",
            onClick = {
                vm.change({ book ->
                    val initial = calculate(amount)
                    require(initial >= 0) { "Enter a non-negative opening value" }
                    require(day <= now().toLocalDate().toEpochDay()) { "Opening date cannot be in the future" }
                    require(a == null || kind.liability == a.kind.liability || book.history.none { a.id in it.legs() }) {
                        "Cannot change asset or debt classification with linked entries"
                    }
                    book.save(Account(name.trim(), kind, if (kind.liability) -initial else initial, day, group.trim(), a?.archived ?: false, a?.id ?: id()))
                }, close)
            },
            modifier = full,
            enabled = !vm.busy && (!changedOpening || reviewOpening)
        )
        if (a != null) {
            MintDivider()
            PairRow(if (a.archived) "Restore" else "Archive", "›") { vm.change({ it.save(a.copy(archived = !a.archived)) }, close) }
            PairRow("Move to top", "↑") { vm.change({ it.copy(accounts = listOf(a) + (it.accounts - a)) }, close) }
            val balance = b.balances().getValue(a.id)
            PairRow("Check balance", money(balance)) { review = !review }
            if (review) {
                Field(if (a.kind.liability) "Actual debt" else "Actual balance", reported) { reported = it; confirm = false }
                Field("Reason for adjustment", reason) { reason = it; confirm = false }
                val target = runCatching { val v = calculate(reported); if (a.kind.liability) Math.negateExact(v) else v }.getOrNull()
                val difference = target?.let { runCatching { Math.subtractExact(it, balance) }.getOrNull() }
                if (difference != null) {
                    Small("Account change   " + money(difference))
                    Check("I reviewed this adjustment", confirm) { confirm = it }
                    MintButton(
                        text = "Apply adjustment",
                        onClick = { vm.change({ it.reconcile(a.id, now().toLocalDate().toEpochDay(), target, reason, confirm) }, close) },
                        enabled = confirm && reason.isNotBlank() && difference != 0L,
                        modifier = full
                    )
                }
            }
        }
    }
}

@Composable fun CategoryEdit(vm: MintModel, b: Book, c: Category?, initial: Type, close: () -> Unit) {
    var name by remember { mutableStateOf(c?.name.orEmpty()) }
    var parent by remember { mutableStateOf(c?.parent) }
    var type by remember { mutableStateOf(initial) }
    var merge by remember { mutableStateOf<Category?>(null) }
    val choices = b.categories.filter { it.type == type && it.id != c?.id && !it.archived }
    val parents = choices.filter { it.parent == null }
    Sheet(close) {
        Heading(if (c == null) "New category" else "Edit category")
        Field("Name", name) { name = it }
        if (c == null) {
            MintSegmentControl(listOf("Expense", "Income"), type.ordinal, onSelect = { type = Type.entries[it]; parent = null })
        }
        Small("Parent category")
        Pills(listOf("None") + parents.map { it.name }, parents.indexOfFirst { it.id == parent } + 1) {
            parent = parents.getOrNull(it - 1)?.id
        }
        MintButton(
            text = "Save category",
            onClick = { vm.change({ it.save(Category(name.trim(), type, parent, c?.archived ?: false, c?.id ?: id())) }, close) },
            modifier = full
        )
        if (c != null) {
            MintDivider()
            PairRow(if (c.archived) "Restore" else "Archive", "›") { vm.change({ it.save(c.copy(archived = !c.archived)) }, close) }
            PairRow("Move to top", "↑") { vm.change({ it.copy(categories = listOf(c) + (it.categories - c)) }, close) }
            Small("Merge into")
            Pills(choices.map { b.label(it.id) }, choices.indexOf(merge)) { merge = choices[it] }
            merge?.let { to ->
                val count = b.current.count { it.category == c.id || c.id in it.split }
                Small("Reassign $count records and archive " + c.name)
                MintTonalButton("Confirm merge", { vm.change({ it.merge(c.id, to.id) }, close) }, full)
            }
        }
    }
}

@Composable fun More(vm: MintModel, b: Book, choose: (Boolean) -> Unit, open: (String) -> Unit, resume: (Form) -> Unit) {
    var editing by remember { mutableStateOf<Category?>(null) }
    var show by remember { mutableStateOf(false) }
    var section by remember { mutableStateOf("") }
    Heading("More")
    if (section == "preferences") Preferences(vm, b) { section = "" }
    if (section == "Currencies") FxSheet(vm, b) { section = "" }
    if (show) CategoryEdit(vm, b, editing, editing?.type ?: Type.EXPENSE) { show = false }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            PcSettings(vm)
        }
        item {
            MintSectionLabel("Planning")
            Spacer(Modifier.height(4.dp))
            MintCard {
                Planning(vm, b)
            }
        }
        item {
            MintSectionLabel("Tools & preferences")
            Spacer(Modifier.height(4.dp))
            val host = androidx.activity.compose.LocalActivity.current as MainActivity
            MintCard {
                MintListRow(
                    title = "SMS suggestions",
                    subtitle = if (b.inbox.pending > 0) "${b.inbox.pending} pending review" else "Review local SMS alerts & rules",
                    badge = b.inbox.pending.takeIf { it > 0 }?.toString(),
                    glyph = MintGlyph.SMS,
                    onClick = { vm.openSms = true }
                )
                MintDivider(Modifier.padding(horizontal = 14.dp))
                MintListRow(
                    title = "Categories",
                    trailing = b.categories.size.toString(),
                    glyph = MintGlyph.TAG,
                    onClick = { section = if (section == "Categories") "" else "Categories" }
                )
                MintDivider(Modifier.padding(horizontal = 14.dp))
                MintListRow(
                    title = "Currencies",
                    trailing = b.fx.reporting,
                    glyph = MintGlyph.SPARK,
                    onClick = { section = "Currencies" }
                )
                MintDivider(Modifier.padding(horizontal = 14.dp))
                MintListRow(
                    title = "Import history",
                    subtitle = "CSV · TSV · TXT · XLSX",
                    glyph = MintGlyph.EXPORT,
                    onClick = { host.importHistory() }
                )
                MintDivider(Modifier.padding(horizontal = 14.dp))
                MintListRow(
                    title = "Display & defaults",
                    subtitle = "Theme, privacy & formatting",
                    glyph = MintGlyph.SLIDERS,
                    onClick = { section = "preferences" }
                )
                b.draft?.let { draft ->
                    MintDivider(Modifier.padding(horizontal = 14.dp))
                    MintListRow(
                        title = "Resume saved draft",
                        badge = "Draft",
                        glyph = MintGlyph.BOOKMARK,
                        onClick = { resume(draft) }
                    )
                }
            }
        }
        if (section == "Categories") {
            item {
                MintCard(contentPadding = PaddingValues(14.dp)) {
                    Row(full, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("All categories", color = mint.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        MintTonalButton("New", { editing = null; show = true }, glyph = MintGlyph.PLUS)
                    }
                    Spacer(Modifier.height(6.dp))
                    b.categories.forEachIndexed { idx, c ->
                        PairRow(b.label(c.id), if (c.archived) "Archived" else c.type.pretty()) { editing = c; show = true }
                        if (idx < b.categories.lastIndex) MintDivider()
                    }
                }
            }
        }
        item {
            MintSectionLabel("Appearance")
            Spacer(Modifier.height(4.dp))
            val modes = listOf("System", "Light", "Dark")
            MintSegmentControl(
                labels = modes,
                selectedIndex = modes.indexOf(b.theme).coerceAtLeast(0),
                onSelect = { i -> vm.change({ it.copy(theme = modes[i]) }) }
            )
        }
        item {
            MintSectionLabel("Saved views")
            Spacer(Modifier.height(4.dp))
            MintCard {
                val buckets = listOf("Plans", "Bookmarks", "Trash")
                buckets.forEachIndexed { idx, name ->
                    val matches = b.current.filter {
                        when (name) {
                            "Trash" -> it.status == Status.TRASH
                            "Plans" -> it.status == Status.PLANNED
                            else -> it.star && it.status != Status.TRASH
                        }
                    }
                    MintListRow(
                        title = name,
                        badge = matches.size.takeIf { it > 0 }?.toString(),
                        trailing = if (matches.isEmpty()) "0" else null,
                        glyph = when (name) {
                            "Plans" -> MintGlyph.CALENDAR
                            "Bookmarks" -> MintGlyph.BOOKMARK
                            else -> MintGlyph.CLOSE
                        },
                        onClick = { section = if (section == name) "" else name }
                    )
                    if (section == name && matches.isNotEmpty()) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                            matches.forEach { e ->
                                PairRow(b.title(e) + " · " + e.date.pretty(), money(e.amount)) { open(e.id) }
                            }
                        }
                    }
                    if (idx < buckets.lastIndex) MintDivider(Modifier.padding(horizontal = 14.dp))
                }
            }
        }
        item {
            MintSectionLabel("Backup & security")
            Spacer(Modifier.height(4.dp))
            val activity = androidx.activity.compose.LocalActivity.current as MainActivity
            val scope = rememberCoroutineScope()
            var status by remember { mutableStateOf(AutomaticBackup.status(activity)) }
            var check by remember(b.sequence) { mutableStateOf("Run check") }
            MintCard {
                MintListRow(
                    title = "Automatic backups",
                    trailing = status,
                    glyph = MintGlyph.SHIELD,
                    onClick = { section = if (section == "backups") "" else "backups"; status = AutomaticBackup.status(activity) }
                )
                if (section == "backups") {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Small("Only verified backups are listed. Removing Mint deletes private data. Keep your password and copies outside the app.")
                        AutomaticBackup.history(activity).forEach { Small(it) }
                        MintOutlineButton("Choose device or USB folder", { activity.selectFolder() }, full)
                        if (status != "Off") {
                            MintGhostButton("Disable automatic backups (keep files)", {
                                scope.launch {
                                    runCatching { withContext(Dispatchers.IO) { AutomaticBackup.disable(activity) } }
                                        .onFailure { vm.error = "Could not disable backups" }
                                    status = AutomaticBackup.status(activity)
                                }
                            }, danger = true)
                        }
                    }
                }
                MintDivider(Modifier.padding(horizontal = 14.dp))
                MintListRow(
                    title = "Ledger and file integrity",
                    trailing = check,
                    glyph = MintGlyph.CHECK,
                    onClick = {
                        if (check != "Checking…") {
                            check = "Checking…"
                            scope.launch {
                                check = try {
                                    withContext(Dispatchers.IO) {
                                        val snapshot = Storage(activity).read().verified()
                                        require(snapshot.sequence == b.sequence)
                                        val files = snapshot.files()
                                        val receipts = Receipts(java.io.File(activity.filesDir, "receipts"))
                                        files.forEach { receipts.read(it).fill(0) }
                                        require(snapshot.balances() == b.balances())
                                        "Verified · " + files.size + " files"
                                    }
                                } catch (_: Exception) { "Check failed · keep backup" }
                            }
                        }
                    }
                )
                MintDivider(Modifier.padding(horizontal = 14.dp))
                MintListRow(
                    title = "Encrypted backup",
                    subtitle = "Export local encrypted archive",
                    trailing = "Export",
                    glyph = MintGlyph.EXPORT,
                    onClick = { choose(true) }
                )
                MintDivider(Modifier.padding(horizontal = 14.dp))
                MintListRow(
                    title = "Restore backup",
                    subtitle = "Inspect before replacing device ledger",
                    trailing = "Preview",
                    glyph = MintGlyph.REPEAT,
                    onClick = { choose(false) }
                )
                MintDivider(Modifier.padding(horizontal = 14.dp))
                MintListRow(
                    title = "Lock Mint",
                    glyph = MintGlyph.LOCK,
                    onClick = { vm.endSession() }
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Mint 0.7 · Local-first personal finance",
                color = mint.secondary,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = full
            )
        }
    }
}

@Composable fun Files(vm: MintModel, b: Book) {
    vm.file?.let { (_, save) ->
        var password by remember { mutableStateOf("") }
        var repeat by remember { mutableStateOf("") }
        Sheet({ if (!vm.busy) vm.cancelFile() }) {
            Heading(if (save) "Encrypt backup" else "Inspect backup")
            Small("Keep your password separate. Backups cannot be recovered without it.")
            MintField("Password · 10+ characters", password, { password = it }, password = true)
            if (save) MintField("Repeat password", repeat, { repeat = it }, password = true)
            MintButton(
                text = if (vm.busy) "Working…" else if (save) "Export encrypted backup" else "Preview backup",
                onClick = { vm.transferFile(password.toCharArray()) },
                enabled = !vm.busy && password.length >= 10 && (!save || password == repeat),
                loading = vm.busy,
                modifier = full
            )
        }
    }
    vm.staged?.let { incoming ->
        var agreed by remember { mutableStateOf(false) }
        Sheet({ if (!vm.busy) vm.staged = null }) {
            Heading("Review restore")
            Small("Saved SMS sources will be off. Review them before enabling intake. Desktop session receipts and scan cursors are excluded.")
            MintCard(contentPadding = PaddingValues(14.dp)) {
                Small("Files · " + incoming.files().size + " · Schedules · " + incoming.rules.size + " · Quotes · " + incoming.fx.quotes.size)
                Small("Current ledger · " + b.posted.size + " entries · " + money(b.worth()))
                Small("Backup · " + incoming.posted.size + " entries · " + incoming.history.size + " revisions")
            }
            val balances = incoming.balances()
            MintCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                incoming.accounts.forEach { a ->
                    PairRow(a.name, money(balances.getValue(a.id)))
                    if (incoming.fx.unit(a.id) != "BDT") Small(incoming.fx.unit(a.id) + " " + incoming.nativeBalance(a.id) + " · current " + (incoming.valuation(a.id)?.let(::money) ?: "Missing FX"))
                }
                MintDivider()
                PairRow("Net worth", money(incoming.worth()))
            }
            Check("Replace this device’s ledger and draft", agreed) { agreed = it }
            val host = androidx.compose.ui.platform.LocalContext.current
            MintButton(
                text = "Replace ledger",
                onClick = {
                    endPc(host)
                    vm.change({ require(it.sequence == vm.stagedRevision) { "Ledger changed. Preview again." }; incoming }) { vm.staged = null }
                },
                enabled = agreed && !vm.busy,
                loading = vm.busy,
                modifier = full
            )
        }
    }
}
