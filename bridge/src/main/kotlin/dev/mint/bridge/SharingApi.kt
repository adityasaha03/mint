package dev.mint.bridge

import dev.mint.ledger.*
import java.time.LocalDate
import kotlinx.serialization.Serializable

@Serializable data class ParticipantInput(val name:String,val paid:String,val weight:String)
@Serializable internal data class LoanInfo(
    val id:String,val person:String,val lent:Boolean,val principal:String,val remaining:String,
    val day:String,val due:String?,val note:String,val history:List<String>
)
@Serializable internal data class MemberInfo(val name:String,val paid:String,val share:String)
@Serializable internal data class EdgeInfo(val id:String,val from:String,val to:String,val left:String,val loan:String?)
@Serializable internal data class BillInfo(
    val id:String,val name:String,val group:String,val day:String,val total:String,val refundable:String,
    val parts:List<MemberInfo>,val debts:List<EdgeInfo>,val summary:String
)
private fun dateText(day:Long)=LocalDate.ofEpochDay(day).toString()
internal fun Book.loanInfo()=loans.map{l->
    LoanInfo(l.id,l.person,l.lent,decimal(l.principal),decimal(l.remaining),dateText(l.day),l.due?.let(::dateText),l.note,
        l.payments.map{p->dateText(p.day)+" · "+money(p.principal)+
            if(p.writeOff)" written off" else " · "+account(requireNotNull(p.account)).name+" · interest "+money(p.interest)})
}
internal fun Book.billInfo()=bills.map{bill->
    BillInfo(bill.id,bill.name,bill.group,dateText(bill.day),decimal(bill.total),decimal(bill.refundable),
        bill.parts.mapIndexed{i,p->MemberInfo(p.name,decimal(p.paid),decimal(bill.shares[i]))},
        bill.debts.map{d->EdgeInfo(d.id,d.from,d.to,decimal(d.remaining(this)),d.loan)},settlementSummary(bill))
}
internal fun Mutation.people():List<PersonShare>{
    require(participants.size in 2..50)
    fun value(s:String):Long{
        require(s.matches(Regex("[0-9]{1,13}([.][0-9]{1,2})?")))
        return calculate(s)
    }
    return participants.map{p->PersonShare(p.name.trim(),value(p.paid),when(division){
        Division.SHARES,Division.EQUAL->requireNotNull(p.weight.toLongOrNull())
        else->value(p.weight)
    })}
}
@Serializable internal data class SplitPreview(val shares:List<String>,val instructions:List<String>)
