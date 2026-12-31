package dev.mint.ledger

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class SubscriptionTest {
    val at=LocalDateTime.parse("2024-02-10T08:00")
    val first=at.toLocalDate().plusDays(3)
    val wallet=Account("Cash",Kind.CASH,500000,first.minusMonths(1).toEpochDay())
    val base=Book.initial().save(wallet)
    val book=base.subscribe("Music",wallet.id,base.categories.first().id,12000,first,Cadence.MONTHLY,
        Posting.AUTOMATIC,true,at=at)
    val rule=book.rules.single()
    @Test fun oldSchedulesKeepTheirAmounts(){
        val old=base.copy(rules=listOf(rule.copy(trialEnd=null)))
        val original=Vault.encode(old).decodeToString()
        val legacy=original.replace("\"prices\":[],","")
            .replace("\"trialEnd\":null,","").replace(",\"noticeDays\":3","")
            .replace("\"cards\":[],","").replace("\"statements\":[],","")
        assertFalse(legacy.contains("noticeDays"))
        assertEquals(old,Vault.decode(legacy.encodeToByteArray()))
    }
    @Test fun trialAndPriceHistory(){
        assertTrue(book.posted.isEmpty())
        assertEquals("Trial conversion in 3 days",rule.renewalNotice(at.toLocalDate()))
        assertEquals(book,book.catchUp(first.atTime(8,59)))
        val changed=book.reprice(rule.id,17000,first.plusMonths(1),at)
        assertEquals(12000L,changed.rules.single().monthly())
        val paid=changed.catchUp(first.atTime(9,0))
        assertEquals(12000L,paid.posted.single().amount)
        assertEquals(17000L,paid.rules.single().monthly())
        val second=paid.catchUp(first.plusMonths(1).atTime(9,0))
        assertEquals(29000L,second.posted.totals().spending)
        assertEquals(second,second.catchUp(first.plusMonths(1).atTime(9,0)))
        assertEquals(second,Vault.decode(Vault.encode(second)))
    }
    @Test fun pendingAndManual(){
        val later=first.plusMonths(1)
        val pending=book.copy(rules=listOf(rule.copy(mode=Posting.REVIEW))).catchUp(first.atTime(10,0))
        val changed=pending.reprice(rule.id,23000,later,first.atTime(11,0))
        val posted=changed.decideDue(changed.dues.single().key,"post")
        assertEquals(12000L,posted.posted.single().amount)
        val manual=posted.post(rule.template.duplicate().copy(day=later.toEpochDay(),amount=23000))
        val check=manual.catchUp(later.atTime(10,0))
        assertEquals(1,check.matches(check.rules.single(),later.toEpochDay()).size)
        assertEquals(2,check.decideDue(check.dues.last().key,"link",manual.posted.last().id).posted.size)
        assertThrows(IllegalArgumentException::class.java){changed.reprice(rule.id,1,first,at)}
    }
    @Test fun pauseTrialAndCancel(){
        val paused=book.ruleState(rule.id,"pause",at)
        assertNull(paused.rules.single().renewalNotice(first))
        val resumed=paused.ruleState(rule.id,"resume",first.atTime(10,0))
        assertEquals(Outcome.SKIPPED,resumed.dues.single().outcome)
        assertTrue(resumed.ruleState(rule.id,"cancel",first.atTime(11,0)).catchUp(at.plusYears(2)).posted.isEmpty())
        assertThrows(IllegalArgumentException::class.java){base.subscribe("Trial",wallet.id,base.categories.first().id,
            10,at.toLocalDate(),Cadence.MONTHLY,Posting.REVIEW,true,at=at)}
    }
    @Test fun annualAndInsufficientFunds(){
        val b=base.subscribe("Year",wallet.id,base.categories.first().id,1200000,first,Cadence.YEARLY,
            Posting.AUTOMATIC,at=at)
        assertEquals(100000L,b.rules.single().monthly())
        val result=b.catchUp(first.atTime(11,0))
        assertEquals(Outcome.REVIEW,result.dues.single().outcome)
        assertTrue(result.posted.isEmpty())
    }
}
