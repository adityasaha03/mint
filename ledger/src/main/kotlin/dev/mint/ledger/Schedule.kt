package dev.mint.ledger

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.math.BigDecimal
import java.math.RoundingMode
import java.math.MathContext

enum class Cadence { MONTHLY, WEEKLY, DAILY, YEARLY }
enum class Posting { REVIEW, AUTOMATIC, REMINDER }
enum class Outcome { POSTED, LINKED, SKIPPED, REVIEW, REMINDER }
@Serializable data class PriceChange(val day:Long,val amount:Long)
@Serializable data class Rule(
    val name:String,val template:Entry,val first:Long,val cadence:Cadence=Cadence.MONTHLY,
    val every:Int=1,val count:Int=0,val end:Long?=null,val mode:Posting=Posting.REVIEW,
    val subscription:Boolean=false,val monthEnd:Boolean=false,val weekdays:Set<Int> = emptySet(),
    val paused:Boolean=false,val cancelled:Boolean=false,val index:Int=0,val id:String=id(),
    val exceptions:Map<Long,Long> = emptyMap(),val prices:List<PriceChange> = emptyList(), val trialEnd:Long?=null, val noticeDays:Int=3
){
    init{
        require(name.isNotBlank() && name.length<=120 && every in 1..366 && count in 0..100000 && index>=0)
        require(end==null || end>=first)
        require(weekdays.all{it in 1..7} && (weekdays.isEmpty() || cadence==Cadence.WEEKLY))
        require(template.type in setOf(Type.EXPENSE,Type.INCOME,Type.TRANSFER))
        require(template.attachments.isEmpty() && template.reference.isEmpty() && template.amount>0)
        require(!subscription || template.type==Type.EXPENSE)
        require(noticeDays in 0..90 && (trialEnd==null || (subscription && trialEnd<=first)))
        require((prices.isEmpty() && exceptions.isEmpty()) || template.split.isEmpty())
        require(exceptions.all{it.key>=first && it.value>=0})
        require(prices.all{it.amount>0 && it.day>=first} && prices.zipWithNext().all{it.first.day<it.second.day})
        if(subscription){
            val maxAmount=Long.MAX_VALUE/365
            require(template.amount<=maxAmount && prices.all{it.amount<=maxAmount}){"Price too large for projections"}
        }
    }
    fun next(at:Int=index):LocalDate?{
        if(cancelled || (count!=0 && at>=count))return null
        val anchor=LocalDate.ofEpochDay(first)
        val step=every.toLong()*at
        val date=when(cadence){
            Cadence.MONTHLY->anchor.plusMonths(step)
            Cadence.YEARLY->anchor.plusYears(step)
            Cadence.DAILY->anchor.plusDays(step)
            Cadence.WEEKLY->if(weekdays.isEmpty())anchor.plusWeeks(step) else {
                val offsets=weekdays.map{(it-anchor.dayOfWeek.value+7)%7}.sorted()
                anchor.plusWeeks(step/every/offsets.size*every).plusDays(offsets[at%offsets.size].toLong())
            }
        }.let{if(monthEnd && cadence==Cadence.MONTHLY)YearMonth.from(it).atEndOfMonth() else it}
        return date.takeIf{end==null || it.toEpochDay()<=end}
    }
    fun price(day:Long)=exceptions[day]?.takeIf{it>0}?:prices.lastOrNull{it.day<=day}?.amount?:template.amount
    fun nextAmount()=price(next()?.toEpochDay()?:Long.MAX_VALUE)
    fun monthly()=annual().toBigDecimal().divide(BigDecimal(12),0,RoundingMode.HALF_EVEN).longValueExact()
    fun annual():Long{
        val periods=when(cadence){Cadence.MONTHLY->12;Cadence.YEARLY->1;Cadence.WEEKLY->52*maxOf(weekdays.size,1);Cadence.DAILY->365}
        return BigDecimal.valueOf(nextAmount()).multiply(periods.toBigDecimal()).divide(every.toBigDecimal(),0,RoundingMode.HALF_EVEN).longValueExact()
    }
}
@Serializable data class Due(val rule:String,val day:Long,val outcome:Outcome,val entry:String?=null,val reason:String=""){
    val key:String get()="$rule/$day"
    val waiting:Boolean get()=outcome==Outcome.REVIEW || outcome==Outcome.REMINDER
}
fun Book.schedule(source:String,name:String,first:LocalDate,interval:Cadence,every:Int,mode:Posting,
                  count:Int=0,subscription:Boolean=false,monthEnd:Boolean=false,end:LocalDate?=null,weekdays:Set<Int> = emptySet()):Book{
    val e=posted.first{it.id==source}
    require(e.exchange==null){"Use a fresh FX quote for each payment"}
    require(first>e.date){"Choose a date after the original payment"}
    val template=e.duplicate().copy(star=false)
    val rule=Rule(name.trim(),template,first.toEpochDay(),interval,every,count,end?.toEpochDay(),mode,subscription,monthEnd,weekdays)
    return copy(rules=rules+rule).verified()
}
fun Book.matches(rule:Rule,day:Long):List<Entry>{
    val used=(dues.mapNotNull{it.entry}+bankEvents.mapNotNull{it.entry}).toSet()
    val t=rule.template
    return posted.filter{it.day==day && it.type==t.type && it.account==t.account && it.destination==t.destination &&
        it.amount==rule.price(day) && it.category==t.category && it.id !in used}
}
fun Book.catchUp(at:LocalDateTime=now(),limit:Int=100):Book{
    var book=this
    var remaining=limit
    val updated=rules.map{original->
        var rule=original
        while(remaining>0){
            val date=rule.next() ?: break
            val t=rule.template
            if(date.atStartOfDay().plusMinutes(t.minute.toLong())>at)break
            val day=date.toEpochDay()
            val due=Due(rule.id,day,Outcome.REVIEW)
            val result=when{
                rule.exceptions[day]==0L->due.copy(outcome=Outcome.SKIPPED,reason="Skipped ahead")
                rule.paused->due.copy(outcome=Outcome.SKIPPED,reason="Paused")
                rule.mode==Posting.REMINDER->due.copy(outcome=Outcome.REMINDER)
                book.matches(rule,day).isNotEmpty()->due.copy(reason="Possible manual payment")
                book.hasAlert(rule,day)->due.copy(reason="Review matching SMS")
                rule.mode==Posting.REVIEW->due
                else->{
                    val e=t.duplicate().copy(day=day,amount=rule.price(day))
                    try{
                        book=book.post(e)
                        due.copy(outcome=Outcome.POSTED,entry=e.id)
                    }catch(_:IllegalArgumentException){due.copy(reason="Check balance, account or category")}
                    catch(_:ArithmeticException){due.copy(reason="Amount out of range")}
                }
            }
            book=book.copy(dues=book.dues+result)
            rule=rule.copy(index=rule.index+1)
            remaining--
        }
        rule
    }
    return (if(updated==rules)this else book.copy(rules=updated).verified()).recoverBank(at.toLocalDate(),remaining).recoverGoals(at.toLocalDate())
}
fun Book.decideDue(key:String,action:String,existing:String?=null,actual:Long?=null):Book{
    val d=dues.single{it.key==key && it.waiting}
    val rule=rules.single{it.id==d.rule}
    var book=this
    val result=when(action){
        "skip"->d.copy(outcome=Outcome.SKIPPED)
        "link"->{
            require(matches(rule,d.day).any{it.id==existing})
            d.copy(outcome=Outcome.LINKED,entry=existing)
        }
        "post"->{
            require(!hasAlert(rule,d.day) && !rule.cancelled && d.outcome!=Outcome.REMINDER && matches(rule,d.day).isEmpty()){"Review the matching entry first"}
            val e=rule.template.duplicate().copy(day=d.day,amount=actual?:rule.price(d.day))
            book=post(e)
            d.copy(outcome=Outcome.POSTED,entry=e.id)
        }
        else->error("Unknown action")
    }
    return book.copy(dues=dues.map{if(it.key==key)result else it}).verified()
}
fun Book.ruleState(id:String,action:String,at:LocalDateTime=now()):Book{
    val b=catchUp(at,1000)
    val current=b.rules.single{it.id==id && !it.cancelled}
    val next=current.next()
    require(next==null || next.atStartOfDay().plusMinutes(current.template.minute.toLong())>at){"Run catch-up again before changing this schedule"}
    val updated=when(action){
        "pause"->current.copy(paused=true)
        "resume"->current.copy(paused=false)
        "cancel"->current.copy(cancelled=true)
        else->error("Unknown action")
    }
    return b.copy(rules=b.rules.map{if(it.id==id)updated else it},
        dues=b.dues.map{if(updated.cancelled && it.rule==id && it.waiting)it.copy(outcome=Outcome.SKIPPED,reason="Cancelled") else it})
}

enum class Basis { MONTHLY, ACTUAL_YEAR, DAYS_365, DAYS_360 }
data class Rate(val effective:LocalDate,val percent:BigDecimal)
data class Estimate(val gross:Long,val withheld:Long,val net:Long)
fun forecast(principal:Long,from:LocalDate,until:LocalDate,rates:List<Rate>,basis:Basis,
             withholding:BigDecimal=BigDecimal.ZERO,compound:Boolean=false,movements:Map<LocalDate,Long> = emptyMap(),
             anchor:LocalDate=from):Estimate{
    require(principal>=0 && from<until && until<=from.plusYears(100))
    require(withholding>=BigDecimal.ZERO && withholding<=100.toBigDecimal())
    require(rates.isNotEmpty() && rates.all{it.percent>=BigDecimal.ZERO} && rates.zipWithNext().all{it.first.effective<it.second.effective} && rates.first().effective<=from)
    val mc=MathContext.DECIMAL128
    var balance=principal.toBigDecimal()
    var interest=BigDecimal.ZERO
    var date=from
    var step=java.time.temporal.ChronoUnit.MONTHS.between(YearMonth.from(anchor),YearMonth.from(from))+1
    var start=from
    var end=anchor.plusMonths(step)
    require(end>from)
    while(date<until){
        balance+=movements[date]?.toBigDecimal()?:BigDecimal.ZERO
        require(balance>=BigDecimal.ZERO)
        val days=when(basis){
            Basis.MONTHLY->12*(end.toEpochDay()-start.toEpochDay())
            Basis.ACTUAL_YEAR->date.lengthOfYear().toLong()
            Basis.DAYS_365->365L
            Basis.DAYS_360->360L
        }
        val rate=rates.last{it.effective<=date}.percent
        val daily=balance.multiply(rate,mc).divide((days*100).toBigDecimal(),mc)
        interest=interest.add(daily,mc)
        date=date.plusDays(1)
        if(date==end){
            if(compound)balance=principal.toBigDecimal()+movements.filterKeys{it>=from && it<date}.values.sumOf{it.toBigDecimal()}+interest
            start=end
            end=anchor.plusMonths(++step)
        }
    }
    fun round(v:BigDecimal)=v.setScale(12,RoundingMode.HALF_EVEN).setScale(0,RoundingMode.HALF_EVEN).longValueExact()
    val gross=round(interest)
    val tax=round(gross.toBigDecimal()*withholding.movePointLeft(2))
    return Estimate(gross,tax,gross-tax)
}

fun Book.reviseNext(id:String,day:Long,amount:Long,future:Boolean,at:LocalDateTime=now()):Book{
    val rule=rules.single{it.id==id && !it.cancelled}
    val date=requireNotNull(rule.next())
    require(date.toEpochDay()==day && date.atStartOfDay().plusMinutes(rule.template.minute.toLong())>at){"Check due payments before editing"}
    require(rule.template.split.isEmpty()){"Edit split amounts on the original transaction"}
    require(amount>=0 && (!future || amount>0))
    if(amount>0 && rule.template.deducted)require(amount>rule.template.fee)
    val updated=if(future)rule.copy(prices=rule.prices.filter{it.day<day}+PriceChange(day,amount),
        exceptions=rule.exceptions.filterKeys{it<day})
        else rule.copy(exceptions=rule.exceptions+(day to amount))
    return copy(rules=rules.map{if(it.id==id)updated else it}).verified()
}
