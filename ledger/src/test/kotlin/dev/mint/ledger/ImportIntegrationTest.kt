package dev.mint.ledger

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Independent production Migration tests using real openpyxl workbooks and security/currency guards. */
class ImportIntegrationTest {

    // Real multi-sheet workbook generated with openpyxl:
    // Sheet 1 ("Summary"): Info / Ignore
    // Sheet 2 ("Ledger"): Opening Cash 5000, Opening Bank 1000, Expense Cash 450 Food, Transfer Cash->Bank 1000 fee 10
    private val openpyxlMultiSheetB64 =
        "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"

    @Test
    fun stagesRealMultiSheetOpenpyxlWorkbookWithExplicitSheetSelectionAndReimportStability() {
        val base = Book.initial()

        // 1. Omitting sheet on multi-sheet workbook requires explicit selection without mutating ledger
        val needSheet = base.stageImport(ImportRequest(data = openpyxlMultiSheetB64, source = "Generic", dates = "ISO"))
        assertEquals(listOf("Summary", "Ledger"), needSheet.review.sheets)
        assertEquals(0, needSheet.review.accepted)
        assertTrue(0 in needSheet.review.issues)
        assertThrows(IllegalArgumentException::class.java) { needSheet.confirm(0) }

        // 2. Selecting "Ledger" stages all 4 rows cleanly and reconciles independent balances:
        // Cash: 5000 - 450 - 1000 - 10 = 3540 (354000 minor); Bank: 1000 + 1000 = 2000 (200000 minor); Spending: 460 (46000 minor)
        val req = ImportRequest(data = openpyxlMultiSheetB64, source = "Generic", dates = "ISO", sheet = "Ledger")
        val staged = base.stageImport(req)
        assertTrue("Unexpected issues: ${staged.review.issues}", staged.review.issues.isEmpty())
        assertEquals("Ledger", staged.review.selectedSheet)
        assertEquals(4, staged.review.accepted)

        val committed = staged.confirm(staged.review.sequence)
        val cash = committed.accounts.single { it.name == "Cash" }
        val bank = committed.accounts.single { it.name == "Bank" }
        assertEquals(354_000L, committed.balances().getValue(cash.id))
        assertEquals(200_000L, committed.balances().getValue(bank.id))
        assertEquals(46_000L, committed.posted.totals().spending)

        // 3. Re-importing same sheet links all 4 rows without duplicating entries
        val repeat = committed.stageImport(req)
        assertTrue(repeat.review.issues.isEmpty())
        assertEquals(0, repeat.review.accepted)
        assertEquals(4, repeat.review.linked)
    }

    @Test
    fun blocksForeignFeeCurrencySupportsBengaliDigitsAndRejectsMacrosAndEscapingPaths() {
        val base = Book.initial()

        // Foreign fee currency ("USD 10") on BDT transfer must fail row validation (never silently treated as BDT 10)
        val mixedFeeCsv = """date,type,account,amount,kind,to,fee,currency,reference
2026-01-01,Opening,Cash,5000,CASH,,,,O-1
2026-01-01,Opening,Bank,1000,BANK,,,,O-2
2026-01-03,Transfer,Cash,1000,,Bank,USD 10,BDT,T-BAD"""
        val mixedReq = ImportRequest(Base64.getEncoder().encodeToString(mixedFeeCsv.toByteArray()), "Generic", "ISO")
        val mixedStage = base.stageImport(mixedReq)
        assertTrue("Row 4 with USD fee must be blocked", 4 in mixedStage.review.issues)
        assertTrue(mixedStage.review.issues.getValue(4).contains("USD"))
        assertThrows(IllegalArgumentException::class.java) { mixedStage.confirm(0) }

        // Bengali digits and BDT/৳ markers work cleanly
        val bengaliCsv = """date,type,account,amount,kind,category,to,fee,reference
2026-01-01,Opening,Cash,৫০০০,CASH,,,,O-1
2026-01-01,Opening,Bank,১০০০,BANK,,,,O-2
2026-01-02,Expense,Cash,৳৪৫০,,Food,,,E-1
2026-01-03,Transfer,Cash,BDT 1000,,,Bank,Tk 10,T-1"""
        val bnStage = base.stageImport(ImportRequest(Base64.getEncoder().encodeToString(bengaliCsv.toByteArray()), "Generic", "ISO"))
        assertTrue("Unexpected issues: ${bnStage.review.issues}", bnStage.review.issues.isEmpty())
        val bnCommitted = bnStage.confirm(0)
        assertEquals(354_000L, bnCommitted.balances().getValue(bnCommitted.accounts.single { it.name == "Cash" }.id))

        // Macro workbook rejected
        val macroBytes = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z ->
                z.putNextEntry(ZipEntry("xl/vbaProject.bin"))
                z.write("macro".toByteArray())
                z.closeEntry()
            }
        }.toByteArray()
        assertThrows(IllegalArgumentException::class.java) { ImportFile.read(macroBytes) }

        // Escaping relationship path rejected
        val escapingBytes = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z ->
                z.putNextEntry(ZipEntry("xl/workbook.xml"))
                z.write("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="S1" sheetId="1" r:id="rId1"/></sheets></workbook>""".toByteArray())
                z.closeEntry()
                z.putNextEntry(ZipEntry("xl/_rels/workbook.xml.rels"))
                z.write("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="../../outside.xml"/></Relationships>""".toByteArray())
                z.closeEntry()
            }
        }.toByteArray()
        assertThrows(IllegalArgumentException::class.java) { ImportFile.read(escapingBytes) }
    }
}
