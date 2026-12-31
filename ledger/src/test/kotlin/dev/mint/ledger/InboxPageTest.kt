package dev.mint.ledger

import org.junit.Assert.*
import org.junit.Test

class InboxPageTest {
    val f=SignalsTest()
    val b=f.b
    @Test fun backlogDelayedAndOverlapping(){
        assertNull(f.base.scope(until=f.at))
        val headers=(1L..301L).map{Header(it,if(it%10==0L || it==301L)"bkash" else "unselected",f.at-it)}
        val reads=mutableListOf<Long>()
        fun read(key:Long):String{
            reads+=key
            return f.sample.replace("AX129","ZZZ$key")
        }
        var book=b
        for(index in 0..2){
            val scope=book.scope(until=f.at)!!
            val page=book.readPage(scope,headers.filter{it.id>scope.after}.take(151),::read)
            assertEquals(index<2,page.more)
            book=Vault.decode(Vault.encode(page.book))
        }
        assertEquals(301L,book.scope(until=f.at)!!.after)
        assertEquals(31,book.inbox.pending)
        assertEquals(31,reads.size)
        assertTrue(book.posted.isEmpty())
        val older=book.scope(f.at-500,f.at)!!
        val preview=book.readPage(older,headers.take(151),::read)
        assertEquals(book,preview.book)
        assertThrows(IllegalArgumentException::class.java){b.scope(0,f.at)}
    }
    @Test fun revokedPermissionAndManual(){
        val scope=b.scope(until=f.at)!!
        val rows=listOf(Header(1,"bkash",f.at),Header(2,"bkash",f.at))
        assertThrows(SecurityException::class.java){
            b.readPage(scope,rows){if(it==2L)throw SecurityException() else f.sample}
        }
        assertTrue(b.inbox.cursors.isEmpty())
        val manual=b.post(Entry(f.wallet.id,Type.EXPENSE,100,f.b.accounts.first().day,600,f.food))
        assertEquals(1,manual.posted.size)
        val preview=b.readPage(scope,rows){"Paid Tk 25 to Shop."}
        assertEquals(2,preview.book.inbox.pending)
    }
}
