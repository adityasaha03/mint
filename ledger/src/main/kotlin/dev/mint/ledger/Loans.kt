package dev.mint.ledger

import java.time.LocalDate
import kotlinx.serialization.Serializable

@Serializable data class Settlement(
    val entry:String,val principal:Long,val day:Long,val writeOff:Boolean=false,
    val interestEntry:String?=null,val interest:Long=0,val account:String?=null
)

@Serializable data class Loan(
    val person:String,val lent:Boolean,val principal:Long,val cash:String,val day:Long,
    val due:Long?=null,val note:String="",val bill:String?=null,
    val id:String=id(),val issue:String=id(),val payments:List<Settlement> = emptyList()
){
    init{
        require(person.isNotBlank() && person.length<=80 && note.length<=1000)
        require(principal>0 && (due==null || due>=day)){"Check the principal and due date"}
        LocalDate.ofEpochDay(day)
        due?.let{LocalDate.ofEpochDay(it)}
    }
    val remaining get()=payments.fold(principal){sum,p->Math.subtractExact(sum,p.principal)}
}

fun Book.lend(person:String,lent:Boolean,principal:Long,account:String,day:Long,due:Long?=null,
              note:String="",bill:String?=null):Book{
    require(day<=now().toLocalDate().toEpochDay() && !account(account).archived)
    val loan=Loan(person.trim(),lent,principal,account,day,due,note.trim(),bill)
    val label=(if(lent)"From " else "To ")+loan.person+" · "+loan.id.take(8)
    val asset=Account(label,if(lent)Kind.SAVINGS else Kind.DEBT,0,day,"Personal loans",true,loan.id)
    val entry=Entry(if(lent)account else loan.id,Type.TRANSFER,principal,day,720,
        destination=if(lent)loan.id else account,id=loan.issue,note=loan.note)
    return copy(accounts=accounts+asset,loans=loans+loan).post(entry).copy(lastAccount=account)
}

fun Book.settle(loan:Loan,amount:Long,account:String,day:Long,interest:Long=0,category:String?=null,
                writeOff:Boolean=false):Book{
    require(loan in loans){"This loan changed. Review the current balance."}
    require(day in loan.day..now().toLocalDate().toEpochDay() && interest>=0)
    require(amount in 1..loan.remaining){"Principal must be positive and cannot exceed the balance"}
    require(!writeOff || interest==0L)
    val text=loan.person+" · "+if(writeOff)"Forgiveness" else "Principal"
    val principal=if(writeOff)Entry(loan.id,if(loan.lent)Type.EXPENSE else Type.INCOME,
        amount,day,720,requireNotNull(category),note=text)
    else Entry(if(loan.lent)loan.id else account,Type.TRANSFER,amount,day,720,
        destination=if(loan.lent)account else loan.id,note=text)
    val charge=if(interest>0)Entry(account,if(loan.lent)Type.INCOME else Type.EXPENSE,
        interest,day,720,requireNotNull(category),note=loan.person+" · Interest") else null
    val paid=Settlement(principal.id,amount,day,writeOff,charge?.id,interest,if(writeOff)null else account)
    val updated=loan.copy(payments=loan.payments+paid)
    val b=if(charge!=null)post(charge) else this
    return b.copy(loans=loans.map{if(it.id==loan.id)updated else it}).post(principal)
        .copy(lastAccount=if(writeOff)lastAccount else account)
}

internal fun Book.verifyLoans(latest:Map<String,Entry>){
    if(loans.isEmpty())return
    val ids=loans.map{it.id}.toSet()
    require(ids.size==loans.size)
    val rows=mutableSetOf<String>()
    fun checkRow(key:String,amount:Long,day:Long,type:Type,source:String,destination:String?=null){
        val e=latest.getValue(key)
        require(rows.add(key) && e.day==day && e.status==Status.POSTED && e.type==type &&
            e.account==source && e.destination==destination && e.amount==amount && e.fee==0L){
            "Linked loan movements must stay intact. Use the loan screen to settle."
        }
    }
    loans.forEach{l->
        val a=account(l.id)
        require(a.archived && a.opening==0L && a.day==l.day && a.kind==if(l.lent)Kind.SAVINGS else Kind.DEBT)
        require(l.cash !in ids && l.remaining>=0)
        checkRow(l.issue,l.principal,l.day,Type.TRANSFER,if(l.lent)l.cash else l.id,if(l.lent)l.id else l.cash)
        l.payments.forEach{p->
            require(p.principal>0 && p.day>=l.day && p.interest>=0)
            if(p.writeOff){
                require(p.interest==0L)
                checkRow(p.entry,p.principal,p.day,if(l.lent)Type.EXPENSE else Type.INCOME,l.id)
            }else{
                val cash=requireNotNull(p.account)
                require(cash !in ids)
                checkRow(p.entry,p.principal,p.day,Type.TRANSFER,if(l.lent)l.id else cash,if(l.lent)cash else l.id)
            }
            if(p.interest>0)checkRow(requireNotNull(p.interestEntry),p.interest,p.day,
                if(l.lent)Type.INCOME else Type.EXPENSE,requireNotNull(p.account))
        }
    }
    require(latest.values.none{e->(e.account in ids || e.destination in ids) && e.id !in rows}){"Loan accounts are managed by Mint"}
}
