package dev.mint.ledger

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class HistoryTest {
    private val date=LocalDate.parse("2026-11-30")
    private val day=date.toEpochDay()
    private val wallet=Account("bKash",Kind.WALLET,1000000,day-45)
    private val cash=Account("Cash",Kind.CASH,90000,day-45)
    private val start=Book.initial().save(wallet).save(cash)
    private val food=start.categories.first()
    private fun row(amount:Long)=Entry(wallet.id,Type.EXPENSE,amount,day,600,food.id,tags=setOf("Trip"),recorded=1234)
    private val one=row(10000)
    private val two=row(50000)
    private val range=window(date,ViewPeriod.MONTH,0,0)
    @Test fun combinedSearch(){
        val b=start.post(one).post(two).post(row(9999)).post(row(50001)).post(row(40000).copy(account=cash.id))
            .post(row(15000).copy(tags=emptySet())).post(row(22000).copy(day=day+1))
        val q=Search("Food","trip",wallet.id,food.id,"100","500")
        val rows=b.search(range,q)
        assertEquals(listOf(one,two).sortedBy{it.id},rows)
        assertEquals(60000L,rows.totals().spending)
        val renamed=b.save(food.copy(name="Meals"))
        assertTrue(renamed.search(range,q).isEmpty())
        assertEquals(2,renamed.search(range,q.copy(text="meal")).size)
    }
    @Test fun periodBoundaries(){
        val year=window(LocalDate.parse("2024-02-29"),ViewPeriod.YEAR,0,0)
        assertEquals(366,year.count())
        val week=window(LocalDate.parse("2025-01-01"),ViewPeriod.WEEK,0,0)
        assertEquals(LocalDate.parse("2024-12-30").toEpochDay(),week.first)
        assertEquals(LocalDate.parse("2025-01-05").toEpochDay(),week.last)
        assertTrue(start.search(range,Search()).isEmpty())
        val aug=LocalDate.parse("2026-08-01")
        assertEquals(6,(aug.lengthOfMonth()+aug.dayOfWeek.value-1+6)/7)
    }
    @Test fun atomicBulk(){
        val b=start.post(one).post(two)
        val ids=setOf(one.id,two.id)
        val corrected=b.bulk(ids,day-1,"Corrected")
        assertEquals(2,corrected.search((day-1)..(day-1),Search("corrected")).size)
        assertThrows(IllegalArgumentException::class.java){b.bulk(ids,day-46)}
        assertEquals(2,b.history.size)
        assertEquals(start.worth(),corrected.bulk(ids,trash=true).worth())
        val key="testing only".toCharArray()
        val extra=corrected.copy(memos=mapOf(day-1 to "Shopping"),filters=mapOf("Trip" to Search(tag="Trip")))
        assertEquals(extra,Vault.inspect(Vault.export(extra,key),key))
    }
}
