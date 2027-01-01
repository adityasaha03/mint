package dev.mint.mobile

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.mint.ledger.*
import kotlinx.coroutines.*

@Composable fun Accounts(vm:MintModel,b:Book){
    var filter by remember{mutableIntStateOf(0)}
    var editing by remember{mutableStateOf<Account?>(null)}
    var show by remember{mutableStateOf(false)}
    var card by remember{mutableStateOf("")}
    val balances=remember(b){b.balances()}
    PairRow("Accounts","+ Add"){editing=null;show=true}
    Small("Net worth")
    Heading(b.display.amount(b.worth()))
    Pills(listOf("All","Assets","Liabilities","Archived"),filter){filter=it}
    LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp)){
        val rows=b.accounts.filter{a->b.loans.none{it.id==a.id}}.filter{when(filter){
            1->!it.archived && !it.kind.liability
            2->!it.archived && it.kind.liability
            3->it.archived
            else->!it.archived
        }}
        if(rows.isEmpty())item{Panel{
            Text("No accounts in this view",fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold)
            Small("Switch filters or tap + Add to create a cash, bank, wallet or card account.")
        }}
        items(rows,key={it.id}){a->
            Surface(onClick={editing=a;show=true},shape=shape,color=colors.surface,
                border=BorderStroke(1.dp,colors.outlineVariant),modifier=full){
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                    PairRow(a.name,b.display.amount(balances.getValue(a.id)))
                    if(!b.display.mask && b.fx.unit(a.id)!="BDT")Small(b.fx.unit(a.id)+" "+b.nativeBalance(a.id)+" · current "+(b.valuation(a.id)?.let(::money)?:"Missing FX"))
                    Small(listOf(a.kind.pretty(),a.group).filter{it.isNotBlank()}.joinToString(" · "))
                    if(a.kind==Kind.CARD && !a.archived){
                        val view=remember(b,a){b.cards.find{it.account==a.id}?.let{b.cardView(a.id)}}
                        val active=view?.reviews?.firstOrNull()
                        PairRow("Statements",active?.let{b.display.amount(it.remaining)+" due"}?:"Set up"){card=a.id}
                        if(view!=null && view.available<0)Text("Over limit by "+b.display.amount(-view.available),color=colors.error,fontSize=13.sp)
                        if(active?.overdue==true)Text("Payment overdue",color=colors.error,fontSize=13.sp)
                    }
                }
            }
        }
    }
    if(show)AccountEdit(vm,b,editing){show=false}
    b.accounts.find{it.id==card && !it.archived && it.kind==Kind.CARD}?.let{
        CardSheet(vm,b,it){card=""}
    }
}

@Composable fun AccountEdit(vm:MintModel,b:Book,a:Account?,close:()->Unit){
    var name by remember{mutableStateOf(a?.name.orEmpty())}
    var kind by remember{mutableStateOf(a?.kind ?: Kind.CASH)}
    var reviewOpening by remember{mutableStateOf(false)}
    var group by remember{mutableStateOf(a?.group.orEmpty())}
    var day by remember{mutableLongStateOf(a?.day ?: now().toLocalDate().toEpochDay())}
    var amount by remember{mutableStateOf(a?.let{decimal(if(it.kind.liability)-it.opening else it.opening)} ?: "0")}
    var review by remember{mutableStateOf(false)}
    var reported by remember{mutableStateOf("")}
    var reason by remember{mutableStateOf("")}
    var confirm by remember{mutableStateOf(false)}
    Sheet(close){
        Heading(if(a==null)"New account" else "Account details")
        Field("Name",name){name=it}
        Pills(Kind.entries.map{it.pretty()},kind.ordinal){kind=Kind.entries[it]}
        Field("Group (optional)",group){group=it}
        Field(if(kind.liability)"Opening debt" else "Opening balance",amount){amount=it}
        Small("Opening date")
        DateButton(day){day=it}
        val changedOpening=a!=null && (a.day!=day || amount!=decimal(if(a.kind.liability)-a.opening else a.opening))
        if(changedOpening)Check("Recalculate balances from this opening value and date",reviewOpening){reviewOpening=it}
        Button({
            vm.change({book->
                val initial=calculate(amount)
                require(initial>=0){"Enter a non-negative opening value"}
                require(day<=now().toLocalDate().toEpochDay()){"Opening date cannot be in the future"}
                require(a==null || kind.liability==a.kind.liability || book.history.none{a.id in it.legs()}){"Cannot change asset or debt classification with linked entries"}
                book.save(Account(name.trim(),kind,if(kind.liability)-initial else initial,day,group.trim(),a?.archived?:false,a?.id?:id()))
            },close)
        },full,enabled=!vm.busy && (!changedOpening || reviewOpening)){Text("Save account")}
        if(a!=null){
            PairRow(if(a.archived)"Restore" else "Archive","›"){vm.change({it.save(a.copy(archived=!a.archived))},close)}
            PairRow("Move to top","↑"){vm.change({it.copy(accounts=listOf(a)+(it.accounts-a))},close)}
            val balance=b.balances().getValue(a.id)
            PairRow("Check balance",money(balance)){review=!review}
            if(review){
                Field(if(a.kind.liability)"Actual debt" else "Actual balance",reported){reported=it;confirm=false}
                Field("Reason for adjustment",reason){reason=it;confirm=false}
                val target=runCatching{val v=calculate(reported);if(a.kind.liability)Math.negateExact(v) else v}.getOrNull()
                val difference=target?.let{runCatching{Math.subtractExact(it,balance)}.getOrNull()}
                if(difference!=null){
                    Small("Account change   "+money(difference))
                    Check("I reviewed this adjustment",confirm){confirm=it}
                    Button({vm.change({it.reconcile(a.id,now().toLocalDate().toEpochDay(),target,reason,confirm)},close)},
                        enabled=confirm && reason.isNotBlank() && difference!=0L){Text("Apply adjustment")}
                }
            }
        }
    }
}

@Composable fun CategoryEdit(vm:MintModel,b:Book,c:Category?,initial:Type,close:()->Unit){
    var name by remember{mutableStateOf(c?.name.orEmpty())}
    var parent by remember{mutableStateOf(c?.parent)}
    var type by remember{mutableStateOf(initial)}
    var merge by remember{mutableStateOf<Category?>(null)}
    val choices=b.categories.filter{it.type==type && it.id!=c?.id && !it.archived}
    val parents=choices.filter{it.parent==null}
    Sheet(close){
        Heading(if(c==null)"New category" else "Edit category")
        Field("Name",name){name=it}
        if(c==null)Pills(listOf("Expense","Income"),type.ordinal){type=Type.entries[it];parent=null}
        Small("Parent category")
        Pills(listOf("None")+parents.map{it.name},parents.indexOfFirst{it.id==parent}+1){parent=parents.getOrNull(it-1)?.id}
        Button({vm.change({it.save(Category(name.trim(),type,parent,c?.archived?:false,c?.id?:id()))},close)},full){Text("Save category")}
        if(c!=null){
            PairRow(if(c.archived)"Restore" else "Archive","›"){vm.change({it.save(c.copy(archived=!c.archived))},close)}
            PairRow("Move to top","↑"){vm.change({it.copy(categories=listOf(c)+(it.categories-c))},close)}
            Small("Merge into")
            Pills(choices.map{b.label(it.id)},choices.indexOf(merge)){merge=choices[it]}
            merge?.let{to->
                val count=b.current.count{it.category==c.id || c.id in it.split}
                Small("Reassign $count records and archive "+c.name)
                Button({vm.change({it.merge(c.id,to.id)},close)}){Text("Confirm merge")}
            }
        }
    }
}

@Composable fun More(vm:MintModel,b:Book,choose:(Boolean)->Unit,open:(String)->Unit,resume:(Form)->Unit){
    var editing by remember{mutableStateOf<Category?>(null)}
    var show by remember{mutableStateOf(false)}
    var section by remember{mutableStateOf("")}
    Heading("More")
    if(section=="preferences")Preferences(vm,b){section=""}
    if(section=="Currencies")FxSheet(vm,b){section=""}
    LazyColumn(verticalArrangement=Arrangement.spacedBy(5.dp)){
        item{
            PcSettings(vm)
            HorizontalDivider(color=colors.outlineVariant)
            Small("Planning")
            Planning(vm,b)
            HorizontalDivider(color=colors.outlineVariant)
            Small("Tools & preferences")
            val host=androidx.activity.compose.LocalActivity.current as MainActivity
            PairRow("SMS review",if(b.inbox.pending==0)"Open" else b.inbox.pending.toString()){vm.openSms=true}
            PairRow("Categories",b.categories.size.toString()){section=if(section=="Categories")"" else "Categories"}
            PairRow("Currencies",b.fx.reporting){section="Currencies"}
            PairRow("Import history","CSV · TSV · TXT · XLSX"){host.importHistory()}
            PairRow("Display & defaults","Preferences"){section="preferences"}
            Small("Appearance")
            val modes=listOf("System","Light","Dark")
            Pills(modes,modes.indexOf(b.theme)){i->vm.change({it.copy(theme=modes[i])})}
            b.draft?.let{PairRow("Resume draft","›"){resume(it)}}
        }
        if(section=="Categories"){
            item{TextButton({editing=null;show=true}){Text("+ New category")}}
            items(b.categories){c->PairRow(b.label(c.id),if(c.archived)"Archived" else c.type.pretty()){editing=c;show=true}}
        }
        listOf("Plans","Bookmarks","Trash").forEach{name->
            val matches=b.current.filter{when(name){
                "Trash"->it.status==Status.TRASH
                "Plans"->it.status==Status.PLANNED
                else->it.star && it.status!=Status.TRASH
            }}
            item{PairRow(name,matches.size.toString()){section=if(section==name)"" else name}}
            if(section==name)items(matches){e->PairRow(b.title(e)+" · "+e.date.pretty(),money(e.amount)){open(e.id)}}
        }
        item{
            HorizontalDivider()
            val activity=androidx.activity.compose.LocalActivity.current as MainActivity
            val scope=rememberCoroutineScope()
            var status by remember{mutableStateOf(AutomaticBackup.status(activity))}
            PairRow("Automatic backups",status){section=if(section=="backups")"" else "backups";status=AutomaticBackup.status(activity)}
            if(section=="backups"){
                Small("Only verified backups are listed. Removing Mint deletes private data. Keep your password and copies outside the app.")
                AutomaticBackup.history(activity).forEach{Small(it)}
                PairRow("Choose device or USB folder","Configure"){activity.selectFolder()}
                if(status!="Off")PairRow("Disable automatic backups","Keep files"){scope.launch{
                    runCatching{withContext(Dispatchers.IO){AutomaticBackup.disable(activity)}}.onFailure{vm.error="Could not disable backups"}
                    status=AutomaticBackup.status(activity)
                }}
            }
            var check by remember(b.sequence){mutableStateOf("Run check")}
            PairRow("Ledger and file integrity",check){
                if(check!="Checking…"){
                    check="Checking…"
                    scope.launch{
                        check=try{
                            withContext(Dispatchers.IO){
                                val snapshot=Storage(activity).read().verified()
                                require(snapshot.sequence==b.sequence)
                                val files=snapshot.files()
                                val receipts=Receipts(java.io.File(activity.filesDir,"receipts"))
                                files.forEach{receipts.read(it).fill(0)}
                                require(snapshot.balances()==b.balances())
                                "Checked · "+files.size+" files"
                            }
                        }catch(_:Exception){"Check failed · keep backup"}
                    }
                }
            }
            PairRow("Encrypted backup","Export"){choose(true)}
            PairRow("Restore backup","Preview"){choose(false)}
            Small("Choose local device storage. Keep the password separate. Backups cannot be recovered without it.")
            PairRow("Lock Mint","›"){vm.endSession()}
            Small("Mint 0.7 · Preview")
        }
    }
}

@Composable fun Files(vm:MintModel,b:Book){
    vm.file?.let{(_,save)->
        var password by remember{mutableStateOf("")}
        var repeat by remember{mutableStateOf("")}
        Sheet({if(!vm.busy)vm.cancelFile()}){
            Heading(if(save)"Encrypt backup" else "Inspect backup")
            OutlinedTextField(password,{password=it},full,label={Text("Password · 10+ characters")},singleLine=true,visualTransformation=PasswordVisualTransformation())
            if(save)OutlinedTextField(repeat,{repeat=it},full,label={Text("Repeat password")},singleLine=true,visualTransformation=PasswordVisualTransformation())
            Button({vm.transferFile(password.toCharArray())},enabled=!vm.busy && password.length>=10 && (!save || password==repeat)){
                Text(if(vm.busy)"Working…" else if(save)"Export" else "Preview")
            }
        }
    }
    vm.staged?.let{incoming->
        var agreed by remember{mutableStateOf(false)}
        Sheet({if(!vm.busy)vm.staged=null}){
            Heading("Review restore")
            Small("Saved SMS sources will be off. Review them before enabling intake. Desktop session receipts and scan cursors are excluded.")
            Small("Files · "+incoming.files().size+" · Schedules · "+incoming.rules.size+" · Quotes · "+incoming.fx.quotes.size)
            Small("Current ledger · "+b.posted.size+" entries · "+money(b.worth()))
            Small("Backup · "+incoming.posted.size+" entries · "+incoming.history.size+" revisions")
            val balances=incoming.balances()
            incoming.accounts.forEach{a->PairRow(a.name,money(balances.getValue(a.id)))
                    if(incoming.fx.unit(a.id)!="BDT")Small(incoming.fx.unit(a.id)+" "+incoming.nativeBalance(a.id)+" · current "+(incoming.valuation(a.id)?.let(::money)?:"Missing FX"))
            }
            PairRow("Net worth",money(incoming.worth()))
            Check("Replace this device’s ledger and draft",agreed){agreed=it}
            val host=androidx.compose.ui.platform.LocalContext.current
            Button({endPc(host);vm.change({require(it.sequence==vm.stagedRevision){"Ledger changed. Preview again."};incoming}){vm.staged=null}},enabled=agreed && !vm.busy){Text("Replace ledger")}
        }
    }
}
