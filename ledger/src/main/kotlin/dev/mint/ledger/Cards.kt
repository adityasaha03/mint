package dev.mint.ledger

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.math.BigDecimal
import java.math.RoundingMode
import java.lang.Math.addExact
import java.lang.Math.negateExact

enum class SpendWindow { PREVIOUS_MONTH, AVERAGE_90_DAYS }

@Serializable data class CardTerms(
    val account:String, val limit:Long, val closingDay:Int, val cutoff:Int, val dueDay:Int,
    val minimum:Long=0, val pool:String="", val target:Long=0,
    val window:SpendWindow=SpendWindow.PREVIOUS_MONTH
){
    init {
        require(limit>0 && closingDay in 1..31 && dueDay in 1..31 && cutoff in 0..1439 &&
            minimum>=0 && target>=0 && pool==pool.trim() && pool.length<=60){"Check credit limit, dates, amounts and shared limit name"}
    }
    private fun date(month:YearMonth,day:Int)=month.atDay(minOf(day,month.lengthOfMonth()))
    fun close(month:YearMonth)=date(month,closingDay).atStartOfDay().plusMinutes(cutoff.toLong())
    fun latest(at:LocalDateTime):LocalDateTime{
        val month=YearMonth.from(at)
        // Include all entries timestamped within the closing minute before freezing the statement.
        return if(at>=close(month).plusMinutes(1))close(month) else close(month.minusMonths(1))
    }
    fun due(end:LocalDate):LocalDate{
        val month=YearMonth.from(end)
        return date(month,dueDay).takeIf{it>end}?:date(month.plusMonths(1),dueDay)
    }
}

@Serializable data class CardStatement(
    val account:String,val day:Long,val cutoff:Int,val due:Long,
    val amount:Long,val minimum:Long,val ledgerBalance:Long
){
    init{
        require(cutoff in 0..1439 && due>day && amount>=0 && minimum in 0..amount)
        LocalDate.ofEpochDay(day)
        LocalDate.ofEpochDay(due)
    }
    val close:LocalDateTime get()=LocalDate.ofEpochDay(day).atStartOfDay().plusMinutes(cutoff.toLong())
}

data class StatementReview(
    val statement:CardStatement, val saved:Boolean, val paid:Long, val refunded:Long,
    val remaining:Long, val minimumLeft:Long, val changed:Boolean, val overdue:Boolean
)

data class CardView(
    val terms:CardTerms,val outstanding:Long,val credit:Long,val used:Long,val available:Long,
    val utilization:String,val spend:Long,val cashFlow:List<Entry>,val reviews:List<StatementReview>
)

internal fun Book.verifyCards(){
    val byId=cards.associateBy{it.account}
    require(byId.size==cards.size && cards.all{account(it.account).kind==Kind.CARD}){"Configured cards must stay card accounts"}
    cards.filter{it.pool.isNotEmpty()}.groupBy{it.pool.lowercase()}.values.forEach{group->
        require(group.all{it.limit==group.first().limit}){"Cards sharing a limit must use the same amount"}
    }
    require(statements.distinctBy{it.account to it.day}.size==statements.size)
    require(statements.all{it.account in byId})
}

fun Book.configureCard(terms:CardTerms):Book{
    require(!account(terms.account).archived)
    return copy(cards=cards.filterNot{it.account==terms.account}+terms).verified()
}

private fun Entry.by(end:LocalDateTime)=day<end.toLocalDate().toEpochDay() ||
    (day==end.toLocalDate().toEpochDay() && minute<=end.hour*60+end.minute)

private fun Account.at(entries:List<Entry>,end:LocalDateTime):Long{
    val start=if(day<=end.toLocalDate().toEpochDay())opening else 0L
    return entries.filter{it.by(end)}.fold(start){sum,e->addExact(sum,e.legs()[id]?:0L)}
}

private fun debt(balance:Long)=if(balance<0)negateExact(balance) else 0L

fun Book.recordStatement(key:String,closing:Long,amount:Long,minimum:Long,at:LocalDateTime=now()):Book{
    val terms=cards.single{it.account==key}
    val date=LocalDate.ofEpochDay(closing)
    val end=terms.close(YearMonth.from(date))
    require(!account(key).archived && end.toLocalDate()==date && closing>=account(key).day &&
        end.plusMinutes(1)<=at){"Choose a completed billing cycle"}
    require(statements.none{it.account==key && it.day==closing}){"Statement already recorded"}
    val statement=CardStatement(key,closing,terms.cutoff,terms.due(date).toEpochDay(),
        amount,minimum,account(key).at(posted,end))
    return copy(statements=statements+statement).verified()
}

fun Book.cardView(key:String,at:LocalDateTime=now()):CardView{
    val terms=cards.single{it.account==key}
    val today=at.toLocalDate()
    val all=posted.filter{it.day<=today.toEpochDay()}
    val member=account(key)
    val entries=all.filter{it.account==key || it.destination==key}
    val balance=member.at(entries,today.atTime(23,59))
    val used=cards.filter{it.account==key || terms.pool.isNotEmpty() && it.pool.equals(terms.pool,true)}
        .fold(0L){sum,t->addExact(sum,debt(account(t.account).at(all,today.atTime(23,59))))}
    val percent=used.toBigDecimal().movePointRight(2).divide(terms.limit.toBigDecimal(),1,RoundingMode.HALF_EVEN)
    val previous=YearMonth.from(today).minusMonths(1)
    val average=terms.window==SpendWindow.AVERAGE_90_DAYS
    val from=if(average)today.minusDays(90) else previous.atDay(1)
    val until=if(average)today else previous.plusMonths(1).atDay(1)
    val net=entries.filter{it.account==key && it.date>=from && it.date<until &&
        it.type in setOf(Type.EXPENSE,Type.REFUND)}.fold(0L){s,e->addExact(s,e.expense)}
    val spend=if(average)net.toBigDecimal().divide(BigDecimal(3),0,RoundingMode.HALF_EVEN).longValueExact() else net
    val payments=entries.filter{it.type==Type.TRANSFER && it.destination==key}.sortedByDescending{it.day}
    val byId=entries.associateBy{it.id}
    val history=statements.filter{it.account==key && it.close<=at}.sortedByDescending{it.day}
    val last=terms.latest(at)
    val closing=last.toLocalDate().toEpochDay()
    val preview=if(closing>=member.day && (history.firstOrNull()?.day?:Long.MIN_VALUE)<closing){
        val then=member.at(entries,last)
        CardStatement(key,closing,terms.cutoff,terms.due(last.toLocalDate()).toEpochDay(),
            debt(then),minOf(debt(then),terms.minimum),then)
    }else null
    val reviews=(listOfNotNull(preview)+history).map{s->
        val paid=payments.filterNot{it.by(s.close)}.fold(0L){v,e->addExact(v,e.received)}
        val refunds=entries.filter{it.type==Type.REFUND && !it.by(s.close) &&
            byId[it.purchase]?.by(s.close)==true}.fold(0L){v,e->addExact(v,e.amount)}
        // Each cycle includes prior outstanding. Never sum balances from multiple statements.
        val left=((s.amount-paid).coerceAtLeast(0)-refunds).coerceAtLeast(0)
        val current=member.at(entries,s.close)
        StatementReview(s,s!==preview,paid,refunds,left,minOf(left,(s.minimum-paid).coerceAtLeast(0)),
            current!=s.ledgerBalance || debt(current)!=s.amount,left>0 && today.toEpochDay()>s.due)
    }
    return CardView(terms,debt(balance),balance.coerceAtLeast(0),used,terms.limit-used,
        percent.toPlainString(),spend,payments,reviews)
}
