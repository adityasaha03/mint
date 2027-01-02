package dev.mint.mobile

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import dev.mint.ledger.*
import kotlinx.coroutines.*
import java.time.ZoneId

private fun Signal.summary()=listOf(label,type?.pretty()?:"Unknown direction",
    amount?.let{if(currency=="BDT")money(it) else currency+" "+decimal(it)}?:"Check amount",merchant).filter{it.isNotBlank()}.joinToString(" · ")

@Composable fun SmsSheet(vm:MintModel,b:Book,edit:(Form)->Unit){
    var tab by remember{mutableIntStateOf(if(vm.sharedText.isBlank())0 else 3)}
    fun close(){vm.sharedText="";vm.openSms=false}
    Sheet(::close){
        Heading("SMS review")
        val n=b.inbox.pending
        Pills(listOf(if(n==0)"Pending" else "Pending $n","Confirmed","Ignored","Test & add","Sources","Rules"),tab){tab=it}
        if(vm.error.isNotEmpty())Small(vm.error)
        when(tab){
            3->TestMessage(vm,b){edit(it);close()}
            4->Sources(vm,b)
            5->RuleEditor(vm,b)
            else->{
                val items=b.inbox.items.asReversed().filter{when(it.state){
                    Review.PENDING->tab==0
                    Review.IGNORED,Review.UNDONE->tab==2
                    else->tab==1
                }}
                if(items.isEmpty())Small(if(tab==0)"No pending alerts. Select a service in Sources or test a shared message." else "No records yet.")
                var limit by remember(tab){mutableIntStateOf(25)}
                items.take(limit).forEach{s->key(s.id){
                    HorizontalDivider()
                    var show by remember{mutableStateOf(false)}
                    PairRow(s.summary(),if(show)"−" else "+"){show=!show}
                    Small(s.day.date().pretty()+" · "+s.minute.time()+" · "+s.state.pretty())
                    if(s.link!=null)b.discrepancy(s)?.takeIf{it!=0L}?.let{Small("Reported minus ledger at event time · "+money(it)+". Review missing or duplicate payments.")}
                    if(show)SignalDetail(vm,b,s){edit(it);close()}
                }}
                if(items.size>limit)TextButton({limit+=25}){Text("Show more")}
            }
        }
        TextButton(::close){Text("Close")}
    }
}
@Composable private fun SignalDetail(vm:MintModel,b:Book,s:Signal,edit:(Form)->Unit){
    val account=b.accounts.find{it.id==s.account && !it.archived}
    Small((account?.name?:"Choose account")+" · "+s.basis+if(s.inferredTime)" · Receipt time" else " · Message time")
    Small(listOf(s.external,s.reference,s.suffix).filter{it.isNotBlank()}.joinToString(" · "))
    if(s.fee>0)Small("Fee "+money(s.fee))
    s.balance?.let{Small("Reported balance "+decimal(it)+" "+s.currency)}
    if(s.state==Review.AUTO)Button({vm.change({it.undoSignal(s.id)})}){Text("Undo automatic posting")}
    if(s.state!=Review.PENDING)return
    var search by remember{mutableStateOf("")}
    var all by remember{mutableStateOf(false)}
    if(s.uncertain)Small("Verify all fields before saving.")
    val matches=b.candidates(s)
    TextButton({all=!all}){Text("Find an existing entry")}
    if(all)Field("Search titles, notes or amount",search){search=it}
    val rows=if(all)b.posted.asReversed().filter{(b.title(it)+" "+it.note+" "+decimal(it.amount)+" "+it.reference).contains(search,true)} else matches
    rows.take(20).forEach{e->
        TextButton({vm.change({it.linkSignal(s.id,e.id)})}){Text("Link · "+e.date.pretty()+" · "+b.title(e)+" · "+money(e.amount))}
    }
    b.counterparts(s).forEach{p->
        TextButton({vm.change({it.pairSignals(s.id,p.id)})}){Text("Confirm one transfer with "+p.summary()+" · fee "+money(maxOf(s.fee,p.fee)))}
    }
    fun start(purchase:Entry?=null){
        val type=if(purchase!=null)Type.REFUND else s.type?:Type.EXPENSE
        val row=Entry(purchase?.account?:account?.id.orEmpty(),type,s.amount?:0,s.day,s.minute,
            category=purchase?.category?:s.category,destination=s.other,fee=s.fee,purchase=purchase?.id,
            note=s.merchant,merchant=s.merchant,reference=s.external.ifBlank{s.reference},tags=s.tags)
        edit(row.form().copy(signalId=s.id,expression=s.amount?.let(::decimal).orEmpty()))
    }
    if(b.draft!=null)Small("Resume or discard your existing draft first.")
    else if(s.currency!="BDT")Small("Convert manually and link your entry.")
    else if(s.type==Type.REFUND){
        Small("Select the original purchase. Search above to narrow the list.")
        b.posted.asReversed().filter{it.type==Type.EXPENSE && it.day<=s.day && (account==null || it.account==account.id) &&
            (b.title(it)+" "+it.note+" "+decimal(it.amount)).contains(search,true)}.take(20).forEach{e->
            TextButton({start(e)}){Text("Refund · "+b.title(e)+" · "+money(e.amount)+" · "+e.date.pretty())}
        }
    }else if(b.accounts.any{!it.archived})Button({start()}){Text("Edit and confirm")}
    TextButton({vm.change({it.ignoreSignal(s.id)})}){Text("Ignore")}
}
@Composable private fun TestMessage(vm:MintModel,b:Book,edit:(Form)->Unit){
    var text by remember{mutableStateOf(vm.sharedText)}
    var sender by remember{mutableStateOf("")}
    var result by remember{mutableStateOf<Signal?>(null)}
    var message by remember{mutableStateOf("")}
    Small("Only selected senders can create proposals. The sample stays on this phone.")
    Field("Sender",sender){sender=it;result=null}
    Field("Shared message or sample",text){text=it;result=null}
    TextButton({
        result=b.interpret(sender,text,System.currentTimeMillis(),Channel.SHARED)
        message=if(result==null)"No eligible payment found." else ""
    }){Text("Preview message")}
    result?.let{s->
        Small(s.summary()+" · "+s.basis+" · "+(s.category?.let{b.label(it)}?:"Uncategorized"))
        Button({vm.change({it.intake(s)}){text="";result=null;vm.sharedText="";message="Checked for duplicates. See Pending."}}){Text("Add to review")}
    }
    Small(message)
    HorizontalDivider()
    var quick by remember{mutableStateOf("")}
    Field("Quick draft · coffee 120",quick){quick=it}
    VoiceDraft{quick=it}
    TextButton({runCatching{b.quickDraft(quick)}.onSuccess(edit).onFailure{message="Add an account and try coffee 120."}},enabled=b.draft==null){Text("Open transaction form")}
}

@Composable private fun Sources(vm:MintModel,b:Book){
    val c=LocalContext.current
    val prefs=c.access()
    var receiving by remember{mutableStateOf(c.receiving())}
    var reading by remember{mutableStateOf(c.reading())}
    var listen by remember{mutableStateOf(prefs.getBoolean("notifications",false))}
    val receive=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){ok->
        receiving=ok;prefs.edit().putBoolean("receive",ok).apply()
    }
    val read=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){ok->
        reading=ok;prefs.edit().putBoolean("read",ok).apply()
        if(ok)c.queueScan()
    }
    var current by remember{mutableStateOf<Service?>(null)}
    Small("Choose a service first. Permissions are optional. Android may expose all messages or notifications. Mint processes selected senders locally. You can also share or paste one message.")
    b.inbox.services.forEach{s->
        PairRow(s.name+" · "+(s.account?.let{b.account(it).name}?:"Ask"),s.mode.pretty()){current=s}
    }
    TextButton({current=Service("","",null)}){Text("Add service")}
    current?.let{old->key(old.id){
        var s by remember{mutableStateOf(old)}
        val names=listOf("bKash","Nagad","Rocket","Upay","DBBL","City Bank","BRAC Bank","Eastern Bank","Islami Bank","ONE Bank")
        Pills(names,names.indexOf(s.name)){s=s.copy(name=names[it],aliases=if(s.aliases.isBlank())names[it] else s.aliases)}
        Small("Provider templates (including ONE Bank) are experimental and review-only until validated against real redacted alerts. Enter the exact sender ID you observe.")
        Field("Service or custom name",s.name){s=s.copy(name=it)}
        Field("Sender aliases, comma separated",s.aliases){s=s.copy(aliases=it)}
        Field("Last account digits (optional)",s.suffix){s=s.copy(suffix=it)}
        val accounts=b.accounts.filterNot{it.archived}
        Pills(listOf("Ask each time")+accounts.map{it.name},accounts.indexOfFirst{it.id==s.account}+1){s=s.copy(account=accounts.getOrNull(it-1)?.id)}
        Field("Require any keyword",s.include){s=s.copy(include=it)}
        Field("Exclude any keyword",s.exclude){s=s.copy(exclude=it)}
        Field("Notification package (optional)",s.app){s=s.copy(app=it)}
        Pills(Intake.entries.map{it.pretty()},s.mode.ordinal){s=s.copy(mode=Intake.entries[it])}
        if(s.mode==Intake.AUTOMATIC)Small("Automatic posting is currently unavailable while message formats are unverified. Matching messages will be sent for review instead.")
        Small("Changing sender or account details resets this service’s rules. Switch to Off to stop it.")
        Button({
            val unchanged=old.mode!=Intake.OFF && old.copy(mode=s.mode)==s
            val saved=s.copy(since=if(unchanged)old.since else System.currentTimeMillis())
            vm.change({it.copy(inbox=it.inbox.service(saved))}){current=null}
        }){Text("Save service")}
        TextButton({current=null}){Text("Cancel")}
    }}
    val enabled=b.inbox.services.any{it.mode!=Intake.OFF}
    if(enabled || receiving)Check("Receive new SMS",receiving){
        if(it)receive.launch(Manifest.permission.RECEIVE_SMS)
        else{receiving=false;prefs.edit().putBoolean("receive",false).apply()}
    }
    if(enabled || reading)Check("Recover SMS since service activation",reading){
        if(it)read.launch(Manifest.permission.READ_SMS)
        else{reading=false;prefs.edit().putBoolean("read",false).apply()}
    }
    if(listen || b.inbox.services.any{it.app.isNotBlank() && it.mode!=Intake.OFF}){
        Check("Use selected app notifications",listen){
            listen=it;prefs.edit().putBoolean("notifications",it).apply()
        }
        TextButton({c.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))}){Text("Grant or revoke notification access")}
    }
    TextButton({c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+c.packageName)))}){Text("Android permissions")}
    if(enabled && reading && c.reading())HistoryScan(vm,b)
    var confirm by remember{mutableStateOf(false)}
    if(b.inbox.pending>0)TextButton({
        if(confirm)vm.change({book->book.copy(inbox=book.inbox.copy(items=book.inbox.items.filterNot{it.state==Review.PENDING}),
            draft=book.draft?.takeIf{it.signalId==null})}){confirm=false}
        else confirm=true
    }){Text(if(confirm)"Confirm clearing all pending proposals" else "Clear pending data")}
}

@Composable private fun HistoryScan(vm:MintModel,b:Book){
    val c=LocalContext.current
    val scope=rememberCoroutineScope()
    val today=now().toLocalDate()
    var first by remember{mutableLongStateOf(today.minusDays(7).toEpochDay())}
    var last by remember{mutableLongStateOf(today.toEpochDay())}
    var cursor by remember(first,last){mutableLongStateOf(0L)}
    var preview by remember(first,last,b.sequence){mutableStateOf<Scan?>(null)}
    var message by remember{mutableStateOf("")}
    var scanning by remember{mutableStateOf(false)}
    TextButton({c.queueScan();message="Refresh queued."}){Text("Refresh new messages")}
    Small("Older history · up to 31 days per range. Each page previews up to 150 inbox records. Imports always require review.")
    DateButton(first){first=it}
    DateButton(last){last=it}
    TextButton({
        scanning=true
        val zone=ZoneId.of("Asia/Dhaka")
        val start=first.date().atStartOfDay(zone).toInstant().toEpochMilli()
        val end=last.date().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()-1
        scope.launch{
            try{
                preview=withContext(Dispatchers.IO){c.scan(b,start,end,cursor)}
                message=""
            }catch(_:Exception){message="Cannot scan. Check SMS permission."}
            finally{scanning=false}
        }
    },enabled=!scanning && last-first in 0..30 && last<=today.toEpochDay()){Text(if(cursor==0L)"Preview history" else "Preview next page")}
    preview?.let{page->
        val added=page.book.inbox.items.drop(b.inbox.items.size)
        Small("${added.size} new proposals")
        added.forEach{Small(it.summary())}
        Button({
            vm.change({
                require(it.sequence==b.sequence && c.reading()){"Refresh preview and permissions"}
                it.copy(inbox=page.book.inbox)
            }){cursor=if(page.more)page.last else 0;message=if(page.more)"More pages available." else "Range complete.";preview=null}
        }){Text("Accept page for review")}
    }
    if(message.isNotEmpty())Small(message)
}

@Composable private fun RuleEditor(vm:MintModel,b:Book){
    val services=b.inbox.services
    val cats=b.categories.filterNot{it.archived}
    if(services.isEmpty() || cats.isEmpty()){Small("Create a service and category first.");return}
    var rule by remember{mutableStateOf(PatternRule(services.first().id,"",cats.first().id))}
    var low by remember{mutableStateOf("")}
    var high by remember{mutableStateOf("")}
    var priority by remember{mutableStateOf("0")}
    var sample by remember{mutableStateOf("")}
    var preview by remember{mutableStateOf("")}
    Small("Higher priority wins. Overlapping rules and learned suggestions always require review.")
    b.inbox.patterns.sortedByDescending{it.priority}.forEach{p->
        PairRow(p.keyword,b.label(p.category)){
            rule=p;low=decimal(p.min);high=if(p.max==Long.MAX_VALUE)"" else decimal(p.max);priority=p.priority.toString()
        }
        TextButton({vm.change({it.copy(inbox=it.inbox.copy(patterns=it.inbox.patterns-p))})}){Text("Remove rule")}
    }
    Pills(services.map{it.name},services.indexOfFirst{it.id==rule.service}){rule=rule.copy(service=services[it].id)}
    Field("Keyword or exact merchant",rule.keyword){rule=rule.copy(keyword=it)}
    Field("Optional template · Payment Tk {amount}",rule.template){rule=rule.copy(template=it)}
    Pills(cats.map{b.label(it.id)+" · "+it.type.pretty()},cats.indexOfFirst{it.id==rule.category}){rule=rule.copy(category=cats[it].id)}
    Field("Tag",rule.tag){rule=rule.copy(tag=it)}
    Field("Minimum taka",low){low=it}
    Field("Maximum taka",high){high=it}
    Field("Priority",priority){priority=it}
    Check("Trust exact merchant for automatic mode",rule.trusted){rule=rule.copy(trusted=it)}
    Small("Automatic posting is currently unavailable; trusted rules can still suggest a category for review.")
    fun amended(book:Book)=book.copy(inbox=book.inbox.pattern(rule.copy(keyword=rule.keyword.trim(),
        min=if(low.isBlank())0 else calculate(low),max=if(high.isBlank())Long.MAX_VALUE else calculate(high),priority=priority.toInt())))
    Field("Test sample",sample){sample=it}
    TextButton({
        preview=runCatching{
            val sender=services.single{it.id==rule.service}.aliases.substringBefore(',')
            amended(b).interpret(sender,sample,System.currentTimeMillis())?.let{s->
                s.summary()+" · "+s.basis+" · "+(s.category?.let{b.label(it)}?:"No category")
            }?:"No match"
        }.getOrDefault("Check rule fields")
    }){Text("Test without saving")}
    Small(preview)
    Button({vm.change(::amended){rule=PatternRule(services.first().id,"",cats.first().id);low="";high="";priority="0";preview="";sample=""}}){Text("Save rule")}
    TextButton({vm.change({it.copy(inbox=it.inbox.copy(learned=emptyMap()))})}){Text("Reset merchant history")}
}
