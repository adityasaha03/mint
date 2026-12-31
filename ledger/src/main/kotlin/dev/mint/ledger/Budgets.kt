package dev.mint.ledger

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.math.BigDecimal
import java.math.RoundingMode
import java.lang.Math.addExact
import java.lang.Math.subtractExact

@Serializable data class Budget(
    val category:String?,val start:Long,val allocation:Long,val days:Int=0,
    val rollover:Boolean=false,val cap:Int?=null,val warn:Int=80,
    val overrides:Map<Long,Long> = emptyMap(),val id:String=id()
){
    init{
        require(days in 0..366 && (cap==null || cap in 0..100) && warn in 1..100)
        require(allocation in 0..10000000000000L && overrides.values.all{it in 0..10000000000000L})
        LocalDate.ofEpochDay(start)
        require(overrides.keys.all{it>=start && boundary(index(it))==it})
    }
    fun boundary(i:Int):Long{
        require(i>=0)
        return if(days==0)LocalDate.ofEpochDay(start).plusMonths(i.toLong()).toEpochDay() else start+i.toLong()*days
    }
    fun index(day:Long):Int{
        if(day<start)return -1
        if(days!=0)return Math.toIntExact((day-start)/days)
        val months=Math.toIntExact(ChronoUnit.MONTHS.between(YearMonth.from(LocalDate.ofEpochDay(start)),YearMonth.from(LocalDate.ofEpochDay(day))))
        return if(boundary(months)>day)months-1 else months
    }
}

data class PeriodBudget(
    val start:Long,val end:Long,val base:Long,val carry:Long,val spent:Long,
    val daysLeft:Int,val pace:Long,val warning:Boolean
){
    val limit get()=addExact(base,carry)
    val remaining get()=subtractExact(limit,spent)
    val daily get()=if(daysLeft<=0)0L else remaining.coerceAtLeast(0)/daysLeft
    val utilization get()=if(limit==0L)null else spent.toBigDecimal().movePointRight(2)
        .divide(limit.toBigDecimal(),1,RoundingMode.HALF_EVEN).toPlainString()
}

fun Book.saveBudget(plan:Budget):Book{
    plan.category?.let{require(category(it).let{c->!c.archived && c.type==Type.EXPENSE})}
    val old=budgets.find{it.id==plan.id}
    if(old!=null)require(old.category==plan.category)
    require(budgets.none{it.id!=plan.id && it.category==plan.category}){"Edit the existing limit for this category"}
    return copy(budgets=budgets.filterNot{it.id==plan.id}+plan).verified()
}

fun Book.overrideBudget(id:String,day:Long,amount:Long?):Book{
    val p=budgets.single{it.id==id}
    require(day>=p.start)
    val key=p.boundary(p.index(day))
    return saveBudget(p.copy(overrides=if(amount==null)p.overrides-key else p.overrides+(key to amount)))
}

// Allocate partial refunds against the original split, using cumulative amounts so the last
// refund exactly reverses each category. A remainder goes to the final split.
internal fun allocation(parts:Map<String,Long>,total:Long,amount:Long,selected:Set<String>):Long{
    var left=amount
    var included=0L
    var size=total
    for((key,part) in parts.toSortedMap()){
        val share=if(size==part)left else (left.toBigDecimal()*part.toBigDecimal())
            .divide(size.toBigDecimal(),0,RoundingMode.HALF_EVEN).longValueExact()
        if(key in selected)included=addExact(included,share)
        left-=share
        size-=part
    }
    return included
}

private fun Book.budgetRows(scope:String?,until:Long):Map<Long,Long>{
    val selected=categories.filter{it.id==scope || it.parent==scope}.map{it.id}.toSet()
    val rows=posted.filter{it.day<until}
    val byId=rows.associateBy{it.id}
    val refunds=mutableMapOf<String,Long>()
    val totals=mutableMapOf<Long,Long>()
    for(e in rows.sortedWith(compareBy({it.day},{it.minute},{it.id}))){
        val amount=when{
            scope==null->e.expense
            e.type==Type.REFUND->{
                val sale=byId.getValue(requireNotNull(e.purchase))
                if(sale.split.isEmpty()){if(sale.category in selected)-e.amount else 0L}
                else{
                    val before=refunds[sale.id]?:0L
                    val after=addExact(before,e.amount)
                    refunds[sale.id]=after
                    allocation(sale.split,sale.amount,before,selected)-allocation(sale.split,sale.amount,after,selected)
                }
            }
            e.type!=Type.EXPENSE->0L
            e.split.isNotEmpty()->e.split.filterKeys{it in selected}.values.fold(0L,::addExact)
            e.category in selected->e.amount
            else->0L
        }
        totals[e.day]=addExact(totals[e.day]?:0,amount)
    }
    return totals
}

fun Book.budgetPeriod(p:Budget,day:Long,today:Long=now().toLocalDate().toEpochDay()):PeriodBudget?{
    val index=p.index(day)
    if(index<0)return null
    val start=p.boundary(index)
    val end=p.boundary(index+1)
    val spent=mutableMapOf<Int,Long>()
    budgetRows(p.category,end).forEach{(d,v)->
        if(d>=p.start){
            val i=p.index(d)
            spent[i]=addExact(spent[i]?:0,v)
        }
    }
    fun base(i:Int)=p.overrides[p.boundary(i)]?:p.allocation
    var carry=0L
    if(p.rollover){
        require(index<=100000){"Choose a more recent budget start"}
        for(i in 0 until index){
            carry=subtractExact(addExact(base(i),carry),spent[i]?:0).coerceAtLeast(0)
            if(p.cap!=null)carry=minOf(carry,base(i+1)*p.cap/100)
        }
    }
    val amount=spent[index]?:0
    val limit=addExact(base(index),carry)
    val elapsed=(today-start+1).coerceIn(0,end-start)
    val left=(end-today).coerceIn(0,end-start).toInt()
    val warned=amount>0 && amount.toBigDecimal()*BigDecimal(100)>=limit.toBigDecimal()*p.warn.toBigDecimal()
    return PeriodBudget(start,end,base(index),carry,amount,left,if(elapsed==0L)0L else amount/elapsed,warned)
}

fun Book.childTotals(parent:String,day:Long):Pair<Long,Long>?{
    if(budgets.any{it.category==parent})return null
    val rows=budgets.filter{it.category!=null && category(it.category).parent==parent}.mapNotNull{budgetPeriod(it,day)}
    return if(rows.isEmpty())null else rows.fold(0L to 0L){s,p->addExact(s.first,p.limit) to addExact(s.second,p.spent)}
}
