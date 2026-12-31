package dev.mint.bridge

import dev.mint.ledger.*
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable data class BudgetInput(
    val start:String,val days:Int,val allocation:String,val rollover:Boolean,val cap:Int?,val warn:Int
)
@Serializable private data class Window(
    val start:String,val end:String,val base:String,val carry:String,val limit:String,val spent:String,
    val left:String,val allowance:String,val days:Int,val pace:String,val percent:String?,val warning:Boolean
)
@Serializable private data class Limit(
    val id:String,val label:String,val category:String?,val settings:BudgetInput,
    val period:Window?,val next:Window?,val overridden:Boolean
)
@Serializable private data class Aggregate(val label:String,val limit:String,val spent:String)
@Serializable private data class Dashboard(val limits:List<Limit>,val children:List<Aggregate>)
private fun isoBudget(day:Long)=LocalDate.ofEpochDay(day).toString()
private fun PeriodBudget.info()=Window(isoBudget(start),isoBudget(end-1),decimal(base),decimal(carry),decimal(limit),
    decimal(spent),decimal(remaining),decimal(daily),daysLeft,decimal(pace),utilization,warning)

internal fun Book.budgetChange(cmd:Mutation):Book{
    val old=budgets.find{it.id==cmd.subject}
    return when(cmd.action){
        "limit"->{
            require(cmd.subject.isBlank() || old!=null)
            val input=requireNotNull(cmd.budget)
            val start=LocalDate.parse(input.start).toEpochDay()
            require(input.allocation.matches(Regex("[0-9]{1,12}([.][0-9]{1,2})?")))
            saveBudget(Budget(cmd.linked.ifBlank{null},start,calculate(input.allocation),input.days,
                input.rollover,input.cap,input.warn,old?.overrides?:emptyMap(),old?.id?:id()))
        }
        "override"->{
            require(cmd.actual.isBlank() || cmd.actual.matches(Regex("[0-9]{1,12}([.][0-9]{1,2})?")))
            overrideBudget(cmd.subject,LocalDate.parse(cmd.day).toEpochDay(),cmd.actual.takeIf{it.isNotBlank()}?.let{calculate(it)})
        }
        "removeLimit"->copy(budgets=budgets-requireNotNull(old))
        else->error("Unsupported operation")
    }
}
private val budgetJson=Json{encodeDefaults=true}
internal fun Book.budgetInfo(cmd:Mutation):String{
    val day=LocalDate.parse(cmd.day).toEpochDay()
    val b=if(cmd.action=="inspect")this else budgetChange(cmd)
    val limits=b.budgets.map{p->
        val w=b.budgetPeriod(p,day)
        Limit(p.id,p.category?.let{b.label(it)}?:"Overall",p.category,BudgetInput(isoBudget(p.start),p.days,
            decimal(p.allocation),p.rollover,p.cap,p.warn),w?.info(),b.budgetPeriod(p,w?.end?:p.start)?.info(),
            w?.start in p.overrides)
    }
    val children=b.categories.filter{it.parent==null}.mapNotNull{c->
        b.childTotals(c.id,day)?.let{Aggregate(c.name,decimal(it.first),decimal(it.second))}
    }
    return budgetJson.encodeToString(Dashboard(limits,children))
}
