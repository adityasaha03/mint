package dev.mint.probe

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class RulesTest {
    private val d = LocalDate.parse("2026-12-31")
    @Test fun summaries() {
        assertEquals(4450000, listOf(200000,450000,3000000,1600000,-800000).sum())
        assertEquals(80000, listOf("450","250","100").sumOf(::minorUnits).toInt())
        val out = listOf("8600","5375","3225","2580","1720").sumOf(::minorUnits)
        assertEquals(1350000L,minorUnits("35000")-out)
        assertEquals(-14L, (out-2500000)*100/2500000)
    }
    @Test fun transferAndReversal() {
        val e = transfer("id", d, "bank","wallet",500000,1000)
        assertEquals(listOf(-501000L,500000L),e.legs.map { it.delta })
        assertEquals(1000L,e.expense)
        val undo=e.reversal("undo", d.plusDays(1))
        assertEquals(0L,(e.legs+undo.legs).sumOf { it.delta })
        assertEquals(0L,e.expense+undo.expense)
        assertThrows(ArithmeticException::class.java){transfer("id",d,"A","B",Long.MAX_VALUE,1)}
        assertThrows(IllegalArgumentException::class.java){transfer("id",d,"A","A",100,0)}
    }
    @Test fun cardsRefundSplitAndOpening() {
        val purchase=Event("purchase",d,listOf(Effect("visa",-500000)),expense=500000)
        val repayment=transfer("pay",d,"bank","visa",500000,0)
        val refund=Event("refund",d.plusDays(1),listOf(Effect("visa",120000)),expense=-120000)
        val opening=Event("open",d,listOf(Effect("bank",900000)),adjustment=900000)
        val composite=listOf(purchase,repayment,refund,opening)
        assertEquals(380000L,composite.sumOf{it.expense})
        assertEquals(520000L,composite.flatMap{it.legs}.sumOf{it.delta})
        val shared=Event("split",d,listOf(Effect("cash",-200000),Effect("friend",150000)),expense=50000)
        assertEquals(50000L,shared.expense)
        assertThrows(IllegalArgumentException::class.java){shared.copy(expense=200000)}
    }
    @Test fun datesAndPrecision() {
        assertEquals(28,occurrence(d,2).dayOfMonth)
        assertEquals(31,occurrence(d,3).dayOfMonth)
        assertEquals(29,occurrence(d,14).dayOfMonth)
        assertEquals(28,occurrence(LocalDate.parse("2024-02-29"),12).dayOfMonth)
        assertEquals(45050L,minorUnits("450.50"))
        assertThrows(ArithmeticException::class.java){minorUnits("1.999")}
        val backdated=Event("tuition", d.minusMonths(1),listOf(Effect("bank",800000)),income=800000)
        assertEquals(11,backdated.effective.monthValue)
    }
    @Test fun selectedAlerts() {
        val message="PAY BDT ৪৫০.৫০ REF LAB01"
        val p=AlertRule.parse(" MintLab ",message,true)
        assertEquals(Proposal(Decision.SUGGEST,"LAB01",45050L),p)
        assertEquals(Decision.IGNORE,AlertRule.parse("Other",message,true).decision)
        assertEquals(Decision.IGNORE,AlertRule.parse("MintLab",message,false).decision)
        listOf("OTP","PIN","code","offer","failed").forEach {
            assertEquals(Decision.IGNORE,AlertRule.parse("MintLab","$message $it",true).decision)
        }
        assertEquals(Decision.REVIEW,AlertRule.parse("MintLab","PAY BDT unknown",true).decision)
    }
    @Test fun independentRecovery(){
        val data="synthetic ledger".toByteArray()
        val key=Archive.newKey()
        val sealed=Archive.seal(data,key)
        assertArrayEquals(data,Archive.open(sealed,key))
        assertFalse(Archive.seal(data,key).contentEquals(sealed))
        assertThrows(java.security.GeneralSecurityException::class.java){Archive.open(sealed,Archive.newKey())}
        sealed[21]=(sealed[21].toInt() xor 1).toByte()
        assertThrows(java.security.GeneralSecurityException::class.java){Archive.open(sealed,key)}
        assertThrows(IllegalArgumentException::class.java){Archive.open(sealed.copyOf(20),key)}
    }
}
