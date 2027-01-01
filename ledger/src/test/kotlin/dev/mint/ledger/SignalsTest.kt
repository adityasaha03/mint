package dev.mint.ledger

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class SignalsTest {
    val wallet=Account("Wallet",Kind.WALLET,620000,19000)
    val bank=Account("Bank",Kind.BANK,1000000,19000)
    val at=1735700400000L
    val service=Service("bKash","bKash, 01712345678",wallet.id,app="test.wallet",since=0)
    val base=Book.initial().save(wallet).save(bank)
    val b=base.copy(inbox=Inbox().service(service))
    val food=b.categories.first().id
    val sample="Payment Tk 450.00 to ABC Restaurant successful. Balance Tk 5,250. TrxID AX129 Ref lunch 2025-01-01 08:30"
    @Test fun at08(){
        assertNull(base.interpret("bKash",sample,at))
        assertNull(b.interpret("Other",sample,at))
        assertNull(b.copy(inbox=b.inbox.service(service.copy(mode=Intake.OFF))).interpret("bKash",sample,at))
        for(prefix in listOf("OTP","O.T.P","OTP1234","do not share","Declined","Failed","offer","কোড","PIN","verification","pending"))
            assertNull(b.interpret("bkash",prefix+" "+sample,at))
        assertNull(b.interpret("bkash","Your balance Tk 50",at))
        val s=b.interpret("+৮৮০১৭১২৩৪৫৬৭৮",sample.replace("450","৪৫০"),at)!!
        assertEquals(45000L,s.amount)
        assertEquals("ABC Restaurant",s.merchant)
        assertEquals(525000L,s.balance)
        assertEquals("AX129",s.external)
        assertEquals("lunch",s.reference)
        assertFalse(s.inferredTime)
        assertTrue(b.interpret("bkash","transaction Tk 300 Tk 500",at)!!.uncertain)
        assertTrue(b.interpret("bkash","paid USD 50",at)!!.uncertain)
        assertNull(b.interpret("test.other",sample,at,Channel.NOTIFICATION))
        assertNotNull(b.interpret("test.wallet",sample,at,Channel.NOTIFICATION))
    }
    @Test fun formats(){
        for(name in listOf("bKash","Nagad","Rocket")){
            val book=b.copy(inbox=Inbox().service(service.copy(name=name,aliases=name)))
            val debit=book.interpret(name,"A/C **1234 debited BDT 1,200 Fee Tk 5 Bal Tk 15,000 Txn ID RK999",at)!!
            assertEquals("1234",debit.suffix)
            assertEquals(120000L,debit.amount)
            assertEquals(500L,debit.fee)
            assertEquals(Type.EXPENSE,debit.type)
            assertEquals(Type.INCOME,book.interpret(name,"Received Tk 150 from Merchant.",at)!!.type)
            for(word in listOf("Refund","Reversal"))assertEquals(Type.REFUND,book.interpret(name,"$word Tk 30",at)!!.type)
            assertNull(book.interpret(name,"Payment failed Tk 150",at))
            assertNull(book.interpret(name,"Unrelated",at))
            assertNull(book.interpret(name,"Transaction Tk 15 Tk 13",at)!!.amount)
            assertNull(book.interpret(name,"Transaction Tk 15",at)!!.type)
        }
    }
    @Test fun mappings(){
        val many=b.copy(inbox=b.inbox.service(service.copy(id=id(),account=bank.id,suffix="1234")))
        assertNull(many.interpret("bkash",sample,at)!!.account)
        val filtered=b.copy(inbox=b.inbox.service(service.copy(include="payment",exclude="restaurant")))
        assertNull(filtered.interpret("bkash",sample,at))
        assertEquals("120",b.quickDraft("coffee 120").expression)
        val date=LocalDate.of(2025,1,1)
        val e=b.quickDraft("salary 45000 yesterday",date).base
        assertEquals(Type.INCOME,e.type)
        assertEquals(date.minusDays(1),e.date)
        val rule=PatternRule(service.id,"ABC Restaurant",food,trusted=true)
        val book=b.copy(inbox=b.inbox.service(service.copy(mode=Intake.AUTOMATIC)).pattern(rule))
        // Unverified / generic fallback formats remain review-only even when matching a trusted rule
        val matched=book.interpret("bkash",sample,at)!!
        assertEquals("Rule",matched.basis)
        assertTrue(matched.uncertain)
        assertEquals(1,book.intake(matched,live=true).inbox.pending)
        assertTrue(book.intake(matched,live=true).posted.isEmpty())
        assertNotEquals("Trusted rule",book.interpret("bkash",sample,at+172800000)!!.basis)
        assertNotEquals("Trusted rule",book.interpret("bkash","Unrecognized "+sample,at)!!.basis)
        val limited=book.copy(inbox=book.inbox.pattern(rule.copy(template="Received Tk {amount}")))
        assertNull(limited.interpret("bkash",sample,at)!!.category)
        assertEquals("Rule",book.interpret("bkash",sample,at,Channel.SHARED)!!.basis)
        assertEquals("Overlapping rules",book.copy(inbox=book.inbox.pattern(rule.copy(id=id()))).interpret("bkash",sample,at)!!.basis)
        assertNull(book.save(book.category(food).copy(archived=true)).interpret("bkash",sample,at)!!.category)
    }
}
