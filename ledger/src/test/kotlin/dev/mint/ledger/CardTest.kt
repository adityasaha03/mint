package dev.mint.ledger

import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDateTime
import java.time.YearMonth

class CardTest {
    val at=LocalDateTime.parse("2024-03-07T12:00")
    val feb=YearMonth.of(2024,2)
    val day=feb.atEndOfMonth().toEpochDay()
    val card=Account("Visa",Kind.CARD,0,day-100)
    val bank=Account("Bank",Kind.BANK,2000000,day-100)
    val terms=CardTerms(card.id,600000,31,900,5,100000,"Family",500000)
    val base=Book.initial().save(bank).save(card).configureCard(terms)
    val sale=Entry(card.id,Type.EXPENSE,500000,day,900,base.categories.first().id)
    val book=base.post(sale)
    fun pay(amount:Long,date:Long=day+1)=Entry(bank.id,Type.TRANSFER,amount,date,800,destination=card.id)
    fun Book.view()=cardView(card.id,at)
    fun Book.review()=view().reviews.first()

    @Test fun cutoffAndDue(){
        assertEquals(29,terms.close(feb).dayOfMonth)
        assertEquals(28,terms.close(feb.minusYears(1)).dayOfMonth)
        assertEquals(31,terms.latest(terms.close(feb)).dayOfMonth)
        assertEquals(29,terms.latest(terms.close(feb).plusMinutes(1)).dayOfMonth)
        val b=book.post(sale.duplicate().copy(minute=901,amount=25000))
        assertEquals(525000L,b.view().outstanding)
        assertEquals(500000L,b.review().remaining)
        assertEquals(day+5,b.review().statement.due)
        assertTrue(b.review().overdue)
        assertEquals(525000L,b.view().spend)
        assertEquals(175000L,b.configureCard(terms.copy(window=SpendWindow.AVERAGE_90_DAYS)).view().spend)
    }

    @Test fun paidOnceAndOverpayment(){
        val prepaid=book.post(pay(100000,day))
        assertEquals(400000L,prepaid.review().remaining)
        val partial=prepaid.post(pay(75000))
        assertEquals(25000L,partial.review().minimumLeft)
        val b=partial.post(pay(400000,day+2))
        assertEquals(75000L,b.view().credit)
        assertEquals(600000L,b.view().available)
        assertEquals(0L,b.review().remaining)
        assertEquals(500000L,b.posted.totals().spending)
        assertEquals(3,b.view().cashFlow.size)
        assertEquals(book.worth(),b.worth())
    }

    @Test fun savedBalancesAndRefunds(){
        val b=book.recordStatement(card.id,day,500000,50000,at)
        assertTrue(b.review().saved)
        assertFalse(b.review().changed)
        val refund=Entry(card.id,Type.REFUND,200000,day+2,15,sale.category,purchase=sale.id)
        val newer=sale.duplicate().copy(day=day+1)
        val after=b.post(refund).post(newer).post(refund.duplicate().copy(purchase=newer.id))
        assertEquals(300000L,after.review().remaining)
        assertEquals(50000L,after.review().minimumLeft)
        val corrected=after.post(sale.next().copy(amount=450000))
        assertTrue(corrected.review().changed)
        assertEquals(500000L,corrected.review().statement.amount)
        assertEquals(corrected,Vault.decode(Vault.encode(corrected)))
        assertThrows(IllegalArgumentException::class.java){b.recordStatement(card.id,day,1,1,at)}
        assertThrows(IllegalArgumentException::class.java){book.recordStatement(card.id,day,1,1,terms.close(feb))}
    }

    @Test fun sharedLimitAndCredit(){
        val other=Account("Second",Kind.CARD,-200000,day-40)
        val b=book.save(other).configureCard(terms.copy(account=other.id,pool="family"))
        assertEquals(-100000L,b.view().available)
        assertEquals("116.7",b.view().utilization)
        assertEquals(100000L,b.save(other.copy(opening=30000)).view().available)
        assertThrows(IllegalArgumentException::class.java){b.configureCard(terms.copy(limit=999999))}
    }
}
