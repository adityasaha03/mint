package dev.mint.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.mint.ledger.*
import java.time.LocalDate

private fun keypadDescription(c: Char) = when (c) {
    '÷' -> "Divide"
    '×' -> "Multiply"
    '−' -> "Subtract"
    '+' -> "Add"
    '⌫' -> "Backspace"
    '.' -> "Decimal point"
    else -> c.toString()
}

@Composable fun Editor(
    vm: MintModel,
    b: Book,
    f: Form,
    update: (Form) -> Unit,
    close: () -> Unit,
    done: (Form?, LocalDate) -> Unit
) {
    val activity = androidx.activity.compose.LocalActivity.current as MainActivity
    val e = f.base
    val accounts = b.accounts.filter { !it.archived || it.id == e.account || it.id == e.destination }
    val cats = b.categories.filter { (it.type == e.type || (e.type == Type.REFUND && it.type == Type.EXPENSE)) && (!it.archived || it.id == e.category) }
    var expanded by remember(e.operation) { mutableStateOf(e.star || f.second != null || f.tagText.isNotBlank()) }
    var creating by remember { mutableStateOf("") }
    val edit = e.version > 0

    fun change(entry: Entry) = update(f.copy(base = entry))
    fun leave() { if (!vm.busy) vm.change({ it.copy(draft = f) }, close) }
    BackHandler { leave() }

    fun submit(again: Boolean) {
        vm.change({ current ->
            val input = f.entry()
            require(input.day <= now().toLocalDate().toEpochDay() || input.status == Status.PLANNED) { "Future entries must be planned" }
            (if (f.signalId == null) current.post(input, f.overrideFunds) else current.acceptSignal(
                requireNotNull(f.signalId), input,
                charge = if (input.type == Type.TRANSFER || f.feeText.isBlank()) 0 else calculate(f.feeText),
                separate = f.distinctPayment, allowNegative = f.overrideFunds
            )).copy(draft = null)
        }) {
            done(if (again) vm.book!!.newForm(e.date) else null, e.date)
        }
    }

    Column(Modifier.fillMaxSize().background(mint.canvas)) {
        // Custom Mint Top App Bar
        Row(
            full.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MintIconAction(
                glyph = MintGlyph.BACK,
                contentDescription = "Save draft and go back",
                onClick = ::leave
            )
            Text(
                if (edit) "Edit transaction" else "Add transaction",
                color = mint.text,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                MintIconAction(
                    glyph = if (e.star) MintGlyph.BOOKMARK_FILLED else MintGlyph.BOOKMARK,
                    contentDescription = if (e.star) "Remove bookmark" else "Bookmark transaction",
                    onClick = { change(e.copy(star = !e.star)) },
                    active = e.star
                )
                MintGhostButton(
                    text = "Discard",
                    onClick = { if (!vm.busy) vm.change({ it.copy(draft = null) }, close) },
                    danger = true
                )
            }
        }
        MintDivider()

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            f.signalId?.let { key ->
                val signal = b.inbox.items.find { it.id == key && it.state == Review.PENDING }
                if (signal == null) Small("Already reviewed. Discard this draft.")
                else if (b.candidates(signal).isNotEmpty()) Check("I checked matches. This is a separate payment", f.distinctPayment) { update(f.copy(distinctPayment = it)) }
                if (e.type in listOf(Type.EXPENSE, Type.INCOME)) Field("Separate fee in taka", f.feeText) { update(f.copy(feeText = it)) }
            }

            val types = listOf(Type.EXPENSE, Type.INCOME, Type.TRANSFER)
            if (e.type in types) {
                MintSegmentControl(
                    labels = types.map { it.pretty() },
                    selectedIndex = types.indexOf(e.type),
                    showCheckmark = true,
                    onSelect = { i ->
                        val t = types[i]
                        if (t != e.type) update(
                            f.copy(
                                base = e.copy(
                                    type = t,
                                    category = b.categories.firstOrNull { !it.archived && it.type == t }?.id,
                                    destination = if (t == Type.TRANSFER) accounts.firstOrNull { it.id != e.account && !it.archived }?.id else null,
                                    fee = 0, deducted = false, split = emptyMap()
                                ),
                                feeText = "", second = null, secondAmount = ""
                            )
                        )
                    }
                )
            } else {
                Heading(e.type.pretty())
            }

            // Hero scrollable amount expression (never truncates long expressions)
            MintCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
                val exprScroll = rememberScrollState()
                LaunchedEffect(f.expression) { exprScroll.scrollTo(exprScroll.maxValue) }
                Box(
                    full.horizontalScroll(exprScroll),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "৳ " + f.expression.ifBlank { "0" },
                        color = when (e.type) {
                            Type.INCOME -> if (b.display.highlights) mint.income else mint.text
                            Type.TRANSFER -> mint.transfer
                            else -> mint.text
                        },
                        fontSize = if (f.expression.length < 13) 36.sp else 26.sp,
                        lineHeight = 42.sp,
                        fontWeight = FontWeight.Bold,
                        style = amountStyle,
                        maxLines = 1,
                        softWrap = false,
                        textAlign = TextAlign.Center
                    )
                }
                val hasExpr = f.expression.any { it in "+−×÷" }
                if (hasExpr || edit || f.expression.length > 6) {
                    Spacer(Modifier.height(8.dp))
                    Row(full, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        if (hasExpr) {
                            val evaluated = runCatching { money(calculate(f.expression)) }.getOrNull()
                            Surface(
                                onClick = {
                                    runCatching { update(f.copy(expression = decimal(calculate(f.expression)))) }
                                        .onFailure { vm.error = "Check the expression" }
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = mint.selected,
                                border = BorderStroke(1.dp, mint.primary.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    "= " + (evaluated ?: "…"),
                                    color = mint.onSelected,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    style = amountStyle,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        } else {
                            Spacer(Modifier.width(1.dp))
                        }
                        if (edit || f.expression.length > 6) {
                            MintGhostButton("Clear", { update(f.copy(expression = "")) })
                        }
                    }
                }
            }

            // Account selector
            Row(full, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                MintSectionLabel(if (e.type == Type.TRANSFER) "From account" else "Account")
                if (e.type != Type.REFUND) MintGhostButton("+ Account", { creating = "Account" })
            }
            if (e.type == Type.REFUND) {
                MintCard(contentPadding = PaddingValues(14.dp)) {
                    Text(b.account(e.account).name, color = mint.text, fontWeight = FontWeight.SemiBold)
                }
            } else {
                Row(
                    full.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    accounts.forEach { acc ->
                        val chosen = acc.id == e.account
                        Surface(
                            onClick = {
                                change(e.copy(account = acc.id, destination = if (acc.id == e.destination) e.account else e.destination))
                            },
                            shape = RoundedCornerShape(24.dp),
                            color = if (chosen) mint.selected else mint.surface,
                            contentColor = if (chosen) mint.onSelected else mint.text,
                            border = BorderStroke(1.dp, if (chosen) mint.primary.copy(alpha = 0.45f) else mint.divider),
                            modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                        ) {
                            Row(
                                Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                MintIcon(accountGlyph(acc.kind), size = 16.dp, tint = if (chosen) mint.onSelected else mint.secondary)
                                Text(acc.name, fontSize = 13.sp, fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            if (e.type == Type.TRANSFER) {
                Row(full, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    MintSectionLabel("To account")
                    e.destination?.let { to ->
                        MintOutlineButton("Swap", { change(e.copy(account = to, destination = e.account)) }, glyph = MintGlyph.SWAP)
                    }
                }
                val targets = accounts.filter { it.id != e.account }
                Pills(targets.map { it.name }, targets.indexOfFirst { it.id == e.destination }) { change(e.copy(destination = targets[it].id)) }
            }

            // Custom Mint Calculator Keypad
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf("789÷", "456×", "123−", ".0⌫+").forEach { row ->
                    Row(full, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        row.forEachIndexed { i, c ->
                            val isOperator = i == 3
                            Surface(
                                onClick = {
                                    val s = if (c == '⌫') f.expression.dropLast(1) else (f.expression + c).take(80)
                                    update(f.copy(expression = s))
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics { contentDescription = keypadDescription(c); role = Role.Button },
                                shape = RoundedCornerShape(14.dp),
                                color = if (isOperator) mint.selected else mint.surface,
                                contentColor = if (isOperator) mint.onSelected else mint.text,
                                border = BorderStroke(1.dp, if (isOperator) mint.primary.copy(alpha = 0.25f) else mint.divider)
                            ) {
                                Box(Modifier.heightIn(min = 50.dp).padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        c.toString(),
                                        fontSize = if (isOperator) 22.sp else 20.sp,
                                        fontWeight = if (isOperator) FontWeight.SemiBold else FontWeight.Medium,
                                        style = amountStyle,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Category selector
            if (e.type == Type.EXPENSE || e.type == Type.INCOME) {
                Row(full, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    MintSectionLabel("Category")
                    MintGhostButton("+ Category", { creating = "Category" })
                }
                Pills(cats.map { b.label(it.id) }, cats.indexOfFirst { it.id == e.category }) { i ->
                    change(e.copy(category = cats[i].id))
                }
            }

            // Date & time chips (horizontally scrollable for large font sizes / narrow phones)
            Row(
                full.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                fun date(value: Long) {
                    change(e.copy(day = value, status = if (value > now().toLocalDate().toEpochDay()) Status.PLANNED else Status.POSTED))
                }
                DateButton(e.day, ::date)
                TimeButton(e.minute) { change(e.copy(minute = it)) }
                MintOutlineButton("Yesterday", { date(now().toLocalDate().minusDays(1).toEpochDay()) })
            }

            Field(if (e.type == Type.ADJUSTMENT) "Reason" else "Note (optional)", e.note) { change(e.copy(note = it)) }

            if (e.attachments.isNotEmpty()) {
                MintCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
                    e.attachments.forEachIndexed { idx, file ->
                        PairRow(file.name, "Remove") { change(e.copy(attachments = e.attachments - file)) }
                        if (idx < e.attachments.lastIndex) MintDivider()
                    }
                }
            }
            MintOutlineButton(
                text = "+ Attach receipt · 4 MiB max",
                onClick = { vm.change({ it.copy(draft = f) }) { close(); activity.attachFile() } },
                enabled = !vm.busy,
                modifier = full
            )

            if (e.type == Type.TRANSFER) {
                Field("Fee in taka", f.feeText) { update(f.copy(feeText = it)) }
                MintSegmentControl(
                    labels = listOf("Added to debit", "Deducted from amount"),
                    selectedIndex = if (e.deducted) 1 else 0,
                    onSelect = { change(e.copy(deducted = it == 1)) }
                )
            }

            if (e.status == Status.PLANNED) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = mint.inset,
                    border = BorderStroke(1.dp, mint.divider),
                    modifier = full
                ) {
                    Text(
                        "Planned transaction · excluded from balances until posted",
                        color = mint.pending,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            MintCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                PairRow("More details", if (expanded) "Hide" else "Show") { expanded = !expanded }
                if (expanded) {
                    MintDivider()
                    Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Field("Merchant or payee", e.merchant) { change(e.copy(merchant = it)) }
                        Field("Reference", e.reference) { change(e.copy(reference = it)) }
                        Field("Tags, separated by commas", f.tagText) { update(f.copy(tagText = it)) }
                        Check("Bookmark", e.star) { change(e.copy(star = it)) }
                        Check("Allow negative balance or use reserved savings", f.overrideFunds) { update(f.copy(overrideFunds = it)) }
                        if (e.type == Type.EXPENSE) {
                            val options = cats.filter { it.id != e.category }
                            Small("Split this purchase")
                            Pills(listOf("No split") + options.map { b.label(it.id) }, options.indexOfFirst { it.id == f.second } + 1) {
                                update(f.copy(second = options.getOrNull(it - 1)?.id))
                            }
                            if (f.second != null) Field("Second category amount", f.secondAmount) { update(f.copy(secondAmount = it)) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        // Sticky Bottom Save Bar
        MintDivider()
        Row(
            full
                .background(mint.surface)
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MintButton(
                text = if (edit) "Save changes" else if (e.status == Status.PLANNED) "Save plan" else "Save " + e.type.pretty().lowercase(),
                onClick = { submit(false) },
                enabled = !vm.busy,
                loading = vm.busy,
                modifier = Modifier.weight(1f)
            )
            if (!edit) {
                MintTonalButton(
                    text = "",
                    glyph = MintGlyph.PLUS,
                    onClick = { submit(true) },
                    enabled = !vm.busy,
                    modifier = Modifier
                        .size(50.dp)
                        .semantics { contentDescription = "Save and add another" }
                )
            }
        }
    }
    if (creating == "Account") AccountEdit(vm, b, null) { creating = "" }
    if (creating == "Category") CategoryEdit(vm, b, null, e.type) { creating = "" }
}

@Composable fun Check(label: String, on: Boolean, toggle: (Boolean) -> Unit) {
    MintCheckRow(label = label, checked = on, onCheckedChange = toggle)
}

@Composable fun Detail(vm: MintModel, b: Book, e: Entry, close: () -> Unit, edit: (Form) -> Unit) {
    val activity = androidx.activity.compose.LocalActivity.current as MainActivity
    var confirm by remember { mutableStateOf(false) }
    fun status(state: Status) {
        vm.change({ it.post(e.next().copy(status = state)) }, close)
    }
    Sheet(close) {
        Row(full, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Heading(b.title(e))
                Small(e.date.pretty() + " · " + e.minute.time() + " · " + b.account(e.account).name)
            }
            MintBadge(e.type.pretty())
        }
        Text(
            money(e.amount),
            color = when (e.type) {
                Type.INCOME -> if (b.display.highlights) mint.income else mint.text
                Type.TRANSFER -> mint.transfer
                else -> mint.text
            },
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            style = amountStyle
        )
        e.exchange?.let { Small(it.description()) }
        if (e.note.isNotBlank()) {
            MintCard(contentPadding = PaddingValues(14.dp)) {
                Text(e.note, color = mint.text, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
        val hasMeta = e.merchant.isNotBlank() || e.reference.isNotBlank() || e.tags.isNotEmpty() || e.split.isNotEmpty() || e.fee > 0 || e.attachments.isNotEmpty()
        if (hasMeta) {
            MintCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                if (e.merchant.isNotBlank()) PairRow("Merchant", e.merchant)
                if (e.reference.isNotBlank()) PairRow("Reference", e.reference)
                if (e.tags.isNotEmpty()) PairRow("Tags", e.tags.joinToString(" · "))
                e.split.forEach { (k, v) -> PairRow(b.label(k), money(v)) }
                if (e.fee > 0) PairRow("Fee", money(e.fee))
                e.attachments.forEach { file ->
                    PairRow(file.name, "Export copy") { activity.downloadFile(file) }
                }
            }
        }
        if (e.status == Status.TRASH) {
            MintButton("Restore transaction", {
                val prior = b.history.last { it.id == e.id && it.status != Status.TRASH }
                status(prior.status)
            }, full)
        } else {
            MintButton("Edit transaction", { edit(e.next().form()) }, full)
            if (e.type != Type.ADJUSTMENT) {
                Row(full, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MintOutlineButton("Duplicate date", { edit(e.duplicate().form()) }, Modifier.weight(1f))
                    MintOutlineButton("Duplicate today", { edit(e.duplicate().copy(day = now().toLocalDate().toEpochDay()).form()) }, Modifier.weight(1f))
                }
            }
            val previous = b.history.lastOrNull { it.id == e.id && it.version < e.version && it.status != Status.TRASH }
            if (previous != null) {
                MintOutlineButton("Review previous version", {
                    val fresh = e.next()
                    edit(previous.copy(version = fresh.version, operation = fresh.operation, recorded = fresh.recorded).form())
                }, full)
            }
            if (e.status == Status.POSTED && e.type == Type.EXPENSE) {
                MintOutlineButton("Record refund", {
                    edit(Form(Entry(e.account, Type.REFUND, 0, now().toLocalDate().toEpochDay(), now().toLocalTime().toSecondOfDay() / 60, e.category, purchase = e.id)))
                }, full)
            }
            if (e.status == Status.PLANNED && e.day <= now().toLocalDate().toEpochDay()) {
                MintTonalButton("Post now", { status(Status.POSTED) }, full)
            }
            MintOutlineButton(
                text = if (confirm) "Confirm move to trash" else "Move to trash",
                onClick = { if (confirm) status(Status.TRASH) else confirm = true },
                danger = true,
                modifier = full
            )
        }
        MintDivider()
        MintSectionLabel("Revision history")
        b.history.filter { it.id == e.id }.asReversed().forEach { item ->
            if (item.version < e.version && item.status != Status.TRASH && e.status != Status.TRASH) {
                MintGhostButton("Review revision ${item.version + 1}", {
                    val next = e.next()
                    edit(item.copy(version = next.version, operation = next.operation, recorded = next.recorded).form())
                }, enabled = !vm.busy)
            }
            Small("v" + (item.version + 1) + " · " + item.status.pretty() + " · " + item.date.pretty() + " · " + money(item.amount) + " · " + b.account(item.account).name)
        }
    }
}
