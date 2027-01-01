package dev.mint.ledger.importparse

import java.math.BigDecimal
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.LocalTime

enum class HistorySource(val label: String) {
    GENERIC("Generic"),
    MONEY_MANAGER("Money Manager"),
    SHONCHOY("Shonchoy")
}

enum class DateConvention { ISO, DMY, MDY }

enum class SupportedEncoding(val charset: Charset) {
    UTF_8(StandardCharsets.UTF_8),
    UTF_16LE(StandardCharsets.UTF_16LE),
    UTF_16BE(StandardCharsets.UTF_16BE),
    ISO_8859_1(StandardCharsets.ISO_8859_1)
}

enum class CanonicalField(val key: String) {
    DATE("date"),
    TIME("time"),
    TYPE("type"),
    ACCOUNT("account"),
    AMOUNT("amount"),
    CATEGORY("category"),
    CHILD_CATEGORY("child"),
    DESTINATION_ACCOUNT("to"),
    FEE("fee"),
    CURRENCY("currency"),
    MERCHANT("merchant"),
    TAGS("tags"),
    REFERENCE("reference"),
    NOTE("note"),
    ACCOUNT_KIND("kind");

    companion object {
        fun fromKey(raw: String): CanonicalField? =
            entries.firstOrNull { it.key.equals(raw.trim(), ignoreCase = true) }
    }
}

enum class StagedRowType { OPENING, EXPENSE, INCOME, TRANSFER, UNRESOLVED }

enum class HistoryStatus {
    PARSED,
    SHEET_SELECTION_REQUIRED,
    FAILED
}

enum class IssueSeverity { ERROR, WARNING }

data class RowIssue(
    val logicalRow: Int,
    val field: String,
    val code: String,
    val message: String,
    val severity: IssueSeverity = IssueSeverity.ERROR
)

enum class DuplicateKind { EXACT_ROW, SAME_REFERENCE_CONFLICT, REPEATED_EXPENSE_HINT }

data class DuplicateHint(
    val kind: DuplicateKind,
    val firstLogicalRow: Int,
    val logicalRow: Int,
    val detail: String
)

data class MappingProfile(
    val name: String,
    val source: HistorySource = HistorySource.GENERIC,
    val columnOverrides: Map<String, CanonicalField> = emptyMap(),
    val dateConvention: DateConvention = DateConvention.ISO
) {
    fun serialize(): String = buildString {
        appendLine("name=$name")
        appendLine("source=${source.name}")
        appendLine("dates=${dateConvention.name}")
        columnOverrides.toSortedMap().forEach { (header, field) ->
            appendLine("map:${header.trim()}=${field.key}")
        }
    }

    companion object {
        fun parse(raw: String): MappingProfile {
            var name = "Custom"
            var source = HistorySource.GENERIC
            var dates = DateConvention.ISO
            val overrides = LinkedHashMap<String, CanonicalField>()
            for (line in raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }) {
                when {
                    line.startsWith("name=") -> name = line.removePrefix("name=").trim()
                    line.startsWith("source=") -> source = HistorySource.valueOf(line.removePrefix("source=").trim().uppercase())
                    line.startsWith("dates=") -> dates = DateConvention.valueOf(line.removePrefix("dates=").trim().uppercase())
                    line.startsWith("map:") -> {
                        val pair = line.removePrefix("map:").split('=', limit = 2)
                        require(pair.size == 2) { "Invalid mapping line: $line" }
                        val field = requireNotNull(CanonicalField.fromKey(pair[1])) { "Unknown field: ${pair[1]}" }
                        overrides[pair[0].trim().lowercase()] = field
                    }
                    else -> throw IllegalArgumentException("Unsupported profile directive: $line")
                }
            }
            return MappingProfile(name, source, overrides, dates)
        }
    }
}

data class HistoryLimits(
    val maxBytes: Int = 1_048_576,
    val maxExpandedBytes: Int = 4 * 1024 * 1024,
    val maxSheets: Int = 16,
    val maxZipEntries: Int = 128,
    val maxRows: Int = 1_000,
    val maxColumns: Int = 64,
    val maxCellChars: Int = 4_096
)

data class HistoryInput(
    val bytes: ByteArray,
    val source: HistorySource = HistorySource.GENERIC,
    val mappingProfile: MappingProfile? = null,
    val sheetName: String? = null,
    val dateConvention: DateConvention? = null,
    val encoding: SupportedEncoding = SupportedEncoding.UTF_8,
    val limits: HistoryLimits = HistoryLimits()
)

/** Source-neutral staged row; contains no Book or ledger account IDs and is never a confirmed transaction. */
data class StagedRow(
    val sourceSheet: String,
    val logicalRow: Int,
    val rowType: StagedRowType,
    val date: LocalDate?,
    val time: LocalTime?,
    val originalAccountLabel: String,
    val normalizedAccountLabel: String,
    val originalDestinationLabel: String?,
    val normalizedDestinationLabel: String?,
    val originalCategoryLabel: String?,
    val normalizedCategoryLabel: String?,
    val normalizedChildCategoryLabel: String?,
    val amount: BigDecimal?,
    val fee: BigDecimal?,
    val feeCurrency: String? = null,
    val currency: String?,
    val accountKind: String?,
    val merchant: String,
    val tags: List<String>,
    val reference: String,
    val note: String,
    val unresolvedFields: Map<String, String> = emptyMap()
)

data class HistoryResult(
    val status: HistoryStatus,
    val source: HistorySource,
    val selectedSheet: String? = null,
    val availableSheets: List<String> = emptyList(),
    val detectedDelimiter: Char? = null,
    val headers: List<String> = emptyList(),
    val resolvedMapping: Map<String, CanonicalField> = emptyMap(),
    val rows: List<StagedRow> = emptyList(),
    val issues: List<RowIssue> = emptyList(),
    val duplicateHints: List<DuplicateHint> = emptyList()
)
