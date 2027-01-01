package dev.mint.mobile

import android.net.Uri
import androidx.compose.runtime.*
import androidx.compose.material3.*
import androidx.compose.ui.platform.LocalContext
import dev.mint.ledger.*
import java.util.Base64
import kotlinx.coroutines.*

@Composable fun ImportSheet(vm:MintModel,b:Book,uri:Uri){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var request by remember(uri){mutableStateOf(ImportRequest(""))}
    var sheets by remember(uri){mutableStateOf<List<String>>(emptyList())}
    var review by remember(request,b.sequence){mutableStateOf<ImportReview?>(null)}
    var message by remember{mutableStateOf("Reading file…")}
    var working by remember{mutableStateOf(false)}
    val close={vm.importUri=null}
    LaunchedEffect(uri){
        try{
            val data=withContext(Dispatchers.IO){
                val out=java.io.ByteArrayOutputStream()
                requireNotNull(context.contentResolver.openInputStream(uri)).use{stream->
                    val buf=ByteArray(8192)
                    while(true){
                        val count=stream.read(buf)
                        if(count<0)break
                        require(out.size()+count<=1048576)
                        out.write(buf,0,count)
                    }
                }
                Base64.getEncoder().encodeToString(out.toByteArray())
            }
            request=request.copy(data=data)
            message=""
        }catch(_:Exception){message="Cannot open file. Choose up to 1 MiB."}
    }
    Sheet(close){
        Heading("Import history")
        Small("Use a backup first. BDT only · up to 1,000 rows. Match existing names or supply signed Opening rows with account kind.")
        val sources=listOf("Generic","Money Manager","Shonchoy")
        Pills(sources,sources.indexOf(request.source)){request=request.copy(source=sources[it])}
        val dates=listOf("ISO","DMY","MDY")
        Pills(dates,dates.indexOf(request.dates)){request=request.copy(dates=dates[it])}
        if(sheets.size>1){
            Small(if(request.sheet.isBlank())"Worksheet · choose one and preview" else "Worksheet · "+request.sheet)
            Pills(sheets,sheets.indexOf(request.sheet)){idx->request=request.copy(sheet=sheets[idx])}
        }
        Small("Map headers to date, account, type, amount, category, child, note, time, to, fee, kind, currency, tags, reference or merchant.")
        Field("Header=field, separated by commas",request.mapping.replace("\n",",")){request=request.copy(mapping=it.replace(",","\n"))}
        fun numbers(s:String)=s.split(",").mapNotNull{it.trim().toIntOrNull()}.toSet()
        var skip by remember{mutableStateOf("")}
        var distinct by remember{mutableStateOf("")}
        Field("Skip row numbers",skip){skip=it;request=request.copy(skip=numbers(it))}
        Field("Distinct payments · row numbers",distinct){distinct=it;request=request.copy(distinct=numbers(it))}
        Button({
            val snapshot=request
            working=true
            message="Checking…"
            scope.launch{
                try{
                    val result=withContext(Dispatchers.Default){b.stageImport(snapshot).review}
                    if(snapshot==request){
                        if(result.sheets.isNotEmpty())sheets=result.sheets
                        review=result
                    }
                    message=""
                }catch(e:Exception){message=e.message?.take(140)?:"Check format"}
                finally{working=false}
            }
        },enabled=request.data.isNotEmpty() && !working){Text("Preview")}
        if(message.isNotEmpty())Small(message)
        review?.let{r->
            Small("Ready ${r.accepted} · linked ${r.linked} · skipped ${r.skipped} · unresolved ${r.issues.size}")
            r.balances.forEach{Small(it)}
            val lines=r.issues.map{"#"+it.key+" · "+it.value}+r.details
            var page by remember(r){mutableIntStateOf(0)}
            lines.drop(page*20).take(20).forEach{Small(it)}
            if(page>0)TextButton({page--}){Text("Previous")}
            if(lines.size>(page+1)*20)TextButton({page++}){Text("Next")}
            val frozen=request
            val sheetReviewed=r.sheets.size<=1 || (frozen.sheet.isNotBlank() && r.selectedSheet==frozen.sheet)
            Button({
                vm.change({
                    require(it.sequence==r.sequence){"Ledger changed. Preview again."}
                    it.stageImport(frozen).confirm(r.sequence)
                },close)
            },enabled=r.accepted>0 && r.issues.isEmpty() && sheetReviewed && !vm.busy){Text("Import reviewed rows")}
        }
        TextButton(close){Text("Cancel")}
    }
}
