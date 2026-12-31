package dev.mint.ledger
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
class AnalysisTest{
    val day=LocalDate.of(2025,12,1)
    val a=Account("Wallet",Kind.CASH,10000000,19000)
    val base=Book.initial().save(a)
    val food=base.categories.first().id
    val other=base.categories[1].id
    val row=Entry(a.id,Type.EXPENSE,537500,day.toEpochDay(),750,food,note="=1+1, বাংলা",merchant="Cafe",tags=setOf("Work"))
    val b=base.post(row.duplicate().copy(day=day.minusMonths(1).toEpochDay(),amount=2500000))
        .post(row).post(row.duplicate().copy(category=other,amount=1612500,tags=emptySet()))
    val q=ScopeReport("2025-12")
    @Test fun at14and21(){
        val r=b.analyze(q)
        assertEquals("৳21,500",r.total)
        assertEquals("-14%",r.change)
        assertEquals("৳25,000",r.bars[4].value)
        assertEquals(6,r.bars.size)
        assertEquals("Unavailable",r.savings)
        val detail=b.analyze(q.copy(category="Food"))
        assertEquals("৳5,375",detail.total)
        assertEquals(detail.total,detail.rows.single().amount)
        assertEquals(detail.total,b.analyze(q.copy(tag="work")).total)
        assertEquals("Unavailable",b.analyze(q,day).change)
        assertEquals("Unavailable",base.analyze(q).change)
        assertEquals("Missing FX",b.analyze(q.copy(code="USD")).total)
        assertEquals("৳46,500",b.analyze(q.copy(annual=true)).total)
    }
    @Test fun forecastExcludesPaidAndSkippedOccurrences(){
        val start=day.toEpochDay()
        val rule=Rule("First",row,start,Cadence.DAILY,exceptions=mapOf(start+1 to 0L,start+2 to 100L))
        val other=Rule("Second",row,start,count=1)
        val book=b.copy(rules=listOf(rule,other,other.copy(paused=true)))
        val report=book.analyze(q,day)
        // One manual payment covers only one of the two due today.
        // Day 2 is skipped, day 3 costs ৳1, days 4–30 are regular.
        assertEquals(money(28*row.amount+100),report.snapshot.single{it.first()=="Forecast"}.last())
        assertEquals("৳21,500",report.total)
    }
    @Test fun historicalLabelsAndArchivedScope(){
        val renamed=b.save(b.categories.first().copy(name="Meals"))
        assertEquals("৳5,375",renamed.analyze(q.copy(category="Meals")).total)
        val archived=renamed.save(a.copy(archived=true))
        assertEquals("৳21,500",archived.analyze(q).total)
        assertTrue(archived.analyze(q.copy(hidden=false)).rows.isEmpty())
    }
    @Test fun refunds(){
        val sale=row.copy(split=mapOf(food to 100000L,other to 437500L),day=day.minusMonths(1).toEpochDay())
        val book=base.post(sale).post(Entry(a.id,Type.REFUND,537500,day.toEpochDay(),2,food,purchase=sale.id))
        assertEquals(money(-100000),book.analyze(q.copy(category="Food")).total)
        assertTrue(book.analyze(q).bars.last().weight<0)
        assertTrue(book.analyze(q.copy(tag="unknown")).rows.isEmpty())
    }
}
