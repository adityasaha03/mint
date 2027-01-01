package dev.mint.bridge

import dev.mint.ledger.*
import org.junit.Assert.*
import org.junit.Test
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class ApiTest {
    private val store=Memory()
    private val api=LedgerApi(store)
    private val start=store.read()
    private val row=Line(type=Type.EXPENSE,day=now().toLocalDate().toString(),time="12:20",
        account=store.cash.id,amount="100.25",category=start.categories.first().id,note="Lunch")
    private fun send(m:Mutation)=api.submit(Json.encodeToString(m))

    @Test fun cardAndStatementReceipts(){
        val key=start.accounts.single{it.kind==Kind.CARD}.id
        val terms=CardSettings("7500","",31,1439,15,"500","0",SpendWindow.PREVIOUS_MONTH)
        val config=Mutation(id(),0,action="card",account=key,settings=terms)
        assertEquals("committed",send(config))
        assertTrue(api.snapshot().contains("\"available\":\"-500\""))
        val whenClosed=store.read().cardView(key).reviews.first().statement.close.toLocalDate()
        val cmd=Mutation(id(),1,action="statement",day=whenClosed.toString(),account=key,
            actual="8000",minimum="500",confirmed=true)
        assertThrows(IllegalArgumentException::class.java){send(cmd.copy(confirmed=false))}
        assertThrows(Conflict::class.java){send(cmd.copy(sequence=0))}
        assertEquals("committed",send(cmd))
        assertEquals("replayed",send(cmd))
        assertEquals(1,store.read().statements.size)
        assertTrue(store.read().posted.isEmpty())
        assertTrue(api.snapshot().contains("\"saved\":true"))
    }

    @Test fun allocationAndRefund(){
        val split=row.copy(allocation=mapOf(start.categories[0].id to "50",start.categories[1].id to "50.25"))
        assertEquals("committed",send(Mutation(id(),0,rows=listOf(split))))
        val sale=store.read().posted.single()
        assertEquals(2,sale.split.size)
        val refund=row.copy(type=Type.REFUND,amount="25",purchase=sale.id)
        assertEquals("committed",send(Mutation(id(),1,rows=listOf(refund))))
        assertEquals(7525L,store.read().posted.totals().spending)
        assertThrows(IllegalArgumentException::class.java){send(Mutation(id(),2,rows=listOf(refund.copy(amount="76"))))}
        assertThrows(IllegalArgumentException::class.java){send(Mutation(id(),2,rows=listOf(split.copy(amount="101"))))}
        assertEquals(2,store.read().posted.size)
    }

    @Test fun atomicAndRetry(){
        val rows=List(5){row.copy(note="item $it")}
        val invalid=Mutation(id(),0,rows=rows.mapIndexed{i,r->if(i==2)r.copy(category=null) else r})
        assertThrows(IllegalArgumentException::class.java){send(invalid)}
        assertEquals(start,store.read())
        val valid=invalid.copy(rows=rows)
        assertEquals("committed",send(valid))
        assertEquals("replayed",LedgerApi(store).submit(Json.encodeToString(valid)))
        assertEquals("committed",api.receipt(valid.operation))
        assertEquals(5,store.read().posted.size)
        assertEquals(149875L,store.read().balances()[store.cash.id])
        assertThrows(Conflict::class.java){send(valid.copy(rows=listOf(row)))}
        assertThrows(Conflict::class.java){send(valid.copy(operation=id()))}
    }
    @Test fun editsAndConflict(){
        send(Mutation(id(),0,rows=listOf(row,row.copy(amount="250"))))
        val old=store.read()
        val edit=old.posted.map{row.copy(account=store.bank.id,version=it.version,id=it.id,amount=decimal(it.amount))}
        send(Mutation(id(),1,rows=edit))
        val after=store.read()
        assertEquals(200000L,after.balances()[store.cash.id])
        assertEquals(2964975L,after.balances()[store.bank.id])
        assertEquals(old.posted.totals(),after.posted.totals())
        assertThrows(Conflict::class.java){send(Mutation(id(),2,rows=edit))}
        assertEquals(after,store.read())
    }
    @Test fun lockAndProjection(){
        val secret="never-expose-this"
        val entry=Entry(store.cash.id,Type.EXPENSE,100,store.day,0,row.category,
            attachments=listOf(Attachment(id(),"Rice.jpg",10,"image/jpeg",secret)))
        store.commit(0,start.post(entry).copy(draft=Form(entry.copy(note="private draft"))))
        val json=api.snapshot()
        assertTrue("Rice.jpg" in json)
        assertFalse(secret in json || "private draft" in json || "desktopReceipts" in json)
        assertThrows(IllegalStateException::class.java){LedgerApi(store){false}.submit(Json.encodeToString(Mutation(id(),1,rows=listOf(row))))}
        assertEquals(1L,store.read().sequence)
    }
    @Test fun transferMemoAndReconciliation(){
        val transfer=row.copy(type=Type.TRANSFER,amount="5000",account=store.bank.id,destination=store.cash.id,category=null,fee="10")
        send(Mutation(id(),0,rows=listOf(transfer)))
        assertEquals(2499000L,store.read().balances()[store.bank.id])
        send(Mutation(id(),1,action="memo",day=row.day,memo="Travel"))
        val adjustment=Mutation(id(),2,"reconcile",account=store.cash.id,actual="7010",memo="Counted")
        assertThrows(IllegalArgumentException::class.java){send(adjustment)}
        send(adjustment.copy(confirmed=true))
        assertEquals(701000L,store.read().balances()[store.cash.id])
        assertEquals(Totals(0,1000),store.read().posted.totals())
    }
}
