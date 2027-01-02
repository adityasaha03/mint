package dev.mint.ledger

import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

internal data class TableRead(
    val rows: List<List<String>>,
    val selectedSheet: String = "",
    val sheets: List<String> = emptyList(),
    val selectionRequired: Boolean = false
)

/** Read values only. Never evaluate spreadsheet formulas, macros, or external links. */
internal object ImportFile {
    fun rows(bytes: ByteArray): List<List<String>> {
        val result = read(bytes)
        require(!result.selectionRequired) { "Export one worksheet at a time or select a sheet: ${result.sheets.joinToString(", ")}" }
        return result.rows
    }

    fun read(bytes: ByteArray, sheet: String = ""): TableRead {
        require(bytes.size in 1..1048576) { "Choose a file up to 1 MiB" }
        if (bytes[0] == 80.toByte() && bytes.getOrNull(1) == 75.toByte()) return workbook(bytes, sheet)
        val text = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
        val first = text.lineSequence().first()
        val sep = listOf('\t', ';', ',').maxBy { ch -> first.count { it == ch } }
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val value = StringBuilder()
        var quoted = false
        var end = false
        var i = 0
        while (i <= text.length) {
            val ch = text.getOrNull(i++) ?: '\n'
            when {
                quoted && ch == '"' && text.getOrNull(i) == '"' -> { value.append('"'); i++ }
                quoted && ch == '"' -> { quoted = false; end = true }
                quoted -> value.append(ch)
                ch == sep || ch == '\n' || ch == '\r' -> {
                    row += value.toString().trim()
                    value.clear()
                    end = false
                    require(row.size <= 64)
                    if (ch != sep) {
                        if (row.any { it.isNotBlank() }) rows += row
                        row = mutableListOf()
                        require(rows.size <= 1001) { "Limit each import to 1,000 rows" }
                    }
                }
                ch == '"' && value.isEmpty() && !end -> quoted = true
                else -> { require(ch != '"' && !end) { "Invalid quoting" }; value.append(ch) }
            }
        }
        require(!quoted) { "Unclosed quote" }
        return TableRead(rows)
    }

    private fun resolveZipTarget(basePart: String, rawTarget: String): String {
        val trimmed = rawTarget.trim()
        require(trimmed.isNotEmpty() && '\\' !in trimmed && ':' !in trimmed && '\u0000' !in trimmed) {
            "Unsafe workbook relationship target"
        }
        val stack = ArrayList<String>()
        if (!trimmed.startsWith("/")) {
            val baseDir = basePart.substringBeforeLast('/', "")
            if (baseDir.isNotEmpty()) stack.addAll(baseDir.split('/').filter { it.isNotEmpty() })
        }
        for (seg in trimmed.split('/')) {
            when (seg) {
                "", "." -> Unit
                ".." -> {
                    require(stack.isNotEmpty()) { "Workbook relationship escapes archive root" }
                    stack.removeAt(stack.lastIndex)
                }
                else -> stack.add(seg)
            }
        }
        require(stack.isNotEmpty()) { "Empty workbook relationship target" }
        return stack.joinToString("/")
    }

    private fun workbook(bytes: ByteArray, requestedSheet: String): TableRead {
        val xml = LinkedHashMap<String, ByteArray>()
        var left = 4 * 1024 * 1024
        ZipInputStream(bytes.inputStream()).use { zip ->
            repeat(128) {
                val item = zip.nextEntry ?: return@use
                val name = item.name
                require(!name.contains("..") && !name.startsWith("/")) { "Unsafe workbook path" }
                require(!name.contains("vbaProject", true) && !name.endsWith(".bin", true)) {
                    "Macro-enabled workbooks are not supported"
                }
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = zip.read(buf)
                    if (n < 0) break
                    left -= n
                    require(left >= 0) { "Workbook too large" }
                    out.write(buf, 0, n)
                }
                require(xml.put(name, out.toByteArray()) == null) { "Duplicate workbook entry" }
            }
            error("Too many workbook parts")
        }

        fun parse(name: String, handler: DefaultHandler) {
            val raw = xml[name] ?: error("Missing workbook part: $name")
            val text = raw.decodeToString(throwOnInvalidSequence = true)
            require('<' in text && "<!" !in text && '\u0000' !in text) { "Unsupported worksheet markup" }
            val factory = SAXParserFactory.newInstance().apply {
                isNamespaceAware = true
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            factory.newSAXParser().parse(org.xml.sax.InputSource(text.reader()), handler)
        }

        val sheetPath: String
        val selectedSheet: String
        val availableSheets: List<String>

        if ("xl/workbook.xml" in xml) {
            val relTargets = LinkedHashMap<String, String>()
            if ("xl/_rels/workbook.xml.rels" in xml) {
                parse("xl/_rels/workbook.xml.rels", object : DefaultHandler() {
                    override fun startElement(uri: String, localName: String, qName: String, a: Attributes) {
                        if (localName == "Relationship") {
                            val mode = a.getValue("TargetMode")
                            require(mode == null || !mode.equals("External", true)) { "External workbook links are not supported" }
                            val relId = a.getValue("Id") ?: return
                            val target = a.getValue("Target") ?: return
                            relTargets[relId] = resolveZipTarget("xl/workbook.xml", target)
                        }
                    }
                })
            }
            val sheets = LinkedHashMap<String, String>()
            parse("xl/workbook.xml", object : DefaultHandler() {
                override fun startElement(uri: String, localName: String, qName: String, a: Attributes) {
                    if (localName == "sheet") {
                        val name = a.getValue("name") ?: return
                        val rId = a.getValue("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id")
                            ?: a.getValue("r:id") ?: return
                        val path = relTargets[rId] ?: "xl/worksheets/sheet${sheets.size + 1}.xml"
                        sheets[name] = path
                        require(sheets.size <= 16) { "Workbook exceeds 16 sheets" }
                    }
                }
            })
            require(sheets.isNotEmpty()) { "Workbook contains no worksheets" }
            availableSheets = sheets.keys.toList()
            if (availableSheets.size > 1 && requestedSheet.isBlank()) {
                return TableRead(emptyList(), "", availableSheets, selectionRequired = true)
            }
            selectedSheet = if (requestedSheet.isBlank()) availableSheets.first() else {
                availableSheets.firstOrNull { it.equals(requestedSheet, ignoreCase = true) }
                    ?: error("Worksheet '$requestedSheet' not found. Available: ${availableSheets.joinToString(", ")}")
            }
            sheetPath = sheets.getValue(selectedSheet)
        } else {
            val worksheetEntries = xml.keys.filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
            require(worksheetEntries.size == 1 && worksheetEntries.single() == "xl/worksheets/sheet1.xml") {
                "Export one worksheet at a time"
            }
            sheetPath = "xl/worksheets/sheet1.xml"
            selectedSheet = "Sheet1"
            availableSheets = listOf("Sheet1")
        }

        val strings = mutableListOf<String>()
        val result = mutableListOf<List<String>>()
        val reader = object : DefaultHandler() {
            var row = mutableListOf<String>()
            var type = ""
            val value = StringBuilder()
            var collecting = false
            override fun startElement(uri: String, key: String, q: String, a: Attributes) {
                when (key) {
                    "f" -> error("Export values without formulas")
                    "row" -> row = mutableListOf()
                    "si" -> value.clear()
                    "c" -> {
                        val ref = a.getValue("r").orEmpty()
                        val col = ref.takeWhile { it in 'A'..'Z' }
                        if (col.isNotEmpty()) {
                            require(col.length in 1..2)
                            val index = col.fold(0) { n, c -> 26 * n + (c - 'A' + 1) }
                            require(index in row.size + 1..64)
                            while (row.size < index - 1) row.add("")
                        }
                        type = a.getValue("t") ?: "n"
                        require(type in setOf("n", "s", "inlineStr", "str", "d", "b"))
                        value.clear()
                    }
                    "t", "v" -> collecting = true
                }
            }
            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (collecting) {
                    require(value.length + length <= 4096)
                    value.append(ch, start, length)
                }
            }
            override fun endElement(uri: String, key: String, q: String) {
                when (key) {
                    "t", "v" -> collecting = false
                    "si" -> strings.add(value.toString())
                    "c" -> row.add((if (type == "s") strings[value.toString().toInt()] else value.toString()).trim())
                    "row" -> if (row.any { it.isNotBlank() }) {
                        require(result.size < 1001) { "Limit each import to 1,000 rows" }
                        result.add(row)
                    }
                }
            }
        }
        if ("xl/sharedStrings.xml" in xml) parse("xl/sharedStrings.xml", reader)
        parse(sheetPath, reader)
        val width = result.firstOrNull()?.size ?: 0
        val padded = result.map { it + List((width - it.size).coerceAtLeast(0)) { "" } }
        return TableRead(padded, selectedSheet, availableSheets, selectionRequired = false)
    }
}
