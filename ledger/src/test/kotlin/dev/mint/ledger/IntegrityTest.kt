package dev.mint.ledger

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random
import java.time.LocalDate

class IntegrityTest {
    @Test fun independentBalanceRehearsal(){
        val random=Random(840)
        val day=LocalDate.parse("2026-01-01").toEpochDay()
        val cash=Account("Cash",Kind.CASH,5000000,day-32)
        val bank=Account("Bank",Kind.BANK,7000000,day-32)
        var b=Book.initial().save(cash).save(bank)
        var expectedCash=cash.opening
        var expectedBank=bank.opening
        var expenses=0L
        var income=0L
        repeat(200){i->
            val value=random.nextLong(1,10000)
            val date=day+random.nextInt(30)
            val e=when(i%4){
                0->{expectedCash-=value;expenses+=value;Entry(cash.id,Type.EXPENSE,value,date,600,b.categories[0].id)}
                1->{expectedBank+=value;income+=value;Entry(bank.id,Type.INCOME,value,date,610,b.categories.last().id)}
                2->{expectedBank-=value+5;expectedCash+=value;expenses+=5;Entry(bank.id,Type.TRANSFER,value,date,620,destination=cash.id,fee=5)}
                else->{expectedCash-=value;expectedBank+=value-1;expenses+=1;Entry(cash.id,Type.TRANSFER,value,date,630,destination=bank.id,fee=1,deducted=true)}
            }
            b=b.post(e).post(e)
            assertEquals(expectedCash,b.balances()[cash.id])
            assertEquals(expectedBank,b.balances()[bank.id])
        }
        assertEquals(Totals(income,expenses),b.posted.totals())
        assertEquals(200,b.history.size)
        val first=b.history.first()
        val correction=first.next().copy(day=day-1)
        val moved=b.post(correction)
        assertEquals(cash.opening-first.amount,moved.balances(day-1)[cash.id])
        assertEquals(b.balances(),moved.balances())
        assertEquals(2025,moved.history.last().date.year)
    }
}
