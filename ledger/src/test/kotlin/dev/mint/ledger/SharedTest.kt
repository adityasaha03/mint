package dev.mint.ledger

import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate

class SharedTest{
    val day=LocalDate.of(2024,3,1).toEpochDay()
    val wallet=Account("Wallet",Kind.CASH,1000000,day)
    val bank=Account("Bank",Kind.BANK,500000,day)
    val b=Book.initial().save(wallet).save(bank)
    val food=b.categories.first().id
    val income=b.categories.first{it.type==Type.INCOME}.id
    val parts=listOf(PersonShare(SELF,200000),PersonShare("Sam",0),PersonShare("Alex",0),PersonShare("Red",0))
    fun split()=b.shareBill("Lunch","Friends",200000,parts,Division.EQUAL,wallet.id,food,day)

    @Test fun lendAndReceive(){
        val lent=b.lend("Sam",true,200000,wallet.id,day,day+2)
        assertEquals(b.worth(),lent.worth())
        assertEquals(800000L,lent.balances()[wallet.id])
        val loan=lent.loans.single()
        val paid=lent.settle(loan,50000,bank.id,day+1)
        assertEquals(150000L,paid.loans.single().remaining)
        assertEquals(550000L,paid.balances()[bank.id])
        assertEquals(Totals(0,0),paid.posted.totals())
        assertThrows(IllegalArgumentException::class.java){paid.settle(loan,50000,bank.id,day+1)}
        assertThrows(IllegalArgumentException::class.java){paid.settle(paid.loans.single(),150001,bank.id,day+1)}
        assertThrows(IllegalArgumentException::class.java){paid.post(paid.posted.first().next().copy(status=Status.TRASH))}
        val more=paid.lend("Sam",false,70000,wallet.id,day)
        assertEquals(2,more.loans.size)
        assertEquals(1,more.reminders(LocalDate.ofEpochDay(day+1)).count{it.kind==NoticeKind.LOANS})
        val settled=more.settle(more.loans.first(),150000,bank.id,day+1,2500,income)
        assertEquals(2500L,settled.posted.totals().income)
        val forgiven=settled.settle(settled.loans.last(),70000,bank.id,day+1,category=income,writeOff=true)
        assertEquals(72500L,forgiven.posted.totals().income)
        assertEquals(b.worth()+72500,forgiven.worth())
        val loss=paid.settle(paid.loans.single(),150000,wallet.id,day+2,category=food,writeOff=true)
        assertEquals(150000L,loss.posted.totals().spending)
    }
    @Test fun at07(){
        val shared=split()
        val summary=shared.settlementSummary(shared.bills.single())
        assertTrue(summary.contains("Sam → "+SELF))
        assertFalse(summary.contains(wallet.name) || summary.contains(wallet.id))
        assertEquals(50000L,shared.posted.totals().spending)
        assertEquals(150000L,shared.loans.sumOf{it.remaining})
        assertEquals(800000L,shared.balances()[wallet.id])
        assertEquals(b.worth()-50000,shared.worth())
        assertThrows(IllegalArgumentException::class.java){
            shared.shareBill("Taxi","Friends",200000,parts.dropLast(1),Division.EQUAL,wallet.id,food,day)
        }
        val paid=shared.loans.fold(shared){book,l->book.settle(l,l.remaining,wallet.id,day+1)}
        assertEquals(950000L,paid.balances()[wallet.id])
        val refunded=paid.refundBill(paid.bills.single(),40000,day+2)
        assertEquals(40000L,refunded.posted.totals().spending)
        assertEquals(990000L,refunded.balances()[wallet.id])
        assertEquals(30000L,refunded.loans.filterNot{it.lent}.sumOf{it.remaining})
        assertEquals(b.worth()-40000,refunded.worth())
        assertEquals(refunded,Vault.decode(Vault.encode(refunded)))
        val final=refunded.refundBill(refunded.bills.single(),160000,day+3)
        assertEquals(b.worth(),final.worth())
        assertThrows(IllegalArgumentException::class.java){final.refundBill(final.bills.single(),1,day+3)}
    }
    @Test fun unequalAndExternal(){
        val data=listOf(PersonShare(SELF,0,1),PersonShare("Sam",7000,2),PersonShare("Alex",3001,0))
        val result=distribute(10001,data,Division.SHARES)
        assertEquals(listOf(3334L,6667L,0L),result.shares)
        val p=data.mapIndexed{i,a->a.copy(weight=listOf(2500L,5000L,2500L)[i])}
        assertEquals(listOf(2500L,5001L,2500L),distribute(10001,p,Division.PERCENT).shares)
        assertThrows(IllegalArgumentException::class.java){distribute(10001,data,Division.CUSTOM)}
        assertThrows(IllegalArgumentException::class.java){distribute(10000,data,Division.EQUAL)}
        val peers=listOf(PersonShare(SELF,0,0),PersonShare("Sam",10000,6000),PersonShare("Alex",0,4000))
        val other=b.shareBill("Booking","",10000,peers,Division.CUSTOM,wallet.id,food,day)
        assertTrue(other.posted.isEmpty())
        val bill=other.bills.single()
        val edge=bill.debts.single()
        val done=other.recordPeer(bill,edge,4000,day)
        assertEquals(0L,done.bills.single().debts.single().remaining(done))
        assertThrows(IllegalArgumentException::class.java){done.recordPeer(bill,edge,4000,day)}
        val borrowed=b.shareBill("Coffee","",10001,data,Division.SHARES,wallet.id,food,day)
        assertEquals(1000000L,borrowed.balances()[wallet.id])
        assertEquals(3334L,borrowed.loans.sumOf{it.remaining})
    }
    @Test fun payerAndShareConservation(){
        val random=kotlin.random.Random(417)
        repeat(500){
            val parts=List(random.nextInt(2,51)){i->
                PersonShare(if(i==0)SELF else "Person $i",random.nextLong(1,100000),
                    if(i==0)1 else random.nextLong(0,8))
            }
            val total=parts.sumOf{it.paid}
            val split=distribute(total,parts,Division.SHARES)
            assertEquals(total,split.shares.sum())
            val weights=parts.sumOf{it.weight}
            parts.forEachIndexed{i,p->
                val incoming=split.debts.filter{it.to==p.name}.sumOf{it.amount}
                val outgoing=split.debts.filter{it.from==p.name}.sumOf{it.amount}
                assertEquals(split.shares[i],p.paid+outgoing-incoming)
                assertTrue(kotlin.math.abs(split.shares[i]*weights-total*p.weight)<weights)
            }
        }
    }
    @Test fun combinedLedger(){
        val budget=Budget(food,day,500000)
        val goal=Goal("Trip",600000,bank.id)
        val result=split().saveBudget(budget).saveGoal(goal).goalMove(goal.id,300000,day)
            .lend("Sam",true,200000,wallet.id,day)
        assertEquals(450000L,result.budgetPeriod(budget,day,day)!!.remaining)
        assertEquals(200000L,result.available(bank.id))
        assertEquals(600000L,result.balances()[wallet.id])
        assertEquals(350000L,result.loans.sumOf{it.remaining})
        assertEquals(1450000L,result.worth())
        assertEquals(Totals(0,50000),result.posted.totals())
    }
}
