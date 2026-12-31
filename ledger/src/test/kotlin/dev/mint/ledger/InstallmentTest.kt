package dev.mint.ledger

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString

class InstallmentTest {
    val day=LocalDate.parse("2023-12-31").toEpochDay()
    val cash=Account("Bank",Kind.BANK,8000000,day)
    val card=Account("Visa",Kind.CARD,0,day)
    val start=Book.initial().save(card).save(cash)
    val sale=Entry(card.id,Type.EXPENSE,6000000,day,600,start.categories.first().id)
    val book=start.post(sale).finance(sale.id,cash.id,day+31,12,1200000)
    val plan=book.installments.single()

    @Test fun at04(){
        assertEquals(-4800000L,book.balances()[card.id])
        val dues=book.progress(plan).upcoming
        assertEquals(12,dues.size)
        assertEquals(29,dues[1].date.dayOfMonth)
        assertEquals(31,dues[2].date.dayOfMonth)
        var result=book
        for(due in dues){
            assertEquals(400000L,due.amount)
            result=result.payPrincipal(result.installments.single(),due.amount,due.date.toEpochDay())
        }
        assertEquals(0L,result.balances()[card.id])
        assertEquals(2000000L,result.balances()[cash.id])
        assertEquals(Totals(0,6000000),result.posted.totals())
        assertTrue(result.progress(result.installments.single()).upcoming.isEmpty())
        assertEquals(result,Json.decodeFromString<Book>(Json.encodeToString(result)).verified())
    }

    @Test fun partialRefundAndSettlement(){
        val partial=book.payPrincipal(plan,150000,day+45,2000)
        assertEquals(250000L,partial.progress(partial.installments.single()).upcoming.first().amount)
        val refund=Entry(card.id,Type.REFUND,500000,day+46,0,sale.category,purchase=sale.id)
        val updated=partial.post(refund)
        val p=updated.installments.single()
        assertEquals(4150000L,updated.progress(p).remaining)
        assertEquals(4150000L,updated.progress(p).upcoming.sumOf{it.amount})
        val paid=updated.payPrincipal(p,4150000,day+47)
        assertEquals(0L,paid.balances()[card.id])
        assertEquals(5502000L,paid.posted.totals().spending)
        val credit=paid.post(refund.next().copy(amount=600000))
        assertEquals(100000L,credit.balances()[card.id])
        assertEquals(0L,credit.progress(credit.installments.single()).remaining)
    }

    @Test fun roundingAndIntegrity(){
        val b=start.post(sale.copy(amount=10000)).finance(sale.id,cash.id,day+31,3)
        assertEquals(listOf(3333L,3333L,3334L),b.progress(b.installments.single()).upcoming.map{it.amount})
        assertThrows(IllegalArgumentException::class.java){book.payPrincipal(plan,4800001,day)}
        assertThrows(IllegalArgumentException::class.java){book.finance(sale.id,cash.id,day+31,2)}
        assertThrows(IllegalArgumentException::class.java){book.post(sale.next().copy(status=Status.TRASH))}
        val changed=book.payPrincipal(plan,100,day)
        assertThrows(IllegalArgumentException::class.java){changed.payPrincipal(plan,100,day)}
        assertThrows(IllegalArgumentException::class.java){changed.post(changed.posted.last().next().copy(status=Status.TRASH))}
    }
}
