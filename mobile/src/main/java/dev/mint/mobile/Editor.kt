package dev.mint.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.mint.ledger.*
import java.time.LocalDate

private fun keypadDescription(c:Char)=when(c){
    '÷'->"Divide"
    '×'->"Multiply"
    '−'->"Subtract"
    '+'->"Add"
    '⌫'->"Backspace"
    '.'->"Decimal point"
    else->c.toString()
}

@Composable fun Editor(vm:MintModel,b:Book,f:Form,update:(Form)->Unit,close:()->Unit,done:(Form?,LocalDate)->Unit){
    val activity=androidx.activity.compose.LocalActivity.current as MainActivity
    val e=f.base
    val accounts=b.accounts.filter{!it.archived || it.id==e.account || it.id==e.destination}
    val cats=b.categories.filter{(it.type==e.type || (e.type==Type.REFUND && it.type==Type.EXPENSE)) && (!it.archived || it.id==e.category)}
    var expanded by remember(e.operation){mutableStateOf(e.star || f.second!=null || f.tagText.isNotBlank())}
    var creating by remember{mutableStateOf("")}
    val edit=e.version>0
    fun change(entry:Entry)=update(f.copy(base=entry))
    fun leave(){if(!vm.busy)vm.change({it.copy(draft=f)},close)}
    BackHandler{leave()}
    fun submit(again:Boolean){
        vm.change({current->
            val input=f.entry()
            require(input.day<=now().toLocalDate().toEpochDay() || input.status==Status.PLANNED){"Future entries must be planned"}
            (if(f.signalId==null)current.post(input,f.overrideFunds) else current.acceptSignal(requireNotNull(f.signalId),input,
                charge=if(input.type==Type.TRANSFER || f.feeText.isBlank())0 else calculate(f.feeText),
                separate=f.distinctPayment,allowNegative=f.overrideFunds)).copy(draft=null)
        }){
            done(if(again)vm.book!!.newForm(e.date) else null,e.date)
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal=16.dp)){
        Row(full,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
            TextButton(onClick=::leave){Text("Back")}
            Text(if(edit)"Edit transaction" else "Add transaction",fontWeight=FontWeight.SemiBold,fontSize=18.sp)
            TextButton(onClick={if(!vm.busy)vm.change({it.copy(draft=null)},close)}){Text("Discard")}
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp)){
            f.signalId?.let{key->
                val signal=b.inbox.items.find{it.id==key && it.state==Review.PENDING}
                if(signal==null)Small("Already reviewed. Discard this draft.")
                else if(b.candidates(signal).isNotEmpty())Check("I checked matches. This is a separate payment",f.distinctPayment){update(f.copy(distinctPayment=it))}
                if(e.type in listOf(Type.EXPENSE,Type.INCOME))Field("Separate fee in taka",f.feeText){update(f.copy(feeText=it))}
            }
            val types=listOf(Type.EXPENSE,Type.INCOME,Type.TRANSFER)
            if(e.type in types)Pills(types.map{it.pretty()},types.indexOf(e.type)){i->
                val t=types[i]
                if(t!=e.type)update(f.copy(base=e.copy(type=t,category=b.categories.firstOrNull{!it.archived && it.type==t}?.id,
                    destination=if(t==Type.TRANSFER)accounts.firstOrNull{it.id!=e.account && !it.archived}?.id else null,
                    fee=0,deducted=false,split=emptyMap()),feeText="",second=null,secondAmount=""))
            }else Heading(e.type.pretty())
            Text("৳ "+f.expression.ifBlank{"0"},fontSize=if(f.expression.length<13)36.sp else 22.sp,
                fontWeight=FontWeight.Bold,style=amountStyle,textAlign=TextAlign.Center,maxLines=2,
                overflow=TextOverflow.Ellipsis,modifier=Modifier.align(Alignment.CenterHorizontally).padding(vertical=4.dp))
            Row(full,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                Small(if(e.type==Type.TRANSFER)"From" else "Account")
                if(e.type!=Type.REFUND)TextButton({creating="Account"}){Text("+ Account")}
            }
            if(e.type==Type.REFUND)Text(b.account(e.account).name)
            else Pills(accounts.map{it.name},accounts.indexOfFirst{it.id==e.account}){i->
                val a=accounts[i].id
                change(e.copy(account=a,destination=if(a==e.destination)e.account else e.destination))
            }
            if(e.type==Type.TRANSFER){
                Small("To")
                val targets=accounts.filter{it.id!=e.account}
                Pills(targets.map{it.name},targets.indexOfFirst{it.id==e.destination}){change(e.copy(destination=targets[it].id))}
                e.destination?.let{to->TextButton({change(e.copy(account=to,destination=e.account))}){Text("Swap accounts")}}
            }
            listOf("789÷","456×","123−",".0⌫+").forEach{row->
                Row(full,horizontalArrangement=Arrangement.spacedBy(7.dp)){
                    row.forEachIndexed{i,c->
                        Surface(onClick={
                            val s=if(c=='⌫')f.expression.dropLast(1) else (f.expression+c).take(80)
                            update(f.copy(expression=s))
                        },modifier=Modifier.weight(1f).semantics{contentDescription=keypadDescription(c)},shape=RoundedCornerShape(13.dp),
                            color=if(i==3)colors.primaryContainer else colors.surfaceVariant,
                            contentColor=if(i==3)colors.onPrimaryContainer else colors.onSurface){
                            Box(Modifier.heightIn(min=48.dp).padding(vertical=6.dp),contentAlignment=Alignment.Center){
                                Text(c.toString(),fontSize=21.sp,style=amountStyle,maxLines=1,softWrap=false)
                            }
                        }
                    }
                }
            }
            if(edit || f.expression.length>6)TextButton({update(f.copy(expression=""))}){Text("Clear amount")}
            if(f.expression.any{it in "+−×÷"})PairRow("Calculate",runCatching{money(calculate(f.expression))}.getOrDefault("…")){
                runCatching{update(f.copy(expression=decimal(calculate(f.expression))))}.onFailure{vm.error="Check the expression"}
            }
            if(e.type==Type.EXPENSE || e.type==Type.INCOME){
                Row(full,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                    Small("Category")
                    TextButton({creating="Category"}){Text("+ Category")}
                }
                Pills(cats.map{b.label(it.id)},cats.indexOfFirst{it.id==e.category}){i->change(e.copy(category=cats[i].id))}
            }
            Row(full,horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                fun date(value:Long){change(e.copy(day=value,status=if(value>now().toLocalDate().toEpochDay())Status.PLANNED else Status.POSTED))}
                DateButton(e.day,::date)
                TimeButton(e.minute){change(e.copy(minute=it))}
                TextButton({date(now().toLocalDate().minusDays(1).toEpochDay())}){Text("Yesterday")}
            }
            Field(if(e.type==Type.ADJUSTMENT)"Reason" else "Note (optional)",e.note){change(e.copy(note=it))}
            e.attachments.forEach{file->
                PairRow(file.name,"Remove"){change(e.copy(attachments=e.attachments-file))}
            }
            TextButton({
                vm.change({it.copy(draft=f)}){close();activity.attachFile()}
            },enabled=!vm.busy){Text("+ Attach receipt · 4 MiB max")}
            if(e.type==Type.TRANSFER){
                Field("Fee in taka",f.feeText){update(f.copy(feeText=it))}
                Pills(listOf("Added to debit","Deducted from amount"),if(e.deducted)1 else 0){change(e.copy(deducted=it==1))}
            }
            if(e.status==Status.PLANNED)Small("Planned · excluded from balances")
            PairRow("Details",if(expanded)"Hide" else "Show"){expanded=!expanded}
            if(expanded){
                Field("Merchant or payee",e.merchant){change(e.copy(merchant=it))}
                Field("Reference",e.reference){change(e.copy(reference=it))}
                Field("Tags, separated by commas",f.tagText){update(f.copy(tagText=it))}
                Check("Bookmark",e.star){change(e.copy(star=it))}
                Check("Allow negative balance or use reserved savings",f.overrideFunds){update(f.copy(overrideFunds=it))}
                if(e.type==Type.EXPENSE){
                    val options=cats.filter{it.id!=e.category}
                    Small("Split this purchase")
                    Pills(listOf("No split")+options.map{b.label(it.id)},options.indexOfFirst{it.id==f.second}+1){
                        update(f.copy(second=options.getOrNull(it-1)?.id))
                    }
                    if(f.second!=null)Field("Second category amount",f.secondAmount){update(f.copy(secondAmount=it))}
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Row(full.padding(vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(9.dp)){
            Button({submit(false)},Modifier.weight(1f).heightIn(min=50.dp),enabled=!vm.busy){
                Text(if(edit)"Save changes" else if(e.status==Status.PLANNED)"Save plan" else "Save "+e.type.pretty().lowercase(),maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            if(!edit)FilledTonalButton({submit(true)},Modifier.heightIn(min=50.dp).defaultMinSize(minWidth=50.dp).semantics{contentDescription="Save and add another"},enabled=!vm.busy){Text("+")}
        }
    }
    if(creating=="Account")AccountEdit(vm,b,null){creating=""}
    if(creating=="Category")CategoryEdit(vm,b,null,e.type){creating=""}
}

@Composable fun Check(label:String,on:Boolean,toggle:(Boolean)->Unit){
    Row(full.defaultMinSize(minHeight=48.dp)
        .toggleable(value=on,role=Role.Checkbox,onValueChange=toggle),
        verticalAlignment=Alignment.CenterVertically){
        Checkbox(on,null)
        Text(label,Modifier.padding(start=8.dp))
    }
}

@Composable fun Detail(vm:MintModel,b:Book,e:Entry,close:()->Unit,edit:(Form)->Unit){
    val activity=androidx.activity.compose.LocalActivity.current as MainActivity
    var confirm by remember{mutableStateOf(false)}
    fun status(state:Status){
        vm.change({it.post(e.next().copy(status=state))},close)
    }
    Sheet(close){
        Heading(b.title(e))
        Text(money(e.amount),fontSize=26.sp)
        Small(e.date.pretty()+" · "+e.minute.time()+" · "+b.account(e.account).name)
        e.exchange?.let{Small(it.description())}
        if(e.note.isNotBlank())Text(e.note)
        e.attachments.forEach{file->PairRow(file.name,"Export unencrypted copy"){activity.downloadFile(file)}}
        if(e.merchant.isNotBlank())Small(e.merchant)
        if(e.reference.isNotBlank())Small(e.reference)
        if(e.tags.isNotEmpty())Small(e.tags.joinToString(" · "))
        e.split.forEach{(k,v)->PairRow(b.label(k),money(v))}
        if(e.fee>0)PairRow("Fee",money(e.fee))
        if(e.status==Status.TRASH){
            Button({val prior=b.history.last{it.id==e.id && it.status!=Status.TRASH};status(prior.status)}){Text("Restore")}
        }else{
            Button({edit(e.next().form())},full){Text("Edit")}
            if(e.type!=Type.ADJUSTMENT){
                TextButton({edit(e.duplicate().form())}){Text("Duplicate on original date")}
                TextButton({edit(e.duplicate().copy(day=now().toLocalDate().toEpochDay()).form())}){Text("Duplicate today")}
            }
            val previous=b.history.lastOrNull{it.id==e.id && it.version<e.version && it.status!=Status.TRASH}
            if(previous!=null)TextButton({
                val fresh=e.next()
                edit(previous.copy(version=fresh.version,operation=fresh.operation,recorded=fresh.recorded).form())
            }){Text("Review previous version")}
            if(e.status==Status.POSTED && e.type==Type.EXPENSE)TextButton({
                edit(Form(Entry(e.account,Type.REFUND,0,now().toLocalDate().toEpochDay(),now().toLocalTime().toSecondOfDay()/60,e.category,purchase=e.id)))
            }){Text("Record refund")}
            if(e.status==Status.PLANNED && e.day<=now().toLocalDate().toEpochDay())TextButton({status(Status.POSTED)}){Text("Post now")}
            TextButton({if(confirm)status(Status.TRASH) else confirm=true}){Text(if(confirm)"Confirm move to trash" else "Move to trash",color=colors.error)}
        }
        Small("Revision history")
        b.history.filter{it.id==e.id}.asReversed().forEach{item->
            if(item.version<e.version && item.status!=Status.TRASH && e.status!=Status.TRASH){
                TextButton({
                    val next=e.next()
                    edit(item.copy(version=next.version,operation=next.operation,recorded=next.recorded).form())
                },enabled=!vm.busy){Text("Review revision "+(item.version+1))}
            }
            Small("v"+(item.version+1)+" · "+item.status.pretty()+" · "+item.date.pretty()+" · "+money(item.amount)+" · "+b.account(item.account).name)
        }
    }
}
