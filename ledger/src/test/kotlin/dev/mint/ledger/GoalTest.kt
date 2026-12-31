package dev.mint.ledger

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class GoalTest{
    val start=LocalDate.parse("2024-01-31")
    val day=start.toEpochDay()
    val bank=Account("Bank",Kind.BANK,800000,day)
    val other=Account("Savings",Kind.SAVINGS,300000,day)
    val first=Goal("Trip",700000,bank.id,start.plusMonths(6).toEpochDay())
    val second=Goal("Laptop",900000,bank.id)
    val book=Book.initial().save(bank).save(other).saveGoal(first).saveGoal(second)
    @Test fun allocation(){
        val result=book.goalMove(first.id,500000,day)
        assertEquals(book.worth(),result.worth())
        assertEquals(0L,result.posted.totals().spending)
        assertEquals(300000L,result.available(bank.id))
        assertThrows(IllegalArgumentException::class.java){result.goalMove(second.id,300001,day)}
        val spend=Entry(bank.id,Type.EXPENSE,300001,day,10,book.categories.first().id)
        assertThrows(IllegalArgumentException::class.java){result.post(spend)}
        val released=result.goalMove(first.id,-200000,day).saveGoal(first.copy(account=other.id))
        assertEquals(800000L,released.available(bank.id))
        assertEquals(0L,released.available(other.id))
        val closed=released.goalState(first.id,"cancel")
        assertEquals(300000L,closed.available(other.id))
        assertEquals(Totals(0,0),closed.posted.totals())
    }
    @Test fun transferAndPause(){
        val b=book.goalMove(first.id,50000,day,other.id)
        assertEquals(book.worth(),b.worth())
        assertEquals(50000L,b.reserved(bank.id))
        assertEquals(0L,b.posted.totals().spending)
        assertThrows(IllegalArgumentException::class.java){b.post(b.posted.single().next().copy(status=Status.TRASH))}
        val paused=b.goalState(first.id,"pause")
        assertThrows(IllegalArgumentException::class.java){paused.goalMove(first.id,1,day)}
        val restored=paused.goalState(first.id,"resume").goalMove(first.id,-50000,day)
        assertEquals(0L,restored.reserved(bank.id))
        assertEquals(restored,Vault.decode(Vault.encode(restored)))
    }
    @Test fun scheduled(){
        val b=book.saveGoal(first.copy(monthly=200000,next=day,anchor=31))
        val march=start.plusMonths(2).atStartOfDay()
        val recovered=b.catchUp(march)
        assertEquals(600000L,recovered.reserved(bank.id))
        assertEquals(listOf(day,start.plusMonths(1).toEpochDay(),start.plusMonths(2).toEpochDay()),
            recovered.goals.single{it.id==first.id}.moves.map{it.day})
        assertSame(recovered,recovered.catchUp(march))
        val complete=recovered.catchUp(march.plusMonths(2))
        assertEquals(700000L,complete.reserved(bank.id))
        assertEquals(0L,complete.goals.single{it.id==first.id}.left)
    }
}
