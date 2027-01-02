package dev.mint.bridge

import dev.mint.ledger.*
import kotlinx.serialization.Serializable
import java.time.LocalDate

@Serializable data class BulkTarget(val id: String, val version: Int)

@Serializable enum class TagPatchMode { UNCHANGED, ADD, REMOVE, REPLACE, CLEAR }

@Serializable data class BulkPatch(
    val targets: List<BulkTarget>,
    val account: String? = null,
    val category: String? = null,
    val day: String? = null,
    val tagMode: TagPatchMode = TagPatchMode.UNCHANGED,
    val tags: String = ""
)

@Serializable data class BulkRowPreview(
    val id: String,
    val version: Int,
    val title: String,
    val ok: Boolean,
    val error: String = "",
    val summary: String = ""
)

@Serializable data class BulkAccountDelta(
    val accountId: String,
    val name: String,
    val before: String,
    val after: String,
    val delta: String
)

@Serializable data class BulkPreviewResponse(
    val sequence: Long,
    val eligibleCount: Int,
    val errorCount: Int,
    val spendingBefore: String,
    val spendingAfter: String,
    val incomeBefore: String,
    val incomeAfter: String,
    val accountImpacts: List<BulkAccountDelta>,
    val rows: List<BulkRowPreview>
)

internal fun Book.previewBulkPatch(patch: BulkPatch): BulkPreviewResponse {
    require(patch.targets.size in 1..200) { "Select between 1 and 200 entries" }
    require(patch.targets.distinctBy { it.id }.size == patch.targets.size) { "Duplicate entries in selection" }
    val hasChange = patch.account != null || patch.category != null || patch.day != null || patch.tagMode != TagPatchMode.UNCHANGED
    require(hasChange) { "Choose at least one field to update" }

    val beforeBalances = balances()
    val beforeTotals = posted.totals()
    var simulated = this
    val rowPreviews = mutableListOf<BulkRowPreview>()
    var eligible = 0
    var errors = 0

    for (target in patch.targets) {
        val currentEntry = current.firstOrNull { it.id == target.id }
        val entryTitle = currentEntry?.let { title(it) } ?: target.id
        try {
            val nextBook = simulated.applySingleBulkTarget(target, patch)
            val updated = nextBook.current.single { it.id == target.id }
            simulated = nextBook
            eligible++
            val parts = mutableListOf<String>()
            if (patch.account != null) parts.add("Account → ${account(updated.account).name}")
            if (patch.category != null && updated.category != null) parts.add("Category → ${label(updated.category)}")
            if (patch.day != null) parts.add("Date → ${updated.date}")
            if (patch.tagMode != TagPatchMode.UNCHANGED) parts.add("Tags → ${updated.tags.joinToString(", ").ifEmpty { "(none)" }}")
            rowPreviews.add(BulkRowPreview(target.id, target.version, entryTitle, ok = true, summary = parts.joinToString(" · ")))
        } catch (e: Conflict) {
            errors++
            rowPreviews.add(BulkRowPreview(target.id, target.version, entryTitle, ok = false, error = "Entry changed or removed; reload before applying"))
        } catch (e: Exception) {
            errors++
            rowPreviews.add(BulkRowPreview(target.id, target.version, entryTitle, ok = false, error = e.message ?: "Incompatible entry"))
        }
    }

    val afterBalances = simulated.balances()
    val afterTotals = simulated.posted.totals()
    val impacts = accounts.mapNotNull { acc ->
        val bVal = beforeBalances.getValue(acc.id)
        val aVal = afterBalances.getValue(acc.id)
        val diff = Math.subtractExact(aVal, bVal)
        if (diff == 0L) null
        else BulkAccountDelta(acc.id, acc.name, decimal(bVal), decimal(aVal), decimal(diff))
    }

    return BulkPreviewResponse(
        sequence = sequence,
        eligibleCount = eligible,
        errorCount = errors,
        spendingBefore = decimal(beforeTotals.spending),
        spendingAfter = decimal(afterTotals.spending),
        incomeBefore = decimal(beforeTotals.income),
        incomeAfter = decimal(afterTotals.income),
        accountImpacts = impacts,
        rows = rowPreviews
    )
}

internal fun Book.applyBulkPatch(patch: BulkPatch): Book {
    require(patch.targets.size in 1..200) { "Select between 1 and 200 entries" }
    require(patch.targets.distinctBy { it.id }.size == patch.targets.size) { "Duplicate entries in selection" }
    val hasChange = patch.account != null || patch.category != null || patch.day != null || patch.tagMode != TagPatchMode.UNCHANGED
    require(hasChange) { "Choose at least one field to update" }

    return patch.targets.foldIndexed(this) { idx, accBook, target ->
        try {
            accBook.applySingleBulkTarget(target, patch)
        } catch (e: Conflict) {
            throw e
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("Item ${idx + 1} · ${e.message ?: "Incompatible entry"}. No items changed.")
        }
    }
}

private fun Book.applySingleBulkTarget(target: BulkTarget, patch: BulkPatch): Book {
    val old = current.firstOrNull { it.id == target.id } ?: throw Conflict()
    if (old.version != target.version || old.status != Status.POSTED) throw Conflict()

    require(old.type != Type.ADJUSTMENT) { "Adjustments cannot be bulk edited" }

    val hasLinkedRefund = posted.any { it.type == Type.REFUND && it.purchase == old.id }
    val hasSharedBill = bills.any { it.purchase == old.id }
    val isForeign = old.exchange != null || fx.unit(old.account) != "BDT"

    val nextAccount = if (patch.account != null) {
        require(!isForeign) { "Foreign-currency entries cannot change account in bulk edit" }
        require(old.type != Type.REFUND) { "Linked refunds cannot change account in bulk edit" }
        require(!hasLinkedRefund && !hasSharedBill) { "Entries with linked refunds or shared bills cannot change account in bulk edit" }
        val destAcc = accounts.firstOrNull { it.id == patch.account && !it.archived }
            ?: throw IllegalArgumentException("Target account is missing or archived")
        require(fx.unit(destAcc.id) == "BDT") { "Bulk account reassignment requires a BDT account" }
        if (old.type == Type.TRANSFER) {
            require(destAcc.id != old.destination) { "Transfer source cannot match destination" }
        }
        destAcc.id
    } else old.account

    val nextCategory = if (patch.category != null) {
        require(old.type == Type.EXPENSE || old.type == Type.INCOME) { "Only expense and income entries support category updates" }
        require(old.split.isEmpty()) { "Split expenses cannot overwrite category in bulk edit" }
        require(!hasLinkedRefund && !hasSharedBill) { "Entries with linked refunds or shared bills cannot change category in bulk edit" }
        val cat = categories.firstOrNull { it.id == patch.category && !it.archived }
            ?: throw IllegalArgumentException("Target category is missing or archived")
        require(cat.type == old.type) { "Category type (${cat.type}) does not match entry type (${old.type})" }
        cat.id
    } else old.category

    val nextDay = if (patch.day != null) {
        require(!isForeign) { "Foreign-currency entries cannot change date in bulk edit" }
        val parsed = runCatching { LocalDate.parse(patch.day) }.getOrNull()
            ?: throw IllegalArgumentException("Invalid date format (use YYYY-MM-DD)")
        require(!parsed.isAfter(now().toLocalDate())) { "Future dates require phone planned entry" }
        val epochDay = parsed.toEpochDay()
        if (old.type == Type.REFUND) {
            val purchase = posted.firstOrNull { it.id == old.purchase }
                ?: throw IllegalArgumentException("Linked purchase missing")
            require(epochDay >= purchase.day) { "Refund date cannot precede its linked purchase" }
        }
        if (hasLinkedRefund) {
            val earliestRefund = posted.filter { it.type == Type.REFUND && it.purchase == old.id }.minOf { it.day }
            require(epochDay <= earliestRefund) { "Purchase date cannot follow a linked refund" }
        }
        epochDay
    } else old.day

    val patchTags = patch.tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    require(patch.tags.length <= 512) { "Tags exceed length limit" }
    val nextTags = when (patch.tagMode) {
        TagPatchMode.UNCHANGED -> old.tags
        TagPatchMode.ADD -> old.tags + patchTags
        TagPatchMode.REMOVE -> old.tags - patchTags
        TagPatchMode.REPLACE -> {
            require(patchTags.isNotEmpty()) { "Provide replacement tags or choose Clear tags" }
            patchTags
        }
        TagPatchMode.CLEAR -> emptySet()
    }

    val updated = old.next().copy(
        account = nextAccount,
        category = nextCategory,
        day = nextDay,
        tags = nextTags
    )
    return post(updated)
}
