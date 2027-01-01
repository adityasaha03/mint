package dev.mint.mobile

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.mint.ledger.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

private val light=lightColorScheme(primary=Color(0xff006B50),onPrimary=Color.White,
    background=Color(0xffF5F8F7),surface=Color.White,onBackground=Color(0xff142823),onSurface=Color(0xff142823),
    onSurfaceVariant=Color(0xff50645D),primaryContainer=Color(0xffD5F6E8),onPrimaryContainer=Color(0xff00543F),
    surfaceVariant=Color(0xffEDF3F0),outline=Color(0xff72867D),outlineVariant=Color(0xffDCE6E1),
    error=Color(0xffA51D2D),onError=Color.White)
private val dark=darkColorScheme(primary=Color(0xff65E6B9),onPrimary=Color(0xff073528),
    background=Color(0xff101716),surface=Color(0xff182220),onBackground=Color(0xffF0F7F4),onSurface=Color(0xffF0F7F4),
    onSurfaceVariant=Color(0xffB2C5BE),primaryContainer=Color(0xff153E32),onPrimaryContainer=Color(0xffA0F4D6),
    surfaceVariant=Color(0xff14201D),outline=Color(0xff78958B),outlineVariant=Color(0xff31433E),
    error=Color(0xffFFA8A9),onError=Color(0xff3B1016))
val colors @Composable get()=MaterialTheme.colorScheme
val full=Modifier.fillMaxWidth()
val shape=RoundedCornerShape(18.dp)
val amountStyle=TextStyle(fontFeatureSettings="tnum")
fun Enum<*>.pretty()=name.lowercase().replaceFirstChar{it.uppercase()}
fun Long.date()=LocalDate.ofEpochDay(this)
fun LocalDate.pretty()=format(DateTimeFormatter.ofPattern("dd MMM yyyy",Locale.ENGLISH))
fun Int.time()=String.format(Locale.US,"%02d:%02d",this/60,this%60)
@Composable fun Small(s:String)=Text(s,color=colors.onSurfaceVariant,fontSize=13.sp,lineHeight=18.sp)
@Composable fun Heading(s:String)=Text(s,fontSize=24.sp,lineHeight=30.sp,fontWeight=FontWeight.Bold,
    maxLines=2,overflow=TextOverflow.Ellipsis,modifier=Modifier.semantics{heading()})
@Composable fun Field(label:String,value:String,change:(String)->Unit){
    OutlinedTextField(value,change,full,label={Text(label)},singleLine=true,shape=RoundedCornerShape(14.dp))
}
@Composable fun PairRow(left:String,right:String,click:(()->Unit)?=null){
    Row(full.defaultMinSize(minHeight=48.dp)
        .then(if(click==null)Modifier else Modifier.clickable{click()})
        .semantics(mergeDescendants=true){}
        .padding(vertical=10.dp),
        verticalAlignment=Alignment.CenterVertically){
        Text(left,Modifier.weight(1f).padding(end=12.dp),fontWeight=FontWeight.Medium,maxLines=2,overflow=TextOverflow.Ellipsis)
        Text(right,color=colors.primary,style=amountStyle,textAlign=TextAlign.End,maxLines=1,softWrap=false)
    }
}
@Composable fun Pills(labels:List<String>,selected:Int,click:(Int)->Unit){
    Row(full.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        labels.forEachIndexed{i,name->
            val chosen=i==selected
            Surface(onClick={click(i)},shape=RoundedCornerShape(28.dp),
                color=if(chosen)colors.primary else colors.surfaceVariant,
                contentColor=if(chosen)colors.onPrimary else colors.onSurface,
                border=if(chosen)null else BorderStroke(1.dp,colors.outlineVariant),
                modifier=Modifier.defaultMinSize(minHeight=48.dp).semantics{
                    this.selected=chosen
                    role=Role.Tab
                }){
                Box(Modifier.padding(horizontal=17.dp,vertical=12.dp),contentAlignment=Alignment.Center){
                    Text(name,fontSize=14.sp,fontWeight=FontWeight.Medium,maxLines=1,softWrap=false)
                }
            }
        }
    }
}
@Composable fun Panel(body:@Composable ColumnScope.()->Unit){
    Surface(shape=shape,color=colors.surface,border=BorderStroke(1.dp,colors.outlineVariant),modifier=full){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=body)
    }
}
@Composable fun Sheet(close:()->Unit,body:@Composable ColumnScope.()->Unit){
    Dialog(onDismissRequest=close){
        Surface(shape=shape,color=colors.surface,border=BorderStroke(1.dp,colors.outlineVariant),modifier=full){
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp),content=body)
        }
    }
}
@Composable fun DateButton(day:Long,change:(Long)->Unit){
    val ctx=LocalContext.current
    val date=day.date()
    TextButton(onClick={DatePickerDialog(ctx,{_,y,m,d->change(LocalDate.of(y,m+1,d).toEpochDay())},
        date.year,date.monthValue-1,date.dayOfMonth).show()},
        modifier=Modifier.defaultMinSize(minHeight=48.dp).semantics{contentDescription="Select date, currently "+date.pretty()}){
        Text(date.pretty(),maxLines=1,softWrap=false)
    }
}
@Composable fun TimeButton(minute:Int,change:(Int)->Unit){
    val ctx=LocalContext.current
    TextButton(onClick={TimePickerDialog(ctx,{_,h,m->change(h*60+m)},minute/60,minute%60,true).show()},
        modifier=Modifier.defaultMinSize(minHeight=48.dp).semantics{contentDescription="Select time, currently "+minute.time()}){
        Text(minute.time(),style=amountStyle,maxLines=1,softWrap=false)
    }
}

@Composable fun Mint(vm:MintModel,authenticate:()->Unit,choose:(Boolean)->Unit){
    ObservePc(vm)
    val book=vm.book
    LaunchedEffect(book,vm.incoming,vm.outgoing,vm.busy){
        if(book!=null && !vm.busy)vm.handleReceipt()
    }
    val night=when(book?.theme){"Light"->false;"Dark"->true;else->isSystemInDarkTheme()}
    MaterialTheme(colorScheme=if(night)dark else light){
        Surface(Modifier.fillMaxSize(),color=colors.background){
            Box(Modifier.safeDrawingPadding().imePadding()){
                if(book==null){
                    Column(Modifier.align(Alignment.Center),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(18.dp)){
                        Icon(Icons.Default.Lock,null,tint=colors.primary,modifier=Modifier.size(36.dp))
                        Text("Mint",fontSize=38.sp,fontWeight=FontWeight.Bold)
                        Button(onClick=authenticate,enabled=!vm.busy){Text("Unlock with screen lock")}
                    }
                }else Home(vm,book,choose)
                if(book!=null)vm.backupFolder?.let{BackupSheet(vm,it)}
                if(book!=null)vm.importUri?.let{ImportSheet(vm,book,it)}
                if(vm.busy) LinearProgressIndicator(full.semantics{contentDescription="Working, please wait"})
                if(vm.error.isNotBlank())AlertDialog(onDismissRequest={vm.error=""},
                    title={Text("Notice")},
                    text={Text(vm.error)},
                    confirmButton={TextButton(onClick={vm.error=""}){Text("OK")}})
            }
        }
    }
}

fun Book.newForm(day:LocalDate):Form{
    val available=accounts.filter{!it.archived && fx.unit(it.id)=="BDT"}
    val a=available.find{it.id==display.defaultAccount} ?: available.find{it.id==lastAccount} ?: available.firstOrNull() ?: accounts.first{!it.archived}
    val type=display.type
    return Form(Entry(a.id,type,0,day.toEpochDay(),now().toLocalTime().toSecondOfDay()/60,
        categories.firstOrNull{it.type==type && !it.archived}?.id,
        status=if(day>now().toLocalDate())Status.PLANNED else Status.POSTED))
}

@Composable private fun Home(vm:MintModel,b:Book,choose:(Boolean)->Unit){
    var tab by remember{mutableIntStateOf(b.display.start)}
    var selected by remember{mutableStateOf(now().toLocalDate())}
    var form by remember{mutableStateOf<Form?>(null)}
    var details by remember{mutableStateOf<String?>(null)}
    var setup by remember{mutableStateOf(false)}
    var filter by remember{mutableStateOf(Search())}
    var period by remember{mutableStateOf(ViewPeriod.DAILY)}
    val tabs=listOf("Transactions","Statistics","Accounts","More")
    val icons=listOf(Icons.AutoMirrored.Filled.List,Icons.Default.Star,Icons.Default.AccountBox,Icons.Default.MoreVert)
    fun add(){
        if(b.accounts.none{!it.archived})setup=true
        else form=b.draft ?: b.newForm(selected)
    }
    LaunchedEffect(vm.launcher){
        val action=vm.launcher
        vm.launcher=""
        when(action){
            "overview"->tab=1
            "recent"->tab=0
            "accounts"->tab=2
            "expense","income","transfer"->{
                if(form!=null || b.draft!=null){vm.error="Finish your existing draft first.";if(form==null)add()}
                else if(b.accounts.none{!it.archived})setup=true
                else{
                    val type=Type.valueOf(action.uppercase())
                    val draft=b.newForm(now().toLocalDate())
                    form=draft.copy(base=draft.base.copy(type=type,category=b.categories.firstOrNull{it.type==type && !it.archived}?.id))
                }
            }
        }
    }
    LaunchedEffect(vm.openAlerts){if(vm.openAlerts)tab=3}
    if(vm.openSms){
        SmsSheet(vm,b){form=it}
    }
    val active=form
    if(active!=null){
        Editor(vm,b,active,{form=it;vm.storeDraft(it)},{form=null},{next,date->
            form=next;tab=0;selected=date;filter=Search()
        })
        return
    }
    BackHandler(tab!=0){tab=0}
    Column(Modifier.fillMaxSize()){
        Column(Modifier.weight(1f).padding(horizontal=19.dp).padding(top=14.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            if(tab<2){
                Row(full,verticalAlignment=Alignment.CenterVertically){
                    Text(selected.format(DateTimeFormatter.ofPattern("MMMM yyyy",Locale.ENGLISH)),fontSize=22.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
                    IconButton({selected=selected.minusMonths(1)}){Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft,"Previous month")}
                    IconButton({selected=selected.plusMonths(1)}){Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,"Next month")}
                }
                if(tab==0)b.goals.firstOrNull{!it.cancelled && !it.paused && it.left>0}?.let{g->Small(g.name+" · "+b.display.amount(g.saved)+" of "+b.display.amount(g.target)+" reserved")}
                if(tab==1)Analytics(vm,b,selected,{selected=it},{details=it}) else History(vm,b,selected,false,period,{period=it},filter,{filter=it},{selected=it},{details=it})
            }else if(tab==2)Accounts(vm,b)
            else More(vm,b,choose,{details=it},{form=it})
        }
        HorizontalDivider(color=colors.outlineVariant)
        Row(full.background(colors.surface).padding(horizontal=6.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
            tabs.forEachIndexed{i,label->
                if(i==2)FilledIconButton(onClick={add()},modifier=Modifier.size(50.dp)){Icon(Icons.Default.Add,"Add transaction")}
                val chosen=i==tab
                Column(Modifier.weight(if(i==0)1.25f else 1f).defaultMinSize(minHeight=48.dp)
                    .clickable{tab=i}
                    .semantics{this.selected=chosen;role=Role.Tab;contentDescription=label}
                    .padding(vertical=4.dp,horizontal=2.dp),horizontalAlignment=Alignment.CenterHorizontally){
                    val tint=if(chosen)colors.onPrimaryContainer else colors.onSurfaceVariant
                    Box(Modifier.background(if(chosen)colors.primaryContainer else Color.Transparent,RoundedCornerShape(16.dp))
                        .padding(horizontal=12.dp,vertical=3.dp),contentAlignment=Alignment.Center){
                        Icon(icons[i],null,tint=tint)
                    }
                    Text(label,color=if(chosen)colors.primary else colors.onSurfaceVariant,fontSize=11.sp,maxLines=1,softWrap=false,overflow=TextOverflow.Ellipsis)
                }
            }
        }
    }
    if(setup)AccountEdit(vm,b,null){setup=false}
    details?.let{k->b.current.find{it.id==k}?.let{e->
        Detail(vm,b,e,{details=null}){f->
            if(b.draft!=null && b.draft?.base?.id!=f.base.id)vm.error="Finish or discard your saved draft first"
            else {details=null;form=f}
        }
    }}
    Files(vm,b)
}

@Composable private fun History(vm:MintModel,b:Book,day:LocalDate,stats:Boolean,period:ViewPeriod,setPeriod:(ViewPeriod)->Unit,query:Search,search:(Search)->Unit,select:(LocalDate)->Unit,open:(String)->Unit){
    var searching by remember{mutableStateOf(false)}
    var from by remember{mutableLongStateOf(day.withDayOfMonth(1).toEpochDay())}
    var until by remember{mutableLongStateOf(day.toEpochDay())}
    var memo by remember{mutableStateOf(false)}
    var choosing by remember{mutableStateOf(false)}
    var marked by remember{mutableStateOf(setOf<String>())}
    var review by remember{mutableStateOf(false)}
    val range=window(day,if(stats)ViewPeriod.MONTH else period,from,until,b.display.firstDay)
    val rows=remember(b,range,query,stats){b.search(range,if(stats)Search() else query)}
    val totals=rows.totals()
    val showCalendar=period==ViewPeriod.CALENDAR && !stats
    val shown=rows.filter{!showCalendar || it.date==day}
    if(searching)Filters(vm,b,query,{searching=false}){search(it);searching=false;marked=emptySet()}
    if(memo)Memo(vm,b,day){memo=false}
    if(review)Bulk(vm,shown.filter{it.id in marked},{review=false}){review=false;marked=emptySet();choosing=false}
    LaunchedEffect(range,period,day,stats){marked=emptySet();choosing=false}
    LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp),contentPadding=PaddingValues(bottom=24.dp)){
        item{
            Small(when{
                stats->"Total spent"
                query!=Search()->"Filtered surplus"
                period==ViewPeriod.WEEK || period==ViewPeriod.CUSTOM->range.first.date().pretty()+" – "+range.last.date().pretty()
                period==ViewPeriod.YEAR->"Annual surplus"
                else->"Monthly surplus"
            })
            Text(b.display.amount(if(stats)totals.spending else totals.surplus),fontSize=34.sp,fontWeight=FontWeight.Bold,
                style=amountStyle,maxLines=1,softWrap=false,overflow=TextOverflow.Ellipsis)
            Row(full,horizontalArrangement=Arrangement.SpaceBetween){
                Text("Income   "+b.display.amount(totals.income),color=colors.onSurfaceVariant,fontSize=13.sp,style=amountStyle,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f))
                Text("Expenses   "+b.display.amount(totals.spending),color=colors.onSurfaceVariant,fontSize=13.sp,style=amountStyle,textAlign=TextAlign.End,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f))
            }
        }
        if(stats){
            item{Bars(b,day,select)}
            item{Heading("By category")}
            val groups=mutableMapOf<String,Long>()
            for(e in rows.filter{it.expense!=0L}){
                if(e.split.isEmpty()){
                    val title=if(e.type==Type.TRANSFER)"Fees" else b.label(e.category)
                    groups[title]=Math.addExact(groups[title]?:0,e.expense)
                }else e.split.forEach{(k,v)->val title=b.label(k);groups[title]=Math.addExact(groups[title]?:0,v)}
            }
            items(groups.entries.sortedByDescending{it.value}){(name,sum)->
                PairRow(name,b.display.amount(sum))
                LinearProgressIndicator(progress={if(totals.spending>0)(sum.toFloat()/totals.spending).coerceIn(0f,1f) else 0f},modifier=full)
            }
            if(groups.isEmpty())item{Small("No spending this month")}
        }else{
            item{
                Row(verticalAlignment=Alignment.CenterVertically){
                    Box(Modifier.weight(1f)){Pills(ViewPeriod.entries.map{it.pretty()},period.ordinal){setPeriod(ViewPeriod.entries[it])}}
                    TextButton({vm.openSms=true}){Text("SMS"+if(b.inbox.pending>0)" "+b.inbox.pending else "")}
                    IconButton({searching=true}){Icon(Icons.Default.Search,"Search and filter")}
                }
                if(period==ViewPeriod.CUSTOM)Row{
                    DateButton(from){from=it;until=maxOf(it,until)}
                    DateButton(until){until=it;from=minOf(it,from)}
                }
                if(period==ViewPeriod.WEEK)Row(full,horizontalArrangement=Arrangement.SpaceBetween){
                    TextButton({select(day.minusWeeks(1))}){Text("Previous week")}
                    TextButton({select(day.plusWeeks(1))}){Text("Next week")}
                }
                if(b.draft!=null)Small("Draft saved · tap + to resume")
                if(query!=Search())TextButton({search(Search())}){Text("Clear filter · "+rows.size+" matches")}
            }
            if(showCalendar)item{
                Calendar(day,rows,select,b.display.firstDay)
                PairRow(day.pretty()+" · "+shown.size+" entries","Memo"){memo=true}
                b.memos[day.toEpochDay()]?.let{Small(it)}
                Small("Net change   "+b.display.amount(shown.totals().surplus))
            }
            if(shown.isNotEmpty())item{
                Row(full,horizontalArrangement=Arrangement.SpaceBetween){
                    TextButton({choosing=!choosing;marked=emptySet()}){Text(if(choosing)"Cancel" else "Select")}
                    if(choosing){
                        TextButton({marked=shown.map{it.id}.toSet()}){Text("Select all")}
                        TextButton({review=true},enabled=marked.isNotEmpty()){Text("Review "+marked.size)}
                    }
                }
            }
            if(shown.isEmpty())item{Panel{
                Text(if(b.accounts.isEmpty())"Start with an account" else "No transactions here",fontWeight=FontWeight.SemiBold)
                Small(if(b.accounts.isEmpty())"Tap + to set up cash, a bank or a wallet." else "Tap + to record a transaction.")
            }}
            shown.groupBy{it.date}.forEach{(date,list)->
                item{PairRow(b.display.day(date),b.display.amount(list.totals().surplus)){select(date)}}
                items(list,key={it.id}){e->
                    Row(full.defaultMinSize(minHeight=if(b.display.compact)48.dp else 58.dp)
                        .background(if(e.id in marked)colors.primaryContainer else Color.Transparent,shape)
                        .clickable{
                            if(choosing)marked=if(e.id in marked)marked-e.id else marked+e.id else open(e.id)
                        }
                        .semantics(mergeDescendants=true){}
                        .padding(vertical=if(b.display.compact)4.dp else 8.dp,horizontal=4.dp),verticalAlignment=Alignment.CenterVertically){
                        Surface(shape=shape,color=colors.surfaceVariant,modifier=Modifier.size(40.dp)){
                            Box(contentAlignment=Alignment.Center){
                                Text(b.title(e).take(1).uppercase(),color=colors.primary,fontWeight=FontWeight.Bold)
                            }
                        }
                        Column(Modifier.weight(1f).padding(horizontal=12.dp)){
                            Text((if(e.star)"★ " else "")+b.title(e),fontWeight=FontWeight.SemiBold,maxLines=2,overflow=TextOverflow.Ellipsis)
                            if(e.note.isNotBlank())Text(e.note,color=colors.onSurfaceVariant,fontSize=13.sp,lineHeight=18.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
                        }
                        Column(horizontalAlignment=Alignment.End){
                            val sign=when(e.type){Type.TRANSFER->"→ ";Type.EXPENSE->"− ";Type.ADJUSTMENT->if(e.decrease)"− " else "+ ";else->"+ "}
                            Text(sign+b.display.amount(e.amount),fontWeight=FontWeight.SemiBold,style=amountStyle,maxLines=1,softWrap=false,
                                color=if(b.display.highlights && sign=="+ ")colors.primary else colors.onSurface)
                            Text(b.account(e.account).name+" · "+b.display.time(e.minute),color=colors.onSurfaceVariant,fontSize=12.sp,
                                maxLines=1,overflow=TextOverflow.Ellipsis,textAlign=TextAlign.End)
                        }
                    }
                    HorizontalDivider(color=colors.outlineVariant)
                }
            }
        }
    }
}

@Composable private fun Calendar(date:LocalDate,rows:List<Entry>,select:(LocalDate)->Unit,firstDay:Int){
    val start=date.withDayOfMonth(1)
    val offset=Math.floorMod(start.dayOfWeek.value-firstDay,7)
    val days=rows.map{it.date}.toSet()
    Panel{
        Row(full){"MTWTFSSMTWTFSS".substring(firstDay-1,firstDay+6).forEach{Box(Modifier.weight(1f),contentAlignment=Alignment.Center){Small(it.toString())}}}
        repeat((date.lengthOfMonth()+offset+6)/7){week->
            Row(full){
                repeat(7){index->
                    val d=start.plusDays((week*7+index-offset).toLong())
                    Box(Modifier.weight(1f).heightIn(min=44.dp).background(if(d==date)colors.primary else Color.Transparent,CircleShape)
                        .clickable(d.month==date.month){select(d)}.semantics{
                            if(d.month==date.month){
                                selected=d==date
                                contentDescription=d.pretty()+(if(d==date)" selected" else "")+(if(d in days)" has transactions" else "")
                            }
                        },contentAlignment=Alignment.Center){
                        if(d.month==date.month){
                            Text(d.dayOfMonth.toString(),color=if(d==date)colors.onPrimary else colors.onSurface)
                            if(d!=date && d in days)Box(Modifier.align(Alignment.BottomCenter).size(4.dp).background(colors.onSurfaceVariant,CircleShape))
                        }
                    }
                }
            }
        }
    }
}
