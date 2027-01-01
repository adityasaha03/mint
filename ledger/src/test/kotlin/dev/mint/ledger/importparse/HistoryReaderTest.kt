package dev.mint.ledger.importparse

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigDecimal
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class HistoryReaderTest {

    private fun buildXlsx(
        sheets: Map<String, List<List<String>>>,
        injectFormula: Boolean = false,
        injectVba: Boolean = false,
        targetPrefix: String = "worksheets/",
        externalTarget: Boolean = false
    ): ByteArray {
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
                val targetMode = if (externalTarget) """ TargetMode="External"""" else ""
                """<Relationship Id="rId${idx + 1}" Type="$rel/worksheet" Target="${targetPrefix}sheet${idx + 1}.xml"$targetMode/>"""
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

    @Test
    fun parsesIndependentlyGeneratedOpenpyxlWorkbookAndValidatesTargetPaths() {
        // Real openpyxl-generated single-sheet workbook with root-relative target (/xl/worksheets/sheet1.xml):
        // header: date, type, account, amount, category | row: 2026-01-01, Expense, Cash, 50, Food
        val openpyxlB64 =
            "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"
        val openpyxlBytes = Base64.getDecoder().decode(openpyxlB64)
        val openpyxlRes = HistoryReader.read(HistoryInput(openpyxlBytes))
        assertEquals(HistoryStatus.PARSED, openpyxlRes.status)
        assertTrue("Unexpected issues on openpyxl workbook: ${openpyxlRes.issues}", openpyxlRes.issues.isEmpty())
        assertEquals(1, openpyxlRes.rows.size)
        val row = openpyxlRes.rows.single()
        assertEquals(LocalDate.of(2026, 1, 1), row.date)
        assertEquals(StagedRowType.EXPENSE, row.rowType)
        assertEquals("Cash", row.normalizedAccountLabel)
        assertEquals("Food", row.normalizedCategoryLabel)
        assertEquals(0, BigDecimal("50").compareTo(row.amount))

        val singleSheet = mapOf(
            "Ledger" to listOf(
                listOf("Date", "Type", "Account", "Category", "Amount"),
                listOf("2026-12-31", "Expense", "Cash", "Food", "450")
            )
        )
        // Root-relative target (/xl/worksheets/sheet1.xml) and workbook-relative (./worksheets/sheet1.xml) both work
        val rootRel = HistoryReader.read(HistoryInput(buildXlsx(singleSheet, targetPrefix = "/xl/worksheets/")))
        assertEquals(HistoryStatus.PARSED, rootRel.status)
        assertEquals(BigDecimal("450"), rootRel.rows.single().amount)

        val dotRel = HistoryReader.read(HistoryInput(buildXlsx(singleSheet, targetPrefix = "./worksheets/")))
        assertEquals(HistoryStatus.PARSED, dotRel.status)
        assertEquals(BigDecimal("450"), dotRel.rows.single().amount)

        // Escaping archive root or external link targets are rejected
        val escaping = HistoryReader.read(HistoryInput(buildXlsx(singleSheet, targetPrefix = "../../outside/")))
        assertEquals(HistoryStatus.FAILED, escaping.status)
        assertTrue(escaping.issues.any { it.code == "UNSAFE_ZIP_PATH" })

        val external = HistoryReader.read(HistoryInput(buildXlsx(singleSheet, targetPrefix = "https://example.invalid/", externalTarget = true)))
        assertEquals(HistoryStatus.FAILED, external.status)
        assertTrue(external.issues.any { it.code == "EXTERNAL_LINK_FORBIDDEN" })
    }

    @Test
    fun feeCurrencyValidationPreservesUnitsAndBlocksMismatches() {
        val csv = (
            "Date,Type,Account,To,Amount,Currency,Fee\n" +
                "2026-12-01,Transfer,Bank,Cash,200,BDT,BDT 10\n" +
                "2026-12-02,Transfer,Bank,Cash,200,BDT,USD 10\n" +
                "2026-12-03,Transfer,Bank,Cash,200,BDT,10\n" +
                "2026-12-04,Transfer,Bank,Cash,200,BDT,USD nope\n" +
                "2026-12-05,Transfer,Bank,Cash,200,,USD 10\n"
            ).toByteArray(StandardCharsets.UTF_8)

        val res = HistoryReader.read(HistoryInput(csv))
        assertEquals(HistoryStatus.PARSED, res.status)
        assertEquals(5, res.rows.size)

        // Row 2: same currency -> clean
        assertEquals(BigDecimal("10"), res.rows[0].fee)
        assertEquals("BDT", res.rows[0].feeCurrency)
        assertTrue(res.issues.none { it.logicalRow == 2 })

        // Row 3: different currency -> unit preserved + blocking diagnostic, no silent conversion
        assertEquals(BigDecimal("10"), res.rows[1].fee)
        assertEquals("USD", res.rows[1].feeCurrency)
        assertEquals("BDT", res.rows[1].currency)
        assertTrue(res.issues.any { it.logicalRow == 3 && it.code == "CONFLICTING_FEE_CURRENCY" && it.severity == IssueSeverity.ERROR })

        // Row 4: bare fee inherits row currency cleanly
        assertEquals(BigDecimal("10"), res.rows[2].fee)
        assertEquals("BDT", res.rows[2].feeCurrency)
        assertTrue(res.issues.none { it.logicalRow == 4 })

        // Row 5: malformed fee rejected
        assertNull(res.rows[3].fee)
        assertTrue(res.issues.any { it.logicalRow == 5 && it.code == "INVALID_FEE" })

        // Row 6: fee has explicit currency while source currency is missing -> blocking diagnostic
        assertEquals(BigDecimal("10"), res.rows[4].fee)
        assertEquals("USD", res.rows[4].feeCurrency)
        assertNull(res.rows[4].currency)
        assertTrue(res.issues.any { it.logicalRow == 6 && it.code == "MISSING_SOURCE_CURRENCY_FOR_FEE" && it.severity == IssueSeverity.ERROR })
    }
}
