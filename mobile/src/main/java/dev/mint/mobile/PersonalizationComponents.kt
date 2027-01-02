package dev.mint.mobile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.mint.ledger.DisplayOptions

data class MintIconChoice(val id: String, val label: String, val icon: ImageVector)

/**
 * Generic bundled Material icon choices using material-icons-core only
 * (zero remote image assets or proprietary brand artwork).
 */
object MintIconCatalog {
    val accountIcons = listOf(
        MintIconChoice("wallet", "Wallet", Icons.Default.AccountBox),
        MintIconChoice("bank", "Bank", Icons.Default.Home),
        MintIconChoice("savings", "Savings", Icons.Default.Lock),
        MintIconChoice("card", "Card", Icons.Default.Star),
        MintIconChoice("cash", "Cash", Icons.Default.CheckCircle),
        MintIconChoice("shared", "Shared", Icons.Default.Person),
        MintIconChoice("reserve", "Reserve", Icons.Default.Favorite),
        MintIconChoice("other", "Other", Icons.Default.Place)
    )
    val categoryIcons = listOf(
        MintIconChoice("shopping", "Shopping", Icons.Default.ShoppingCart),
        MintIconChoice("housing", "Housing", Icons.Default.Home),
        MintIconChoice("transport", "Transport", Icons.Default.Place),
        MintIconChoice("mobile", "Mobile", Icons.Default.Phone),
        MintIconChoice("health", "Health", Icons.Default.Favorite),
        MintIconChoice("education", "Education", Icons.Default.Create),
        MintIconChoice("bills", "Bills", Icons.Default.DateRange),
        MintIconChoice("services", "Services", Icons.Default.Build),
        MintIconChoice("family", "Family", Icons.Default.Person),
        MintIconChoice("general", "General", Icons.Default.Star)
    )
    val subscriptionIcons = listOf(
        MintIconChoice("recurring", "Recurring", Icons.Default.Refresh),
        MintIconChoice("media", "Media", Icons.Default.PlayArrow),
        MintIconChoice("alerts", "Service", Icons.Default.Notifications),
        MintIconChoice("mail", "Mail & cloud", Icons.Default.Email),
        MintIconChoice("membership", "Membership", Icons.Default.Star),
        MintIconChoice("telecom", "Telecom", Icons.Default.Phone),
        MintIconChoice("schedule", "Annual plan", Icons.Default.DateRange)
    )
}

data class MintAccentChoice(
    val id: String,
    val name: String,
    val lightPrimary: Color,
    val lightTint: Color,
    val darkPrimary: Color,
    val darkTint: Color
)

val mintAccentChoices = listOf(
    MintAccentChoice("mint", "Mint (Default)", Color(0xff006B50), Color(0xffD5F6E8), Color(0xff65E6B9), Color(0xff153E32)),
    MintAccentChoice("teal", "Deep Teal", Color(0xff005F6B), Color(0xffD4F1F4), Color(0xff6ADCE8), Color(0xff12393F)),
    MintAccentChoice("slate", "Slate", Color(0xff2D3B37), Color(0xffE1E8E6), Color(0xffC8D8D2), Color(0xff273430)),
    MintAccentChoice("cobalt", "Cobalt", Color(0xff23519E), Color(0xffDCE8FA), Color(0xff94BFFF), Color(0xff1A3257)),
    MintAccentChoice("indigo", "Indigo", Color(0xff583A96), Color(0xffEAE2FA), Color(0xffC7ACFF), Color(0xff302054))
)

/** Isolated reusable icon picker ready for account, category, or subscription persistence. */
@Composable fun IconPickerSection(
    title: String,
    choices: List<MintIconChoice>,
    selectedId: String,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Small(title)
        Row(full.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { item ->
                val chosen = item.id == selectedId
                Surface(
                    onClick = { onSelect(item.id) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (chosen) mint.selected else mint.inset,
                    contentColor = if (chosen) mint.onSelected else mint.text,
                    border = BorderStroke(1.dp, if (chosen) mint.primary else mint.divider),
                    modifier = Modifier.defaultMinSize(minHeight = 46.dp).semantics {
                        selected = chosen
                        role = Role.RadioButton
                        contentDescription = item.label
                    }
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(item.icon, null, modifier = Modifier.size(18.dp))
                        Text(item.label, fontSize = 13.sp, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

/** Isolated reusable accent color picker with Mint defaults restoration. */
@Composable fun AccentColorPicker(
    selectedId: String,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Small("Accent palette")
        Row(full.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            mintAccentChoices.forEach { choice ->
                val chosen = choice.id == selectedId
                Surface(
                    onClick = { onSelect(choice.id) },
                    shape = RoundedCornerShape(24.dp),
                    color = if (chosen) mint.selected else mint.inset,
                    contentColor = if (chosen) mint.onSelected else mint.text,
                    border = BorderStroke(1.dp, if (chosen) mint.primary else mint.divider),
                    modifier = Modifier.defaultMinSize(minHeight = 46.dp).semantics {
                        selected = chosen
                        role = Role.RadioButton
                        contentDescription = choice.name
                    }
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(14.dp).background(choice.lightPrimary, CircleShape))
                        Text(choice.name, fontSize = 13.sp, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

/**
 * Dual-theme preview of category-first transaction rows using live DisplayOptions formatting.
 */
@Composable fun ThemePreviewRow(opts: DisplayOptions, accentId: String = "mint") {
    val accent = mintAccentChoices.find { it.id == accentId } ?: mintAccentChoices.first()
    Row(full, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ThemePreviewCard("Light", false, opts, accent, Modifier.weight(1f))
        ThemePreviewCard("Dark", true, opts, accent, Modifier.weight(1f))
    }
}

@Composable private fun ThemePreviewCard(
    label: String,
    dark: Boolean,
    opts: DisplayOptions,
    accent: MintAccentChoice,
    modifier: Modifier = Modifier
) {
    val pal = if (dark) MintDarkPalette else MintLightPalette
    val primary = if (dark) accent.darkPrimary else accent.lightPrimary
    val rowPad = if (opts.compact) 3.dp else 6.dp
    Surface(shape = RoundedCornerShape(14.dp), color = pal.surface, border = BorderStroke(1.dp, pal.divider), modifier = modifier) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(rowPad)) {
            Text(label, color = pal.secondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Box(full.height(1.dp).background(pal.divider))
            Row(full, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 4.dp)) {
                    Text("Food", color = pal.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Chicken biryani", color = pal.secondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("− " + opts.amount(45000), color = pal.text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, style = amountStyle, maxLines = 1, softWrap = false)
            }
            Box(full.height(1.dp).background(pal.divider))
            Row(full, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Entertainment", color = pal.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("− " + opts.amount(10000), color = pal.text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, style = amountStyle, maxLines = 1, softWrap = false)
            }
            Box(full.height(1.dp).background(pal.divider))
            Row(full, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Tuition", color = pal.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("+ " + opts.amount(800000), color = if (opts.highlights) primary else pal.text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, style = amountStyle, maxLines = 1, softWrap = false)
            }
        }
    }
}

/**
 * Isolated widget appearance selector for future persistence wiring.
 * Preserves Mint's strict privacy guarantee (launcher widget never displays financial balances).
 */
@Composable fun WidgetAppearanceControl(
    mode: String,
    onSelect: (String) -> Unit
) {
    val options = listOf("Mint dark", "Light opaque", "Follow system")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Small("Launcher widget backing (privacy-safe · no balances shown)")
        MintSegmentControl(options, options.indexOf(mode).coerceAtLeast(0), onSelect = { onSelect(options[it]) })
    }
}

/**
 * Read-only summary of currently registered Android launcher shortcuts (res/xml/shortcuts.xml).
 */
@Composable fun ShortcutSummaryPanel() {
    Panel {
        Text("Home-screen shortcuts & widget", color = mint.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Small("Long-press the Mint app icon for Expense, Income, or Transfer shortcuts. Add the Mint launcher widget for privacy-safe quick navigation without exposing balances.")
    }
}
