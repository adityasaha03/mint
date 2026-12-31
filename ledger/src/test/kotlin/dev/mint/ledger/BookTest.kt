package dev.mint.ledger

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class BookTest {
    val d=LocalDate.parse("2026-12-31").toEpochDay()
    val bank=Account("Bank",Kind.BANK,3000000,d-60)
    val wallet=Account("Wallet",Kind.WALLET,450000,d-60)
    val card=Account("Visa",Kind.CARD,-800000,d-60)
    val b=Book.initial().save(bank).save(wallet).save(card)
    val food=b.categories.first()
    val cost=Entry(bank.id,Type.EXPENSE,45000,d,60,food.id)
    val move=Entry(bank.id,Type.TRANSFER,500000,d,60,destination=wallet.id,fee=1000)
    fun reject(job:()->Unit){assertThrows(RuntimeException::class.java){job()}}
    @Test fun accounts(){
        val data=b.save(Account("City",Kind.BANK,1600000,d)).save(Account("Cash",Kind.CASH,200000,d))
        assertEquals(4450000L,data.worth())
        val archived=data.save(bank.copy(archived=true))
        assertEquals(data.worth(),archived.worth())
        reject{archived.post(cost)}
        assertEquals(data,archived.save(bank))
        reject{b.post(cost.copy(day=d-61))}
        reject{b.post(cost).save(bank.copy(day=d+1))}
    }
    @Test fun transfer(){
        val book=b.post(move)
        assertEquals(2499000L,book.balances()[bank.id])
        assertEquals(950000L,book.balances()[wallet.id])
        assertEquals(Totals(0,1000),book.posted.totals())
        assertEquals(book,book.post(move))
        reject{book.post(move.copy(amount=1))}
        val other=b.post(move.copy(deducted=true))
        assertEquals(2500000L,other.balances()[bank.id])
        assertEquals(949000L,other.balances()[wallet.id])
        reject{b.post(move.copy(destination=bank.id))}
        reject{b.post(move.copy(amount=Long.MAX_VALUE))}
    }
    @Test fun cardsAndRefund(){
        val charge=cost.copy(account=card.id)
        val refund=Entry(card.id,Type.REFUND,10000,d,80,food.id,purchase=charge.id)
        val paid=b.post(charge).post(move.copy(destination=card.id,amount=45000,fee=0)).post(refund)
        assertEquals(Totals(0,35000),paid.posted.totals())
        assertEquals(-790000L,paid.balances()[card.id])
        reject{paid.post(refund.duplicate().copy(amount=36000))}
        reject{paid.post(charge.next().copy(status=Status.TRASH))}
    }
    @Test fun correction(){
        val income=Entry(wallet.id,Type.INCOME,3500000,d-1,10,b.categories.first{it.name=="Tuition"}.id,note=" ")
        val old=b.post(income)
        val edit=income.next().copy(day=d-31,account=bank.id)
        val book=old.post(edit)
        assertEquals(11,book.posted.single().date.monthValue)
        assertEquals("",book.posted.single().note)
        assertEquals("Tuition",book.title(book.posted.single()))
        assertEquals(450000L,book.balances()[wallet.id])
        reject{book.post(income.next())}
        val trash=edit.next().copy(status=Status.TRASH)
        assertEquals(b.balances(),book.post(trash).balances())
        val restored=book.post(trash).post(trash.next().copy(status=Status.POSTED))
        assertEquals(book.balances(),restored.balances())
        assertEquals(4,restored.history.size)
        assertNotEquals(edit.id,edit.duplicate().id)
    }
    @Test fun splitAndMerge(){
        val second=b.categories[1]
        val split=cost.form().copy(second=second.id,secondAmount="100").entry()
        assertEquals(35000L,split.split[food.id])
        reject{b.post(split.copy(amount=1))}
        val merged=b.post(split).merge(food.id,second.id)
        assertEquals(second.name,merged.title(merged.posted.single()))
        assertEquals(45000L,merged.posted.totals().spending)
        reject{b.save(food.copy(parent=food.id))}
        reject{b.save(food.copy(parent=second.id)).save(second.copy(parent=food.id))}
    }
    @Test fun adjustmentAndPlans(){
        val plan=b.post(cost.copy(status=Status.PLANNED))
        assertEquals(b.balances(),plan.balances())
        reject{b.reconcile(bank.id,d,100,"Test",false)}
        val fixed=b.reconcile(bank.id,d,100,"Test",true)
        assertEquals(100L,fixed.balances()[bank.id])
        assertEquals(Totals(0,0),fixed.posted.totals())
        reject{fixed.post(cost)}
        assertEquals(-44900L,fixed.post(cost,true).balances()[bank.id])
    }
    @Test fun calculator(){
        assertEquals(80000L,calculate("450+250+100"))
        assertEquals(45050L,calculate("400+101×2÷4"))
        listOf("1/0","2..2","1.999","4+","10000000000000000000","1a2").forEach{reject{calculate(it)}}
        reject{b.post(cost.copy(amount=0))}
    }
    @Test fun restore(){
        val data=b.post(cost).post(move).save(wallet.copy(archived=true)).copy(draft=cost.duplicate().form())
        val password="synthetic password".toCharArray()
        val backup=Vault.export(data,password)
        assertEquals(data,Vault.inspect(backup,password))
        assertThrows(javax.crypto.AEADBadTagException::class.java){Vault.inspect(backup,"wrong password".toCharArray())}
        reject{Vault.inspect(backup.copyOf(20),password)}
        backup[47]=(backup[47].toInt() xor 1).toByte()
        assertThrows(javax.crypto.AEADBadTagException::class.java){Vault.inspect(backup,password)}
        reject{Vault.decode(Vault.encode(data.copy(accounts=emptyList())))}
    }
}
