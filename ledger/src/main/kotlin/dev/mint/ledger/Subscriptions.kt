package dev.mint.ledger

import java.time.LocalDate
import java.time.LocalDateTime

/** Create a schedule without inventing a paid transaction for a free period. */
fun Book.subscribe(name:String,account:String,category:String,amount:Long,first:LocalDate,
                   cadence:Cadence,mode:Posting,trial:Boolean=false,noticeDays:Int=3,note:String="",
                   at:LocalDateTime=now()):Book{
    val source=account(account)
    val group=category(category)
    require(!source.archived && !group.archived && group.type==Type.EXPENSE)
    require(first>=at.toLocalDate() && first.toEpochDay()>=source.day){"Choose a first payment on or after today and account opening"}
    require(!trial || first>at.toLocalDate()){"Trial conversion must be in the future"}
    require(note.length<=2048 && amount>0)
    val template=Entry(account,Type.EXPENSE,amount,first.toEpochDay(),9*60,category,note=note.trim())
    val rule=Rule(name.trim(),template,first.toEpochDay(),cadence,mode=mode,subscription=true,
        trialEnd=if(trial)first.toEpochDay() else null,noticeDays=noticeDays)
    return copy(rules=rules+rule).verified()
}

fun Book.reprice(id:String,price:Long,effective:LocalDate,at:LocalDateTime=now()):Book{
    val rule=rules.single{it.id==id && it.subscription && !it.cancelled}
    val next=requireNotNull(rule.next()){"Schedule finished"}
    require(rule.template.split.isEmpty()){"Create a new schedule for a split expense"}
    require(price>0 && effective>=next && effective>=at.toLocalDate() &&
        effective.atStartOfDay().plusMinutes(rule.template.minute.toLong())>at){"Choose a future renewal or a later date"}
    require(rule.end==null || effective.toEpochDay()<=rule.end)
    if(rule.count>0)require(effective<=requireNotNull(rule.next(rule.count-1))){"Change is after final renewal"}
    require(rule.prices.none{it.day==effective.toEpochDay()}){"A price is already set for that date"}
    val nextPrices=(rule.prices+PriceChange(effective.toEpochDay(),price)).sortedBy{it.day}
    return copy(rules=rules.map{if(it.id==id)it.copy(prices=nextPrices) else it}).verified()
}

fun Rule.renewalNotice(today:LocalDate):String?{
    if(!subscription || paused)return null
    val day=next()?.toEpochDay()?:return null
    val left=day-today.toEpochDay()
    val label=if(day==trialEnd)"Trial conversion" else "Renewal"
    return when{
        left<0 -> "Overdue · check due payments"
        left==0L -> "$label today"
        left<=noticeDays -> "$label in $left "+if(left==1L)"day" else "days"
        else -> null
    }
}
