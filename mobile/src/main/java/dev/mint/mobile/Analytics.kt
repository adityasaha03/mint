package dev.mint.mobile

import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.mint.ledger.*
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.*
import kotlin.math.abs

@Composable fun Analytics(vm: MintModel, b: Book, date: LocalDate, select: (LocalDate) -> Unit, open: (String) -> Unit) {
    val month = YearMonth.from(date).toString()
    var options by remember { mutableStateOf(ScopeReport(month)) }
    val q = options.copy(month = month, day = options.day.takeIf { it.startsWith(month) || options.annual && it.startsWith(month.take(4)) }.orEmpty())
    var filter by remember { mutableStateOf(false) }
    var export by remember { mutableStateOf(false) }
    var view by remember { mutableIntStateOf(0) }
    val state by produceState<Result<Report>?>(null, b, q) {
        value = null
        value = withContext(Dispatchers.Default) { runCatching { b.analyze(q) } }
    }

    if (filter) Sheet({ filter = false }) {
        Heading("Statistics filters")
        val codes = b.fx.digits.keys.toList()
        Small("Reporting currency")
        Pills(codes, codes.indexOf(q.code.ifBlank { b.fx.reporting })) { options = q.copy(code = codes[it]) }
        Small("Account scope")
        Pills(listOf("All accounts") + b.accounts.map { it.name }, 1 + b.accounts.indexOfFirst { it.id == q.account }) {
            options = q.copy(account = b.accounts.getOrNull(it - 1)?.id.orEmpty())
        }
        Field("Search", q.query) { options = q.copy(query = it) }
        Field("Tag", q.tag) { options = q.copy(tag = it) }
        Row(full, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { Field("Minimum BDT", q.min) { options = q.copy(min = it) } }
            Box(Modifier.weight(1f)) { Field("Maximum BDT", q.max) { options = q.copy(max = it) } }
        }
        Check("Include archived accounts", q.hidden) { options = q.copy(hidden = it) }
        Check("Annual summary", q.annual) { options = q.copy(annual = it, day = "") }
        Row(full, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MintOutlineButton("Reset", { options = ScopeReport(month); filter = false }, Modifier.weight(1f))
            MintButton("Apply", { filter = false }, Modifier.weight(1f))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val tabs = listOf("Expenses", "Income", "Budgets", "Trends", "Statement")
        MintTabBar(
            tabs = tabs,
            selectedTab = q.tab,
            onSelect = { t -> options = q.copy(tab = t, category = "", merchant = "", day = "") }
        )

        val report = state?.getOrNull()
        Row(full, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            MintOutlineButton("Filters", { filter = true }, glyph = MintGlyph.SLIDERS)
            MintOutlineButton("Export", { export = true }, enabled = report != null, glyph = MintGlyph.EXPORT)
            Spacer(Modifier.weight(1f))
            if (q.category + q.merchant + q.day != "") {
                MintTonalButton("Clear", { options = q.copy(category = "", merchant = "", day = "") })
            }
        }

        if (report == null) {
            MintCard(contentPadding = PaddingValues(20.dp)) {
                if (state == null) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MintSpinner(size = 16.dp)
                            Small("Preparing summary…")
                        }
                        Box(full.height(22.dp).clip(RoundedCornerShape(8.dp)).background(mint.inset))
                        Box(Modifier.fillMaxWidth(0.6f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(mint.inset))
                    }
                } else {
                    Small("Check filters and amounts.")
                }
            }
            return@Column
        }
        if (export) ExportSheet(vm, report) { export = false }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                MintCard(contentPadding = PaddingValues(18.dp)) {
                    Text(report.scope, color = mint.secondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(4.dp))
                    Box(full.horizontalScroll(rememberScrollState())) {
                        Text(
                            report.total,
                            color = mint.text,
                            fontSize = 32.sp,
                            lineHeight = 38.sp,
                            fontWeight = FontWeight.Bold,
                            style = amountStyle,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MintBadge(report.change + " vs " + report.previous)
                        Text(report.comparison, color = mint.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (report.partial) {
                        Spacer(Modifier.height(4.dp))
                        Small("Partial period · comparison unavailable")
                    }
                    if (report.missing > 0) {
                        Spacer(Modifier.height(4.dp))
                        Text("Missing FX for ${report.missing} rows. Add a dated rate in More.", color = mint.pending, fontSize = 12.5.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    MintDivider()
                    Spacer(Modifier.height(10.dp))
                    Row(full, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("Daily average", color = mint.secondary, fontSize = 11.5.sp)
                            Text(report.average, color = mint.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, style = amountStyle)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Savings", color = mint.secondary, fontSize = 11.5.sp)
                            Text(report.savings, color = mint.primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, style = amountStyle)
                        }
                    }
                }
            }

            item {
                MintCard(contentPadding = PaddingValues(16.dp)) {
                    MintSegmentControl(
                        labels = listOf("Bars", "Line", "Table", "Daily"),
                        selectedIndex = view,
                        onSelect = { view = it }
                    )
                    Spacer(Modifier.height(14.dp))
                    if (view < 2) {
                        TrendChart(report.bars, view == 1) {
                            select(YearMonth.parse(it).atDay(1))
                            options = q.copy(day = "", annual = false)
                        }
                    }
                    if (view == 2) {
                        report.bars.forEachIndexed { idx, p ->
                            PairRow(p.name, p.value) {
                                select(YearMonth.parse(p.name).atDay(1))
                                options = q.copy(day = "", annual = false)
                            }
                            if (idx < report.bars.lastIndex) MintDivider()
                        }
                    }
                    if (view == 3) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            report.days.forEach { p ->
                                Column(Modifier.clickable { options = q.copy(day = p.name) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(full, horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(p.name, color = mint.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                        Text(p.value, color = mint.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, style = amountStyle)
                                    }
                                    MintProgressBar(progress = abs(p.weight).toFloat(), height = 5.dp)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Small(report.basis)
                }
            }

            val snapshotRows = report.snapshot.filter { q.tab != "Budgets" || it.first() == "Budget" }
            if (q.tab in listOf("Budgets", "Trends", "Statement") && snapshotRows.isNotEmpty()) {
                item {
                    MintSectionLabel("Context · BDT balances & plans")
                    Spacer(Modifier.height(4.dp))
                    MintCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                        snapshotRows.forEachIndexed { idx, row ->
                            PairRow(row[0] + " · " + row[1], row[2])
                            if (idx < snapshotRows.lastIndex) MintDivider()
                        }
                    }
                }
            }

            if (report.rows.isEmpty()) {
                item {
                    MintCard(contentPadding = PaddingValues(22.dp)) {
                        Column(full, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            MintIconTile(MintGlyph.STATISTICS, size = 44.dp, iconSize = 20.dp)
                            Text("No posted activity in this selection", color = mint.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Small("Change the month or reset filters to see other periods.")
                        }
                    }
                }
            } else {
                if (report.categories.isNotEmpty()) {
                    item {
                        MintSectionLabel("By category")
                        Spacer(Modifier.height(4.dp))
                        MintCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                            report.categories.forEachIndexed { idx, p ->
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { options = q.copy(category = p.name) }
                                        .padding(vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(full, verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            Modifier
                                                .size(32.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(mint.inset),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(p.name.take(1).uppercase(), color = mint.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        }
                                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                            Text(p.name, color = mint.text, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(p.share, color = mint.secondary, fontSize = 12.sp, style = amountStyle)
                                        }
                                        Text(p.value, color = mint.text, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, style = amountStyle)
                                    }
                                    MintProgressBar(progress = abs(p.weight).toFloat(), height = 4.5.dp)
                                }
                                if (idx < report.categories.lastIndex) MintDivider()
                            }
                        }
                    }
                }

                if (report.merchants.isNotEmpty()) {
                    item {
                        MintSectionLabel("Merchants")
                        Spacer(Modifier.height(4.dp))
                        MintCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                            report.merchants.forEachIndexed { idx, p ->
                                PairRow(p.name, p.value) { options = q.copy(merchant = p.name) }
                                if (idx < report.merchants.lastIndex) MintDivider()
                            }
                        }
                    }
                }

                item { MintSectionLabel("Matching records · ${report.rows.size}") }
                item {
                    MintCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
                        report.rows.forEachIndexed { idx, r ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { open(r.id) }
                                    .padding(vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(full, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(r.title, color = mint.text, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                    Text(r.amount, color = mint.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, style = amountStyle)
                                }
                                val meta = listOf(r.day, r.account, r.merchant, r.note, r.original).filter { it.isNotBlank() }.joinToString(" · ")
                                if (meta.isNotBlank()) Small(meta)
                            }
                            if (idx < report.rows.lastIndex) MintDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun TrendChart(points: List<Point>, line: Boolean, select: (String) -> Unit) {
    if (points.isEmpty()) return
    val ink = mint.primary
    val muted = mint.outline.copy(alpha = 0.45f)
    val axis = mint.divider
    Row(full, horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(ink))
            Small("Selected month")
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(muted))
            Small("Earlier months")
        }
    }
    Spacer(Modifier.height(10.dp))
    Box(full.height(138.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val slot = size.width / points.size
            val zero = if (points.any { it.weight < 0 }) size.height * 0.55f else size.height - 2.dp.toPx()
            fun pos(i: Int) = Offset((i + 0.5f) * slot, zero - (points[i].weight * zero * 0.88).toFloat())
            drawLine(axis, Offset(0f, zero), Offset(size.width, zero), strokeWidth = 1.dp.toPx())
            points.indices.forEach { i ->
                val at = pos(i)
                val barColor = if (i == points.lastIndex) ink else muted
                if (line) {
                    if (i > 0) drawLine(ink, pos(i - 1), at, strokeWidth = 2.5.dp.toPx())
                    drawCircle(barColor, radius = 5.dp.toPx(), center = at)
                } else {
                    val barW = (slot * 0.48f).coerceIn(12.dp.toPx(), 34.dp.toPx())
                    val top = minOf(at.y, zero)
                    val bottom = maxOf(at.y, zero)
                    val height = (bottom - top).coerceAtLeast(3.dp.toPx())
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(at.x - barW / 2f, top),
                        size = Size(barW, height),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    )
                }
            }
        }
        Row(Modifier.fillMaxSize()) {
            points.forEach { p ->
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics { contentDescription = p.name + " " + p.value }
                        .clickable { select(p.name) }
                )
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    Row(full) {
        points.forEachIndexed { i, p ->
            Text(
                YearMonth.parse(p.name).month.name.take(3),
                color = if (i == points.lastIndex) mint.primary else mint.secondary,
                fontSize = 11.sp,
                fontWeight = if (i == points.lastIndex) FontWeight.SemiBold else FontWeight.Normal,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .clickable { select(p.name) }
                    .padding(vertical = 4.dp)
            )
        }
    }
}

@Composable private fun ExportSheet(vm: MintModel, report: Report, close: () -> Unit) {
    val activity = LocalActivity.current as MainActivity
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    Sheet(close) {
        Heading("Export report")
        MintCard(contentPadding = PaddingValues(14.dp)) {
            Small(report.period + " · " + report.scope)
            Small(report.total + " · " + report.rows.size + " rows · " + report.basis)
        }
        Small("Includes notes and financial context. This file cannot restore Mint.")
        MintField("Optional password (10+ chars for encrypted HTML)", password, { password = it }, password = true)
        Small("A password produces an encrypted HTML file. Unlock in a desktop browser. PDF uses Android print without encryption.")
        Row(full, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("csv", "xlsx", "html").forEach { kind ->
                MintOutlineButton(
                    text = kind.uppercase(),
                    onClick = {
                        scope.launch {
                            working = true
                            try {
                                val bytes = withContext(Dispatchers.Default) { report.output(kind, password) }
                                activity.saveReport(bytes, if (password.isEmpty()) kind else "protected.html")
                                close()
                            } catch (_: Exception) {
                                vm.error = "Could not prepare report. Check storage and retry."
                            } finally {
                                working = false
                            }
                        }
                    },
                    enabled = !working && (password.isEmpty() || password.length in 10..256),
                    modifier = Modifier.weight(1f)
                )
            }
        }
        MintButton(
            text = "Print / Save PDF",
            onClick = {
                scope.launch {
                    working = true
                    try {
                        activity.printReport(withContext(Dispatchers.Default) { report.printable() })
                        close()
                    } catch (_: Exception) {
                        vm.error = "Could not prepare report. Check storage and retry."
                    } finally {
                        working = false
                    }
                }
            },
            enabled = !working && password.isEmpty(),
            loading = working,
            glyph = MintGlyph.EXPORT,
            modifier = full
        )
        MintGhostButton("Cancel", close, full)
    }
}

private fun MainActivity.printReport(html: String) {
    val page = WebView(this)
    page.settings.blockNetworkLoads = true
    page.settings.allowFileAccess = false
    page.settings.allowContentAccess = false
    page.webViewClient = object : WebViewClient() {
        override fun onPageFinished(view: WebView, url: String) {
            view.webViewClient = WebViewClient()
            getSystemService(PrintManager::class.java).print("Mint report", view.createPrintDocumentAdapter("Mint report"), null)
        }
    }
    page.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
}
