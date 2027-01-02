package dev.mint.bridge

import dev.mint.ledger.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.nio.file.Files

class BulkEditApiTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun bulkEditPreservesAndCanStillDownloadAttachedReceipt() {
        val dir = Files.createTempDirectory("mint-bulk-receipts").toFile()
        try {
            val store = Memory()
            val receipts = Receipts(dir)
            val api = LedgerApi(store, receipts = receipts)
            val bytes = "Receipt for lunch".toByteArray()
            val attachment = receipts.add("receipt.txt", "text/plain", bytes)
            val before = store.read()
            val entry = Entry(store.cash.id, Type.EXPENSE, 1_000L, now().toLocalDate().toEpochDay(), 600,
                before.categories.first { it.name == "Food" }.id, attachments = listOf(attachment))
            store.commit(before.sequence, before.post(entry))
            val current = store.read()
            val patch = BulkPatch(listOf(BulkTarget(entry.id, entry.version)), tagMode = TagPatchMode.ADD, tags = "work")
            val preview = json.decodeFromString<BulkPreviewResponse>(api.previewBulkEdit(
                Json.encodeToString(Mutation(id(), current.sequence, action = "bulkPreview", bulk = patch))))
            assertEquals(0, preview.errorCount)
            assertEquals("committed", api.submit(Json.encodeToString(Mutation(id(), current.sequence, action = "bulkPatch", bulk = patch))))
            assertEquals(setOf("work"), store.read().posted.single().tags)
            assertEquals(listOf(attachment), store.read().posted.single().attachments)
            assertArrayEquals(bytes, api.downloadAttachment("session", attachment.id, entryId = entry.id).second)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun at19AccountReassignmentCategoryDateAndAllTagModesWithImpactPreview() {
        val store = Memory()
        val api = LedgerApi(store)
        val start = store.read()
        val food = start.categories.first { it.name == "Food" }.id
        val transport = start.categories.first { it.name == "Transport" }.id
        val today = now().toLocalDate()
        val yesterday = today.minusDays(1)

        // Seed two Cash expenses totaling ৳350 (150 + 200) matching AT19
        val e1 = Entry(store.cash.id, Type.EXPENSE, 15_000L, today.toEpochDay(), 600, food, note = "Lunch A", tags = setOf("work", "old"))
        val e2 = Entry(store.cash.id, Type.EXPENSE, 20_000L, today.toEpochDay(), 610, food, note = "Dinner B", tags = setOf("old"))
        store.commit(0, start.post(e1).post(e2))

        val before = store.read()
        val cashBefore = before.balances().getValue(store.cash.id)
        val bankBefore = before.balances().getValue(store.bank.id)
        val targets = listOf(BulkTarget(e1.id, 0), BulkTarget(e2.id, 0))

        // Preview reassignment Cash -> DBBL + category -> Transport + date -> yesterday + ADD tag "reimbursable"
        val patch = BulkPatch(
            targets = targets,
            account = store.bank.id,
            category = transport,
            day = yesterday.toString(),
            tagMode = TagPatchMode.ADD,
            tags = "reimbursable, team"
        )
        val previewJson = api.previewBulkEdit(Json.encodeToString(Mutation(id(), before.sequence, action = "bulkPreview", bulk = patch)))
        val preview = json.decodeFromString<BulkPreviewResponse>(previewJson)
        assertEquals(2, preview.eligibleCount)
        assertEquals(0, preview.errorCount)
        assertEquals("350", preview.spendingBefore)
        assertEquals("350", preview.spendingAfter)
        val cashImpact = preview.accountImpacts.single { it.accountId == store.cash.id }
        val bankImpact = preview.accountImpacts.single { it.accountId == store.bank.id }
        assertEquals("350", cashImpact.delta)
        assertEquals("-350", bankImpact.delta)
        // Preview must not mutate ledger
        assertEquals(before, store.read())

        // Commit atomically + verify idempotent replay
        val commitBody = Json.encodeToString(Mutation(id(), before.sequence, action = "bulkPatch", bulk = patch))
        assertEquals("committed", api.submit(commitBody))
        assertEquals("replayed", api.submit(commitBody))

        val after = store.read()
        assertEquals(cashBefore + 35_000L, after.balances().getValue(store.cash.id))
        assertEquals(bankBefore - 35_000L, after.balances().getValue(store.bank.id))
        assertEquals(before.posted.totals(), after.posted.totals())

        val u1 = after.posted.single { it.id == e1.id }
        val u2 = after.posted.single { it.id == e2.id }
        assertEquals("Lunch A", u1.note)
        assertEquals("Dinner B", u2.note)
        assertEquals(store.bank.id, u1.account)
        assertEquals(transport, u1.category)
        assertEquals(yesterday.toEpochDay(), u1.day)
        assertEquals(setOf("work", "old", "reimbursable", "team"), u1.tags)
        assertEquals(setOf("old", "reimbursable", "team"), u2.tags)

        // REMOVE, REPLACE, and CLEAR tag modes
        val targetsV1 = listOf(BulkTarget(e1.id, u1.version), BulkTarget(e2.id, u2.version))
        val removePatch = BulkPatch(targetsV1, tagMode = TagPatchMode.REMOVE, tags = "old")
        assertEquals("committed", api.submit(Json.encodeToString(Mutation(id(), after.sequence, action = "bulkPatch", bulk = removePatch))))
        assertFalse("old" in store.read().posted.single { it.id == e1.id }.tags)

        val v2 = store.read()
        val targetsV2 = listOf(BulkTarget(e1.id, 2), BulkTarget(e2.id, 2))
        val replacePatch = BulkPatch(targetsV2, tagMode = TagPatchMode.REPLACE, tags = "final")
        assertEquals("committed", api.submit(Json.encodeToString(Mutation(id(), v2.sequence, action = "bulkPatch", bulk = replacePatch))))
        assertEquals(setOf("final"), store.read().posted.single { it.id == e1.id }.tags)

        val v3 = store.read()
        val targetsV3 = listOf(BulkTarget(e1.id, 3), BulkTarget(e2.id, 3))
        val clearPatch = BulkPatch(targetsV3, tagMode = TagPatchMode.CLEAR)
        assertEquals("committed", api.submit(Json.encodeToString(Mutation(id(), v3.sequence, action = "bulkPatch", bulk = clearPatch))))
        assertTrue(store.read().posted.single { it.id == e1.id }.tags.isEmpty())
        assertTrue(store.read().posted.single { it.id == e2.id }.tags.isEmpty())
    }

    @Test
    fun rejectsStaleRevisionsIncompatibleLinkedItemsTransfersAndForeignEntriesAtomically() {
        val store = Memory()
        val api = LedgerApi(store)
        val start = store.read()
        val food = start.categories.first { it.name == "Food" }.id
        val transport = start.categories.first { it.name == "Transport" }.id
        val incomeCat = start.categories.first { it.type == Type.INCOME }.id
        val today = now().toLocalDate()
        val d = today.toEpochDay()

        val usdAcc = Account("USD Wallet", Kind.BANK, 0L, d - 30)
        var fx = start.fx.add(Quote("USD", d - 30, "120.00"), 2)
        var seeded = start.save(usdAcc).copy(fx = fx).denominate(usdAcc.id, "USD")

        val normalExp = Entry(store.cash.id, Type.EXPENSE, 10_000L, d, 500, food, note = "Normal")
        val splitExp = Entry(store.cash.id, Type.EXPENSE, 10_000L, d, 510, food, split = mapOf(food to 6_000L, transport to 4_000L), note = "Split")
        val transfer = Entry(store.bank.id, Type.TRANSFER, 50_000L, d, 520, destination = store.cash.id, fee = 1_000L, note = "Transfer")
        val refundedPurchase = Entry(store.cash.id, Type.EXPENSE, 20_000L, d, 530, food, note = "Has refund")
        val refund = Entry(store.cash.id, Type.REFUND, 5_000L, d, 540, food, purchase = refundedPurchase.id, note = "Partial refund")
        val fxIncome = seeded.foreign(Foreign(usdAcc.id, "USD", "100.00", d, Type.INCOME, category = incomeCat, note = "FX funding"))
        val fxExp = seeded.foreign(Foreign(usdAcc.id, "USD", "10.00", d, Type.EXPENSE, category = food, note = "FX expense"))

        seeded = seeded.post(normalExp).post(splitExp).post(transfer).post(refundedPurchase).post(refund).post(fxIncome).post(fxExp)
        store.commit(0, seeded)
        val snap = store.read()

        // 1. Mixed batch with one valid expense + one split expense trying category change -> preview flags 1 error, commit changes ZERO rows
        val splitCatPatch = BulkPatch(
            targets = listOf(BulkTarget(normalExp.id, 0), BulkTarget(splitExp.id, 0)),
            category = transport
        )
        val splitPreview = json.decodeFromString<BulkPreviewResponse>(
            api.previewBulkEdit(Json.encodeToString(Mutation(id(), snap.sequence, action = "bulkPreview", bulk = splitCatPatch)))
        )
        assertEquals(1, splitPreview.eligibleCount)
        assertEquals(1, splitPreview.errorCount)
        assertThrows(IllegalArgumentException::class.java) {
            api.submit(Json.encodeToString(Mutation(id(), snap.sequence, action = "bulkPatch", bulk = splitCatPatch)))
        }
        assertEquals(snap, store.read())

        // 2. Transfer: setting source account == destination rejected; setting category rejected; moving to different BDT bank allowed
        val sameDestPatch = BulkPatch(listOf(BulkTarget(transfer.id, 0)), account = store.cash.id)
        assertThrows(IllegalArgumentException::class.java) {
            api.submit(Json.encodeToString(Mutation(id(), snap.sequence, action = "bulkPatch", bulk = sameDestPatch)))
        }
        val transferCatPatch = BulkPatch(listOf(BulkTarget(transfer.id, 0)), category = transport)
        assertThrows(IllegalArgumentException::class.java) {
            api.submit(Json.encodeToString(Mutation(id(), snap.sequence, action = "bulkPatch", bulk = transferCatPatch)))
        }

        // 3. Linked refund & purchase with linked refund cannot change account/category
        val refundAccPatch = BulkPatch(listOf(BulkTarget(refund.id, 0)), account = store.bank.id)
        assertThrows(IllegalArgumentException::class.java) {
            api.submit(Json.encodeToString(Mutation(id(), snap.sequence, action = "bulkPatch", bulk = refundAccPatch)))
        }
        val purchaseCatPatch = BulkPatch(listOf(BulkTarget(refundedPurchase.id, 0)), category = transport)
        assertThrows(IllegalArgumentException::class.java) {
            api.submit(Json.encodeToString(Mutation(id(), snap.sequence, action = "bulkPatch", bulk = purchaseCatPatch)))
        }

        // 4. Foreign-currency entry rejects account/date change (and BDT entry rejects moving to USD account), but allows tag-only update
        val fxAccPatch = BulkPatch(listOf(BulkTarget(fxExp.id, 0)), account = store.bank.id)
        assertThrows(IllegalArgumentException::class.java) {
            api.submit(Json.encodeToString(Mutation(id(), snap.sequence, action = "bulkPatch", bulk = fxAccPatch)))
        }
        val moveToUsdPatch = BulkPatch(listOf(BulkTarget(normalExp.id, 0)), account = usdAcc.id)
        assertThrows(IllegalArgumentException::class.java) {
            api.submit(Json.encodeToString(Mutation(id(), snap.sequence, action = "bulkPatch", bulk = moveToUsdPatch)))
        }
        val fxTagPatch = BulkPatch(listOf(BulkTarget(fxExp.id, 0)), tagMode = TagPatchMode.ADD, tags = "fx-checked")
        assertEquals("committed", api.submit(Json.encodeToString(Mutation(id(), snap.sequence, action = "bulkPatch", bulk = fxTagPatch))))
        assertTrue("fx-checked" in store.read().posted.single { it.id == fxExp.id }.tags)

        // 5. Stale entry version (version 0 after fxExp advanced to version 1) rejected with Conflict
        val staleVersionPatch = BulkPatch(listOf(BulkTarget(normalExp.id, 0), BulkTarget(fxExp.id, 0)), tagMode = TagPatchMode.ADD, tags = "stale")
        assertThrows(Conflict::class.java) {
            api.submit(Json.encodeToString(Mutation(id(), store.read().sequence, action = "bulkPatch", bulk = staleVersionPatch)))
        }
        assertFalse("stale" in store.read().posted.single { it.id == normalExp.id }.tags)
    }
}
