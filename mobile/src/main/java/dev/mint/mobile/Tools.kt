package dev.mint.mobile

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.mint.ledger.*
import java.time.*

@Composable fun Filters(vm: MintModel, b: Book, current: Search, close: () -> Unit, apply: (Search) -> Unit) {
    var q by remember { mutableStateOf(current) }
    var name by remember { mutableStateOf("") }
    val accounts = b.accounts
    val cats = b.categories
    Sheet(close) {
        Heading("Filter transactions")
        if (b.filters.isNotEmpty()) {
            Small("Saved filters")
            val names = b.filters.keys.toList()
            Pills(names, names.indexOf(name)) { name = names[it]; q = b.filters.getValue(name) }
        }
        Field("Find in this period", q.text) { q = q.copy(text = it) }
        Small("Account")
        Pills(listOf("Any account") + accounts.map { it.name }, accounts.indexOfFirst { it.id == q.account } + 1) {
            q = q.copy(account = accounts.getOrNull(it - 1)?.id)
        }
        Small("Type")
        Pills(listOf("Any type") + Type.entries.map { it.pretty() }, (q.type?.ordinal ?: -1) + 1) { q = q.copy(type = Type.entries.getOrNull(it - 1)) }
        Small("Category")
        Pills(listOf("All categories") + cats.map { b.label(it.id) }, cats.indexOfFirst { it.id == q.category } + 1) {
            q = q.copy(category = cats.getOrNull(it - 1)?.id)
        }
        Field("Exact tag", q.tag) { q = q.copy(tag = it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { Field("Min ৳", q.min) { q = q.copy(min = it) } }
            Box(Modifier.weight(1f)) { Field("Max ৳", q.max) { q = q.copy(max = it) } }
        }
        Check("Has attachment", q.withFiles) { q = q.copy(withFiles = it) }
        Check("Only bookmarks", q.starred) { q = q.copy(starred = it) }
        Field("Save filter as (optional)", name) { name = it }
        val valid = runCatching {
            val low = if (q.min.isBlank()) 0 else calculate(q.min)
            low >= 0 && (q.max.isBlank() || calculate(q.max) >= low)
        }.getOrDefault(false)
        if (!valid) Text("Check the amount range", color = mint.error)
        MintButton(
            text = if (name.isBlank()) "Apply filters" else "Save and apply",
            onClick = {
                if (name.isBlank()) apply(q)
                else vm.change({ it.copy(filters = it.filters + (name.trim() to q)) }) { apply(q) }
            },
            modifier = full,
            enabled = valid && !vm.busy
        )
        if (name in b.filters) {
            MintOutlineButton("Remove saved filter", { vm.change({ it.copy(filters = it.filters - name) }) { name = "" } }, full, danger = true)
        }
        MintGhostButton("Clear filters", { apply(Search()) }, full)
    }
}

@Composable fun Bulk(vm: MintModel, items: List<Entry>, close: () -> Unit, done: () -> Unit) {
    var type by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf("") }
    var day by remember { mutableLongStateOf(now().toLocalDate().toEpochDay()) }
    var reviewed by remember { mutableStateOf(false) }
    Sheet(close) {
        Heading("Review " + items.size + " entries")
        Small("Net movement   " + money(items.totals().surplus))
        MintSegmentControl(listOf("Replace notes", "Move date", "Trash"), type, onSelect = { type = it; reviewed = false })
        if (type == 0) Field("New note for every row", note) { note = it; reviewed = false }
        if (type == 1) DateButton(day) { day = it; reviewed = false }
        Check("Apply this change to all selected rows", reviewed) { reviewed = it }
        MintButton(
            text = "Confirm changes",
            onClick = { vm.change({ it.bulk(items.map { e -> e.id }.toSet(), day.takeIf { type == 1 }, note.takeIf { type == 0 }, type == 2) }, done) },
            enabled = reviewed && !vm.busy,
            modifier = full
        )
    }
}

@Composable fun Memo(vm: MintModel, b: Book, date: LocalDate, close: () -> Unit) {
    val key = date.toEpochDay()
    var memo by remember { mutableStateOf(b.memos[key].orEmpty()) }
    Sheet(close) {
        Heading(date.pretty())
        MintField("Day memo", memo, { memo = it }, minLines = 3, singleLine = false)
        MintButton(
            text = "Save memo",
            onClick = { vm.change({ it.copy(memos = if (memo.isBlank()) it.memos - key else it.memos + (key to memo.trim())) }, close) },
            modifier = full
        )
    }
}

@Composable fun Bars(b: Book, day: LocalDate, select: (LocalDate) -> Unit) {
    val m = YearMonth.from(day)
    val months = (5 downTo 0).map { m.minusMonths(it.toLong()) }
    val amounts = remember(b, m) { val groups = b.posted.groupBy { YearMonth.from(it.date) }; months.map { groups[it].orEmpty().totals().spending } }
    val high = maxOf(1L, amounts.max())
    val last = amounts[4]
    val comparison = if (last <= 0) "No previous spending baseline" else {
        val v = (amounts.last().toDouble() / last - 1) * 100
        String.format(java.util.Locale.US, "%+.1f%% vs previous month", v)
    }
    Small(comparison)
    Row(full.heightIn(min = 122.dp), verticalAlignment = Alignment.Bottom) {
        months.forEachIndexed { i, month ->
            Column(
                Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable { select(month.atDay(1)) }
                    .semantics(mergeDescendants = true) { contentDescription = month.month.pretty() + " " + month.year + " spending " + money(amounts[i]) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier
                        .width(24.dp)
                        .height((amounts[i].coerceAtLeast(0).toDouble() / high * 88 + 2).dp)
                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                        .background(if (i == 5) mint.primary else mint.divider)
                )
                Small(month.month.pretty().take(3))
            }
        }
    }
}
