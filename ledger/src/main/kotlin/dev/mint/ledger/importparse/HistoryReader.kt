package dev.mint.ledger.importparse

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

/**
 * Pure, safe, source-neutral transaction history reader supporting CSV/TSV/semicolon text
 * and value-only XLSX workbooks with Money Manager, Shonchoy, and generic header adapters.
 * Performs no Book mutations, no account-ID resolution, and no formula/macro execution.
 */
object HistoryReader {

    private val genericAliases: Map<CanonicalField, Set<String>> = mapOf(
        CanonicalField.DATE to setOf("date", "transaction date", "day", "txn date"),
        CanonicalField.TIME to setOf("time", "transaction time"),
        CanonicalField.TYPE to setOf("type", "income/expense", "transaction type", "entry type"),
        CanonicalField.ACCOUNT to setOf("account", "accounts", "wallet", "from account", "source account"),
        CanonicalField.AMOUNT to setOf("amount", "bdt", "amount (bdt)", "value"),
        CanonicalField.CATEGORY to setOf("category", "categories"),
        CanonicalField.CHILD_CATEGORY to setOf("child", "subcategory", "sub-category", "sub category"),
        CanonicalField.DESTINATION_ACCOUNT to setOf("to", "to account", "destination", "destination account", "transfer to"),
        CanonicalField.FEE to setOf("fee", "charge", "service charge"),
        CanonicalField.CURRENCY to setOf("currency", "currency code", "ccy"),
        CanonicalField.MERCHANT to setOf("merchant", "payee"),
        CanonicalField.TAGS to setOf("tags", "tag"),
        CanonicalField.REFERENCE to setOf("reference", "trxid", "transaction id", "ref", "id"),
        CanonicalField.NOTE to setOf("note", "notes", "memo", "description", "remarks"),
        CanonicalField.ACCOUNT_KIND to setOf("kind", "account type")
    )

    private val moneyManagerExtraAliases: Map<CanonicalField, Set<String>> = mapOf(
        CanonicalField.DATE to setOf("period", "date"),
        CanonicalField.ACCOUNT to setOf("account", "accounts"),
        CanonicalField.TYPE to setOf("income/expense", "type"),
        CanonicalField.CHILD_CATEGORY to setOf("subcategory", "sub-category"),
        CanonicalField.CURRENCY to setOf("currency", "inr", "bdt"),
        CanonicalField.NOTE to setOf("note", "description")
    )

    private val shonchoyExtraAliases: Map<CanonicalField, Set<String>> = mapOf(
        CanonicalField.ACCOUNT to setOf("wallet", "account", "source"),
        CanonicalField.DESTINATION_ACCOUNT to setOf("transfer to", "to wallet", "to"),
        CanonicalField.CHILD_CATEGORY to setOf("sub category", "subcategory"),
        CanonicalField.NOTE to setOf("remarks", "note", "memo")
    )

    private val validNumberRegex = Regex("""^[+-]?(?:\d+|\d{1,3}(?:,\d{3})+|\d{1,2}(?:,\d{2})+,\d{3})(?:\.\d{1,6})?$""")

    fun read(input: HistoryInput): HistoryResult {
        val limits = input.limits
        if (input.bytes.isEmpty() || input.bytes.size > limits.maxBytes) {
            return failed(
                input.source,
                RowIssue(0, "file", "FILE_SIZE_LIMIT", "File size must be between 1 and ${limits.maxBytes} bytes")
            )
        }

        val isZip = input.bytes.size >= 2 && input.bytes[0] == 0x50.toByte() && input.bytes[1] == 0x4B.toByte()
        val effectiveSource = input.mappingProfile?.source ?: input.source
        val dateOrder = input.dateConvention ?: input.mappingProfile?.dateConvention ?: DateConvention.ISO

        return try {
            if (isZip) {
                val wb = readWorkbook(input.bytes, input.sheetName, limits)
                if (wb.selectionRequired) {
                    return HistoryResult(
                        status = HistoryStatus.SHEET_SELECTION_REQUIRED,
                        source = effectiveSource,
                        availableSheets = wb.availableSheets,
                        issues = listOf(
                            RowIssue(
                                0,
                                "sheet",
                                "AMBIGUOUS_WORKBOOK_SHEETS",
                                "Workbook contains multiple sheets (${wb.availableSheets.joinToString()}); select one explicitly."
                            )
                        )
                    )
                }
                stageGrid(
                    grid = wb.rows,
                    source = effectiveSource,
                    sheetName = wb.selectedSheet,
                    availableSheets = wb.availableSheets,
                    delimiter = null,
                    dateOrder = dateOrder,
                    profile = input.mappingProfile
                )
            } else {
                val decoded = decodeStrict(input.bytes, input.encoding)
                val (delimiter, grid) = parseDelimited(decoded, limits)
                stageGrid(
                    grid = grid,
                    source = effectiveSource,
                    sheetName = "text",
                    availableSheets = listOf("text"),
                    delimiter = delimiter,
                    dateOrder = dateOrder,
                    profile = input.mappingProfile
                )
            }
        } catch (e: HistoryParseException) {
            failed(effectiveSource, RowIssue(e.row, e.field, e.code, e.message ?: "Parse failure"))
        } catch (e: Exception) {
            failed(effectiveSource, RowIssue(0, "file", "MALFORMED_INPUT", e.message ?: "Malformed input"))
        }
    }

    private class HistoryParseException(val row: Int, val field: String, val code: String, message: String) :
        RuntimeException(message)

    private fun failed(source: HistorySource, issue: RowIssue) = HistoryResult(
        status = HistoryStatus.FAILED,
        source = source,
        issues = listOf(issue)
    )

    private fun decodeStrict(bytes: ByteArray, encoding: SupportedEncoding): String {
        val (charset, offset) = when {
            bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
                if (encoding == SupportedEncoding.UTF_8) SupportedEncoding.UTF_8.charset to 3
                else throw HistoryParseException(0, "encoding", "ENCODING_BOM_MISMATCH", "UTF-8 BOM conflicts with selected encoding $encoding")
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
                if (encoding == SupportedEncoding.UTF_16LE) SupportedEncoding.UTF_16LE.charset to 2
                else throw HistoryParseException(0, "encoding", "ENCODING_BOM_MISMATCH", "UTF-16LE BOM requires explicit UTF_16LE selection")
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                if (encoding == SupportedEncoding.UTF_16BE) SupportedEncoding.UTF_16BE.charset to 2
                else throw HistoryParseException(0, "encoding", "ENCODING_BOM_MISMATCH", "UTF-16BE BOM requires explicit UTF_16BE selection")
            else -> encoding.charset to 0
        }
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
        } catch (_: CharacterCodingException) {
            throw HistoryParseException(0, "encoding", "INVALID_ENCODING", "Input bytes are not valid $encoding text")
        }
    }

    private fun detectDelimiter(text: String): Char {
        val candidates = listOf('\t', ';', ',')
        // Scan first logical record outside quotes
        val counts = candidates.associateWith { 0 }.toMutableMap()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i++]
            if (ch == '"') {
                if (inQuotes && i < text.length && text[i] == '"') i++
                else inQuotes = !inQuotes
            } else if (!inQuotes && (ch == '\n' || ch == '\r')) {
                if (counts.values.any { it > 0 }) break
            } else if (!inQuotes && ch in counts) {
                counts[ch] = counts.getValue(ch) + 1
            }
        }
        val best = candidates.maxBy { counts.getValue(it) }
        return if (counts.getValue(best) > 0) best else ','
    }

    private fun parseDelimited(text: String, limits: HistoryLimits): Pair<Char, List<List<String>>> {
        val sep = detectDelimiter(text)
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var closedQuote = false
        var i = 0

        while (i <= text.length) {
            val ch = if (i < text.length) text[i] else '\n'
            i++
            when {
                inQuotes && ch == '"' && i < text.length && text[i] == '"' -> {
                    if (cell.length >= limits.maxCellChars) throw HistoryParseException(rows.size + 1, "cell", "CELL_TOO_LONG", "Cell exceeds ${limits.maxCellChars} characters")
                    cell.append('"')
                    i++
                }
                inQuotes && ch == '"' -> {
                    inQuotes = false
                    closedQuote = true
                }
                inQuotes -> {
                    if (cell.length >= limits.maxCellChars) throw HistoryParseException(rows.size + 1, "cell", "CELL_TOO_LONG", "Cell exceeds ${limits.maxCellChars} characters")
                    cell.append(ch)
                }
                ch == sep || ch == '\n' || ch == '\r' -> {
                    if (ch == '\r' && i < text.length && text[i] == '\n') i++
                    row.add(cell.toString())
                    cell.clear()
                    closedQuote = false
                    if (row.size > limits.maxColumns) {
                        throw HistoryParseException(rows.size + 1, "columns", "COLUMN_LIMIT", "Row exceeds ${limits.maxColumns} columns")
                    }
                    if (ch != sep) {
                        if (row.any { it.isNotBlank() }) {
                            rows.add(row)
                            if (rows.size > limits.maxRows + 1) {
                                throw HistoryParseException(rows.size, "rows", "ROW_LIMIT", "File exceeds ${limits.maxRows} data rows")
                            }
                        }
                        row = ArrayList()
                    }
                }
                ch == '"' && cell.isEmpty() && !closedQuote -> inQuotes = true
                else -> {
                    if (ch == '"' || closedQuote) {
                        throw HistoryParseException(rows.size + 1, "quote", "INVALID_QUOTE", "Unexpected quote character in delimited record")
                    }
                    if (cell.length >= limits.maxCellChars) throw HistoryParseException(rows.size + 1, "cell", "CELL_TOO_LONG", "Cell exceeds ${limits.maxCellChars} characters")
                    cell.append(ch)
                }
            }
        }
        if (inQuotes) throw HistoryParseException(rows.size + 1, "quote", "UNCLOSED_QUOTE", "Unclosed quoted field")
        return sep to rows
    }

    private data class WorkbookRead(
        val selectionRequired: Boolean,
        val selectedSheet: String,
        val availableSheets: List<String>,
        val rows: List<List<String>>
    )

    private fun resolveZipTarget(basePart: String, rawTarget: String): String {
        val trimmed = rawTarget.trim()
        if (trimmed.isEmpty() || '\\' in trimmed || ':' in trimmed || '\u0000' in trimmed) {
            throw HistoryParseException(0, "workbook", "UNSAFE_ZIP_PATH", "Unsafe workbook relationship target: $rawTarget")
        }
        val stack = ArrayList<String>()
        if (!trimmed.startsWith("/")) {
            val baseDir = basePart.substringBeforeLast('/', "")
            if (baseDir.isNotEmpty()) {
                for (seg in baseDir.split('/')) {
                    if (seg.isNotEmpty()) stack.add(seg)
                }
            }
        }
        for (seg in trimmed.split('/')) {
            when (seg) {
                "", "." -> Unit
                ".." -> {
                    if (stack.isEmpty()) {
                        throw HistoryParseException(0, "workbook", "UNSAFE_ZIP_PATH", "Workbook relationship target escapes archive root: $rawTarget")
                    }
                    stack.removeAt(stack.lastIndex)
                }
                else -> stack.add(seg)
            }
        }
        if (stack.isEmpty()) {
            throw HistoryParseException(0, "workbook", "UNSAFE_ZIP_PATH", "Empty resolved workbook relationship target: $rawTarget")
        }
        return stack.joinToString("/")
    }

    private fun readWorkbook(bytes: ByteArray, requestedSheet: String?, limits: HistoryLimits): WorkbookRead {
        val parts = LinkedHashMap<String, ByteArray>()
        var remaining = limits.maxExpandedBytes
        ZipInputStream(bytes.inputStream()).use { zip ->
            var count = 0
            while (true) {
                val entry = zip.nextEntry ?: break
                count++
                if (count > limits.maxZipEntries) {
                    throw HistoryParseException(0, "workbook", "ZIP_ENTRY_LIMIT", "Workbook exceeds ${limits.maxZipEntries} entries")
                }
                val name = entry.name
                if (name.contains("..") || name.startsWith("/")) {
                    throw HistoryParseException(0, "workbook", "UNSAFE_ZIP_PATH", "Unsafe workbook entry path")
                }
                if (name.contains("vbaProject", ignoreCase = true) || name.endsWith(".bin", ignoreCase = true)) {
                    throw HistoryParseException(0, "workbook", "MACROS_FORBIDDEN", "Macro-enabled workbooks are not supported")
                }
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = zip.read(buf)
                    if (n < 0) break
                    remaining -= n
                    if (remaining < 0) {
                        throw HistoryParseException(0, "workbook", "EXPANDED_SIZE_LIMIT", "Workbook expanded size exceeds ${limits.maxExpandedBytes} bytes")
                    }
                    out.write(buf, 0, n)
                }
                if (parts.put(name, out.toByteArray()) != null) {
                    throw HistoryParseException(0, "workbook", "DUPLICATE_ZIP_ENTRY", "Duplicate workbook part: $name")
                }
            }
        }

        fun parseXml(partName: String, handler: DefaultHandler) {
            val raw = parts[partName]
                ?: throw HistoryParseException(0, "workbook", "MISSING_WORKBOOK_PART", "Missing required workbook part: $partName")
            val text = decodeStrict(raw, SupportedEncoding.UTF_8)
            if ('<' !in text || "<!" in text || '\u0000' in text) {
                throw HistoryParseException(0, "workbook", "UNSAFE_XML", "Unsupported or unsafe XML markup in $partName")
            }
            val factory = SAXParserFactory.newInstance().apply {
                isNamespaceAware = true
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            factory.newSAXParser().parse(InputSource(text.reader()), handler)
        }

        // Map relationship IDs -> worksheet paths (reject external links)
        val relTargets = LinkedHashMap<String, String>()
        if ("xl/_rels/workbook.xml.rels" in parts) {
            parseXml("xl/_rels/workbook.xml.rels", object : DefaultHandler() {
                override fun startElement(uri: String, localName: String, qName: String, a: Attributes) {
                    if (localName == "Relationship") {
                        val mode = a.getValue("TargetMode")
                        if (mode != null && mode.equals("External", ignoreCase = true)) {
                            throw HistoryParseException(0, "workbook", "EXTERNAL_LINK_FORBIDDEN", "External workbook links are not supported")
                        }
                        val id = a.getValue("Id") ?: return
                        val target = a.getValue("Target") ?: return
                        relTargets[id] = resolveZipTarget("xl/workbook.xml", target)
                    }
                }
            })
        }

        // Enumerate sheets
        val sheets = LinkedHashMap<String, String>()
        parseXml("xl/workbook.xml", object : DefaultHandler() {
            override fun startElement(uri: String, localName: String, qName: String, a: Attributes) {
                if (localName == "sheet") {
                    val name = a.getValue("name") ?: return
                    val rId = a.getValue("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id")
                        ?: a.getValue("r:id")
                        ?: return
                    val path = relTargets[rId] ?: "xl/worksheets/sheet${sheets.size + 1}.xml"
                    sheets[name] = path
                    if (sheets.size > limits.maxSheets) {
                        throw HistoryParseException(0, "workbook", "SHEET_LIMIT", "Workbook exceeds ${limits.maxSheets} sheets")
                    }
                }
            }
        })

        if (sheets.isEmpty()) {
            throw HistoryParseException(0, "workbook", "NO_SHEETS", "Workbook contains no worksheets")
        }
        val names = sheets.keys.toList()
        if (names.size > 1 && requestedSheet.isNullOrBlank()) {
            return WorkbookRead(true, "", names, emptyList())
        }
        val chosenName = if (requestedSheet.isNullOrBlank()) names.first() else {
            names.firstOrNull { it.equals(requestedSheet, ignoreCase = true) }
                ?: throw HistoryParseException(0, "sheet", "SHEET_NOT_FOUND", "Sheet '$requestedSheet' not found. Available: ${names.joinToString()}")
        }
        val sheetPath = sheets.getValue(chosenName)

        val sharedStrings = ArrayList<String>()
        if ("xl/sharedStrings.xml" in parts) {
            parseXml("xl/sharedStrings.xml", object : DefaultHandler() {
                private val sb = StringBuilder()
                private var inT = false
                override fun startElement(uri: String, localName: String, qName: String, a: Attributes) {
                    if (localName == "si") sb.clear()
                    if (localName == "t") inT = true
                }
                override fun characters(ch: CharArray, start: Int, length: Int) {
                    if (inT) {
                        if (sb.length + length > limits.maxCellChars) throw HistoryParseException(0, "sharedStrings", "CELL_TOO_LONG", "Shared string exceeds cell limit")
                        sb.append(ch, start, length)
                    }
                }
                override fun endElement(uri: String, localName: String, qName: String) {
                    if (localName == "t") inT = false
                    if (localName == "si") sharedStrings.add(sb.toString())
                }
            })
        }

        val rows = ArrayList<List<String>>()
        parseXml(sheetPath, object : DefaultHandler() {
            private var currentRow = ArrayList<String>()
            private var cellType = "n"
            private val value = StringBuilder()
            private var collecting = false
            override fun startElement(uri: String, localName: String, qName: String, a: Attributes) {
                when (localName) {
                    "f" -> throw HistoryParseException(rows.size + 1, "formula", "FORMULA_FORBIDDEN", "Formulas are not supported; export values only")
                    "row" -> currentRow = ArrayList()
                    "c" -> {
                        val ref = a.getValue("r").orEmpty()
                        val colLetters = ref.takeWhile { it in 'A'..'Z' }
                        if (colLetters.isNotEmpty()) {
                            val colIndex = colLetters.fold(0) { acc, c -> acc * 26 + (c - 'A' + 1) }
                            if (colIndex !in 1..limits.maxColumns) {
                                throw HistoryParseException(rows.size + 1, "columns", "COLUMN_LIMIT", "Column index exceeds ${limits.maxColumns}")
                            }
                            while (currentRow.size < colIndex - 1) currentRow.add("")
                        }
                        cellType = a.getValue("t") ?: "n"
                        if (cellType !in setOf("n", "s", "inlineStr", "str", "d", "b")) {
                            throw HistoryParseException(rows.size + 1, "cell", "UNSUPPORTED_CELL_TYPE", "Unsupported cell type: $cellType")
                        }
                        value.clear()
                    }
                    "t", "v" -> collecting = true
                }
            }
            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (collecting) {
                    if (value.length + length > limits.maxCellChars) throw HistoryParseException(rows.size + 1, "cell", "CELL_TOO_LONG", "Cell exceeds ${limits.maxCellChars} characters")
                    value.append(ch, start, length)
                }
            }
            override fun endElement(uri: String, localName: String, qName: String) {
                when (localName) {
                    "t", "v" -> collecting = false
                    "c" -> {
                        val raw = value.toString()
                        val resolved = if (cellType == "s") {
                            val idx = raw.toIntOrNull()
                                ?: throw HistoryParseException(rows.size + 1, "sharedStrings", "INVALID_SST_INDEX", "Invalid shared string index")
                            sharedStrings.getOrElse(idx) {
                                throw HistoryParseException(rows.size + 1, "sharedStrings", "INVALID_SST_INDEX", "Missing shared string #$idx")
                            }
                        } else raw
                        currentRow.add(resolved)
                    }
                    "row" -> if (currentRow.any { it.isNotBlank() }) {
                        if (rows.size >= limits.maxRows + 1) {
                            throw HistoryParseException(rows.size + 1, "rows", "ROW_LIMIT", "Worksheet exceeds ${limits.maxRows} data rows")
                        }
                        rows.add(currentRow)
                    }
                }
            }
        })

        val headerWidth = rows.firstOrNull()?.size ?: 0
        val padded = rows.map { r ->
            if (r.size < headerWidth) r + List(headerWidth - r.size) { "" } else r
        }
        return WorkbookRead(false, chosenName, names, padded)
    }

    private fun aliasesFor(source: HistorySource): Map<CanonicalField, Set<String>> {
        val extra = when (source) {
            HistorySource.MONEY_MANAGER -> moneyManagerExtraAliases
            HistorySource.SHONCHOY -> shonchoyExtraAliases
            HistorySource.GENERIC -> emptyMap()
        }
        return CanonicalField.entries.associateWith { field ->
            (genericAliases[field].orEmpty() + extra[field].orEmpty())
        }
    }

    private fun stageGrid(
        grid: List<List<String>>,
        source: HistorySource,
        sheetName: String,
        availableSheets: List<String>,
        delimiter: Char?,
        dateOrder: DateConvention,
        profile: MappingProfile?
    ): HistoryResult {
        if (grid.size < 2) {
            return failed(source, RowIssue(1, "header", "EMPTY_DATA", "A header row and at least one data row are required"))
        }

        val rawHeaders = grid.first().map { it.trim() }
        val issues = mutableListOf<RowIssue>()

        // Duplicate or blank header diagnostics
        val seenHeaders = HashSet<String>()
        for ((idx, h) in rawHeaders.withIndex()) {
            if (h.isBlank()) {
                issues.add(RowIssue(1, "column_${idx + 1}", "BLANK_HEADER", "Column ${idx + 1} has an empty header"))
            } else if (!seenHeaders.add(h.lowercase(Locale.ENGLISH))) {
                issues.add(RowIssue(1, h, "DUPLICATE_HEADER", "Duplicate header column '$h'"))
            }
        }
        if (issues.isNotEmpty()) {
            return HistoryResult(
                status = HistoryStatus.FAILED,
                source = source,
                selectedSheet = sheetName,
                availableSheets = availableSheets,
                detectedDelimiter = delimiter,
                headers = rawHeaders,
                issues = issues
            )
        }

        val aliasTable = aliasesFor(source)
        val overrides = profile?.columnOverrides?.mapKeys { it.key.trim().lowercase(Locale.ENGLISH) }.orEmpty()
        val resolvedMapping = LinkedHashMap<String, CanonicalField>()
        val columnFields = arrayOfNulls<CanonicalField>(rawHeaders.size)

        for ((idx, header) in rawHeaders.withIndex()) {
            val lower = header.lowercase(Locale.ENGLISH)
            val field = overrides[lower] ?: aliasTable.entries.firstOrNull { lower in it.value }?.key
            if (field != null) {
                if (field in resolvedMapping.values) {
                    issues.add(RowIssue(1, header, "DUPLICATE_FIELD_MAPPING", "Multiple columns map to canonical field '${field.key}'"))
                } else {
                    resolvedMapping[header] = field
                    columnFields[idx] = field
                }
            }
        }

        val requiredFields = listOf(CanonicalField.DATE, CanonicalField.TYPE, CanonicalField.ACCOUNT, CanonicalField.AMOUNT)
        for (req in requiredFields) {
            if (req !in resolvedMapping.values) {
                issues.add(RowIssue(1, req.key, "MISSING_REQUIRED_COLUMN", "Required column '${req.key}' could not be mapped"))
            }
        }
        if (issues.isNotEmpty()) {
            return HistoryResult(
                status = HistoryStatus.FAILED,
                source = source,
                selectedSheet = sheetName,
                availableSheets = availableSheets,
                detectedDelimiter = delimiter,
                headers = rawHeaders,
                resolvedMapping = resolvedMapping,
                issues = issues
            )
        }

        val dateFormatter = when (dateOrder) {
            DateConvention.ISO -> DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT)
            DateConvention.DMY -> DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT)
            DateConvention.MDY -> DateTimeFormatter.ofPattern("M/d/uuuu").withResolverStyle(ResolverStyle.STRICT)
        }

        val stagedRows = ArrayList<StagedRow>(grid.size - 1)
        val duplicateHints = mutableListOf<DuplicateHint>()
        val seenRowKeys = HashMap<String, Int>()
        val seenRefs = HashMap<String, Pair<Int, String>>() // account|ref -> (row, payloadKey)
        val seenExpenseKeys = HashMap<String, Int>()

        for ((idx, rawRow) in grid.drop(1).withIndex()) {
            val logicalRow = idx + 2
            if (rawRow.size != rawHeaders.size) {
                issues.add(
                    RowIssue(
                        logicalRow,
                        "columns",
                        "COLUMN_COUNT_MISMATCH",
                        "Expected ${rawHeaders.size} columns, found ${rawRow.size}"
                    )
                )
                continue
            }

            val values = LinkedHashMap<CanonicalField, String>()
            val unresolved = LinkedHashMap<String, String>()
            for (c in rawHeaders.indices) {
                val cellText = rawRow[c].trim()
                val field = columnFields[c]
                if (field != null) {
                    values[field] = cellText
                } else if (cellText.isNotEmpty()) {
                    unresolved[rawHeaders[c]] = cellText
                    issues.add(
                        RowIssue(
                            logicalRow,
                            rawHeaders[c],
                            "UNMAPPED_NON_EMPTY_FIELD",
                            "Unmapped column '${rawHeaders[c]}' contains data"
                        )
                    )
                }
            }

            val rawDateField = normalizeDigits(values[CanonicalField.DATE].orEmpty()).replace('T', ' ').trim()
            val datePart = rawDateField.substringBefore(' ').trim()
            val embeddedTime = rawDateField.substringAfter(' ', "").trim()
            val explicitTime = normalizeDigits(values[CanonicalField.TIME].orEmpty()).trim()

            val parsedDate = parseDate(datePart, dateOrder, dateFormatter)
            if (parsedDate == null) {
                issues.add(
                    RowIssue(
                        logicalRow,
                        "date",
                        "INVALID_OR_AMBIGUOUS_DATE",
                        "Date '$datePart' is invalid for selected convention $dateOrder"
                    )
                )
            }

            val parsedTime = if (embeddedTime.isNotEmpty() && explicitTime.isNotEmpty() && embeddedTime != explicitTime) {
                issues.add(RowIssue(logicalRow, "time", "CONFLICTING_TIME", "Conflicting time in date and time columns"))
                null
            } else {
                val timeStr = explicitTime.ifEmpty { embeddedTime }
                if (timeStr.isEmpty()) null else parseTime(timeStr).also {
                    if (it == null) issues.add(RowIssue(logicalRow, "time", "INVALID_TIME", "Invalid time '$timeStr'"))
                }
            }

            val rawType = values[CanonicalField.TYPE].orEmpty().trim()
            val rowType = parseRowType(rawType)
            if (rowType == StagedRowType.UNRESOLVED) {
                issues.add(RowIssue(logicalRow, "type", "UNSUPPORTED_TYPE", "Unsupported transaction type '$rawType'"))
            }

            val origAcc = values[CanonicalField.ACCOUNT].orEmpty()
            val normAcc = normalizeWhitespace(origAcc)
            if (normAcc.isEmpty()) {
                issues.add(RowIssue(logicalRow, "account", "MISSING_ACCOUNT", "Account label is required"))
            }

            val origDest = values[CanonicalField.DESTINATION_ACCOUNT]?.takeIf { it.isNotBlank() }
            val normDest = origDest?.let { normalizeWhitespace(it) }

            val rawCat = values[CanonicalField.CATEGORY]?.takeIf { it.isNotBlank() }
            val rawChild = values[CanonicalField.CHILD_CATEGORY]?.takeIf { it.isNotBlank() }
            val (normCat, normChild) = splitCategory(rawCat, rawChild)

            val rawAmount = values[CanonicalField.AMOUNT].orEmpty()
            val (parsedAmount, inferredCurrency) = parseMoney(rawAmount)
            if (parsedAmount == null) {
                issues.add(RowIssue(logicalRow, "amount", "INVALID_AMOUNT", "Invalid monetary value '$rawAmount'"))
            } else if (rowType != StagedRowType.OPENING && parsedAmount.signum() <= 0) {
                issues.add(
                    RowIssue(
                        logicalRow,
                        "amount",
                        "NON_POSITIVE_AMOUNT",
                        "Ordinary entries require a positive amount (got $parsedAmount)"
                    )
                )
            }

            val explicitCurrency = normalizeCurrency(values[CanonicalField.CURRENCY].orEmpty())
            val currency = when {
                explicitCurrency != null && inferredCurrency != null && explicitCurrency != inferredCurrency -> {
                    issues.add(
                        RowIssue(
                            logicalRow,
                            "currency",
                            "CONFLICTING_CURRENCY",
                            "Currency column ($explicitCurrency) conflicts with amount symbol ($inferredCurrency)"
                        )
                    )
                    null
                }
                else -> explicitCurrency ?: inferredCurrency
            }

            val rawFee = values[CanonicalField.FEE].orEmpty()
            var parsedFee: BigDecimal? = null
            var feeCurrency: String? = null
            if (rawFee.isNotBlank()) {
                val (feeDec, inferredFeeCurrency) = parseMoney(rawFee)
                if (feeDec == null || feeDec.signum() < 0) {
                    issues.add(RowIssue(logicalRow, "fee", "INVALID_FEE", "Invalid fee '$rawFee'"))
                } else {
                    parsedFee = feeDec
                    feeCurrency = inferredFeeCurrency ?: currency
                    when {
                        inferredFeeCurrency != null && currency == null -> {
                            issues.add(
                                RowIssue(
                                    logicalRow,
                                    "fee",
                                    "MISSING_SOURCE_CURRENCY_FOR_FEE",
                                    "Fee specifies currency ($inferredFeeCurrency) while transaction currency is missing"
                                )
                            )
                        }
                        inferredFeeCurrency != null && currency != null && inferredFeeCurrency != currency -> {
                            issues.add(
                                RowIssue(
                                    logicalRow,
                                    "fee",
                                    "CONFLICTING_FEE_CURRENCY",
                                    "Fee currency ($inferredFeeCurrency) conflicts with transaction currency ($currency); silent conversion is forbidden"
                                )
                            )
                        }
                    }
                }
            }

            if (rowType == StagedRowType.TRANSFER && normDest.isNullOrEmpty()) {
                issues.add(RowIssue(logicalRow, "to", "MISSING_DESTINATION", "Transfer row requires destination account"))
            }
            if (rowType == StagedRowType.TRANSFER && normDest != null && normDest.equals(normAcc, ignoreCase = true)) {
                issues.add(RowIssue(logicalRow, "to", "SAME_ACCOUNT_TRANSFER", "Transfer source and destination cannot match"))
            }
            if ((rowType == StagedRowType.EXPENSE || rowType == StagedRowType.INCOME) && normCat.isNullOrEmpty()) {
                issues.add(RowIssue(logicalRow, "category", "MISSING_CATEGORY", "Expense/income row requires a category"))
            }
            if (rowType == StagedRowType.OPENING && values[CanonicalField.ACCOUNT_KIND].isNullOrBlank()) {
                issues.add(RowIssue(logicalRow, "kind", "MISSING_ACCOUNT_KIND", "Opening row requires account kind"))
            }

            val tags = values[CanonicalField.TAGS].orEmpty()
                .split(',', ';')
                .map { normalizeWhitespace(it) }
                .filter { it.isNotEmpty() }
            val ref = values[CanonicalField.REFERENCE].orEmpty().trim()
            val note = values[CanonicalField.NOTE].orEmpty()
            val merchant = normalizeWhitespace(values[CanonicalField.MERCHANT].orEmpty())
            val accountKind = values[CanonicalField.ACCOUNT_KIND]?.trim()?.uppercase(Locale.ENGLISH)?.takeIf { it.isNotEmpty() }

            val staged = StagedRow(
                sourceSheet = sheetName,
                logicalRow = logicalRow,
                rowType = rowType,
                date = parsedDate,
                time = parsedTime,
                originalAccountLabel = origAcc,
                normalizedAccountLabel = normAcc,
                originalDestinationLabel = origDest,
                normalizedDestinationLabel = normDest,
                originalCategoryLabel = rawCat,
                normalizedCategoryLabel = normCat,
                normalizedChildCategoryLabel = normChild,
                amount = parsedAmount,
                fee = parsedFee,
                feeCurrency = feeCurrency,
                currency = currency,
                accountKind = accountKind,
                merchant = merchant,
                tags = tags,
                reference = ref,
                note = note,
                unresolvedFields = unresolved
            )
            stagedRows.add(staged)

            // Intra-file duplicate and reference-conflict detection (review hints, never dropped silently)
            val exactKey = listOf(
                rowType.name,
                parsedDate?.toString().orEmpty(),
                parsedTime?.toString().orEmpty(),
                normAcc.lowercase(Locale.ENGLISH),
                normDest?.lowercase(Locale.ENGLISH).orEmpty(),
                normCat?.lowercase(Locale.ENGLISH).orEmpty(),
                parsedAmount?.stripTrailingZeros()?.toPlainString().orEmpty(),
                ref.lowercase(Locale.ENGLISH),
                note.trim()
            ).joinToString("|")

            val priorExact = seenRowKeys.putIfAbsent(exactKey, logicalRow)
            if (priorExact != null) {
                duplicateHints.add(
                    DuplicateHint(
                        DuplicateKind.EXACT_ROW,
                        priorExact,
                        logicalRow,
                        "Exact duplicate of row #$priorExact"
                    )
                )
            } else if (ref.isNotEmpty()) {
                val refKey = "${normAcc.lowercase(Locale.ENGLISH)}|${ref.lowercase(Locale.ENGLISH)}"
                val priorRef = seenRefs.putIfAbsent(refKey, logicalRow to exactKey)
                if (priorRef != null && priorRef.second != exactKey) {
                    duplicateHints.add(
                        DuplicateHint(
                            DuplicateKind.SAME_REFERENCE_CONFLICT,
                            priorRef.first,
                            logicalRow,
                            "Reference '$ref' conflicts with different data in row #${priorRef.first}"
                        )
                    )
                    issues.add(
                        RowIssue(
                            logicalRow,
                            "reference",
                            "REFERENCE_CONFLICT",
                            "Duplicate reference '$ref' with conflicting values (row #${priorRef.first})"
                        )
                    )
                }
            } else if (rowType == StagedRowType.EXPENSE && parsedDate != null && parsedAmount != null) {
                val expenseKey = "$parsedDate|${normAcc.lowercase(Locale.ENGLISH)}|${parsedAmount.stripTrailingZeros().toPlainString()}"
                val priorExp = seenExpenseKeys.putIfAbsent(expenseKey, logicalRow)
                if (priorExp != null) {
                    duplicateHints.add(
                        DuplicateHint(
                            DuplicateKind.REPEATED_EXPENSE_HINT,
                            priorExp,
                            logicalRow,
                            "Potential repeated expense matching date/account/amount of row #$priorExp (kept for review)"
                        )
                    )
                }
            }
        }

        return HistoryResult(
            status = HistoryStatus.PARSED,
            source = source,
            selectedSheet = sheetName,
            availableSheets = availableSheets,
            detectedDelimiter = delimiter,
            headers = rawHeaders,
            resolvedMapping = resolvedMapping,
            rows = stagedRows,
            issues = issues,
            duplicateHints = duplicateHints
        )
    }

    private fun normalizeDigits(s: String): String =
        s.map { ch -> if (ch in '০'..'৯') ('0'.code + (ch - '০')).toChar() else ch }.joinToString("")

    private fun normalizeWhitespace(s: String): String =
        s.trim().replace(Regex("\\s+"), " ")

    private fun parseDate(text: String, convention: DateConvention, formatter: DateTimeFormatter): LocalDate? {
        if (text.isEmpty()) return null
        val normalized = if (convention != DateConvention.ISO) text.replace('-', '/') else text
        return runCatching { LocalDate.parse(normalized, formatter) }.getOrNull()
    }

    private fun parseTime(text: String): LocalTime? {
        val clean = text.uppercase(Locale.ENGLISH).replace(Regex("\\s+"), " ").trim()
        val formats = listOf(
            DateTimeFormatter.ofPattern("H:mm"),
            DateTimeFormatter.ofPattern("H:mm:ss"),
            DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("h:mm:ss a", Locale.ENGLISH)
        )
        for (fmt in formats) {
            val t = runCatching { LocalTime.parse(clean, fmt) }.getOrNull()
            if (t != null) return t
        }
        return null
    }

    private fun parseRowType(raw: String): StagedRowType = when (raw.lowercase(Locale.ENGLISH)) {
        "opening", "opening balance" -> StagedRowType.OPENING
        "expense", "exp", "debit", "outflow", "payment" -> StagedRowType.EXPENSE
        "income", "inc", "credit", "inflow", "deposit" -> StagedRowType.INCOME
        "transfer", "transfer-out", "internal transfer" -> StagedRowType.TRANSFER
        else -> StagedRowType.UNRESOLVED
    }

    private fun splitCategory(rawCat: String?, rawChild: String?): Pair<String?, String?> {
        if (rawCat == null) return null to rawChild?.let(::normalizeWhitespace)
        if (rawChild != null) return normalizeWhitespace(rawCat) to normalizeWhitespace(rawChild)
        val sep = listOf("›", ">", "→", "/").firstOrNull { rawCat.contains(it) }
        return if (sep != null) {
            val parts = rawCat.split(sep, limit = 2).map(::normalizeWhitespace)
            parts[0].takeIf { it.isNotEmpty() } to parts.getOrNull(1)?.takeIf { it.isNotEmpty() }
        } else {
            normalizeWhitespace(rawCat) to null
        }
    }

    private fun normalizeCurrency(raw: String): String? {
        val c = raw.trim().uppercase(Locale.ENGLISH).trimEnd('.')
        return when (c) {
            "" -> null
            "৳", "TK", "BDT", "টাকা" -> "BDT"
            "$" -> "USD"
            else -> c
        }
    }

    private fun parseMoney(raw: String): Pair<BigDecimal?, String?> {
        var s = normalizeDigits(raw).trim()
        if (s.isEmpty()) return null to null
        var inferred: String? = null
        val prefixMatch = Regex("""^(?i)(BDT|Tk\.?|৳|টাকা|USD|EUR|GBP|INR|JPY|AED|SAR|SGD|AUD|CAD|CHF|CNY|KWD|\$)\s*(.+)$""").matchEntire(s)
        if (prefixMatch != null) {
            inferred = normalizeCurrency(prefixMatch.groupValues[1])
            s = prefixMatch.groupValues[2].trim()
        }
        val suffixMatch = Regex("""^(.+?)\s*(?i)(BDT|Tk\.?|৳|টাকা|USD|EUR|GBP|INR|JPY|AED|SAR|SGD|AUD|CAD|CHF|CNY|KWD)$""").matchEntire(s)
        if (suffixMatch != null && inferred == null) {
            s = suffixMatch.groupValues[1].trim()
            inferred = normalizeCurrency(suffixMatch.groupValues[2])
        }
        if (!validNumberRegex.matches(s)) return null to inferred
        return runCatching { BigDecimal(s.replace(",", "")) }.getOrNull() to inferred
    }
}
