package dev.mint.ledger

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ReviewTest{
    val fixture=SignalsTest()
    val bank=fixture.bank
    val wallet=fixture.wallet
    val food=fixture.food
    val at=fixture.at
    val date=LocalDate.of(2025,1,1)
    val b=fixture.b.copy(inbox=fixture.b.inbox.service(Service("DBBL","DBBL",bank.id)))
    val s=b.interpret("bkash",fixture.sample,at)!!
    val paid=Entry(wallet.id,Type.EXPENSE,45000,s.day,s.minute,food)
    @Test fun at03(){
        val debit=b.interpret("DBBL","Debited Tk 500 Fee Tk 5 TrxID ABC12",at)!!
        val credit=b.interpret("bkash","Received Tk 500 TrxID ABC12",at)!!
        val both=b.intake(debit).intake(credit)
        assertEquals(2,both.inbox.pending)
        val done=both.pairSignals(debit.id,credit.id)
        assertEquals(0,done.inbox.pending)
        assertEquals(1,done.posted.size)
        assertEquals(Totals(0,500),done.posted.totals())
        assertEquals(949500L,done.balances()[bank.id])
        assertEquals(670000L,done.balances()[wallet.id])
        val again=done.intake(credit.copy(channels=setOf(Channel.NOTIFICATION),fingerprint="second",id=id()))
        assertEquals(2,again.inbox.items.size)
        assertEquals(2,again.inbox.items.last().channels.size)
        assertEquals(done.balances(),again.balances())
        val existing=b.post(done.posted.single()).intake(debit).intake(credit)
        assertEquals(1,existing.candidates(credit).size)
        val linked=existing.linkSignal(debit.id,done.posted.single().id).linkSignal(credit.id,done.posted.single().id)
        assertEquals(0,linked.inbox.pending)
        assertEquals(1,linked.posted.size)
    }
    @Test fun at24(){
        val queued=b.intake(s).intake(s)
        assertEquals(1,queued.inbox.pending)
        val done=queued.acceptSignal(s.id,paid)
        assertEquals(0,done.inbox.pending)
        assertEquals(-50000L,done.discrepancy(s))
        assertEquals(575000L,done.balances()[wallet.id])
        assertEquals(-50000L,done.post(paid.duplicate().copy(minute=1200)).discrepancy(s))
        assertThrows(IllegalArgumentException::class.java){done.acceptSignal(s.id,paid.duplicate())}
        val later=done.interpret("bkash",fixture.sample.replace("AX129","AB959"),at)!!
        assertEquals("Merchant history",later.basis)
        val second=done.intake(later,true)
        assertEquals(1,second.inbox.pending)
        assertEquals(2,second.acceptSignal(later.id,paid.duplicate(),separate=true).posted.size)
        assertEquals(done,Vault.decode(Vault.encode(done)))
        assertFalse(Vault.encode(done).decodeToString().contains("Payment Tk"))
        assertEquals(0,second.ignoreSignal(later.id).inbox.pending)
    }
    @Test fun autoAndUndo(){
        val trusted=b.copy(inbox=b.inbox.service(fixture.service.copy(mode=Intake.AUTOMATIC))
            .pattern(PatternRule(fixture.service.id,"ABC Restaurant",food,trusted=true)))
        val a=trusted.interpret("bkash",fixture.sample.replace("5,250","5,750"),at)!!
        // Generic / unverified fallback must stay review-only even when matching a trusted rule
        assertTrue(a.uncertain)
        assertNotEquals("Trusted rule",a.basis)
        assertEquals(1,trusted.intake(a).inbox.pending)
        assertEquals(1,trusted.intake(a,true).inbox.pending)
        assertTrue(trusted.intake(a,true).posted.isEmpty())
        assertEquals(1,trusted.intake(trusted.interpret("bkash",fixture.sample,at)!!,true).inbox.pending)
        // A verified non-uncertain trusted-rule signal still supports automatic posting + undo lifecycle
        val verified=a.copy(uncertain=false,basis="Trusted rule")
        val done=trusted.intake(verified,true)
        assertEquals(Review.AUTO,done.inbox.items.single().state)
        val undo=done.undoSignal(verified.id)
        assertTrue(undo.posted.isEmpty())
        assertEquals(b.worth(),undo.intake(verified,true).worth())
    }
    @Test fun at05(){
        val prior=paid.duplicate().copy(day=s.day-31)
        val plan=b.post(prior).schedule(prior.id,"Trial",date,Cadence.MONTHLY,1,Posting.AUTOMATIC,count=1)
        val delayed=plan.intake(s).catchUp(date.atTime(23,59))
        assertEquals(1,delayed.posted.size)
        val done=delayed.acceptSignal(s.id,paid).catchUp(date.plusDays(1).atStartOfDay())
        assertEquals(Outcome.LINKED,done.dues.single().outcome)
        assertEquals(2,done.posted.size)
        val early=plan.catchUp(date.atTime(23,59)).intake(s)
        assertEquals(2,early.linkSignal(s.id,early.candidates(s).single().id).posted.size)
    }
    @Test fun refundsAndAtm(){
        val cash=Account("Cash",Kind.CASH,0,19000)
        val atm=b.save(cash).interpret("DBBL","ATM withdrawal Tk 1000 Fee Tk 10",at)!!
        assertEquals(cash.id,atm.other)
        val refund=b.interpret("bkash","Refund Tk 50",at)!!
        val done=b.post(paid).intake(refund).acceptSignal(refund.id,Entry(wallet.id,Type.REFUND,5000,s.day,800,food,purchase=paid.id))
        assertEquals(40000L,done.posted.totals().spending)
    }
}
