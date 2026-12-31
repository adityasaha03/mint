package dev.mint.ledger

import java.time.LocalDate
import org.junit.Test
import org.junit.Assert.*

class BudgetTest{
    val date=LocalDate.parse("2024-04-01")
    val d=date.toEpochDay()
    val bank=Account("Wallet",Kind.CASH,2000000,d-120)
    val b=Book.initial().save(bank)
    val group=b.categories.first().id
    val purchase=Entry(bank.id,Type.EXPENSE,300000,d,5,group)
    val plan=Budget(null,d,500000,rollover=true)
    @Test fun at06(){
        val book=b.post(purchase).saveBudget(plan)
        val period=book.budgetPeriod(plan,d,d+20)!!
        assertEquals(10,period.daysLeft)
        assertEquals(20000L,period.daily)
        val more=book.post(purchase.duplicate().copy(amount=100000))
        assertEquals(600000L,more.budgetPeriod(plan,d+30)!!.limit)
        assertEquals(550000L,more.budgetPeriod(plan.copy(cap=10),d+30)!!.limit)
        val refund=Entry(bank.id,Type.REFUND,100000,d+1,0,group,purchase=purchase.id)
        assertEquals(700000L,more.post(refund).budgetPeriod(plan,d+30)!!.limit)
        val revised=more.overrideBudget(plan.id,d+30,200000)
        assertEquals(220000L,revised.budgetPeriod(revised.budgets.single().copy(cap=10),d+30)!!.limit)
        assertEquals(0L,book.budgetPeriod(plan,d,d+31)!!.daily)
    }
    @Test fun parentAndChild(){
        val c=Category("Coffee",Type.EXPENSE,group)
        val other=Category("Bread",Type.EXPENSE,group)
        val a=plan.copy(category=c.id)
        val z=Budget(other.id,d,0)
        val split=purchase.copy(category=c.id,split=mapOf(c.id to 200000,other.id to 100000))
        val book=b.save(c).save(other).post(split).saveBudget(a).saveBudget(z)
        assertEquals(500000L to 300000L,book.childTotals(group,d))
        val parent=Budget(group,d,350000)
        val combined=book.saveBudget(parent)
        assertNull(combined.childTotals(group,d))
        assertEquals(300000L,combined.budgetPeriod(parent,d)!!.spent)
        assertNull(combined.budgetPeriod(z,d)!!.utilization)
        assertEquals(-100000L,combined.budgetPeriod(z,d)!!.remaining)
        val credited=combined.post(Entry(bank.id,Type.REFUND,150000,d+2,0,c.id,purchase=split.id))
        assertEquals(100000L,credited.budgetPeriod(a,d)!!.spent)
        assertEquals(50000L,credited.budgetPeriod(z,d)!!.spent)
        assertEquals(150000L,credited.budgetPeriod(parent,d)!!.spent)
        assertEquals(credited,Vault.decode(Vault.encode(credited)))
    }
    @Test fun financialCalendar(){
        val jan=LocalDate.parse("2024-01-31")
        val p=plan.copy(start=jan.toEpochDay())
        assertEquals(jan.plusMonths(1).toEpochDay(),p.boundary(1))
        assertEquals(jan.plusMonths(2).toEpochDay(),p.boundary(2))
        assertEquals(0,p.index(p.boundary(1)-1))
        assertEquals(1,p.index(p.boundary(1)))
        assertNull(b.budgetPeriod(p,p.start-1))
        assertEquals(2,plan.copy(days=7).index(d+15))
        val later=plan.copy(start=d+1)
        assertEquals(0L,b.post(purchase).budgetPeriod(later,d+1)!!.spent)
        val disabled=b.post(purchase).saveBudget(plan.copy(allocation=0))
        assertTrue(disabled.reminders(date).any{it.kind==NoticeKind.BUDGET})
        assertTrue(b.post(purchase).reminders(date).isEmpty())
    }
}
