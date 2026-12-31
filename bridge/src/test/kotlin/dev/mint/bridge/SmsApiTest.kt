package dev.mint.bridge

import dev.mint.ledger.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

fun Memory.receive(number:Int=975):Book{
    val start=read()
    val s=start.inbox.services.firstOrNull()?:Service("bKash","PRIVATEALIAS",bank.id)
    val b=start.copy(inbox=start.inbox.service(s))
    val sample="Payment Tk 321 to Cedar Cafe successful. TrxID XX$number private-raw-tail"
    val signal=requireNotNull(b.interpret("PRIVATEALIAS",sample,System.currentTimeMillis()))
    return commit(start.sequence,b.intake(signal))
}
fun Memory.confirmOnPhone(){
    val b=read()
    val s=b.inbox.items.last()
    commit(b.sequence,b.acceptSignal(s.id,Entry(bank.id,Type.EXPENSE,32100,s.day,s.minute,b.categories.first().id,note="Cedar Cafe")))
}
class SmsApiTest{
    @Test fun at24(){
        val store=Memory()
        val api=LedgerApi(store)
        val b=store.receive()
        val s=b.inbox.items.last()
        val payload=api.snapshot()
        assertTrue(payload.contains("Cedar Cafe"))
        for(text in listOf("PRIVATEALIAS","private-raw-tail","Payment Tk",s.fingerprint))assertFalse(payload.contains(text))
        val cmd=Mutation(id(),b.sequence,"smsConfirm",listOf(Line(type=Type.EXPENSE,
            day=now().toLocalDate().toString(),time="08:00",account=store.bank.id,
            amount="321",category=b.categories.first().id)),subject=s.id)
        store.confirmOnPhone()
        assertThrows(Conflict::class.java){api.submit(Json.encodeToString(cmd))}
        assertEquals(1,store.read().posted.size)
        assertEquals(0,store.read().inbox.pending)
        assertFalse(api.snapshot().contains("PENDING"))
        val fresh=Memory()
        val next=fresh.receive()
        val other=LedgerApi(fresh)
        val body=Json.encodeToString(cmd.copy(rows=listOf(cmd.rows.first().copy(account=fresh.bank.id,category=next.categories.first().id)),subject=next.inbox.items.single().id))
        assertEquals("committed",other.submit(body))
        assertEquals("replayed",other.submit(body))
        assertEquals(1,fresh.read().posted.size)
    }
}
