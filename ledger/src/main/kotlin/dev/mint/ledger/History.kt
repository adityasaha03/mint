package dev.mint.ledger

import java.time.LocalDate
import java.time.YearMonth
import kotlinx.serialization.Serializable

enum class ViewPeriod { DAILY, CALENDAR, WEEK, MONTH, YEAR, CUSTOM }
@Serializable data class Search(
    val text:String="",val tag:String="",val account:String?=null,val category:String?=null,
    val min:String="",val max:String="",val withFiles:Boolean=false,val starred:Boolean=false,val type:Type?=null
)
fun window(day:LocalDate,period:ViewPeriod,from:Long,until:Long,weekStart:Int=1):LongRange{
    val m=YearMonth.from(day)
    return when(period){
        ViewPeriod.WEEK->day.minusDays(Math.floorMod(day.dayOfWeek.value-weekStart,7).toLong()).toEpochDay().let{it..it+6}
        ViewPeriod.YEAR->day.withDayOfYear(1).toEpochDay()..day.withDayOfYear(day.lengthOfYear()).toEpochDay()
        ViewPeriod.CUSTOM->from..until
        else->m.atDay(1).toEpochDay()..m.atEndOfMonth().toEpochDay()
    }
}
fun Book.search(range:LongRange,q:Search):List<Entry>{
    val low=if(q.min.isBlank())0L else calculate(q.min)
    val high=if(q.max.isBlank())Long.MAX_VALUE else calculate(q.max)
    require(low>=0 && high>=low){"Check your amount range"}
    return posted.filter{e->
        e.day in range && e.amount in low..high && (!q.starred || e.star) &&
            (!q.withFiles || e.attachments.isNotEmpty()) &&
            (q.type==null || e.type==q.type) &&
            (q.account==null || e.account==q.account || e.destination==q.account) &&
            (q.category==null || e.category==q.category || q.category in e.split) &&
            (q.tag.isBlank() || e.tags.any{it.equals(q.tag.trim(),true)}) &&
            (q.text.isBlank() || listOf(title(e),e.note,e.tags.joinToString(" "),e.merchant,e.reference,
                account(e.account).name,e.type.name,e.date.toString(),decimal(e.amount),
                e.split.keys.joinToString(" "){label(it)},memos[e.day].orEmpty()).any{it.contains(q.text.trim(),true)})
    }.sortedWith(compareByDescending<Entry>{it.day}.thenByDescending{it.minute}.thenByDescending{it.recorded}.thenBy{it.id})
}

fun Book.bulk(ids:Set<String>,day:Long?=null,note:String?=null,trash:Boolean=false):Book{
    require(ids.isNotEmpty() && draft==null){"Finish any pending draft first"}
    val targets=posted.filter{it.id in ids}
    require(ids.size==targets.size){"Refresh before applying changes"}
    require(day==null || day<=now().toLocalDate().toEpochDay())
    val updates=targets.map{e->e.next().copy(day=day?:e.day,note=note?.trim()?:e.note,
        status=if(trash)Status.TRASH else e.status)}
    val next=copy(history=history+updates).verified()
    val after=next.balances()
    balances().forEach{(key,old)->require(account(key).kind.liability || after.getValue(key)>=minOf(0L,old)){"Review insufficient funds individually"}}
    return next
}
