package dev.mint.ledger

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import kotlinx.serialization.Serializable

enum class BankKind { EARNED, OWED, FIXED_FEE, PERCENT_FEE }

private fun percent(text:String):BigDecimal{
    require(text.matches(Regex("[0-9]{1,3}([.][0-9]{1,6})?"))){"Use a nonnegative percentage with up to six decimals"}
    return text.toBigDecimal()
}

@Serializable data class BankPlan(
    val name:String,val account:String,val category:String,val kind:BankKind,
    val start:Long,val months:Int=1,val basis:Basis=Basis.MONTHLY,val compound:Boolean=false,
    val rates:Map<Long,String> = emptyMap(),val fixed:Long=0,val withholding:String="0",
    val automatic:Boolean=false,val closed:Long?=null,val id:String=id()
){
    init{
        require(name.isNotBlank() && name.length<=100 && months in 1..120)
        require(percent(withholding)<=BigDecimal(100))
        require(closed==null || closed>=start)
        LocalDate.ofEpochDay(start)
        if(kind==BankKind.FIXED_FEE)require(fixed>0){"Enter a fee"}
        else require(start in rates){"Enter a starting rate"}
        rates.forEach{(day,value)->require(day>=start);percent(value)}
        require(kind==BankKind.EARNED || percent(withholding).signum()==0)
    }
    val type get()=if(kind==BankKind.EARNED)Type.INCOME else Type.EXPENSE
    fun end(index:Int):Long?{
        val boundary=LocalDate.ofEpochDay(start).plusMonths(index.toLong()*months)
        if(closed!=null && boundary.toEpochDay()>=closed)return null
        val full=LocalDate.ofEpochDay(start).plusMonths((index+1L)*months).toEpochDay()
        if(closed==null || full<=closed)return full
        return if(kind==BankKind.FIXED_FEE || kind==BankKind.PERCENT_FEE)null else closed
    }
}

@Serializable data class BankEvent(
    val plan:String,val from:Long,val day:Long,val gross:Long,val tax:Long,val entry:String?=null,
    val skipped:Boolean=false,val reason:String="",val linked:Boolean=false
){
    val key get()="$plan/$day"
    val net get()=gross-tax
    val pending get()=entry==null && !skipped
}

internal fun Book.verifyBank(latest:Map<String,Entry>){
    val plans=agreements.associateBy{it.id}
    require(plans.size==agreements.size)
    agreements.forEach{p->
        require(account(p.account).day<=p.start && category(p.category).type==p.type){"Check opening date and category"}
    }
    val used=mutableSetOf<String>()
    bankEvents.groupBy{it.plan}.forEach{(id,events)->
        val p=plans.getValue(id)
        events.forEachIndexed{i,e->
            require(e.day==p.end(i) && e.from==(events.getOrNull(i-1)?.day?:p.start))
            require(e.tax in 0..e.gross && !(e.skipped && e.entry!=null))
            e.entry?.let{key->
                val row=latest.getValue(key)
                require(used.add(key) && row.type==p.type && row.day==e.day && row.status==Status.POSTED &&
                    row.account==p.account && row.category==p.category){"Review the linked bank posting first"}
            }
        }
    }
}

fun Book.addBank(p:BankPlan):Book{
    require(!account(p.account).archived && !category(p.category).archived)
    require(agreements.none{it.name.equals(p.name,true) && it.account==p.account}){"Choose a distinct plan name"}
    return copy(agreements=agreements+p).verified()
}

fun Book.amendBank(id:String,day:Long,rate:String?=null):Book{
    val plan=agreements.single{it.id==id && it.closed==null}
    val last=bankEvents.lastOrNull{it.plan==id}?.day?:plan.start
    require(day>=last){"Earlier periods already have a recorded estimate"}
    val changed=if(rate==null)plan.copy(closed=day) else{
        require(plan.kind!=BankKind.FIXED_FEE && day !in plan.rates)
        plan.copy(rates=plan.rates+(day to rate))
    }
    return copy(agreements=agreements.map{if(it.id==id)changed else it}).verified()
}

// [from, day) uses the balance after each day's movements. Posting day begins the next period.
fun Book.bankPreview(plan:BankPlan):BankEvent?{
    val history=bankEvents.filter{it.plan==plan.id}
    val from=history.lastOrNull()?.day?:plan.start
    val day=plan.end(history.size)?:return null
    fun value(balance:Long)=if(plan.kind==BankKind.EARNED)balance.coerceAtLeast(0)
        else if(plan.kind==BankKind.OWED)Math.negateExact(balance.coerceAtMost(0))
        else if(balance<0)Math.negateExact(balance) else balance
    fun event(gross:Long,tax:Long=0)=BankEvent(plan.id,from,day,gross,tax)
    if(plan.kind==BankKind.FIXED_FEE)return event(plan.fixed)
    val rates=plan.rates.toSortedMap().map{Rate(LocalDate.ofEpochDay(it.key),percent(it.value))}
    if(plan.kind==BankKind.PERCENT_FEE){
        val rate=rates.last{it.effective.toEpochDay()<day}.percent
        val closing=value(balances(day-1).getValue(plan.account))
        return event((closing.toBigDecimal()*rate).movePointLeft(2).setScale(0,RoundingMode.HALF_EVEN).longValueExact())
    }
    var balance=balances(from).getValue(plan.account)
    val principal=value(balance)
    val changes=sortedMapOf<LocalDate,Long>()
    posted.filter{it.day>from && it.day<day && plan.account in it.legs()}.groupBy{it.date}.toSortedMap().forEach{(date,rows)->
        val before=value(balance)
        balance=rows.fold(balance){s,r->Math.addExact(s,r.legs().getValue(plan.account))}
        changes[date]=value(balance)-before
    }
    val estimate=forecast(principal,LocalDate.ofEpochDay(from),LocalDate.ofEpochDay(day),rates,plan.basis,
        percent(plan.withholding),plan.compound,changes,LocalDate.ofEpochDay(plan.start))
    return event(estimate.gross,estimate.withheld)
}

fun Book.bankMatches(e:BankEvent):List<Entry>{
    val plan=agreements.single{it.id==e.plan}
    val used=(bankEvents.mapNotNull{it.entry}+dues.mapNotNull{it.entry}).toSet()
    return posted.filter{it.day==e.day && it.account==plan.account && it.category==plan.category &&
        it.type==plan.type && it.id !in used && it.split.isEmpty()}
}

fun Book.resolveBank(key:String,actual:Long?=null,link:String?=null,skip:Boolean=false):Book{
    val e=bankEvents.single{it.key==key}
    val p=agreements.single{it.id==e.plan}
    require(!e.skipped)
    val matches=bankMatches(e)
    var book=this
    val updated=when{
        skip->{require(e.pending);e.copy(skipped=true,reason="Skipped")}
        link!=null->{
            require(e.pending && matches.any{it.id==link})
            e.copy(entry=link,linked=true,reason="Linked to existing posting")
        }
        else->{
            val amount=actual?:e.net
            require(amount>0){"Enter a positive bank amount or skip"}
            val old=e.entry?.let{keyId->posted.single{it.id==keyId}}
            if(old==null)require(matches.none{it.amount==amount}){"Link the matching bank entry instead"}
            if(old?.amount==amount)return this
            val row=old?.next()?.copy(amount=amount)?:Entry(p.account,p.type,amount,e.day,0,p.category,note=p.name)
            book=post(row)
            e.copy(entry=row.id,reason=if(amount==e.net)"Confirmed" else "Reconciled")
        }
    }
    return book.copy(bankEvents=bankEvents.map{if(it.key==key)updated else it}).verified()
}

internal fun Book.recoverBank(today:LocalDate,limit:Int):Book{
    var b=this
    var left=limit
    // Across plans, earlier actuals must affect the principal of later periods.
    while(left>0){
        val counts=b.bankEvents.groupingBy{it.plan}.eachCount()
        val p=agreements.mapNotNull{p->p.end(counts[p.id]?:0)?.let{p to it}}
            .filter{it.second<=today.toEpochDay()}.minByOrNull{it.second}?.first?:break
        val e=try{b.bankPreview(p)!!}catch(_:ArithmeticException){
            val day=p.end(counts[p.id]?:0)!!
            BankEvent(p.id,b.bankEvents.lastOrNull{it.plan==p.id}?.day?:p.start,day,0,0,reason="Amount out of range")
        }
        val reason=when{
            e.reason.isNotBlank()->e.reason
            b.account(p.account).archived || b.category(p.category).archived->"Unavailable account or category"
            b.bankMatches(e).isNotEmpty()->"Possible existing posting"
            e.net==0L->"Zero net estimate"
            !p.automatic->"Awaiting confirmation"
            b.bankEvents.any{it.pending && it.plan==p.id}->"Review previous period"
            else->""
        }
        b=b.copy(bankEvents=b.bankEvents+e.copy(reason=reason))
        if(reason.isEmpty()){
            try{b=b.resolveBank(e.key)}
            catch(_:IllegalArgumentException){b=b.copy(bankEvents=b.bankEvents.dropLast(1)+e.copy(reason="Check available funds"))}
            catch(_:ArithmeticException){b=b.copy(bankEvents=b.bankEvents.dropLast(1)+e.copy(reason="Amount out of range"))}
        }
        left--
    }
    return b
}
