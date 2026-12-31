package dev.mint.bridge

import dev.mint.ledger.*
import kotlinx.serialization.Serializable
import java.time.LocalTime
import java.time.LocalDate

// Explicit desktop allowlist. Device selectors, message fingerprints, history cursors and
// parsing rules never go over the pairing connection.
@Serializable internal data class Proposal(
    val id:String,val service:String,val status:String,val inferred:Boolean,val uncertain:Boolean,
    val currency:String,val basis:String,val entry:Line,val unknown:Boolean,val external:String,val ref:String,
    val balance:String?,val difference:String?,val link:String?,val matches:List<String>,val peers:List<String>
)
internal fun Book.proposals()=inbox.items.map{s->
    val pending=s.state==dev.mint.ledger.Review.PENDING
    val line=Line(type=s.type?:Type.EXPENSE,day=LocalDate.ofEpochDay(s.day).toString(),
        time=LocalTime.ofSecondOfDay(s.minute*60L).toString(),account=s.account.orEmpty(),
        amount=s.amount?.let(::decimal).orEmpty(),category=s.category,destination=s.other,
        fee=if(s.fee==0L)"" else decimal(s.fee),note=s.merchant,merchant=s.merchant,
        reference=s.external.ifBlank{s.reference},tags=s.tags.joinToString(", "))
    Proposal(s.id,s.label,s.state.name,s.inferredTime,s.uncertain,s.currency,s.basis,line,s.type==null,
        s.external,s.reference,s.balance?.let(::decimal),if(s.link!=null)discrepancy(s)?.let(::decimal) else null,s.link,
        if(pending)candidates(s).map{it.id} else emptyList(),if(pending)counterparts(s).map{it.id} else emptyList())
}
