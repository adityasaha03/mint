package dev.mint.mobile

import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.activity.compose.LocalActivity
import dev.mint.ledger.*
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.*
import kotlin.math.abs

@Composable fun Analytics(vm:MintModel,b:Book,date:LocalDate,select:(LocalDate)->Unit,open:(String)->Unit){
    val month=YearMonth.from(date).toString()
    var options by remember{mutableStateOf(ScopeReport(month))}
    val q=options.copy(month=month,day=options.day.takeIf{it.startsWith(month) || options.annual && it.startsWith(month.take(4))}.orEmpty())
    var filter by remember{mutableStateOf(false)}
    var export by remember{mutableStateOf(false)}
    var view by remember{mutableIntStateOf(0)}
    val state by produceState<Result<Report>?>(null,b,q){
        value=null
        value=withContext(Dispatchers.Default){runCatching{b.analyze(q)}}
    }
    if(filter)Sheet({filter=false}){
        Heading("Statistics filters")
        val codes=b.fx.digits.keys.toList()
        Pills(codes,codes.indexOf(q.code.ifBlank{b.fx.reporting})){options=q.copy(code=codes[it])}
        Pills(listOf("All accounts")+b.accounts.map{it.name},1+b.accounts.indexOfFirst{it.id==q.account}){options=q.copy(account=b.accounts.getOrNull(it-1)?.id.orEmpty())}
        Field("Search",q.query){options=q.copy(query=it)}
        Field("Tag",q.tag){options=q.copy(tag=it)}
        Field("Minimum BDT",q.min){options=q.copy(min=it)}
        Field("Maximum BDT",q.max){options=q.copy(max=it)}
        Check("Include archived accounts",q.hidden){options=q.copy(hidden=it)}
        Check("Annual summary",q.annual){options=q.copy(annual=it,day="")}
        TextButton({options=ScopeReport(month);filter=false}){Text("Reset filters")}
        Button({filter=false}){Text("Done")}
    }
    Column{
        val tabs=listOf("Expenses","Income","Budgets","Trends","Statement")
        Row(full.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(17.dp)){
            tabs.forEach{t->Column(Modifier.clickable{options=q.copy(tab=t,category="",merchant="",day="")}.width(IntrinsicSize.Max)){
                Text(t,color=if(t==q.tab)colors.primary else colors.onSurfaceVariant)
                if(t==q.tab)HorizontalDivider(Modifier.padding(top=6.dp),2.dp,colors.primary)
            }}
        }
        val report=state?.getOrNull()
        Row{
            TextButton({filter=true}){Text("Filters")}
            TextButton({export=true},enabled=report!=null){Text("Export / print")}
            if(q.category+q.merchant+q.day!="")TextButton({options=q.copy(category="",merchant="",day="")}){Text("Clear selection")}
        }
        if(report==null){Small(if(state==null)"Calculating…" else "Check filters and amounts.");return@Column}
        if(export)ExportSheet(vm,report){export=false}
        LazyColumn(verticalArrangement=Arrangement.spacedBy(7.dp)){
            item{
                Small(report.scope)
                Heading(report.total)
                Small(report.change+" vs "+report.previous+" · "+report.comparison)
                if(report.partial)Small("Partial period · comparison unavailable")
                if(report.missing>0)Small("Missing FX for "+report.missing+" rows. Add a dated rate in More.")
                Small("Daily average · "+report.average+" · Savings "+report.savings)
                Pills(listOf("Bars","Line","Table","Daily"),view){view=it}
                if(view<2)TrendChart(report.bars,view==1){select(YearMonth.parse(it).atDay(1));options=q.copy(day="",annual=false)}
                if(view==2)report.bars.forEach{p->PairRow(p.name,p.value){select(YearMonth.parse(p.name).atDay(1));options=q.copy(day="",annual=false)}}
                if(view==3)report.days.forEach{p->
                    LinearProgressIndicator(progress={abs(p.weight).toFloat()},modifier=full)
                    PairRow(p.name,p.value){options=q.copy(day=p.name)}
                }
                Small(report.basis)
                Small("Context · BDT balances and current plans outside filtered totals")
                report.snapshot.filter{q.tab!="Budgets" || it.first()=="Budget"}.forEach{row->
                    if(q.tab in listOf("Budgets","Trends","Statement"))PairRow(row[0]+" · "+row[1],row[2])
                }
                if(report.rows.isEmpty())Panel{
                    Text("No posted activity in this selection",fontWeight=FontWeight.SemiBold)
                    Small("Change the month or reset filters to see other periods.")
                }
                else Heading("Categories")
            }
            items(report.categories){p->PairRow(p.name+" · "+p.share,p.value){options=q.copy(category=p.name)}}
            item{Small("Merchants")}
            items(report.merchants){p->PairRow(p.name,p.value){options=q.copy(merchant=p.name)}}
            item{Small("Matching records · "+report.rows.size)}
            items(report.rows){r->
                PairRow(r.day+" · "+r.title,r.amount){open(r.id)}
                val meta=listOf(r.account,r.merchant,r.note,r.original).filter{it.isNotBlank()}.joinToString(" · ")
                if(meta.isNotBlank())Small(meta)
            }
        }
    }
}

@Composable private fun TrendChart(points:List<Point>,line:Boolean,select:(String)->Unit){
    val ink=colors.primary
    val muted=colors.onSurfaceVariant
    Row(full,horizontalArrangement=Arrangement.spacedBy(14.dp),verticalAlignment=Alignment.CenterVertically){
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
            Box(Modifier.size(8.dp).background(ink,CircleShape))
            Small("Selected month")
        }
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
            Box(Modifier.size(8.dp).background(muted,CircleShape))
            Small("Earlier months")
        }
    }
    Box(full.height(132.dp)){
        Canvas(Modifier.fillMaxSize()){
            val width=size.width/points.size
            val zero=if(points.any{it.weight<0})size.height/2 else size.height
            fun pos(i:Int)=androidx.compose.ui.geometry.Offset((i+0.5f)*width,zero-(points[i].weight*zero*.9).toFloat())
            drawLine(muted,androidx.compose.ui.geometry.Offset(0f,zero),androidx.compose.ui.geometry.Offset(size.width,zero))
            points.indices.forEach{i->
                val at=pos(i)
                val color=if(i==points.lastIndex)ink else muted
                if(line){
                    if(i>0)drawLine(ink,pos(i-1),at,5f)
                    drawCircle(color,7f,at)
                }else drawLine(color,at,at.copy(y=zero),width*.55f)
            }
        }
        Row(Modifier.fillMaxSize()){
            points.forEach{p->Box(Modifier.weight(1f).fillMaxHeight().semantics{contentDescription=p.name+" "+p.value}.clickable{select(p.name)})}
        }
    }
    Row(full){points.forEach{p->Text(YearMonth.parse(p.name).month.name.take(3),Modifier.weight(1f).clickable{select(p.name)}.padding(5.dp),style=MaterialTheme.typography.labelSmall)}}
}
@Composable private fun ExportSheet(vm:MintModel,report:Report,close:()->Unit){
    val activity=LocalActivity.current as MainActivity
    val scope=rememberCoroutineScope()
    var password by remember{mutableStateOf("")}
    var working by remember{mutableStateOf(false)}
    Sheet(close){
        Heading("Export report")
        Small(report.period+" · "+report.scope)
        Small(report.total+" · "+report.rows.size+" rows · "+report.basis)
        Small("Includes notes and financial context. This file cannot restore Mint.")
        OutlinedTextField(password,{password=it},full,label={Text("Optional password")},visualTransformation=PasswordVisualTransformation())
        Small("A password produces an encrypted HTML file. Unlock in a desktop browser. PDF uses Android print without encryption.")
        listOf("csv","xlsx","html","pdf").forEach{kind->
            Button({
                scope.launch{
                    working=true
                    try{
                        if(kind=="pdf")activity.printReport(withContext(Dispatchers.Default){report.printable()})
                        else{
                            val bytes=withContext(Dispatchers.Default){report.output(kind,password)}
                            activity.saveReport(bytes,if(password.isEmpty())kind else "protected.html")
                        }
                        close()
                    }catch(_:Exception){vm.error="Could not prepare report. Check storage and retry."}
                    finally{working=false}
                }
            },enabled=!working && (password.isEmpty() || password.length in 10..256 && kind!="pdf")){
                Text(if(kind=="pdf")"Print / Save PDF" else kind.uppercase())
            }
        }
        TextButton(close){Text("Cancel")}
    }
}
private fun MainActivity.printReport(html:String){
    val page=WebView(this)
    page.settings.blockNetworkLoads=true
    page.settings.allowFileAccess=false
    page.settings.allowContentAccess=false
    page.webViewClient=object:WebViewClient(){
        override fun onPageFinished(view:WebView,url:String){
            view.webViewClient=WebViewClient()
            getSystemService(PrintManager::class.java).print("Mint report",view.createPrintDocumentAdapter("Mint report"),null)
        }
    }
    page.loadDataWithBaseURL(null,html,"text/html","UTF-8",null)
}
