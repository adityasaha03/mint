package dev.mint.mobile

import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.text.font.FontWeight
import dev.mint.ledger.*

@Composable fun Preferences(vm: MintModel, b: Book, close: () -> Unit) {
    var opts by remember { mutableStateOf(b.display) }
    var theme by remember { mutableStateOf(b.theme) }
    val active = b.accounts.filter { !it.archived && b.fx.unit(it.id) == "BDT" }
    val types = listOf(Type.EXPENSE, Type.INCOME, Type.TRANSFER)
    val modes = listOf("System", "Light", "Dark")
    Sheet(close) {
        Heading("Display & defaults")
        Small("Appearance changes never alter financial records or calculations.")
        MintSectionLabel("Theme")
        MintSegmentControl(modes, modes.indexOf(theme).coerceAtLeast(0), onSelect = { theme = modes[it] })
        ThemePreviewRow(opts)
        MintDivider()
        MintSectionLabel("Startup screen")
        MintSegmentControl(listOf("Transactions", "Stats", "Accounts", "More"), opts.start, onSelect = { opts = opts.copy(start = it) })
        MintSectionLabel("New entries")
        MintSegmentControl(types.map { it.pretty() }, types.indexOf(opts.type), onSelect = { opts = opts.copy(type = types[it]) })
        Pills(listOf("Last used") + active.map { it.name }, 1 + active.indexOfFirst { it.id == opts.defaultAccount }) {
            opts = opts.copy(defaultAccount = active.getOrNull(it - 1)?.id.orEmpty())
        }
        MintDivider()
        MintSectionLabel("Financial week begins")
        Pills(listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"), opts.firstDay - 1) { opts = opts.copy(firstDay = it + 1) }
        val today = now().toLocalDate()
        val range = window(today, ViewPeriod.WEEK, 0, 0, opts.firstDay)
        Small("Current week · " + opts.day(range.first.date()) + " – " + opts.day(range.last.date()))
        MintSectionLabel("Date format")
        MintSegmentControl(listOf("Written", "Day first", "ISO"), opts.dateStyle, onSelect = { opts = opts.copy(dateStyle = it) })
        MintDivider()
        MintSectionLabel("Privacy, density & formatting")
        Check("Compact transaction rows", opts.compact) { opts = opts.copy(compact = it) }
        Check("Highlight incoming payments", opts.highlights) { opts = opts.copy(highlights = it) }
        Check("Mask amounts on history and account lists", opts.mask) { opts = opts.copy(mask = it) }
        Small("Details, reports and editors still show values.")
        Check("Always show poisha", opts.fixed) { opts = opts.copy(fixed = it) }
        Check("12-hour clock", opts.clock12) { opts = opts.copy(clock12 = it) }
        Check("Previous month summary in reminders", opts.monthly) { opts = opts.copy(monthly = it) }
        Panel {
            Text("Formatting preview", color = mint.text, fontWeight = FontWeight.SemiBold)
            Small(opts.day(today) + " · " + opts.time(815) + " · " + opts.amount(120000))
        }
        ShortcutSummaryPanel()
        MintButton(
            text = "Save preferences",
            onClick = {
                val reviewed = opts
                val chosenTheme = theme
                vm.change({ it.copy(display = reviewed, theme = chosenTheme) }, close)
            },
            modifier = full
        )
        MintGhostButton(
            text = "Restore Mint defaults",
            onClick = { vm.change({ it.copy(display = DisplayOptions(), theme = "System") }, close) },
            modifier = full
        )
    }
}
