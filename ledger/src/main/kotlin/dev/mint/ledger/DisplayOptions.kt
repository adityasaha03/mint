package dev.mint.ledger

import kotlinx.serialization.Serializable
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

@Serializable data class DisplayOptions(
    val compact:Boolean=false,val mask:Boolean=false,val clock12:Boolean=false,val fixed:Boolean=false,
    val firstDay:Int=1,val start:Int=0,val defaultAccount:String="",val type:Type=Type.EXPENSE,
    val dateStyle:Int=0,val highlights:Boolean=false,val monthly:Boolean=false,
    val trashRetentionDays:Int=30
){
    init{
        require(firstDay in 1..7 && start in 0..3 && dateStyle in 0..2 && trashRetentionDays in 0..365)
        require(type in setOf(Type.EXPENSE,Type.INCOME,Type.TRANSFER))
    }
    fun amount(n:Long)=when{
        mask->"••••"
        fixed->"৳"+String.format(Locale.US,"%,.2f",java.math.BigDecimal.valueOf(n,2))
        else->money(n)
    }
    fun day(d:LocalDate)=d.format(DateTimeFormatter.ofPattern(listOf("dd MMM yyyy","dd/MM/yyyy","yyyy-MM-dd")[dateStyle],Locale.ENGLISH))
    fun time(minutes:Int)=LocalTime.of(minutes/60,minutes%60).format(DateTimeFormatter.ofPattern(if(clock12)"h:mm a" else "HH:mm",Locale.ENGLISH))
}
