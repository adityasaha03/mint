package dev.mint.mobile

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.mint.ledger.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

private val light = lightColorScheme(
    primary = MintLightPalette.primary,
    onPrimary = MintLightPalette.onPrimary,
    background = MintLightPalette.canvas,
    surface = MintLightPalette.surface,
    onBackground = MintLightPalette.text,
    onSurface = MintLightPalette.text,
    onSurfaceVariant = MintLightPalette.secondary,
    primaryContainer = MintLightPalette.selected,
    onPrimaryContainer = MintLightPalette.onSelected,
    surfaceVariant = MintLightPalette.inset,
    outline = MintLightPalette.outline,
    outlineVariant = MintLightPalette.divider,
    error = MintLightPalette.error,
    onError = MintLightPalette.onError
)
private val dark = darkColorScheme(
    primary = MintDarkPalette.primary,
    onPrimary = MintDarkPalette.onPrimary,
    background = MintDarkPalette.canvas,
    surface = MintDarkPalette.surface,
    onBackground = MintDarkPalette.text,
    onSurface = MintDarkPalette.text,
    onSurfaceVariant = MintDarkPalette.secondary,
    primaryContainer = MintDarkPalette.selected,
    onPrimaryContainer = MintDarkPalette.onSelected,
    surfaceVariant = MintDarkPalette.inset,
    outline = MintDarkPalette.outline,
    outlineVariant = MintDarkPalette.divider,
    error = MintDarkPalette.error,
    onError = MintDarkPalette.onError
)

val colors @Composable get() = MaterialTheme.colorScheme
val full = Modifier.fillMaxWidth()
val shape = RoundedCornerShape(18.dp)
val amountStyle = TextStyle(fontFeatureSettings = "tnum")

fun Enum<*>.pretty() = name.lowercase().replaceFirstChar { it.uppercase() }
fun Long.date() = LocalDate.ofEpochDay(this)
fun LocalDate.pretty() = format(DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH))
fun Int.time() = String.format(Locale.US, "%02d:%02d", this / 60, this % 60)

@Composable fun Small(s: String) = Text(s, color = mint.secondary, fontSize = 13.sp, lineHeight = 18.sp)

@Composable fun Heading(s: String) = Text(
    s,
    color = mint.text,
    fontSize = 23.sp,
    lineHeight = 29.sp,
    fontWeight = FontWeight.Bold,
    maxLines = 2,
    overflow = TextOverflow.Ellipsis,
    modifier = Modifier.semantics { heading() }
)

@Composable fun Field(label: String, value: String, change: (String) -> Unit) {
    MintField(label = label, value = value, onValueChange = change)
}

@Composable fun PairRow(left: String, right: String, click: (() -> Unit)? = null) {
    Row(
        full
            .defaultMinSize(minHeight = 46.dp)
            .clip(RoundedCornerShape(12.dp))
            .then(if (click == null) Modifier else Modifier.clickable { click() })
            .semantics(mergeDescendants = true) {}
            .padding(vertical = 10.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            left,
            Modifier.weight(1f).padding(end = 12.dp),
            color = mint.text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            right,
            color = if (click != null) mint.primary else mint.text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            style = amountStyle,
            textAlign = TextAlign.End,
            maxLines = 1,
            softWrap = false
        )
        if (click != null && right != "›" && right != "↑") {
            Spacer(Modifier.width(4.dp))
            MintIcon(MintGlyph.CHEVRON_RIGHT, size = 15.dp, tint = mint.outline)
        }
    }
}

@Composable fun Pills(labels: List<String>, selected: Int, click: (Int) -> Unit) {
    Row(
        full.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        labels.forEachIndexed { i, name ->
            val chosen = i == selected
            Surface(
                onClick = { click(i) },
                shape = RoundedCornerShape(24.dp),
                color = if (chosen) mint.selected else mint.inset,
                contentColor = if (chosen) mint.onSelected else mint.text,
                border = BorderStroke(1.dp, if (chosen) mint.primary.copy(alpha = 0.45f) else mint.divider),
                modifier = Modifier
                    .defaultMinSize(minHeight = 42.dp)
                    .semantics {
                        this.selected = chosen
                        role = Role.Tab
                    }
            ) {
                Row(
                    Modifier.padding(horizontal = 15.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (chosen) MintIcon(MintGlyph.CHECK, size = 14.dp, tint = mint.onSelected)
                    Text(
                        name,
                        fontSize = 13.sp,
                        fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable fun Panel(body: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = shape,
        color = mint.surface,
        border = BorderStroke(1.dp, mint.divider),
        modifier = full
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = body
        )
    }
}

@Composable fun Sheet(close: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    MintModalSheet(onDismiss = close, body = body)
}

@Composable fun DateButton(day: Long, change: (Long) -> Unit) {
    val ctx = LocalContext.current
    val date = day.date()
    Surface(
        onClick = {
            DatePickerDialog(
                ctx,
                { _, y, m, d -> change(LocalDate.of(y, m + 1, d).toEpochDay()) },
                date.year,
                date.monthValue - 1,
                date.dayOfMonth
            ).show()
        },
        shape = RoundedCornerShape(14.dp),
        color = mint.inset,
        contentColor = mint.text,
        border = BorderStroke(1.dp, mint.divider),
        modifier = Modifier
            .defaultMinSize(minHeight = 44.dp)
            .semantics { contentDescription = "Select date, currently " + date.pretty() }
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            MintIcon(MintGlyph.CALENDAR, size = 16.dp, tint = mint.primary)
            Text(date.pretty(), fontSize = 13.sp, fontWeight = FontWeight.Medium, style = amountStyle, maxLines = 1, softWrap = false)
        }
    }
}

@Composable fun TimeButton(minute: Int, change: (Int) -> Unit) {
    val ctx = LocalContext.current
    Surface(
        onClick = {
            TimePickerDialog(ctx, { _, h, m -> change(h * 60 + m) }, minute / 60, minute % 60, true).show()
        },
        shape = RoundedCornerShape(14.dp),
        color = mint.inset,
        contentColor = mint.text,
        border = BorderStroke(1.dp, mint.divider),
        modifier = Modifier
            .defaultMinSize(minHeight = 44.dp)
            .semantics { contentDescription = "Select time, currently " + minute.time() }
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            MintIcon(MintGlyph.CLOCK, size = 16.dp, tint = mint.primary)
            Text(minute.time(), fontSize = 13.sp, fontWeight = FontWeight.Medium, style = amountStyle, maxLines = 1, softWrap = false)
        }
    }
}

@Composable fun Mint(vm: MintModel, authenticate: () -> Unit, choose: (Boolean) -> Unit) {
    ObservePc(vm)
    val book = vm.book
    LaunchedEffect(book, vm.incoming, vm.outgoing, vm.busy) {
        if (book != null && !vm.busy) vm.handleReceipt()
    }
    val night = when (book?.theme) {
        "Light" -> false
        "Dark" -> true
        else -> isSystemInDarkTheme()
    }
    val palette = if (night) MintDarkPalette else MintLightPalette
    CompositionLocalProvider(LocalMintPalette provides palette) {
        MaterialTheme(colorScheme = if (night) dark else light) {
            Surface(Modifier.fillMaxSize(), color = mint.canvas, contentColor = mint.text) {
                Box(Modifier.safeDrawingPadding().imePadding()) {
                    if (book == null) {
                        LockScreen(busy = vm.busy, authenticate = authenticate)
                    } else {
                        Home(vm, book, choose)
                    }
                    if (book != null) vm.backupFolder?.let { BackupSheet(vm, it) }
                    if (book != null) vm.importUri?.let { ImportSheet(vm, book, it) }
                    if (vm.busy) {
                        MintProgressBar(
                            progress = 1f,
                            height = 3.dp,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .semantics { contentDescription = "Working, please wait" }
                        )
                    }
                    if (vm.error.isNotBlank()) {
                        MintNoticeDialog(
                            title = "Notice",
                            message = vm.error,
                            onDismiss = { vm.error = "" }
                        )
                    }
                }
            }
        }
    }
}

@Composable private fun LockScreen(busy: Boolean, authenticate: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
        MintCard(
            modifier = Modifier.widthIn(max = 360.dp),
            contentPadding = PaddingValues(28.dp)
        ) {
            Column(
                full,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(mint.selected)
                        .border(1.dp, mint.primary.copy(alpha = 0.28f), RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    MintIcon(MintGlyph.LOCK, size = 28.dp, tint = mint.primary)
                }
                Text("Mint", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = mint.text, letterSpacing = (-0.5).sp)
                Text(
                    "Local-first personal finance",
                    color = mint.secondary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                MintButton(
                    text = if (busy) "Unlocking…" else "Unlock with screen lock",
                    onClick = authenticate,
                    enabled = !busy,
                    glyph = MintGlyph.LOCK,
                    modifier = full
                )
            }
        }
    }
}

fun Book.newForm(day: LocalDate): Form {
    val available = accounts.filter { !it.archived && fx.unit(it.id) == "BDT" }
    val a = available.find { it.id == display.defaultAccount }
        ?: available.find { it.id == lastAccount }
        ?: available.firstOrNull()
        ?: accounts.first { !it.archived }
    val type = display.type
    return Form(
        Entry(
            a.id, type, 0, day.toEpochDay(), now().toLocalTime().toSecondOfDay() / 60,
            categories.firstOrNull { it.type == type && !it.archived }?.id,
            status = if (day > now().toLocalDate()) Status.PLANNED else Status.POSTED
        )
    )
}

@Composable private fun Home(vm: MintModel, b: Book, choose: (Boolean) -> Unit) {
    var tab by remember { mutableIntStateOf(b.display.start) }
    var selected by remember { mutableStateOf(now().toLocalDate()) }
    var form by remember { mutableStateOf<Form?>(null) }
    var details by remember { mutableStateOf<String?>(null) }
    var setup by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(Search()) }
    var period by remember { mutableStateOf(ViewPeriod.DAILY) }
    var showPeriodSheet by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var customFrom by remember { mutableLongStateOf(selected.withDayOfMonth(1).toEpochDay()) }
    var customUntil by remember { mutableLongStateOf(selected.toEpochDay()) }

    fun add() {
        if (b.accounts.none { !it.archived }) setup = true
        else form = b.draft ?: b.newForm(selected)
    }

    LaunchedEffect(vm.launcher) {
        val action = vm.launcher
        vm.launcher = ""
        when (action) {
            "overview" -> tab = 1
            "recent" -> tab = 0
            "accounts" -> tab = 2
            "expense", "income", "transfer" -> {
                if (form != null || b.draft != null) {
                    vm.error = "Finish your existing draft first."
                    if (form == null) add()
                } else if (b.accounts.none { !it.archived }) setup = true
                else {
                    val type = Type.valueOf(action.uppercase())
                    val draft = b.newForm(now().toLocalDate())
                    form = draft.copy(
                        base = draft.base.copy(
                            type = type,
                            category = b.categories.firstOrNull { it.type == type && !it.archived }?.id
                        )
                    )
                }
            }
        }
    }
    LaunchedEffect(vm.openAlerts) { if (vm.openAlerts) tab = 3 }
    if (vm.openSms) {
        SmsSheet(vm, b) { form = it }
    }
    val active = form
    if (active != null) {
        Editor(vm, b, active, { form = it; vm.storeDraft(it) }, { form = null }) { next, date ->
            form = next; tab = 0; selected = date; filter = Search()
        }
        return
    }
    BackHandler(tab != 0) { tab = 0 }

    if (showPeriodSheet) {
        PeriodPickerSheet(
            period = period,
            day = selected,
            from = customFrom,
            until = customUntil,
            onSelectPeriod = { period = it },
            onSelectDay = { selected = it },
            onChangeFrom = { customFrom = it; customUntil = maxOf(it, customUntil) },
            onChangeUntil = { customUntil = it; customFrom = minOf(it, customFrom) },
            onDismiss = { showPeriodSheet = false }
        )
    }
    if (searching) {
        Filters(vm, b, filter, { searching = false }) { filter = it; searching = false }
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 18.dp)
                .padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (tab == 0) {
                HomeTopBar(
                    day = selected,
                    period = period,
                    hasFilter = filter != Search(),
                    onOpenPeriod = { showPeriodSheet = true },
                    onPrev = {
                        selected = when (period) {
                            ViewPeriod.WEEK -> selected.minusWeeks(1)
                            ViewPeriod.YEAR -> selected.minusYears(1)
                            else -> selected.minusMonths(1)
                        }
                    },
                    onNext = {
                        selected = when (period) {
                            ViewPeriod.WEEK -> selected.plusWeeks(1)
                            ViewPeriod.YEAR -> selected.plusYears(1)
                            else -> selected.plusMonths(1)
                        }
                    },
                    onSearch = { searching = true }
                )
                History(
                    vm = vm,
                    b = b,
                    day = selected,
                    period = period,
                    from = customFrom,
                    until = customUntil,
                    query = filter,
                    search = { filter = it },
                    select = { selected = it },
                    open = { details = it },
                    onOpenPeriod = { showPeriodSheet = true }
                )
            } else if (tab == 1) {
                AnalyticsHeader(
                    day = selected,
                    onPrev = { selected = selected.minusMonths(1) },
                    onNext = { selected = selected.plusMonths(1) }
                )
                Analytics(vm, b, selected, { selected = it }, { details = it })
            } else if (tab == 2) {
                Accounts(vm, b)
            } else {
                More(vm, b, choose, { details = it }, { form = it })
            }
        }
        MintBottomBar(
            selectedTab = tab,
            smsPending = b.inbox.pending,
            onSelectTab = { tab = it },
            onAdd = ::add
        )
    }

    if (setup) AccountEdit(vm, b, null) { setup = false }
    details?.let { k ->
        b.current.find { it.id == k }?.let { e ->
            Detail(vm, b, e, { details = null }) { f ->
                if (b.draft != null && b.draft?.base?.id != f.base.id) vm.error = "Finish or discard your saved draft first"
                else { details = null; form = f }
            }
        }
    }
    Files(vm, b)
}

@Composable private fun HomeTopBar(
    day: LocalDate,
    period: ViewPeriod,
    hasFilter: Boolean,
    onOpenPeriod: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSearch: () -> Unit
) {
    val headingText = when (period) {
        ViewPeriod.YEAR -> day.year.toString()
        else -> day.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))
    }
    Row(full, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 44.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenPeriod)
                .semantics { contentDescription = "Change period or view, currently $headingText ${period.pretty()}" }
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                headingText,
                color = mint.text,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            MintIcon(MintGlyph.CHEVRON_DOWN, size = 16.dp, tint = mint.secondary)
            if (period != ViewPeriod.DAILY && period != ViewPeriod.MONTH) {
                MintBadge(period.pretty())
            }
        }
        MintCompactIconButton(MintGlyph.CHEVRON_LEFT, "Previous period", onPrev)
        MintCompactIconButton(MintGlyph.CHEVRON_RIGHT, "Next period", onNext)
        MintIconAction(
            glyph = MintGlyph.SEARCH,
            contentDescription = "Search and filter",
            onClick = onSearch,
            active = hasFilter
        )
    }
}

@Composable private fun AnalyticsHeader(
    day: LocalDate,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    Row(full, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            day.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)),
            color = mint.text,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        MintCompactIconButton(MintGlyph.CHEVRON_LEFT, "Previous month", onPrev)
        MintCompactIconButton(MintGlyph.CHEVRON_RIGHT, "Next month", onNext)
    }
}

@Composable private fun MintCompactIconButton(
    glyph: MintGlyph,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        Modifier
            .defaultMinSize(minWidth = 38.dp, minHeight = 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .semantics { this.contentDescription = contentDescription; role = Role.Button },
        contentAlignment = Alignment.Center
    ) {
        MintIcon(glyph, size = 18.dp, tint = mint.secondary)
    }
}

/**
 * Bottom navigation bar with the center '+' action button guaranteed
 * mathematically dead-center (symmetric weight(1f) left and right wings).
 */
@Composable private fun MintBottomBar(
    selectedTab: Int,
    smsPending: Int,
    onSelectTab: (Int) -> Unit,
    onAdd: () -> Unit
) {
    Column(full.background(mint.surface)) {
        MintDivider()
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                MintNavItem(
                    label = "Transactions",
                    glyph = MintGlyph.TRANSACTIONS,
                    chosen = selectedTab == 0,
                    onClick = { onSelectTab(0) },
                    modifier = Modifier.weight(1f)
                )
                MintNavItem(
                    label = "Statistics",
                    glyph = MintGlyph.STATISTICS,
                    chosen = selectedTab == 1,
                    onClick = { onSelectTab(1) },
                    modifier = Modifier.weight(1f)
                )
            }
            Box(
                Modifier.padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    onClick = onAdd,
                    shape = RoundedCornerShape(17.dp),
                    color = mint.primary,
                    contentColor = mint.onPrimary,
                    modifier = Modifier
                        .size(52.dp)
                        .semantics { contentDescription = "Add transaction"; role = Role.Button }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        MintIcon(MintGlyph.PLUS, size = 24.dp, tint = mint.onPrimary)
                    }
                }
            }
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                MintNavItem(
                    label = "Accounts",
                    glyph = MintGlyph.ACCOUNTS,
                    chosen = selectedTab == 2,
                    onClick = { onSelectTab(2) },
                    modifier = Modifier.weight(1f)
                )
                MintNavItem(
                    label = "More",
                    glyph = MintGlyph.MORE,
                    chosen = selectedTab == 3,
                    hasDot = smsPending > 0,
                    onClick = { onSelectTab(3) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable private fun MintNavItem(
    label: String,
    glyph: MintGlyph,
    chosen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hasDot: Boolean = false
) {
    val pillBg by animateColorAsState(if (chosen) mint.selected else Color.Transparent, tween(150), label = "navPill")
    val iconTint by animateColorAsState(if (chosen) mint.onSelected else mint.secondary, tween(150), label = "navIcon")
    val textColor by animateColorAsState(if (chosen) mint.primary else mint.secondary, tween(150), label = "navText")
    Column(
        modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .semantics {
                selected = chosen
                role = Role.Tab
                contentDescription = if (hasDot) "$label, pending items" else label
            }
            .padding(vertical = 3.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box {
            Box(
                Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(pillBg)
                    .padding(horizontal = 13.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                MintIcon(glyph, size = 19.dp, tint = iconTint)
            }
            if (hasDot) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (-3).dp, y = 1.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(mint.primary)
                )
            }
        }
        Text(
            text = label,
            color = textColor,
            fontSize = 10.5.sp,
            lineHeight = 13.sp,
            fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable private fun PeriodPickerSheet(
    period: ViewPeriod,
    day: LocalDate,
    from: Long,
    until: Long,
    onSelectPeriod: (ViewPeriod) -> Unit,
    onSelectDay: (LocalDate) -> Unit,
    onChangeFrom: (Long) -> Unit,
    onChangeUntil: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    Sheet(onDismiss) {
        Heading("Period & view")
        Small("Selected date · ${day.pretty()}. Choose how transactions are grouped on the home screen.")
        ViewPeriod.entries.chunked(2).forEach { pair ->
            Row(full, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { option ->
                    val chosen = option == period
                    Surface(
                        onClick = { onSelectPeriod(option); if (option != ViewPeriod.CUSTOM) onDismiss() },
                        shape = RoundedCornerShape(14.dp),
                        color = if (chosen) mint.selected else mint.inset,
                        contentColor = if (chosen) mint.onSelected else mint.text,
                        border = BorderStroke(1.dp, if (chosen) mint.primary.copy(alpha = 0.45f) else mint.divider),
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp)
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (chosen) MintIcon(MintGlyph.CHECK, size = 15.dp, tint = mint.onSelected)
                            Text(option.pretty(), fontSize = 14.sp, fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium)
                        }
                    }
                }
            }
        }
        if (period == ViewPeriod.CUSTOM) {
            MintDivider()
            Small("Custom date range")
            Row(full, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                DateButton(from, onChangeFrom)
                Text("–", color = mint.secondary)
                DateButton(until, onChangeUntil)
            }
        }
        MintDivider()
        Row(full, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MintOutlineButton(
                text = "Jump to today",
                onClick = { onSelectDay(now().toLocalDate()); onDismiss() },
                modifier = Modifier.weight(1f)
            )
            MintButton(
                text = "Done",
                onClick = onDismiss,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable private fun History(
    vm: MintModel,
    b: Book,
    day: LocalDate,
    period: ViewPeriod,
    from: Long,
    until: Long,
    query: Search,
    search: (Search) -> Unit,
    select: (LocalDate) -> Unit,
    open: (String) -> Unit,
    onOpenPeriod: () -> Unit
) {
    var memo by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    var marked by remember { mutableStateOf(setOf<String>()) }
    var review by remember { mutableStateOf(false) }
    val range = window(day, period, from, until, b.display.firstDay)
    val rows = remember(b, range, query) { b.search(range, query) }
    val totals = rows.totals()
    val showCalendar = period == ViewPeriod.CALENDAR
    val shown = rows.filter { !showCalendar || it.date == day }

    if (memo) Memo(vm, b, day) { memo = false }
    if (review) Bulk(vm, shown.filter { it.id in marked }, { review = false }) { review = false; marked = emptySet(); choosing = false }
    LaunchedEffect(range, period, day) { marked = emptySet(); choosing = false }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MintCard(contentPadding = PaddingValues(18.dp)) {
                    Row(full, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            when {
                                query != Search() -> "Filtered surplus"
                                period == ViewPeriod.WEEK || period == ViewPeriod.CUSTOM -> range.first.date().pretty() + " – " + range.last.date().pretty()
                                period == ViewPeriod.YEAR -> "Annual surplus"
                                else -> "Monthly surplus"
                            },
                            color = mint.secondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (shown.isNotEmpty() && !choosing) {
                            Surface(
                                onClick = { choosing = true; marked = emptySet() },
                                shape = RoundedCornerShape(12.dp),
                                color = mint.inset,
                                contentColor = mint.secondary,
                                border = BorderStroke(1.dp, mint.divider),
                                modifier = Modifier.semantics { contentDescription = "Select transactions for bulk edit" }
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    MintIcon(MintGlyph.SELECT, size = 13.dp, tint = mint.secondary)
                                    Text("Select", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        b.display.amount(totals.surplus),
                        color = mint.text,
                        fontSize = 34.sp,
                        lineHeight = 40.sp,
                        fontWeight = FontWeight.Bold,
                        style = amountStyle,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(12.dp))
                    MintDivider()
                    Spacer(Modifier.height(10.dp))
                    Row(full, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Income", color = mint.secondary, fontSize = 12.sp)
                            Text(
                                b.display.amount(totals.income),
                                color = if (b.display.highlights) mint.income else mint.text,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = amountStyle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(Modifier.width(1.dp).height(34.dp).background(mint.divider))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp), horizontalAlignment = Alignment.End) {
                            Text("Expenses", color = mint.secondary, fontSize = 12.sp)
                            Text(
                                b.display.amount(totals.spending),
                                color = mint.text,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = amountStyle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                b.goals.firstOrNull { !it.cancelled && !it.paused && it.left > 0 }?.let { g ->
                    val pct = if (g.target > 0) (g.saved.toFloat() / g.target).coerceIn(0f, 1f) else 0f
                    MintCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)) {
                        Row(full, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(g.name, color = mint.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(
                                b.display.amount(g.saved) + " / " + b.display.amount(g.target),
                                color = mint.secondary,
                                fontSize = 12.sp,
                                style = amountStyle
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        MintProgressBar(progress = pct, color = mint.savings, height = 5.dp)
                    }
                }

                if (b.draft != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = mint.selected,
                        border = BorderStroke(1.dp, mint.primary.copy(alpha = 0.3f)),
                        modifier = full
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MintIcon(MintGlyph.SPARK, size = 16.dp, tint = mint.onSelected)
                            Text(
                                "Draft saved · tap + to resume",
                                color = mint.onSelected,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                if (query != Search()) {
                    Surface(
                        onClick = { search(Search()) },
                        shape = RoundedCornerShape(14.dp),
                        color = mint.selected,
                        border = BorderStroke(1.dp, mint.primary.copy(alpha = 0.35f)),
                        modifier = full
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Filtered · ${rows.size} match${if (rows.size == 1) "" else "es"}",
                                color = mint.onSelected,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text("Clear", color = mint.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (period == ViewPeriod.CUSTOM) {
                    MintOutlineButton(
                        text = "Edit custom range (${range.first.date().pretty()} – ${range.last.date().pretty()})",
                        onClick = onOpenPeriod,
                        glyph = MintGlyph.CALENDAR,
                        modifier = full
                    )
                }
            }
        }

        if (showCalendar) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Calendar(day, rows, select, b.display.firstDay)
                    MintCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                        PairRow(day.pretty() + " · " + shown.size + " entries", "Memo") { memo = true }
                        b.memos[day.toEpochDay()]?.let { Small(it) }
                        Small("Day net   " + b.display.amount(shown.totals().surplus))
                    }
                }
            }
        }

        if (choosing && shown.isNotEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = mint.selected,
                    border = BorderStroke(1.dp, mint.primary.copy(alpha = 0.35f)),
                    modifier = full
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "${marked.size} selected",
                            color = mint.onSelected,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            MintGhostButton("All", { marked = shown.map { it.id }.toSet() })
                            MintGhostButton("Review", { review = true }, enabled = marked.isNotEmpty())
                            MintGhostButton("Done", { choosing = false; marked = emptySet() })
                        }
                    }
                }
            }
        }

        if (shown.isEmpty()) {
            item {
                MintCard(contentPadding = PaddingValues(24.dp)) {
                    Column(
                        full,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MintIconTile(
                            glyph = if (b.accounts.isEmpty()) MintGlyph.WALLET else MintGlyph.TRANSACTIONS,
                            size = 48.dp,
                            iconSize = 22.dp
                        )
                        Text(
                            if (b.accounts.isEmpty()) "Start with an account" else "No transactions here",
                            color = mint.text,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            if (b.accounts.isEmpty()) "Tap + below to create your first cash, bank, or mobile wallet account."
                            else "Tap + below to record a transaction, or switch the period above.",
                            color = mint.secondary,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        shown.groupBy { it.date }.forEach { (date, list) ->
            item(key = "grp_$date") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        full
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { select(date) }
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            b.display.day(date),
                            color = mint.secondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.2.sp
                        )
                        val daySurplus = list.totals().surplus
                        Text(
                            b.display.amount(daySurplus),
                            color = mint.secondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = amountStyle
                        )
                    }
                    MintCard {
                        list.forEachIndexed { idx, e ->
                            TransactionRow(
                                b = b,
                                e = e,
                                selected = e.id in marked,
                                compact = b.display.compact,
                                onClick = {
                                    if (choosing) marked = if (e.id in marked) marked - e.id else marked + e.id
                                    else open(e.id)
                                }
                            )
                            if (idx < list.lastIndex) {
                                MintDivider(Modifier.padding(horizontal = 14.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun TransactionRow(
    b: Book,
    e: Entry,
    selected: Boolean,
    compact: Boolean,
    onClick: () -> Unit
) {
    val sign = when (e.type) {
        Type.TRANSFER -> "→ "
        Type.EXPENSE -> "− "
        Type.ADJUSTMENT -> if (e.decrease) "− " else "+ "
        else -> "+ "
    }
    val amountColor = when {
        e.type == Type.TRANSFER -> mint.transfer
        b.display.highlights && sign == "+ " -> mint.income
        else -> mint.text
    }
    val badgeTint = when {
        e.type == Type.TRANSFER -> mint.transfer
        sign == "+ " && b.display.highlights -> mint.income
        else -> mint.primary
    }
    Row(
        full
            .defaultMinSize(minHeight = if (compact) 52.dp else 62.dp)
            .background(if (selected) mint.selected else Color.Transparent)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 14.dp, vertical = if (compact) 8.dp else 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(if (compact) 36.dp else 40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) mint.primary else mint.inset)
                .border(1.dp, mint.divider.copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                MintIcon(MintGlyph.CHECK, size = 17.dp, tint = mint.onPrimary)
            } else {
                Text(
                    b.title(e).take(1).uppercase(),
                    color = badgeTint,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (e.star) {
                    MintIcon(MintGlyph.BOOKMARK_FILLED, size = 13.dp, tint = mint.primary)
                }
                Text(
                    b.title(e),
                    color = mint.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (e.note.isNotBlank()) {
                Text(
                    e.note,
                    color = mint.secondary,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                sign + b.display.amount(e.amount),
                color = amountColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                style = amountStyle,
                maxLines = 1,
                softWrap = false
            )
            Text(
                b.account(e.account).name + " · " + b.display.time(e.minute),
                color = mint.secondary,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End
            )
        }
    }
}

@Composable private fun Calendar(date: LocalDate, rows: List<Entry>, select: (LocalDate) -> Unit, firstDay: Int) {
    val start = date.withDayOfMonth(1)
    val offset = Math.floorMod(start.dayOfWeek.value - firstDay, 7)
    val days = rows.map { it.date }.toSet()
    MintCard(contentPadding = PaddingValues(14.dp)) {
        Row(full.padding(bottom = 6.dp)) {
            "MTWTFSSMTWTFSS".substring(firstDay - 1, firstDay + 6).forEach {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(it.toString(), color = mint.secondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        repeat((date.lengthOfMonth() + offset + 6) / 7) { week ->
            Row(full) {
                repeat(7) { index ->
                    val d = start.plusDays((week * 7 + index - offset).toLong())
                    val inMonth = d.month == date.month
                    val chosen = inMonth && d == date
                    Box(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp)
                            .clip(CircleShape)
                            .background(if (chosen) mint.primary else Color.Transparent)
                            .clickable(inMonth) { select(d) }
                            .semantics {
                                if (inMonth) {
                                    selected = chosen
                                    contentDescription = d.pretty() + (if (chosen) " selected" else "") + (if (d in days) " has transactions" else "")
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (inMonth) {
                            Text(
                                d.dayOfMonth.toString(),
                                color = if (chosen) mint.onPrimary else mint.text,
                                fontSize = 13.sp,
                                fontWeight = if (chosen || d in days) FontWeight.SemiBold else FontWeight.Normal,
                                style = amountStyle
                            )
                            if (!chosen && d in days) {
                                Box(
                                    Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 4.dp)
                                        .size(4.5.dp)
                                        .clip(CircleShape)
                                        .background(mint.primary)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
