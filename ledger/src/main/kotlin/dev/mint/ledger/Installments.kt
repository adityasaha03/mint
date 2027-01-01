package dev.mint.ledger

import kotlinx.serialization.Serializable
import java.time.LocalDate

@Serializable
data class Installment(
    val purchase:String, val source:String, val first:Long, val months:Int,
    val down:String?=null, val payments:List<String> = emptyList(),
    val cancelled:Boolean = false,
    val revisedPrincipal:Long? = null,
    val revisedPaidOffset:Long = 0L
)

data class PrincipalDue(val date:LocalDate,val amount:Long)
data class Progress(
    val financed:Long, val paid:Long, val refunded:Long, val remaining:Long,
    val upcoming:List<PrincipalDue>
)

internal fun Book.verifyInstallments(latest:Map<String,Entry>){
    val linked=mutableSetOf<String>()
    for(plan in installments){
        val sale=latest.getValue(plan.purchase)
        require(linked.add(sale.id) && sale.status==Status.POSTED && sale.type==Type.EXPENSE &&
            account(sale.account).kind.liability && !account(plan.source).kind.liability &&
            plan.first>=sale.day && plan.months in 1..360){"Review the linked installment plan first"}
        var left=sale.amount
        for(key in listOfNotNull(plan.down)+plan.payments){
            val e=latest.getValue(key)
            require(linked.add(key) && e.status==Status.POSTED && e.type==Type.TRANSFER &&
                e.account==plan.source && e.destination==sale.account && e.day>=sale.day &&
                e.received<=left){"Review the linked principal payments first"}
            left-=e.received
        }
        val originalPrincipal=sale.amount-(plan.down?.let{latest.getValue(it).received}?:0)
        val totalPaid=plan.payments.sumOf{latest.getValue(it).received}
        val schedulePrincipal=plan.revisedPrincipal ?: originalPrincipal
        require(plan.revisedPaidOffset in 0..totalPaid){"Invalid revised installment offset"}
        require(schedulePrincipal>=plan.months){"Reduce the number of installments"}
    }
}

// Earlier payments cover the oldest dues. Refunds shorten the schedule from the end.
fun Book.progress(plan:Installment):Progress{
    val entries=current.associateBy{it.id}
    val sale=entries.getValue(plan.purchase)
    val principal=sale.amount-(plan.down?.let{entries.getValue(it).received}?:0)
    val refunded=entries.values.filter{it.status==Status.POSTED && it.purchase==sale.id}.sumOf{it.amount}
    val paid=plan.payments.sumOf{entries.getValue(it).received}
    val remaining=(principal-paid-refunded).coerceAtLeast(0)
    val paidTowardsSchedule=if(plan.revisedPrincipal!=null)(paid-plan.revisedPaidOffset).coerceAtLeast(0L) else paid
    // A refund included in a revision can later be edited or trashed. In that case
    // the amount still owed grows; spread it across the revised term as well.
    val schedulePrincipal=maxOf(plan.revisedPrincipal ?: principal, Math.addExact(remaining,paidTowardsSchedule))
    val base=schedulePrincipal/plan.months
    val first=LocalDate.ofEpochDay(plan.first)
    val schedule=if(plan.cancelled) emptyList() else buildList{
        var credit=paidTowardsSchedule
        var left=remaining
        for(i in 0 until plan.months){
            if(left==0L)break
            val portion=base+if(i==plan.months-1)schedulePrincipal%plan.months else 0L
            val covered=minOf(credit,portion)
            credit-=covered
            val due=minOf(left,portion-covered)
            if(due>0)add(PrincipalDue(first.plusMonths(i.toLong()),due))
            left-=due
        }
    }
    return Progress(principal,paid,refunded,remaining,schedule)
}

fun Book.finance(purchase:String,source:String,first:Long,months:Int,down:Long=0):Book{
    val sale=posted.single{it.id==purchase}
    require(sale.date<=now().toLocalDate() && !account(source).archived && !account(sale.account).archived)
    require(installments.none{it.purchase==purchase}){"This purchase already has a plan"}
    require(first>=sale.day && months in 1..360 && down>=0 && down<sale.amount){"Check dates, down payment and term"}
    require(down<sale.amount-posted.filter{it.purchase==purchase}.sumOf{it.amount}){"Check existing refunds"}
    val payment=if(down==0L)null else Entry(source,Type.TRANSFER,down,sale.day,sale.minute,
        destination=sale.account,note="Down payment · "+title(sale))
    val plan=Installment(purchase,source,first,months,payment?.id)
    val result=payment?.let{post(it)}?:this
    return result.copy(installments=installments+plan).verified()
}

fun Book.payPrincipal(plan:Installment,amount:Long,day:Long,fee:Long=0):Book{
    require(plan in installments){"Payment history changed. Reopen this plan."}
    require(!plan.cancelled){"Cancelled installment plans cannot record new payments"}
    val sale=posted.single{it.id==plan.purchase}
    require(day in sale.day..now().toLocalDate().toEpochDay()){"Choose a payment date from purchase through today"}
    require(amount in 1..progress(plan).remaining){"Payment exceeds remaining principal or is zero"}
    val payment=Entry(plan.source,Type.TRANSFER,amount,day,now().toLocalTime().toSecondOfDay()/60,
        destination=sale.account,fee=fee,note="Principal · "+title(sale))
    return post(payment).copy(installments=installments.map{
        if(it==plan)it.copy(payments=it.payments+payment.id) else it
    }).verified()
}

fun Book.changeInstallmentTerms(
    plan:Installment,
    newMonths:Int,
    newFirst:Long=plan.first,
    newSource:String=plan.source
):Book{
    require(plan in installments && !plan.cancelled){"Installment plan is missing or cancelled"}
    val sale=posted.single{it.id==plan.purchase}
    require(newMonths in 1..360 && newFirst>=sale.day){"Check revised schedule date and term"}
    require(!account(newSource).archived && !account(newSource).kind.liability){"Choose an active asset funding account"}
    require(newSource==plan.source || (plan.down==null && plan.payments.isEmpty())){
        "Cannot change funding account after installment payments have been settled"
    }
    val before=progress(plan)
    require(before.remaining>=newMonths){"Reduce the number of installments"}
    val updated=plan.copy(
        source=newSource,
        first=newFirst,
        months=newMonths,
        revisedPrincipal=before.remaining,
        revisedPaidOffset=before.paid
    )
    return copy(installments=installments.map{if(it==plan)updated else it}).verified()
}

fun Book.cancelInstallment(plan:Installment):Book{
    require(plan in installments && !plan.cancelled){"Installment plan is already cancelled or missing"}
    return copy(installments=installments.map{if(it==plan)it.copy(cancelled=true) else it}).verified()
}

/**
 * Pays off the exact remaining principal as a liability transfer (not new spending) while recording
 * optional accrued interest and early-settlement fee as distinct expense entries.
 */
fun Book.settleInstallment(
    plan:Installment,
    day:Long,
    accruedInterest:Long=0L,
    settlementFee:Long=0L,
    chargeCategory:String?=null
):Book{
    require(plan in installments && !plan.cancelled){"Installment plan is missing or cancelled"}
    val sale=posted.single{it.id==plan.purchase}
    val remaining=progress(plan).remaining
    require(remaining>0L){"Installment plan is already paid off"}
    require(accruedInterest>=0L && settlementFee>=0L){"Interest and fee must be non-negative"}
    var next=payPrincipal(plan,remaining,day,fee=0L)
    if(accruedInterest>0L || settlementFee>0L){
        val cat=requireNotNull(chargeCategory){"Choose an expense category for settlement interest or fee"}
        require(!category(cat).archived && category(cat).type==Type.EXPENSE){"Choose an active expense category"}
        val minute=now().toLocalTime().toSecondOfDay()/60
        if(accruedInterest>0L){
            next=next.post(Entry(plan.source,Type.EXPENSE,accruedInterest,day,minute,cat,
                note="Early settlement interest · "+title(sale)))
        }
        if(settlementFee>0L){
            next=next.post(Entry(plan.source,Type.EXPENSE,settlementFee,day,minute,cat,
                note="Early settlement fee · "+title(sale)))
        }
    }
    return next.verified()
}
