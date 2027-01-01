package dev.mint.bridge

import dev.mint.ledger.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

class AttachmentApiTest {

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    // Minimal valid synthetic file signatures
    private fun syntheticPng(tag: String): ByteArray =
        byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + "IHDR-$tag".toByteArray()

    private fun syntheticJpeg(tag: String): ByteArray =
        byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + "JFIF-$tag".toByteArray()

    private fun syntheticWebp(tag: String): ByteArray =
        "RIFF".toByteArray() + byteArrayOf(0x10, 0, 0, 0) + "WEBP".toByteArray() + tag.toByteArray()

    private fun syntheticPdf(tag: String): ByteArray =
        "%PDF-1.4\n% synthetic receipt $tag\n%%EOF\n".toByteArray()

    @Test
    fun uploadDownloadReplaceDeleteAndBackupRestoreHashIntegrity() {
        val dir = Files.createTempDirectory("mint-m1-receipts").toFile()
        val restoreDir = Files.createTempDirectory("mint-m1-restore").toFile()
        try {
            val store = Memory()
            val receipts = Receipts(dir)
            val api = LedgerApi(store, receipts = receipts)
            val start = store.read()
            val sessionA = "session-token-alpha-123456"
            val draft1 = "draft-create-0001"

            val pngBytes = syntheticPng("receipt-v1")
            val pngHash = sha256(pngBytes)
            val pdfBytes = syntheticPdf("invoice-v1")
            val pdfHash = sha256(pdfBytes)

            val stagedPng = api.stageAttachment(sessionA, draft1, "folder/../../receipt_v1.png", "image/png", pngBytes.copyOf())
            val stagedPdf = api.stageAttachment(sessionA, draft1, "invoice.pdf", "application/pdf", pdfBytes.copyOf())
            assertEquals("receipt_v1.png", stagedPng.name)
            assertEquals("image/png", stagedPng.mediaType)
            assertEquals(pngBytes.size.toLong(), stagedPng.size)

            // Preview staged upload before commit
            val (preInfo, preBytes) = api.downloadAttachment(sessionA, stagedPng.id, entryId = null, draftKey = draft1)
            assertEquals(stagedPng.id, preInfo.id)
            assertEquals(pngHash, sha256(preBytes))

            // Commit new transaction with both staged attachments
            val row = Line(
                type = Type.EXPENSE,
                day = now().toLocalDate().toString(),
                time = "12:15",
                account = store.cash.id,
                amount = "450.00",
                category = start.categories.first().id,
                note = "With receipts",
                attachmentIds = listOf(stagedPng.id, stagedPdf.id),
                draftKey = draft1
            )
            val createMutation = Mutation(id(), 0, rows = listOf(row))
            val createJson = Json.encodeToString(createMutation)
            assertEquals("committed", api.submit(createJson, sessionA))
            // Idempotent retry must replay cleanly even after staged IDs were consumed
            assertEquals("replayed", api.submit(createJson, sessionA))

            val savedEntry = store.read().posted.single()
            assertEquals(2, savedEntry.attachments.size)
            val snap = api.snapshot()
            assertTrue(stagedPng.id in snap)
            assertTrue(stagedPdf.id in snap)
            // Secrets must never appear in desktop snapshot or upload metadata
            savedEntry.attachments.forEach { att ->
                assertFalse("Attachment secret leaked into snapshot", att.secret in snap)
                assertFalse("Attachment secret leaked into AttachmentInfo", att.secret in api.encodeAttachmentInfo(stagedPng))
            }

            // Download committed attachments and verify exact SHA-256 hashes
            val (_, dlPng) = api.downloadAttachment(sessionA, stagedPng.id, entryId = savedEntry.id)
            val (_, dlPdf) = api.downloadAttachment(sessionA, stagedPdf.id, entryId = savedEntry.id)
            assertEquals(pngHash, sha256(dlPng))
            assertEquals(pdfHash, sha256(dlPdf))

            // Backup & restore round-trip preserves encrypted attachments and exact hashes
            val pass = "synthetic-backup-pass".toCharArray()
            val backupBytes = Vault.export(receipts.pack(store.read().portable()), pass)
            val restoredReceipts = Receipts(restoreDir)
            val restoredBook = restoredReceipts.stage(Vault.inspect(backupBytes, pass).portable())
            assertEquals(2, restoredBook.files().size)
            val restoredPng = restoredBook.files().single { it.id == stagedPng.id }
            val restoredPdf = restoredBook.files().single { it.id == stagedPdf.id }
            assertEquals(pngHash, sha256(restoredReceipts.read(restoredPng)))
            assertEquals(pdfHash, sha256(restoredReceipts.read(restoredPdf)))

            // Replace PNG with JPEG on existing entry; verify v2 attached and unused staged file cleaned up
            val editDraftKey = savedEntry.id
            val jpegBytes = syntheticJpeg("receipt-v2")
            val jpegHash = sha256(jpegBytes)
            val stagedJpeg = api.stageAttachment(sessionA, editDraftKey, "receipt_v2.jpg", "image/jpeg", jpegBytes.copyOf())
            val unusedWebp = api.stageAttachment(sessionA, editDraftKey, "abandoned.webp", "image/webp", syntheticWebp("unused"))
            assertTrue("Staged file should exist on disk before commit", File(dir, unusedWebp.id).isFile)

            val replaceRow = row.copy(
                id = savedEntry.id,
                version = savedEntry.version,
                attachmentIds = listOf(stagedJpeg.id, stagedPdf.id),
                draftKey = editDraftKey
            )
            assertEquals("committed", api.submit(Json.encodeToString(Mutation(id(), 1, rows = listOf(replaceRow))), sessionA))
            val replaced = store.read().posted.single()
            assertEquals(listOf(stagedJpeg.id, stagedPdf.id), replaced.attachments.map { it.id })
            assertEquals(jpegHash, sha256(api.downloadAttachment(sessionA, stagedJpeg.id, entryId = replaced.id).second))
            assertFalse("Unused staged attachment must be cleaned up after draft commit", File(dir, unusedWebp.id).isFile)

            // Save-and-continue: new entry with no attachmentIds does not inherit old attachments
            val nextRow = row.copy(id = "", version = -1, note = "Second entry", attachmentIds = null, draftKey = "draft-create-0002")
            assertEquals("committed", api.submit(Json.encodeToString(Mutation(id(), 2, rows = listOf(nextRow))), sessionA))
            val secondEntry = store.read().posted.single { it.note == "Second entry" }
            assertTrue(secondEntry.attachments.isEmpty())

            // Delete all attachments from replaced entry
            val deleteRow = replaceRow.copy(version = replaced.version, attachmentIds = emptyList(), draftKey = editDraftKey)
            assertEquals("committed", api.submit(Json.encodeToString(Mutation(id(), 3, rows = listOf(deleteRow))), sessionA))
            val afterDelete = store.read().posted.single { it.id == savedEntry.id }
            assertTrue(afterDelete.attachments.isEmpty())
            // Original history versions still retain prior attachment metadata
            assertTrue(store.read().history.any { it.id == savedEntry.id && it.attachments.any { a -> a.id == stagedPng.id } })
        } finally {
            dir.deleteRecursively()
            restoreDir.deleteRecursively()
        }
    }

    @Test
    fun enforcesSessionIsolationSimultaneousDraftsValidationLockStaleRevisionAndCleanup() {
        val dir = Files.createTempDirectory("mint-m1-security").toFile()
        try {
            val store = Memory()
            val receipts = Receipts(dir)
            var unlocked = true
            val api = LedgerApi(store, canWrite = { unlocked }, receipts = receipts)
            val start = store.read()
            val sessionA = "session-alpha-999999"
            val sessionB = "session-beta-888888"

            // Reject spoofed HTML disguised as image/png, unsupported MIME, and empty/oversized payloads
            assertThrows(IllegalArgumentException::class.java) {
                api.stageAttachment(sessionA, "draft-bad-01", "evil.png", "image/png", "<html><script>alert(1)</script></html>".toByteArray())
            }
            assertThrows(IllegalArgumentException::class.java) {
                api.stageAttachment(sessionA, "draft-bad-01", "page.html", "text/html", "<html>hi</html>".toByteArray())
            }
            assertThrows(IllegalArgumentException::class.java) {
                api.stageAttachment(sessionA, "draft-bad-01", "empty.txt", "text/plain", ByteArray(0))
            }
            assertThrows(IllegalArgumentException::class.java) {
                api.stageAttachment(sessionA, "draft-bad-01", "too-big.txt", "text/plain", ByteArray(Receipts.maxFile + 1) { 'a'.code.toByte() })
            }

            // Stage in session A for draft-1 and draft-2 simultaneously
            val att1 = api.stageAttachment(sessionA, "draft-one-01", "one.txt", "text/plain", "Receipt #1".toByteArray())
            val att2 = api.stageAttachment(sessionA, "draft-two-02", "two.txt", "text/plain", "Receipt #2".toByteArray())
            assertTrue(File(dir, att1.id).isFile)
            assertTrue(File(dir, att2.id).isFile)

            // Cross-session download and commit must fail
            assertThrows(IllegalArgumentException::class.java) {
                api.downloadAttachment(sessionB, att1.id, entryId = null, draftKey = "draft-one-01")
            }
            val baseRow = Line(
                type = Type.EXPENSE,
                day = now().toLocalDate().toString(),
                time = "10:00",
                account = store.cash.id,
                amount = "100.00",
                category = start.categories.first().id,
                note = "Isolation check"
            )
            assertThrows(IllegalArgumentException::class.java) {
                api.submit(Json.encodeToString(Mutation(id(), 0, rows = listOf(baseRow.copy(attachmentIds = listOf(att1.id), draftKey = "draft-one-01")))), sessionB)
            }
            // Cross-draft binding in same session must fail (att1 bound to draft-one-01, cannot attach to draft-two-02)
            assertThrows(IllegalArgumentException::class.java) {
                api.submit(Json.encodeToString(Mutation(id(), 0, rows = listOf(baseRow.copy(attachmentIds = listOf(att1.id), draftKey = "draft-two-02")))), sessionA)
            }

            // Commit draft-1 properly
            assertEquals(
                "committed",
                api.submit(Json.encodeToString(Mutation(id(), 0, rows = listOf(baseRow.copy(attachmentIds = listOf(att1.id), draftKey = "draft-one-01")))), sessionA)
            )
            val saved = store.read().posted.single()

            // Stale revision during replacement preserves original transaction & attachment
            val attReplace = api.stageAttachment(sessionA, saved.id, "v2.txt", "text/plain", "Replacement".toByteArray())
            assertThrows(Conflict::class.java) {
                api.submit(
                    Json.encodeToString(Mutation(id(), 0, rows = listOf(baseRow.copy(id = saved.id, version = saved.version, attachmentIds = listOf(attReplace.id), draftKey = saved.id)))),
                    sessionA
                )
            }
            assertEquals(listOf(att1.id), store.read().posted.single().attachments.map { it.id })

            // Lock blocks upload, download, and commit while preserving existing attachment
            unlocked = false
            assertThrows(IllegalStateException::class.java) {
                api.stageAttachment(sessionA, "draft-locked-01", "x.txt", "text/plain", "abc".toByteArray())
            }
            assertThrows(IllegalStateException::class.java) {
                api.downloadAttachment(sessionA, att1.id, entryId = saved.id)
            }
            assertThrows(IllegalStateException::class.java) {
                api.submit(
                    Json.encodeToString(Mutation(id(), 1, rows = listOf(baseRow.copy(id = saved.id, version = saved.version, attachmentIds = listOf(attReplace.id), draftKey = saved.id)))),
                    sessionA
                )
            }
            assertEquals(listOf(att1.id), store.read().posted.single().attachments.map { it.id })

            // Unlock and test explicit discard + session revocation cleanup
            unlocked = true
            assertTrue(api.discardAttachment(sessionA, "draft-two-02", att2.id))
            assertFalse("Discarded staged file must be removed from disk", File(dir, att2.id).isFile)

            api.cleanupSessionAttachments(sessionA)
            assertFalse("Uncommitted staged file must be removed on session revoke", File(dir, attReplace.id).isFile)
            assertTrue("Committed attachment must NEVER be deleted on session revoke", File(dir, att1.id).isFile)

            // Total 12 MiB limit enforced across committed + staged
            val chunk = ByteArray(4 * 1024 * 1024) { 'x'.code.toByte() } // exactly 4 MiB valid text/plain
            api.stageAttachment(sessionB, "draft-big-01", "c1.txt", "text/plain", chunk.copyOf())
            api.stageAttachment(sessionB, "draft-big-01", "c2.txt", "text/plain", chunk.copyOf())
            assertThrows(IllegalArgumentException::class.java) {
                // Already 8 MiB staged + att1 committed (> 0) -> another 4 MiB exceeds 12 MiB total
                api.stageAttachment(sessionB, "draft-big-01", "c3.txt", "text/plain", chunk.copyOf())
            }
            api.cleanupSessionAttachments(sessionB)
        } finally {
            dir.deleteRecursively()
        }
    }
}
