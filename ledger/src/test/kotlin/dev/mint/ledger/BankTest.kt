package dev.mint.ledger

import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate
import java.util.TimeZone

class BankTest{
    val start=LocalDate.parse("2024-01-31")
    val day=start.toEpochDay()
    val account=Account("Bank",Kind.BANK,10000000,day)
    val base=Book.initial().save(account)
    val income=base.categories.first{it.type==Type.INCOME}.id
    val expense=base.categories.first{it.type==Type.EXPENSE}.id
    val p=BankPlan("Interest",account.id,income,BankKind.EARNED,day,rates=mapOf(day to "6"))
    val feb=start.plusMonths(1).atStartOfDay()
    val fee=BankPlan("Maintenance",account.id,expense,BankKind.FIXED_FEE,day,6,fixed=50000,automatic=true)

    @Test fun estimatesAndRevision(){
        val b=base.addBank(p.copy(withholding="10")).catchUp(feb)
        val e=b.bankEvents.single()
        assertEquals(50000L,e.gross)
        assertEquals(5000L,e.tax)
        assertEquals(45000L,e.net)
        assertEquals(base.worth(),b.worth())
        val paid=b.resolveBank(e.key)
        val adjusted=paid.resolveBank(e.key,44999)
        assertEquals(10044999L,adjusted.worth())
        assertEquals(1,adjusted.posted.size)
        assertEquals(2,adjusted.history.size)
        assertEquals(45000L,adjusted.bankEvents.single().net)
        assertSame(adjusted,adjusted.resolveBank(e.key,44999))
        assertEquals(adjusted,Vault.decode(Vault.encode(adjusted)))
    }
    @Test fun variableBalanceAndClosure(){
        val apr=LocalDate.of(2024,4,1)
        val plan=p.copy(start=apr.toEpochDay(),rates=mapOf(apr.toEpochDay() to "6"))
        val mid=apr.plusDays(15).toEpochDay()
        val half=base.addBank(plan).post(Entry(account.id,Type.EXPENSE,5000000,mid,10,expense))
        assertEquals(37500L,half.bankPreview(plan)!!.gross)
        val changed=half.amendBank(p.id,mid,"12").amendBank(p.id,mid+6).catchUp(apr.plusMonths(3).atStartOfDay())
        assertEquals(35000L,changed.bankEvents.single().gross)
        assertNull(changed.bankPreview(changed.agreements.single()))
        val leap=base.addBank(p).catchUp(start.plusMonths(2).atStartOfDay())
        assertEquals(listOf(50000L,50000L),leap.bankEvents.map{it.gross})
    }
    @Test fun feesAndRecovery(){
        val time=start.plusMonths(12).atStartOfDay()
        val book=base.addBank(fee).catchUp(time)
        assertEquals(2,book.posted.size)
        assertEquals(9900000L,book.worth())
        assertSame(book,book.catchUp(time))
        val percent=fee.copy(kind=BankKind.PERCENT_FEE,rates=mapOf(day to "0.5"))
        assertEquals(50000L,base.addBank(percent).bankPreview(percent)!!.gross)
        assertTrue(base.addBank(fee).amendBank(fee.id,day+3).catchUp(time).bankEvents.isEmpty())
        val failed=base.save(account.copy(opening=0)).addBank(fee).catchUp(time)
        assertTrue(failed.bankEvents.all{it.pending})
        assertTrue(failed.posted.isEmpty())
    }
    @Test fun linkingAndReminders(){
        val manual=Entry(account.id,Type.INCOME,49000,feb.toLocalDate().toEpochDay(),2,income)
        val b=base.post(manual).addBank(p.copy(automatic=true)).catchUp(feb)
        assertEquals(1,b.reminders(feb.toLocalDate()).size)
        val result=b.resolveBank(b.bankEvents.single().key,link=manual.id)
        assertEquals(1,result.posted.size)
        assertTrue(result.reminders(feb.toLocalDate()).isEmpty())
        assertTrue(inQuietHours(23,22,8))
        assertFalse(inQuietHours(8,22,8))
        assertFalse(inQuietHours(1,3,3))
    }
    @Test fun mixedRestart(){
        val seed=base.post(Entry(account.id,Type.EXPENSE,3000,day,60,expense))
        val first=start.plusMonths(1)
        val b=seed.schedule(seed.posted.single().id,"Rent",first,Cadence.MONTHLY,1,Posting.AUTOMATIC)
            .subscribe("Video",account.id,expense,5000,first,Cadence.MONTHLY,Posting.AUTOMATIC,at=start.atStartOfDay())
            .subscribe("Paused",account.id,expense,8000,first,Cadence.MONTHLY,Posting.AUTOMATIC,at=start.atStartOfDay())
        val paused=b.ruleState(b.rules.last().id,"pause",start.atStartOfDay())
        val manual=seed.posted.single().duplicate().copy(day=first.toEpochDay())
        val later=first.plusMonths(2).atTime(13,0)
        val tz=TimeZone.getDefault()
        try{
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            val recovered=paused.post(manual).catchUp(later)
            assertEquals(3,recovered.dues.count{it.outcome==Outcome.SKIPPED})
            val linked=recovered.decideDue(recovered.dues.single{it.waiting}.key,"link",manual.id)
            val restarted=Vault.decode(Vault.encode(linked)).catchUp(later)
            assertEquals(linked,restarted)
            assertEquals(7,restarted.posted.size)
            assertTrue(restarted.reminders(later.toLocalDate()).isEmpty())
        }finally{TimeZone.setDefault(tz)}
    }
    @Test fun exceptionsAndSeries(){
        val b=base.subscribe("Service",account.id,expense,100,start.plusMonths(1),Cadence.MONTHLY,Posting.AUTOMATIC,at=start.atStartOfDay())
        val r=b.rules.single()
        val next=r.first
        val once=b.reviseNext(r.id,next,150,false,start.atStartOfDay()).catchUp(start.plusMonths(2).atTime(17,0))
        assertEquals(listOf(150L,100L),once.posted.map{it.amount})
        val all=b.reviseNext(r.id,next,200,true,start.atStartOfDay()).catchUp(start.plusMonths(2).atTime(17,0))
        assertEquals(listOf(200L,200L),all.posted.map{it.amount})
        val skip=b.reviseNext(r.id,next,0,false,start.atStartOfDay()).catchUp(start.plusMonths(2).atTime(17,0))
        assertEquals(100L,skip.posted.single().amount)
    }
}
