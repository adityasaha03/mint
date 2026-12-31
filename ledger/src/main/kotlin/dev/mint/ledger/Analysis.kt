package dev.mint.ledger

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.YearMonth
import java.math.RoundingMode.HALF_EVEN
import java.math.BigDecimal

@Serializable data class ScopeReport(val month:String,val tab:String="Expenses",val account:String="",val tag:String="",
    val query:String="",val category:String="",val merchant:String="",val day:String="",val annual:Boolean=false,
    val code:String="",val hidden:Boolean=true,val min:String="",val max:String="")
@Serializable data class Point(val name:String,val value:String,val weight:Double,val share:String="")
@Serializable data class DetailRow(val id:String,val day:String,val title:String,val merchant:String,val account:String,
    val note:String,val tags:String,val reference:String,val amount:String,val original:String,val fee:String,val type:String)
@Serializable data class Report(val period:String,val scope:String,val currency:String,val total:String,val previous:String,
    val change:String,val average:String,val income:String,val expenses:String,val savings:String,val partial:Boolean,
    val bars:List<Point>,val categories:List<Point>,val merchants:List<Point>,val days:List<Point>,val rows:List<DetailRow>,
    val snapshot:List<List<String>>,val comparison:String,val missing:Int,val basis:String)
private data class Portion(val row:Entry,val category:String,val value:Long?,val original:String)
private fun List<Portion>.sumValue():Long?=if(any{it.value==null})null else fold(0L){n,p->Math.addExact(n,p.value!!)}
private fun ratio(n:Long?,d:Long?,positive:Boolean=false):String{
    if(n==null || d==null || d<=0)return "Unavailable"
    val percent=n.toBigDecimal().movePointRight(2).divide(d.toBigDecimal(),2,HALF_EVEN).stripTrailingZeros()
    return (if(positive && percent.signum()>0)"+" else "")+percent.toPlainString()+"%"
}
fun Book.analyze(q:ScopeReport,today:LocalDate=now().toLocalDate()):Report{
    val month=YearMonth.parse(q.month)
    val code=q.code.ifBlank{fx.reporting}
    require(code in fx.digits && q.tab in listOf("Expenses","Income","Budgets","Trends","Statement"))
    val first=if(q.annual)month.atDay(1).withDayOfYear(1) else month.atDay(1)
    val end=if(q.annual)first.plusYears(1) else first.plusMonths(1)
    val prior=if(q.annual)first.minusYears(1) else first.minusMonths(1)
    val begin=minOf(prior,month.minusMonths(5).atDay(1))
    val partial=today<end.minusDays(1)
    val span=(minOf(today,end.minusDays(1)).toEpochDay()-first.toEpochDay()+1).coerceAtLeast(0)
    val base=search(begin.toEpochDay() until end.toEpochDay(),Search(q.query,q.tag,q.account.ifBlank{null},min=q.min,max=q.max))
        .filter{q.hidden || !account(it.account).archived && it.destination?.let{d->!account(d).archived}!=false}
    val byId=posted.associateBy{it.id}
    val refunds=mutableMapOf<String,Long>()
    val shares=mutableMapOf<String,Map<String,Long>>()
    for(r in posted.filter{it.type==Type.REFUND}.sortedWith(compareBy({it.day},{it.minute},{it.id}))){
        val p=byId.getValue(r.purchase!!)
        if(p.split.isEmpty())continue
        val before=refunds[p.id]?:0
        val after=before+r.amount
        refunds[p.id]=after
        shares[r.id]=p.split.keys.associateWith{k->allocation(p.split,p.amount,before,setOf(k))-allocation(p.split,p.amount,after,setOf(k))}
    }
    fun text(n:Long?)=n?.let{fx.format(it,code)}?:"Missing FX"
    fun merchant(e:Entry)=e.merchant.trim().ifBlank{"Unspecified"}
    fun convert(e:Entry,n:Long):Long?{
        val x=e.exchange
        if(x!=null && code!="BDT"){
            val units=fx.digits.getValue(code)
            fun minor(v:String)=v.toBigDecimal().movePointRight(units).longValueExact()
            if(code==x.code){
                if(e.type==Type.TRANSFER && n==e.fee)return minor(x.fee)
                if(e.type==Type.TRANSFER && n==-e.fee)return -minor(x.fee)
                if(n==e.amount && e.type!=Type.TRANSFER)return minor(x.original)
                if(n==e.legs()[e.account] && n<0)return -Math.addExact(minor(x.original),minor(x.fee))
            }
            if(code==x.target && e.destination!=null && n==e.received)return minor(x.received)
        }
        return fx.convert(n,e.day,code)
    }
    fun part(e:Entry,name:String,n:Long)=Portion(e,name,convert(e,n),e.exchange?.description()?:money(n))
    val flow=base.flatMap{e->
        val parts=shares[e.id]?:e.split
        when{
            parts.isNotEmpty()->{
                val rows=parts.filterValues{it!=0L}.map{(k,n)->part(e,label(k),n)}
                val total=convert(e,e.expense)
                if(total!=null && rows.isNotEmpty() && rows.sumValue()!=null){
                    val last=rows.last()
                    rows.dropLast(1)+last.copy(value=last.value!!+(total-rows.sumValue()!!))
                }else rows
            }
            e.type==Type.INCOME->listOf(part(e,label(e.category),e.amount))
            e.type==Type.TRANSFER && e.fee>0->listOf(part(e,"Transfer fees",e.fee))
            e.expense!=0L->listOf(part(e,label(e.category),e.expense))
            else->emptyList()
        }
    }
    fun matches(p:Portion)= (q.category.isBlank() || p.category==q.category) &&
        (q.merchant.isBlank() || merchant(p.row).equals(q.merchant,true))
    val raw=when(q.tab){
        "Statement"->base.map{e->part(e,title(e),if(q.account.isNotBlank())e.legs().getValue(q.account) else e.legs().values.fold(0L,Math::addExact))}
        "Income"->flow.filter{it.row.type==Type.INCOME}
        else->flow.filter{it.row.type!=Type.INCOME}
    }.filter(::matches)
    fun period(a:LocalDate,z:LocalDate)=raw.filter{it.row.date>=a && it.row.date<z}
    val all=period(first,end)
    val selected=all.filter{q.day.isBlank() || it.row.date.toString()==q.day}
    val current=selected.sumValue()
    val old=period(prior,first).sumValue()
    val comparable=q.day.isBlank() && !partial && accounts.any{(q.account.isBlank() || q.account==it.id) && it.day<=prior.toEpochDay()}
    val metrics=flow.filter{p->matches(p) && p.row.date>=first && (q.day.isBlank() || p.row.date.toString()==q.day)}
    val income=metrics.filter{it.row.type==Type.INCOME}.sumValue()
    val expense=metrics.filter{it.row.type!=Type.INCOME}.sumValue()
    val delta=if(current==null || old==null || !comparable)null else Math.subtractExact(current,old)
    fun points(groups:Map<String,List<Portion>>,sorted:Boolean=false):List<Point>{
        val values=groups.mapValues{it.value.sumValue()}
        val max=values.values.filterNotNull().maxOfOrNull{kotlin.math.abs(it.toDouble())}?.coerceAtLeast(1.0)?:1.0
        val list=values.map{(name,n)->Point(name,text(n),(n?.toDouble()?:0.0)/max,if(sorted)ratio(n,current) else "")}
        return if(sorted)list.sortedByDescending{it.weight} else list
    }
    val bars=points((5 downTo 0).associate{i->
        val m=month.minusMonths(i.toLong())
        m.toString() to period(m.atDay(1),m.plusMonths(1).atDay(1))
    })
    val days=points(all.groupBy{it.row.date.toString()}.toSortedMap())
    val accountLabel=q.account.takeIf{it.isNotBlank()}?.let{account(it).name}?:"All accounts"
    val details=selected.map{p->
        val e=p.row
        DetailRow(e.id,e.date.toString(),p.category,e.merchant,account(e.account).name+(e.destination?.let{" → "+account(it).name}?:""),
            e.note,e.tags.joinToString(", "),e.reference,text(p.value),p.original,money(e.fee),e.type.name)
    }
    val plan=mutableListOf<List<String>>()
    fun line(group:String,name:String,value:String){plan+=listOf(group,name,value)}
    val opening=balances(first.toEpochDay()-1)
    val closing=balances(end.toEpochDay()-1)
    val keys=accounts.filter{(q.account.isBlank() || q.account==it.id) && (q.hidden || !it.archived)}
    for(a in keys)line("Opening → closing",a.name,money(opening.getValue(a.id))+" → "+money(closing.getValue(a.id)))
    line("Book value","Net worth at period end",money(closing.values.fold(0L,Math::addExact)))
    for(m in bars){
        val close=balances(YearMonth.parse(m.name).atEndOfMonth().toEpochDay())
        line("Net worth",m.name,money(close.values.fold(0L,Math::addExact)))
    }
    budgets.forEach{p->budgetPeriod(p,minOf(today,end.minusDays(1)).toEpochDay(),today.toEpochDay())?.let{v->
        line("Budget",p.category?.let{label(it)}?:"Overall",money(v.spent)+" / "+money(v.limit))
    }}
    loans.forEach{line(if(it.lent)"Receivable" else "Payable",it.person,money(it.remaining))}
    goals.forEach{line("Goal",it.name,money(it.saved)+" / "+money(it.target))}
    val active=rules.filter{!it.cancelled && !it.paused && it.next()!=null && it.template.type==Type.EXPENSE}
    active.forEach{line(if(it.subscription)"Subscription" else "Commitment",it.name,it.next().toString()+" · "+money(it.nextAmount()))}
    var due=0L
    val forecastMatches=mutableSetOf<String>()
    for(rule in active){
        var index=rule.index
        while(true){
            val at=rule.next(index++)?:break
            if(at>=today.plusDays(30))break
            if(at<today || rule.exceptions[at.toEpochDay()]==0L)continue
            if(matches(rule,at.toEpochDay()).any{forecastMatches.add(it.id)})continue
            due=Math.addExact(due,rule.price(at.toEpochDay()))
        }
    }
    line("Forecast","Scheduled expenses over next 30 days",money(due))
    val recurring=dues.mapNotNull{it.entry}.toSet()
    val costs=metrics.filter{it.row.type!=Type.INCOME}
    line("Expense mix","Scheduled · $code",text(costs.filter{it.row.id in recurring}.sumValue()))
    line("Expense mix","Other · $code",text(costs.filter{it.row.id !in recurring}.sumValue()))
    val scope=listOf(q.tab,accountLabel,q.category,q.merchant,q.tag.takeIf{it.isNotBlank()}?.let{"Tag $it"},q.query,q.day,
        if(q.min.isNotEmpty() || q.max.isNotEmpty())"BDT ${q.min}–${q.max}" else "",if(q.hidden)"Archived included" else "Archived excluded").filterNotNull().filter{it.isNotBlank()}.joinToString(" · ")
    val avgDays=if(q.day.isEmpty())span else 1L
    return Report("$first – "+end.minusDays(1),scope,code,text(current),if(q.day.isEmpty())text(old) else "Unavailable",
        ratio(delta,old,true),if(avgDays==0L || current==null)"Unavailable" else text(current.toBigDecimal().divide(avgDays.toBigDecimal(),0,HALF_EVEN).longValueExact())+" / $avgDays days",
        text(income),text(expense),ratio(if(income!=null && expense!=null)Math.subtractExact(income,expense) else null,income),partial,
        bars,points(selected.groupBy{it.category},true),points(selected.groupBy{merchant(it.row)},true),days,details,plan,
        "$prior – "+first.minusDays(1),selected.count{it.value==null},
        "Posted only · BDT book values or original currency and dated rates · shares use the selected total · savings uses income")
}
