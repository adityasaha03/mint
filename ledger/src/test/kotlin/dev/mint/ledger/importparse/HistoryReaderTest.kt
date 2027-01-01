package dev.mint.ledger.importparse

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigDecimal
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class HistoryReaderTest {

    private fun buildXlsx(sheets: Map<String, List<List<String>>>, injectFormula: Boolean = false, injectVba: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            fun put(name: String, content: String) {
                z.putNextEntry(ZipEntry(name))
                z.write(content.toByteArray(StandardCharsets.UTF_8))
                z.closeEntry()
            }
            val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
            val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
            val sheetXmlEntries = sheets.keys.mapIndexed { idx, name ->
                """<sheet name="$name" sheetId="${idx + 1}" r:id="rId${idx + 1}"/>"""
            }.joinToString("")
            val relEntries = sheets.keys.mapIndexed { idx, _ ->
                """<Relationship Id="rId${idx + 1}" Type="$rel/worksheet" Target="worksheets/sheet${idx + 1}.xml"/>"""
            }.joinToString("")
            put("xl/workbook.xml", """<workbook xmlns="$main" xmlns:r="$rel"><sheets>$sheetXmlEntries</sheets></workbook>""")
            put("xl/_rels/workbook.xml.rels", """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$relEntries</Relationships>""")
            if (injectVba) put("xl/vbaProject.bin", "synthetic-macro")
            sheets.values.forEachIndexed { idx, rows ->
                val body = buildString {
                    append("""<worksheet xmlns="$main"><sheetData>""")
                    rows.forEachIndexed { rIdx, row ->
                        append("""<row r="${rIdx + 1}">""")
                        row.forEachIndexed { cIdx, cell ->
                            val col = ('A' + cIdx).toString() + (rIdx + 1)
                            if (injectFormula && rIdx == 1 && cIdx == 4) {
                                append("""<c r="$col"><f>SUM(1,2)</f><v>3</v></c>""")
                            } else {
                                append("""<c r="$col" t="inlineStr"><is><t>$cell</t></is></c>""")
                            }
                        }
                        append("</row>")
                    }
                    append("</sheetData></worksheet>")
                }
                put("xl/worksheets/sheet${idx + 1}.xml", body)
            }
        }
        return out.toByteArray()
    }

    @Test
    fun parsesExistingRepositoryExampleCsvAndReconcilesExpectedBalances() {
        val sampleFile = listOf(File("../docs/phase7/example.csv"), File("docs/phase7/example.csv"))
            .first { it.isFile }
        val result = HistoryReader.read(HistoryInput(sampleFile.readBytes(), source = HistorySource.GENERIC))
        assertEquals(HistoryStatus.PARSED, result.status)
        assertTrue("Unexpected issues: ${result.issues}", result.issues.isEmpty())
        assertEquals(4, result.rows.size)

        // Independent check of docs/phase7/example.csv expected sample balances:
        // Sample cash: 5000 - 1000 (transfer) - 10 (fee) - 30 (food) = 3960; Sample bank: 1000; Spending: 40
        val balances = LinkedHashMap<String, BigDecimal>()
        var spending = BigDecimal.ZERO
        for (r in result.rows) {
            val amt = requireNotNull(r.amount)
            when (r.rowType) {
                StagedRowType.OPENING -> balances[r.normalizedAccountLabel] = amt
                StagedRowType.EXPENSE -> {
                    balances[r.normalizedAccountLabel] = balances.getValue(r.normalizedAccountLabel).subtract(amt)
                    spending = spending.add(amt)
                }
                StagedRowType.INCOME -> balances[r.normalizedAccountLabel] = balances.getValue(r.normalizedAccountLabel).add(amt)
                StagedRowType.TRANSFER -> {
                    val fee = r.fee ?: BigDecimal.ZERO
                    balances[r.normalizedAccountLabel] = balances.getValue(r.normalizedAccountLabel).subtract(amt).subtract(fee)
                    val dest = requireNotNull(r.normalizedDestinationLabel)
                    balances[dest] = (balances[dest] ?: BigDecimal.ZERO).add(amt)
                    spending = spending.add(fee)
                }
                StagedRowType.UNRESOLVED -> fail("Unexpected unresolved row")
            }
        }
        assertEquals(0, BigDecimal("3960").compareTo(balances["Sample cash"]))
        assertEquals(0, BigDecimal("1000").compareTo(balances["Sample bank"]))
        assertEquals(0, BigDecimal("40").compareTo(spending))
    }

    @Test
    fun syntheticMoneyManagerAndShonchoyAdaptersWithBengaliAndMultilineQuotes() {
        val moneyManagerCsv = (
            "\uFEFFPeriod,Accounts,Category,Subcategory,Note,BDT,Income/Expense\r\n" +
                "03/04/2026,  bKash  ,Food,Restaurant,\"Chicken \"\"biryani\"\"\r\nবাংলা নোট\",\"৳১,২৫০.৫০\",Expense\r\n" +
                "04/04/2026,DBBL,Tuition,,Monthly tuition,8000,Income\r\n"
            ).toByteArray(StandardCharsets.UTF_8)

        val mm = HistoryReader.read(
            HistoryInput(moneyManagerCsv, source = HistorySource.MONEY_MANAGER, dateConvention = DateConvention.DMY)
        )
        assertEquals(HistoryStatus.PARSED, mm.status)
        assertTrue("Unexpected issues: ${mm.issues}", mm.issues.isEmpty())
        assertEquals(2, mm.rows.size)
        assertEquals(LocalDate.of(2026, 4, 3), mm.rows[0].date)
        assertEquals("bKash", mm.rows[0].normalizedAccountLabel)
        assertEquals("Food", mm.rows[0].normalizedCategoryLabel)
        assertEquals("Restaurant", mm.rows[0].normalizedChildCategoryLabel)
        assertEquals(BigDecimal("1250.50"), mm.rows[0].amount)
        assertEquals("BDT", mm.rows[0].currency)
        assertTrue(mm.rows[0].note.contains("Chicken \"biryani\""))
        assertTrue(mm.rows[0].note.contains("বাংলা নোট"))

        // Same ambiguous date under MDY resolves to March 4
        val mmMdy = HistoryReader.read(
            HistoryInput(moneyManagerCsv, source = HistorySource.MONEY_MANAGER, dateConvention = DateConvention.MDY)
        )
        assertEquals(LocalDate.of(2026, 3, 4), mmMdy.rows[0].date)

        // Shonchoy semicolon layout
        val shonchoyText = (
            "Date;Wallet;Type;Category;Amount;Transfer To;Fee;Remarks\n" +
                "2026-12-10;Cash;Expense;Food > Snacks;250;;;Tea & snacks\n" +
                "2026-12-11;DBBL;Transfer;;5000;bKash;10;Wallet funding\n"
            ).toByteArray(StandardCharsets.UTF_8)

        val sh = HistoryReader.read(HistoryInput(shonchoyText, source = HistorySource.SHONCHOY))
        assertEquals(HistoryStatus.PARSED, sh.status)
        assertEquals(';', sh.detectedDelimiter)
        assertTrue("Unexpected issues: ${sh.issues}", sh.issues.isEmpty())
        assertEquals("Food", sh.rows[0].normalizedCategoryLabel)
        assertEquals("Snacks", sh.rows[0].normalizedChildCategoryLabel)
        assertEquals(StagedRowType.TRANSFER, sh.rows[1].rowType)
        assertEquals("bKash", sh.rows[1].normalizedDestinationLabel)
        assertEquals(BigDecimal("10"), sh.rows[1].fee)
    }

    @Test
    fun mappingProfileRoundTripCustomMappingAndDuplicateHeaders() {
        val profile = MappingProfile(
            name = "Custom Bank Export",
            source = HistorySource.GENERIC,
            columnOverrides = mapOf("when" to CanonicalField.DATE, "sum" to CanonicalField.AMOUNT),
            dateConvention = DateConvention.ISO
        )
        val restored = MappingProfile.parse(profile.serialize())
        assertEquals(profile, restored)

        val csv = "When\tType\tAccount\tCategory\tSum\n2026-12-20\tExpense\tCash\tFood\t450\n".toByteArray()
        val res = HistoryReader.read(HistoryInput(csv, mappingProfile = restored))
        assertEquals(HistoryStatus.PARSED, res.status)
        assertEquals('\t', res.detectedDelimiter)
        assertEquals(BigDecimal("450"), res.rows.single().amount)

        val dupHeaders = "Date,Type,Account,Amount,Amount\n2026-12-20,Expense,Cash,100,200\n".toByteArray()
        val dupRes = HistoryReader.read(HistoryInput(dupHeaders))
        assertEquals(HistoryStatus.FAILED, dupRes.status)
        assertTrue(dupRes.issues.any { it.code == "DUPLICATE_HEADER" })
    }

    @Test
    fun multiSheetXlsxSelectionFormulaMacroAndEncodingGuards() {
        val multiSheet = buildXlsx(
            mapOf(
                "Summary" to listOf(listOf("Info"), listOf("Ignore")),
                "Ledger" to listOf(
                    listOf("Date", "Type", "Account", "Category", "Amount"),
                    listOf("2026-12-31", "Expense", "Cash", "Food", "450")
                )
            )
        )
        val ambiguous = HistoryReader.read(HistoryInput(multiSheet))
        assertEquals(HistoryStatus.SHEET_SELECTION_REQUIRED, ambiguous.status)
        assertEquals(listOf("Summary", "Ledger"), ambiguous.availableSheets)

        val chosen = HistoryReader.read(HistoryInput(multiSheet, sheetName = "Ledger"))
        assertEquals(HistoryStatus.PARSED, chosen.status)
        assertEquals("Ledger", chosen.selectedSheet)
        assertEquals(BigDecimal("450"), chosen.rows.single().amount)

        // Reject formulas and macros
        val formulaXlsx = buildXlsx(
            mapOf("Sheet1" to listOf(listOf("Date", "Type", "Account", "Category", "Amount"), listOf("2026-12-31", "Expense", "Cash", "Food", "3"))),
            injectFormula = true
        )
        assertEquals(HistoryStatus.FAILED, HistoryReader.read(HistoryInput(formulaXlsx)).status)

        val macroXlsx = buildXlsx(
            mapOf("Sheet1" to listOf(listOf("Date", "Type", "Account", "Category", "Amount"), listOf("2026-12-31", "Expense", "Cash", "Food", "3"))),
            injectVba = true
        )
        assertEquals(HistoryStatus.FAILED, HistoryReader.read(HistoryInput(macroXlsx)).status)

        // Strict encoding rejection for invalid UTF-8 bytes
        val badUtf8 = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x80.toByte())
        val encFail = HistoryReader.read(HistoryInput(badUtf8, encoding = SupportedEncoding.UTF_8))
        assertEquals(HistoryStatus.FAILED, encFail.status)
    }

    @Test
    fun intraFileDuplicatesReferenceConflictsAndRowLimits() {
        val csv = (
            "Date,Type,Account,Category,Amount,Reference,Note\n" +
                "2026-12-31,Expense,Cash,Food,450,REF-1,Lunch\n" +
                "2026-12-31,Expense,Cash,Food,450,REF-1,Lunch\n" +
                "2026-12-31,Expense,Cash,Food,500,REF-1,Different amount same ref\n" +
                "2026-12-31,Expense,Cash,Food,100,,Morning coffee\n" +
                "2026-12-31,Expense,Cash,Food,100,,Evening coffee\n"
            ).toByteArray()
        val res = HistoryReader.read(HistoryInput(csv))
        assertEquals(HistoryStatus.PARSED, res.status)
        assertEquals(5, res.rows.size)
        assertTrue(res.duplicateHints.any { it.kind == DuplicateKind.EXACT_ROW && it.logicalRow == 3 })
        assertTrue(res.duplicateHints.any { it.kind == DuplicateKind.SAME_REFERENCE_CONFLICT && it.logicalRow == 4 })
        assertTrue(res.duplicateHints.any { it.kind == DuplicateKind.REPEATED_EXPENSE_HINT && it.logicalRow == 6 })
        assertTrue(res.issues.any { it.code == "REFERENCE_CONFLICT" && it.logicalRow == 4 })

        // Near-limit (1000 rows) passes; over-limit (1001 rows) fails safely
        val header = "Date,Type,Account,Category,Amount\n"
        val atLimit = (header + (1..1000).joinToString("\n") { "2026-12-01,Expense,Cash,Food,$it" }).toByteArray()
        assertEquals(HistoryStatus.PARSED, HistoryReader.read(HistoryInput(atLimit)).status)

        val overLimit = (header + (1..1001).joinToString("\n") { "2026-12-01,Expense,Cash,Food,$it" }).toByteArray()
        val overRes = HistoryReader.read(HistoryInput(overLimit))
        assertEquals(HistoryStatus.FAILED, overRes.status)
        assertTrue(overRes.issues.any { it.code == "ROW_LIMIT" })
    }
}
