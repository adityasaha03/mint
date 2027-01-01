package dev.mint.ledger

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.lang.Math.addExact
import kotlinx.serialization.Serializable

@Serializable data class GoalMove(val day:Long,val delta:Long,val account:String,val entry:String?=null,val note:String="")
@Serializable data class Goal(
    val name:String,val target:Long,val account:String,val deadline:Long?=null,
    val moves:List<GoalMove> = emptyList(),val paused:Boolean=false,val cancelled:Boolean=false,
    val monthly:Long=0,val next:Long?=null,val id:String=id(),val anchor:Int?=next?.let{LocalDate.ofEpochDay(it).dayOfMonth},
    val funding:String?=null
){
    init{
        require(name.isNotBlank() && name.length<=100 && target>0 && monthly>=0)
        require(monthly==0L || next!=null)
        require(anchor==null || anchor in 1..31)
        deadline?.let{LocalDate.ofEpochDay(it)}
        next?.let{LocalDate.ofEpochDay(it)}
    }
    val saved get()=if(cancelled)0L else moves.fold(0L){s,m->addExact(s,m.delta)}
    val left get()=(target-saved).coerceAtLeast(0)
    fun needed(today:LocalDate):Long?{
        val end=deadline?.let{LocalDate.ofEpochDay(it)}?:return null
        val months=(ChronoUnit.MONTHS.between(YearMonth.from(today),YearMonth.from(end))+1).coerceAtLeast(1)
        return left/months+if(left%months==0L)0L else 1L
    }
    fun finish():LocalDate?{
        if(monthly<=0 || next==null || paused || cancelled || left==0L)return null
        val steps=(left-1)/monthly
        return if(steps>12000)null else LocalDate.ofEpochDay(next).plusMonths(steps)
    }
}

fun Book.reserved(key:String)=goals.filter{it.account==key}.fold(0L){sum,g->addExact(sum,g.saved)}
fun Book.available(key:String)=Math.subtractExact(balances().getValue(key),reserved(key))
internal fun Book.verifyGoals(latest:Map<String,Entry>){
    require(goals.distinctBy{it.id}.size==goals.size)
    val linked=mutableSetOf<String>()
    goals.forEach{g->
        require(!account(g.account).kind.liability)
        g.funding?.let{require(it!=g.account && !account(it).kind.liability && fx.unit(it)=="BDT")}
        var balance=0L
        g.moves.forEach{m->
            balance=addExact(balance,m.delta)
            require(balance>=0L && m.day>=account(m.account).day)
            m.entry?.let{k->
                val e=latest.getValue(k)
                require(linked.add(k) && e.type==Type.TRANSFER && e.status==Status.POSTED && e.day==m.day &&
                    e.destination==m.account && e.received==m.delta){"Review the linked goal transfer first"}
            }
        }
    }
}

fun Book.saveGoal(input:Goal):Book{
    val old=goals.find{it.id==input.id}
    require(old?.cancelled!=true)
    require(!account(input.account).archived && !account(input.account).kind.liability)
    require(goals.none{it.id!=input.id && !it.cancelled && it.name.equals(input.name,true)}){"Use a unique active goal name"}
    require(fx.unit(input.account)=="BDT")
    input.funding?.let{require(input.monthly>0 && !account(it).archived)}
    val goal=input.copy(moves=old?.moves?:emptyList(),cancelled=false)
    val result=copy(goals=goals.filterNot{it.id==goal.id}+goal)
    if(old?.account!=goal.account)require(result.available(goal.account)>=0){"Not enough free money in the selected account"}
    return result.verified()
}

fun Book.goalMove(id:String,delta:Long,day:Long,source:String?=null,scheduled:Boolean=false,today:LocalDate=now().toLocalDate()):Book{
    val goal=goals.single{it.id==id && !it.cancelled}
    require(day<=today.toEpochDay() && day>=account(goal.account).day)
    require(delta!=0L && delta>=-goal.saved && (delta<0 || !goal.paused))
    require(!account(goal.account).archived || delta<0)
    val transfer=source?.let{
        require(!account(it).kind.liability && delta>0)
        Entry(it,Type.TRANSFER,delta,day,720,destination=goal.account,note="Savings · "+goal.name)
    }
    val updated=transfer?.let{post(it)}?:this
    require(delta<0 || updated.available(goal.account)>=delta){"This money is already reserved or unavailable"}
    val move=GoalMove(day,delta,goal.account,transfer?.id,if(scheduled)"Scheduled" else if(delta<0)"Released" else "Added")
    val next=if(scheduled){
        require(goal.next==day && goal.monthly>0)
        LocalDate.ofEpochDay(day).plusMonths(1).let{it.withDayOfMonth(minOf(goal.anchor?:it.dayOfMonth,it.lengthOfMonth()))}.toEpochDay()
    }else goal.next
    return updated.copy(goals=goals.map{if(it.id==id)it.copy(moves=it.moves+move,next=next) else it}).verified()
}

fun Book.goalState(id:String,action:String,today:LocalDate=now().toLocalDate()):Book{
    val goal=goals.single{it.id==id && !it.cancelled}
    val changed=when(action){
        "cancel"->goal.copy(cancelled=true,paused=true,next=null,monthly=0)
        "pause"->goal.copy(paused=true)
        "resume"->{
            var next=goal.next?.let{LocalDate.ofEpochDay(it)}
            if(next!=null && next<today){
                next=next.plusMonths(ChronoUnit.MONTHS.between(YearMonth.from(next),YearMonth.from(today)))
                if(next<today)next=next.plusMonths(1)
            }
            goal.copy(paused=false,next=next?.toEpochDay())
        }
        else->error("Unknown goal action")
    }
    return copy(goals=goals.map{if(it.id==id)changed else it}).verified()
}

internal fun Book.recoverGoals(today:LocalDate):Book{
    var b=this
    var left=100
    for(original in goals){
        var g=original
        while(!g.cancelled && !g.paused && g.monthly>0 && g.left>0 && left>0){
            val next=g.next?:break
            if(next>today.toEpochDay())break
            val amount=minOf(g.monthly,g.left)
            val source=g.funding?:g.account
            if(b.account(g.account).archived || b.account(source).archived || b.available(source)<amount ||
                next<b.account(g.account).day || next<b.account(source).day)break
            if(g.funding!=null){
                if(b.balances(next).getValue(source)<amount)break
                // A possible manual or recurring contribution must be resolved before catching up.
                if(b.posted.any{it.account==source && it.destination==g.account && it.day==next && it.received==amount})break
            }
            b=b.goalMove(g.id,amount,next,g.funding,scheduled=true,today=today)
            g=b.goals.single{it.id==original.id}
            left--
        }
    }
    return b
}
