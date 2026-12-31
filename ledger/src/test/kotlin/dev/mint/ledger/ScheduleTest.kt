package dev.mint.ledger

import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate

class ScheduleTest{
    val jan=LocalDate.parse("2024-01-31")
    val account=Account("Wallet",Kind.WALLET,200000,jan.minusMonths(1).toEpochDay())
    val start:Book=Book.initial().save(account)
    val initial:Entry=Entry(account.id,Type.EXPENSE,5000,jan.minusDays(20).toEpochDay(),600,start.categories.first().id)
    val b:Book=start.post(initial).schedule(initial.id,"Streaming",jan,Cadence.MONTHLY,1,Posting.AUTOMATIC,subscription=true)
    val rule:Rule=b.rules.single()
    @Test fun dates(){
        assertEquals(29,rule.next(1)!!.dayOfMonth)
        assertEquals(31,rule.next(2)!!.dayOfMonth)
        assertEquals(28,rule.next(13)!!.dayOfMonth)
        assertEquals(60000L,rule.annual())
        val weekly=rule.copy(cadence=Cadence.WEEKLY,weekdays=setOf(1,3))
        assertEquals(listOf(3,1,3,1),(0..3).map{weekly.next(it)!!.dayOfWeek.value})
        assertNull(rule.copy(count=1).next(1))
        assertEquals(28,rule.copy(first=jan.plusMonths(1).toEpochDay(),cadence=Cadence.YEARLY).next(1)!!.dayOfMonth)
    }
    @Test fun replayPauseAndLink(){
        val manual=initial.duplicate().copy(day=jan.toEpochDay())
        val first=b.post(manual).catchUp(jan.atTime(11,0))
        assertEquals(Outcome.REVIEW,first.dues.single().outcome)
        val linked=first.decideDue(first.dues.single().key,"link",manual.id)
        val paused=linked.ruleState(rule.id,"pause",jan.atTime(12,0))
        val resumed=paused.ruleState(rule.id,"resume",jan.plusMonths(2).atTime(14,0))
        val late=jan.plusMonths(4).atTime(18,0)
        val result=resumed.catchUp(late)
        assertEquals(listOf(Outcome.LINKED,Outcome.SKIPPED,Outcome.SKIPPED,Outcome.POSTED,Outcome.POSTED),result.dues.map{it.outcome})
        assertEquals(4,result.posted.size)
        assertEquals(result,result.catchUp(late))
        val key="recovery test".toCharArray()
        assertEquals(result,Vault.inspect(Vault.export(result,key),key).catchUp(late))
        val ended=result.ruleState(rule.id,"cancel",late)
        assertEquals(ended,ended.catchUp(late.plusYears(3)))
    }
    @Test fun exceptions(){
        val due=jan.atTime(10,0)
        assertEquals(b,b.catchUp(due.minusMinutes(1)))
        val archived=b.save(account.copy(archived=true)).catchUp(due)
        assertEquals(Outcome.REVIEW,archived.dues.single().outcome)
        val reminder=b.copy(rules=listOf(rule.copy(mode=Posting.REMINDER))).catchUp(due)
        assertEquals(b.balances(),reminder.balances())
        assertThrows(IllegalArgumentException::class.java){reminder.decideDue(reminder.dues.single().key,"post")}
        val review=b.copy(rules=listOf(rule.copy(mode=Posting.REVIEW))).catchUp(due)
        val paid=review.decideDue(review.dues.single().key,"post",actual=6000)
        assertEquals(11000L,paid.posted.totals().spending)
        assertThrows(NoSuchElementException::class.java){paid.decideDue(review.dues.single().key,"post")}
    }
    @Test fun rates(){
        val start=LocalDate.parse("2024-01-01")
        val rates=listOf(Rate(start,6.toBigDecimal()))
        fun calc(months:Long,compound:Boolean)=forecast(10000000,start,start.plusMonths(months),rates,Basis.MONTHLY,compound=compound)
        assertEquals(50000L,calc(1,false).gross)
        assertEquals(100000L,calc(2,false).gross)
        assertEquals(100250L,calc(2,true).gross)
        assertEquals(Estimate(600000,60000,540000),forecast(10000000,start,start.plusYears(1),rates,Basis.ACTUAL_YEAR,10.toBigDecimal()))
        val half=forecast(10000000,start,start.plusDays(30),rates+Rate(start.plusDays(15),12.toBigDecimal()),
            Basis.DAYS_360,movements=mapOf(start.plusDays(15) to -5000000L))
        assertEquals(50000L,half.net)
    }
}
