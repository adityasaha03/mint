package dev.mint.ledger

import java.util.Base64
import java.util.zip.*
import org.junit.Test
import org.junit.Assert.*

class MigrationTest {
    val book=Book.initial()
    val csv="""Date,Type,Account,Amount,Kind,Category,Note,To,Fee,Id
2025-01-01,Opening,Cash,5000,CASH,,,,,1
2025-01-01,Opening,Bank,0,BANK,,,,,2
2025-01-02,Expense,Cash,30,,Food,"চা, snack",,,3
2025-01-03,Transfer,Cash,1000,,,,Bank,10,4"""
    fun file(s:String=csv)=ImportRequest(Base64.getEncoder().encodeToString(s.toByteArray()),"Money Manager")
    @Test fun atomicAndRepeat(){
        val staged=book.stageImport(file())
        assertEquals(staged.review.issues.toString(),4,staged.review.accepted)
        assertTrue(book.accounts.isEmpty())
        assertThrows(IllegalArgumentException::class.java){staged.confirm(2)}
        val after=Vault.decode(Vault.encode(staged.confirm(0)))
        assertEquals(listOf(396000L,100000L),after.accounts.map{after.balances()[it.id]})
        assertEquals("চা, snack",after.posted.first().note)
        assertEquals(4,after.stageImport(file()).review.linked)
        assertTrue(after.stageImport(file(csv.replace("30,,","31,,"))).review.issues.containsKey(4))
    }
    @Test fun duplicateAndSelection(){
        val req=file(csv+"\n"+csv.lines()[3].dropLast(1)+"5")
        val stage=book.stageImport(req)
        assertTrue(6 in stage.review.issues)
        assertThrows(IllegalArgumentException::class.java){stage.confirm(0)}
        assertEquals(3,book.stageImport(req.copy(distinct=setOf(6))).confirm(0).posted.size)
        assertEquals(2,book.stageImport(req.copy(skip=setOf(6))).confirm(0).posted.size)
    }
    @Test fun mappingAndUnsupported(){
        val req=file("When\tType\tAccount\tAmount\tKind\tAttachment\n02/03/2024\tOpening\tWallet\t5\tWALLET\tmissing.jpg").copy(source="Shonchoy",dates="DMY",mapping="When=date")
        assertTrue(book.stageImport(req).review.issues.getValue(2).contains("attachment"))
        assertThrows(Exception::class.java){book.stageImport(file("\"unterminated"))}
    }
    @Test fun worksheet(){
        fun workbook(cell:String):ByteArray{
            val bytes=java.io.ByteArrayOutputStream()
            ZipOutputStream(bytes).use{
                it.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
                it.write("<worksheet><sheetData><row><c r='A1' t='inlineStr'><is><t>Date</t></is></c><c r='C1'>$cell</c></row></sheetData></worksheet>".toByteArray())
            }
            return bytes.toByteArray()
        }
        assertEquals(listOf("Date","","25"),ImportFile.rows(workbook("<v>25</v>")).single())
        assertThrows(Exception::class.java){ImportFile.rows(workbook("<f>1+2</f>"))}
    }
}
