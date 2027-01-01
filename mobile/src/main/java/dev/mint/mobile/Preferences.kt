package dev.mint.mobile

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.font.FontWeight
import dev.mint.ledger.*

@Composable fun Preferences(vm:MintModel,b:Book,close:()->Unit){
    var opts by remember{mutableStateOf(b.display)}
    var theme by remember{mutableStateOf(b.theme)}
    val active=b.accounts.filter{!it.archived && b.fx.unit(it.id)=="BDT"}
    val types=listOf(Type.EXPENSE,Type.INCOME,Type.TRANSFER)
    val modes=listOf("System","Light","Dark")
    Sheet(close){
        Heading("Display & defaults")
        Small("Appearance changes never alter financial records or calculations.")
        Small("Theme")
        Pills(modes,modes.indexOf(theme).coerceAtLeast(0)){theme=modes[it]}
        ThemePreviewRow(opts)
        HorizontalDivider(color=colors.outlineVariant)
        Small("Startup screen")
        Pills(listOf("Transactions","Stats","Accounts","More"),opts.start){opts=opts.copy(start=it)}
        Small("New entries")
        Pills(types.map{it.pretty()},types.indexOf(opts.type)){opts=opts.copy(type=types[it])}
        Pills(listOf("Last used")+active.map{it.name},1+active.indexOfFirst{it.id==opts.defaultAccount}){
            opts=opts.copy(defaultAccount=active.getOrNull(it-1)?.id.orEmpty())
        }
        HorizontalDivider(color=colors.outlineVariant)
        Small("Financial week begins")
        Pills(listOf("Mon","Tue","Wed","Thu","Fri","Sat","Sun"),opts.firstDay-1){opts=opts.copy(firstDay=it+1)}
        val today=now().toLocalDate()
        val range=window(today,ViewPeriod.WEEK,0,0,opts.firstDay)
        Small("Current week · "+opts.day(range.first.date())+" – "+opts.day(range.last.date()))
        Small("Date format")
        Pills(listOf("Written","Day first","ISO"),opts.dateStyle){opts=opts.copy(dateStyle=it)}
        HorizontalDivider(color=colors.outlineVariant)
        Small("Privacy, density & formatting")
        Check("Compact transaction rows",opts.compact){opts=opts.copy(compact=it)}
        Check("Highlight incoming payments",opts.highlights){opts=opts.copy(highlights=it)}
        Check("Mask amounts on history and account lists",opts.mask){opts=opts.copy(mask=it)}
        Small("Details, reports and editors still show values.")
        Check("Always show poisha",opts.fixed){opts=opts.copy(fixed=it)}
        Check("12-hour clock",opts.clock12){opts=opts.copy(clock12=it)}
        Check("Previous month summary in reminders",opts.monthly){opts=opts.copy(monthly=it)}
        Panel{
            Text("Formatting preview",fontWeight=FontWeight.SemiBold)
            Small(opts.day(today)+" · "+opts.time(815)+" · "+opts.amount(120000))
        }
        ShortcutSummaryPanel()
        Button({val reviewed=opts;val chosenTheme=theme;vm.change({it.copy(display=reviewed,theme=chosenTheme)},close)},full){Text("Save preferences")}
        TextButton({vm.change({it.copy(display=DisplayOptions(),theme="System")},close)},full){Text("Restore Mint defaults")}
    }
}
