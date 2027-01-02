package dev.mint.ledger

import java.math.BigInteger
import kotlinx.serialization.Serializable

const val SELF="Me"
enum class Division { EQUAL, SHARES, PERCENT, CUSTOM }
@Serializable data class PersonShare(val name:String,val paid:Long,val weight:Long=1)
@Serializable data class BillPayment(val day:Long,val amount:Long)
@Serializable data class Obligation(
    val from:String,val to:String,val amount:Long,val loan:String?=null,
    val paid:List<BillPayment> = emptyList(),val id:String=id()
){
    fun remaining(b:Book)=loan?.let{key->b.loans.single{it.id==key}.remaining}
        ?:paid.fold(amount){sum,p->Math.subtractExact(sum,p.amount)}
}
@Serializable data class BillRefund(
    val day:Long,val amount:Long,val owner:Long,val entry:String?,val recipient:String=SELF
)
@Serializable data class Bill(
    val name:String,val group:String,val parts:List<PersonShare>,val division:Division,
    val total:Long,val account:String,val category:String,val day:Long,val shares:List<Long>,
    val purchase:String?,val debts:List<Obligation>,val refunds:List<BillRefund> = emptyList(),val id:String=id()
){
    val refundable get()=refunds.fold(total){sum,r->Math.subtractExact(sum,r.amount)}
}
data class Distribution(val shares:List<Long>,val debts:List<Obligation>)

private fun List<Long>.exactSum()=fold(0L,Math::addExact)

// Largest remainders first, original member order breaks ties. No floating point conversion.
private fun divide(total:Long,weights:List<Long>):List<Long>{
    val denominator=weights.exactSum().toBigInteger()
    require(denominator>BigInteger.ZERO){"Include at least one participant"}
    val pieces=weights.map{(it.toBigInteger()*total.toBigInteger()).divideAndRemainder(denominator)}
    val amounts=pieces.map{it[0].longValueExact()}.toMutableList()
    val extras=(total-amounts.exactSum()).toInt()
    pieces.indices.sortedByDescending{pieces[it][1]}.take(extras).forEach{amounts[it]++}
    return amounts
}

fun distribute(total:Long,parts:List<PersonShare>,division:Division):Distribution{
    require(total>0 && parts.size in 2..50 && parts.first().name==SELF)
    require(parts.all{it.name.isNotBlank() && it.name==it.name.trim() && it.name.length<=80 && it.paid>=0 && it.weight>=0})
    require(parts.distinctBy{it.name.lowercase()}.size==parts.size){"Use unique names"}
    require(parts.map{it.paid}.exactSum()==total){"Payers must cover the exact bill"}
    val weights=parts.map{if(division==Division.EQUAL && it.weight>0)1L else it.weight}
    when(division){
        Division.PERCENT->require(weights.exactSum()==10000L){"Percentages must total 100"}
        Division.CUSTOM->require(weights.exactSum()==total){"Shares must cover the exact bill"}
        else->Unit
    }
    val amounts=divide(total,weights)
    val net=parts.indices.map{parts[it].paid-amounts[it]}.toMutableList()
    val debts=mutableListOf<Obligation>()
    for(i in net.indices)while(net[i]<0){
        val creditor=net.indexOfFirst{it>0}
        val n=minOf(-net[i],net[creditor])
        debts+=Obligation(parts[i].name,parts[creditor].name,n)
        net[i]+=n
        net[creditor]-=n
    }
    return Distribution(amounts,debts)
}

fun Book.shareBill(name:String,group:String,total:Long,parts:List<PersonShare>,division:Division,
                   cash:String,category:String,day:Long):Book{
    require(name.isNotBlank() && name.length<=100 && group.length<=80)
    require(day in account(cash).day..now().toLocalDate().toEpochDay() && !account(cash).archived)
    require(category(category).type==Type.EXPENSE && !category(category).archived)
    val split=distribute(total,parts,division)
    val key=id()
    val groupName=group.trim()
    if(groupName.isNotEmpty()){
        val members=parts.map{it.name}.toSet()
        require(bills.filter{it.group.equals(groupName,true)}.none{old->
            old.debts.any{(it.from !in members || it.to !in members) && it.remaining(this)>0}
        }){"Settle outstanding balances before removing a member"}
    }
    var book=this
    val debts=split.debts.map{edge->
        if(edge.from!=SELF && edge.to!=SELF)edge else{
            val lent=edge.to==SELF
            book=book.lend(if(lent)edge.from else edge.to,lent,edge.amount,cash,day,note=name,bill=key)
            edge.copy(loan=book.loans.last().id)
        }
    }
    val purchase=if(split.shares.first()>0)Entry(cash,Type.EXPENSE,split.shares.first(),day,720,category,note=name) else null
    if(purchase!=null)book=book.post(purchase)
    val bill=Bill(name.trim(),groupName,parts,division,total,cash,category,day,split.shares,purchase?.id,debts,id=key)
    return book.copy(bills=bills+bill).verified()
}

fun Book.recordPeer(bill:Bill,edge:Obligation,amount:Long,day:Long):Book{
    require(bill in bills && edge in bill.debts && edge.loan==null)
    require(amount in 1..edge.remaining(this) && day in bill.day..now().toLocalDate().toEpochDay())
    val updated=edge.copy(paid=edge.paid+BillPayment(day,amount))
    val next=bill.copy(debts=bill.debts.map{if(it==edge)updated else it})
    return copy(bills=bills.map{if(it==bill)next else it}).verified()
}

// Refunds received by the owner or another participant. Preserves all previous repayments
// and creates explicit reverse obligations for every other participant, including after settlement.
fun Book.refundBill(bill:Bill,amount:Long,day:Long,recipient:String=SELF):Book{
    require(bill in bills && amount in 1..bill.refundable)
    val recipientIndex=bill.parts.indexOfFirst{it.name==recipient}
    require(recipientIndex>=0){"Refund recipient must be a participant on this bill"}
    require(day in (bill.refunds.lastOrNull()?.day?:bill.day)..now().toLocalDate().toEpochDay())
    var remaining=bill.shares
    for(refund in bill.refunds){
        val credits=divide(refund.amount,remaining)
        remaining=remaining.mapIndexed{i,n->n-credits[i]}
    }
    val credits=divide(amount,remaining)
    var book=this
    val extra=mutableListOf<Obligation>()
    val row=if(credits.first()>0)Entry(bill.account,Type.REFUND,credits.first(),day,720,
        category=bill.category,purchase=bill.purchase,note=bill.name) else null

    if(recipient==SELF){
        for(i in 1 until credits.size)if(credits[i]>0){
            val name=bill.parts[i].name
            book=book.lend(name,false,credits[i],bill.account,day,note="Refund · "+bill.name,bill=bill.id)
            extra+=Obligation(SELF,name,credits[i],book.loans.last().id)
        }
        val updated=bill.copy(debts=bill.debts+extra,refunds=bill.refunds+BillRefund(day,amount,credits.first(),row?.id,SELF))
        book=book.copy(bills=book.bills.map{if(it==bill)updated else it})
        return if(row==null)book.verified() else book.post(row)
    }

    // Third-party participant received the refund:
    // 1. Owner's share reduces spending via REFUND while simultaneously recording a receivable from `recipient`
    //    so owner's cash account balance changes by 0 until `recipient` actually settles.
    // 2. Other non-recipient participants receive pure peer obligations from `recipient`.
    val refundRecord=BillRefund(day,amount,credits.first(),row?.id,recipient)
    if(row!=null){
        // Temporarily attach BillRefund so post(row) passes verifyBills before lend(...)
        val withRefundOnly=bill.copy(refunds=bill.refunds+refundRecord)
        book=book.copy(bills=book.bills.map{if(it==bill)withRefundOnly else it}).post(row)
        book=book.lend(recipient,true,credits.first(),bill.account,day,note="Refund · "+bill.name,bill=bill.id)
        extra+=Obligation(recipient,SELF,credits.first(),book.loans.last().id)
    }
    for(i in 1 until credits.size)if(i!=recipientIndex && credits[i]>0){
        extra+=Obligation(recipient,bill.parts[i].name,credits[i])
    }
    val currentBill=book.bills.single{it.id==bill.id}
    val finalBill=if(row!=null){
        currentBill.copy(debts=currentBill.debts+extra)
    }else{
        currentBill.copy(debts=currentBill.debts+extra,refunds=currentBill.refunds+refundRecord)
    }
    return book.copy(bills=book.bills.map{if(it.id==bill.id)finalBill else it}).verified()
}

internal fun Book.verifyBills(latest:Map<String,Entry>){
    require(bills.distinctBy{it.id}.size==bills.size)
    bills.forEach{b->
        require(b.refundable>=0 && distribute(b.total,b.parts,b.division).shares==b.shares)
        b.purchase?.let{
            val sale=latest.getValue(it)
            require(sale.status==Status.POSTED && sale.type==Type.EXPENSE && sale.account==b.account &&
                sale.day==b.day && sale.category==b.category && sale.amount==b.shares.first()){"Use shared bills for this purchase"}
            require(latest.values.none{e->e.purchase==it && e.status!=Status.TRASH && b.refunds.none{r->r.entry==e.id}}){"Record this refund in shared bills"}
        }
        b.refunds.forEach{r->r.entry?.let{
            val e=latest.getValue(it)
            require(e.purchase==b.purchase && e.status==Status.POSTED && e.type==Type.REFUND && e.amount==r.owner && e.day==r.day)
        }}
        b.debts.forEach{edge->
            require(edge.amount>0 && edge.remaining(this)>=0)
            if(edge.loan!=null){
                val l=loans.single{it.id==edge.loan}
                require(l.bill==b.id && l.principal==edge.amount && l.lent==(edge.to==SELF))
            }else require(edge.from!=SELF && edge.to!=SELF)
        }
    }
}

// An explicit allowlist keeps account names, transaction notes and internal IDs private.
fun Book.settlementSummary(bill:Bill):String=buildString{
    require(bill in bills)
    appendLine(bill.name+" · "+money(bill.total))
    bill.parts.forEachIndexed{i,p->
        appendLine(p.name+" paid "+money(p.paid)+" · original share "+money(bill.shares[i]))
    }
    bill.refunds.forEach{appendLine("Refund received by "+it.recipient+" · "+money(it.amount))}
    append("Outstanding")
    val open=bill.debts.filter{it.remaining(this@settlementSummary)>0}
    if(open.isEmpty())append(" · All settled")
    open.forEach{append("\n"+it.from+" → "+it.to+" · "+money(it.remaining(this@settlementSummary)))}
}
