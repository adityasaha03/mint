package dev.mint.ledger

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class MonthTest {
    @Test fun replayMonth(){
        val day=LocalDate.parse("2026-12-01").toEpochDay()
        val bank=Account("Bank",Kind.BANK,3000000,day-31)
        val wallet=Account("Wallet",Kind.WALLET,450000,day-31)
        var b=Book.initial().save(bank).save(wallet)
        val salary=b.categories.first{it.name=="Salary"}.id
        b=b.post(Entry(bank.id,Type.INCOME,3500000,day,720,salary))
        val totals=listOf(860000L,537500L,322500L,258000L,172000L)
        val last=listOf(45000L,25000L,10000L)
        totals.forEachIndexed{i,sum->
            val remaining=sum-last.getOrElse(i){0L}
            val regular=remaining/30
            repeat(30){j->
                val e=Entry(bank.id,Type.EXPENSE,regular+if(j==29)remaining%30 else 0,day+j,600+i,b.categories[i].id)
                b=b.post(e)
            }
        }
        last.forEachIndexed{i,n->b=b.post(Entry(wallet.id,Type.EXPENSE,n,day+30,500+i,b.categories[i].id))}
        b=b.post(Entry(bank.id,Type.TRANSFER,500000,day+20,500,destination=wallet.id))
        assertEquals(Totals(3500000,2150000),b.posted.totals())
        assertEquals(1350000L,b.posted.totals().surplus)
        assertEquals(80000L,b.posted.filter{it.day==day+30}.totals().spending)
        assertEquals(3930000L,b.balances()[bank.id])
        assertEquals(870000L,b.balances()[wallet.id])
        assertEquals(4800000L,b.worth())
        val key="fixture only!".toCharArray()
        val restored=Vault.inspect(Vault.export(b,key),key)
        assertEquals(b,restored)
        assertEquals(155,restored.posted.size)
        assertEquals(b.balances(),restored.balances())
    }
    @Test fun draftAndRapidRetry(){
        val a=Account("Cash",Kind.CASH,90000,0)
        val b=Book.initial().save(a)
        val form=Form(Entry(a.id,Type.EXPENSE,0,100,600,b.categories.first().id,note="  Lunch "),expression="100+50")
        val restored=Vault.draft(Vault.draftBytes(form))
        assertEquals(form,restored)
        val e=restored.entry()
        val saved=b.post(e)
        assertEquals(saved,saved.post(e))
        assertEquals(75000L,saved.worth())
        assertEquals("Lunch",saved.posted.single().note)
    }
}
