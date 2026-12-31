package dev.mint.bridge

import dev.mint.ledger.*
import kotlinx.serialization.Serializable
import java.time.LocalDate

@Serializable data class BankInput(
    val kind:BankKind,val basis:Basis,val compound:Boolean,val tax:String,val auto:Boolean
)
@Serializable internal data class PeriodInfo(
    val key:String,val day:String,val gross:String,val tax:String,val net:String,val actual:String?,
    val status:String,val pending:Boolean,val skipped:Boolean,val matches:List<String>
)
@Serializable internal data class PlanInfo(
    val id:String,val name:String,val kind:BankKind,val account:String,val months:Int,val basis:Basis,
    val compound:Boolean,val automatic:Boolean,val closed:String?,val rates:Map<String,String>,
    val next:PeriodInfo?,val events:List<PeriodInfo>
)
private fun iso(d:Long)=LocalDate.ofEpochDay(d).toString()
internal fun Book.bankInfo():List<PlanInfo>{
    val entries=posted.associateBy{it.id}
    fun info(e:BankEvent,preview:Boolean=false)=PeriodInfo(e.key,iso(e.day),decimal(e.gross),
        decimal(e.tax),decimal(e.net),entries[e.entry]?.let{decimal(it.amount)},e.reason,e.pending,e.skipped,
        if(!preview && e.pending)bankMatches(e).map{it.id} else emptyList())
    return agreements.map{p->
        PlanInfo(p.id,p.name,p.kind,account(p.account).name,p.months,p.basis,p.compound,p.automatic,
            p.closed?.let{iso(it)},p.rates.mapKeys{iso(it.key)},
            runCatching{bankPreview(p)?.let{info(it,true)}}.getOrNull(),
            bankEvents.filter{it.plan==p.id}.asReversed().map{info(it)})
    }
}
