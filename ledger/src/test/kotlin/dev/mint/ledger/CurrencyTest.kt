package dev.mint.ledger
import org.junit.Assert.*
import org.junit.Test
class CurrencyTest{
    val cash=Account("Cash",Kind.CASH,500000,19000)
    val bank=Account("Dollar",Kind.BANK,0,19000)
    val b=Book.initial().save(cash).save(bank).denominate(bank.id,"USD").copy(fx=Currencies(units=mapOf(bank.id to "USD")).add(Quote("USD",19000,"120"),2))
    val buy=Foreign(cash.id,"USD","10",19001,Type.EXPENSE,b.categories.first().id)
    @Test fun freeze(){
        val paid=b.post(b.foreign(buy))
        val changed=paid.copy(fx=b.fx.add(Quote("USD",19002,"130"),2).copy(reporting="USD"))
        assertEquals(120000L,changed.posted.totals().spending)
        assertEquals(1000L,changed.fx.convert(120000,19001))
        assertNull(b.fx.convert(100,19001,"JPY"))
        assertThrows(IllegalStateException::class.java){b.foreign(buy.copy(code="EUR"))}
        assertThrows(ArithmeticException::class.java){b.foreign(buy.copy(code="JPY",amount="1.1",rate="1"))}
        assertEquals(123L,b.foreign(buy.copy(code="KWD",amount="1.225",rate="1.001")).amount)
        assertEquals(changed,Vault.decode(Vault.encode(changed)))
    }
    @Test fun historicalStatement(){
        val paid=b.post(b.foreign(buy.copy(rate="123")))
        val usd=paid.analyze(ScopeReport("2022-01",tab="Statement",account=cash.id,code="USD"))
        assertEquals("USD -10.00",usd.total)
        assertEquals("৳1,230",paid.analyze(ScopeReport("2022-01")).total)
    }
    @Test fun sameCurrencyTransferPreservesUnits(){
        val other=Account("Second",Kind.BANK,0,19000)
        val book=b.save(other).denominate(other.id,"KWD")
        val source=Account("First",Kind.BANK,0,19000)
        val accounts=book.save(source).denominate(source.id,"KWD")
        val value=Foreign(source.id,"KWD","1.225",19001,Type.TRANSFER,destination=other.id,rate="1.001")
        assertEquals("1.225",accounts.foreign(value).exchange!!.received)
    }
    @Test fun transfer(){
        val e=b.foreign(Foreign(cash.id,"BDT","1200",19001,Type.TRANSFER,destination=bank.id,fee="5"))
        val done=b.post(e)
        assertEquals("10.00",done.nativeBalance(bank.id).toPlainString())
        assertEquals(379500L,done.balances()[cash.id])
        assertEquals(500L,done.posted.totals().spending)
        assertEquals(130000L,done.copy(fx=b.fx.add(Quote("USD",19002,"130"),2)).valuation(bank.id))
        assertThrows(IllegalArgumentException::class.java){done.post(e.next().copy(amount=1))}
    }
}
