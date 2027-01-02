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

    @Test
    fun crashRecoverySweepsUncommittedStagedFilesAndPreservesCommittedAndDraftAttachments() {
        val dir = Files.createTempDirectory("mint-m1-crash-recovery").toFile()
        try {
            val store = Memory()
            val receipts = Receipts(dir)
            val apiBeforeCrash = LedgerApi(store, receipts = receipts)
            val start = store.read()
            val session = "session-crash-test-001"

            // 1. Committed historical attachment + active revision attachment
            val committedV1 = apiBeforeCrash.stageAttachment(session, "draft-commit-01", "v1.png", "image/png", syntheticPng("hist-v1"))
            val row = Line(
                type = Type.EXPENSE,
                day = now().toLocalDate().toString(),
                time = "11:00",
                account = store.cash.id,
                amount = "200.00",
                category = start.categories.first().id,
                note = "Committed with receipt",
                attachmentIds = listOf(committedV1.id),
                draftKey = "draft-commit-01"
            )
            assertEquals("committed", apiBeforeCrash.submit(Json.encodeToString(Mutation(id(), 0, rows = listOf(row))), session))
            val savedEntry = store.read().posted.single()
            // Replace with v2 so v1 stays only in historical revision
            val committedV2 = apiBeforeCrash.stageAttachment(session, savedEntry.id, "v2.pdf", "application/pdf", syntheticPdf("hist-v2"))
            assertEquals(
                "committed",
                apiBeforeCrash.submit(
                    Json.encodeToString(Mutation(id(), 1, rows = listOf(row.copy(id = savedEntry.id, version = savedEntry.version, attachmentIds = listOf(committedV2.id), draftKey = savedEntry.id)))),
                    session
                )
            )
            // Simulate a crash right after repo.commit() before clearStagedMarker ran by recreating a stale marker for v2
            File(dir, "${committedV2.id}.staged").writeText(committedV2.id)

            // 2. Active Android draft attachment (never marked as PC-staged)
            val mobileDraftAtt = receipts.add("mobile-draft.txt", "text/plain", "Phone draft receipt".toByteArray())
            val withMobileDraft = store.read().copy(
                draft = Form(Entry(store.cash.id, Type.EXPENSE, 5000, store.day, 700, start.categories.first().id, attachments = listOf(mobileDraftAtt)))
            )
            store.commit(store.read().sequence, withMobileDraft)

            // 3. Uncommitted PC upload after a crash and a possible in-flight phone temp file
            val orphan1 = apiBeforeCrash.stageAttachment(session, "draft-orphan-01", "orphan.png", "image/png", syntheticPng("orphan"))
            val strayTmp = File(dir, "mint12345.tmp").apply { writeText("partial") }
            assertTrue(File(dir, orphan1.id).isFile)
            assertTrue(File(dir, "${orphan1.id}.staged").isFile)

            // Simulate process restart with a brand-new LedgerApi (empty in-memory staged map)
            val apiAfterRestart = LedgerApi(store, receipts = Receipts(dir))
            val removed = apiAfterRestart.recoverStagedAttachments()
            assertEquals("Exactly one uncommitted orphan file should be swept", 1, removed)

            assertFalse("Orphan staged ciphertext must be deleted after restart", File(dir, orphan1.id).isFile)
            assertFalse("Orphan staged marker must be deleted after restart", File(dir, "${orphan1.id}.staged").isFile)
            assertTrue("A temp file may belong to a concurrent phone write and must be preserved", strayTmp.exists())

            assertTrue("Historical v1 attachment must be preserved", File(dir, committedV1.id).isFile)
            assertTrue("Committed v2 attachment must be preserved", File(dir, committedV2.id).isFile)
            assertFalse("Stale marker on committed v2 must be cleaned up", File(dir, "${committedV2.id}.staged").isFile)
            assertTrue("Active mobile draft attachment must be preserved", File(dir, mobileDraftAtt.id).isFile)
            // Verify committed file bytes still decrypt cleanly
            val v1Meta = store.read().history.first { it.attachments.any { a -> a.id == committedV1.id } }.attachments.single { it.id == committedV1.id }
            assertTrue(Receipts(dir).read(v1Meta).isNotEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun recoveryKeepsMarkerWhenStagedPathCannotBeRemoved() {
        val dir = Files.createTempDirectory("mint-m1-recovery-retry").toFile()
        try {
            val receipts = Receipts(dir)
            val attachment = receipts.addStaged("retry.txt", "text/plain", "retry".toByteArray())
            val data = File(dir, attachment.id)
            assertTrue(data.delete())
            assertTrue(data.mkdir()) // Simulate an unexpected path that cleanup cannot remove as a file.
            val marker = File(dir, "${attachment.id}.staged")
            assertFalse(receipts.removeUnreferenced(attachment.id, Memory().read()))
            assertTrue(marker.exists())
            receipts.sweepStagedOrphans(Memory().read())
            assertTrue(marker.exists())
            assertTrue(data.delete())
            receipts.sweepStagedOrphans(Memory().read())
            assertFalse(marker.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun shutdownWithUnavailableLedgerStopsServerAndPreservesCommittedFiles() {
        val dir = Files.createTempDirectory("mint-m1-shutdown").toFile()
        try {
            val base = Memory()
            var ledgerAvailable = true
            val gatedRepo = object : Repository {
                override fun read(): Book {
                    check(ledgerAvailable) { "Ledger locked / unavailable" }
                    return base.read()
                }
                override fun saveDraft(expected: Long, draft: Form) {
                    check(ledgerAvailable)
                    base.saveDraft(expected, draft)
                }
                override fun commit(expected: Long, next: Book): Book {
                    check(ledgerAvailable)
                    return base.commit(expected, next)
                }
            }
            val receipts = Receipts(dir)
            val api = LedgerApi(gatedRepo, receipts = receipts, canWrite = { ledgerAvailable })

            // Generate disposable TLS keystore via JDK keytool
            val pass = "test-pass-123".toCharArray()
            val p12 = File(dir, "server.p12")
            val keytool = File(System.getProperty("java.home"), "bin/keytool" + if (System.getProperty("os.name").startsWith("Win")) ".exe" else "")
            val proc = ProcessBuilder(
                keytool.absolutePath, "-genkeypair", "-alias", "mint", "-keyalg", "RSA", "-keysize", "2048",
                "-storetype", "PKCS12", "-keystore", p12.absolutePath, "-storepass", String(pass), "-keypass", String(pass),
                "-dname", "CN=127.0.0.1", "-ext", "SAN=ip:127.0.0.1", "-validity", "1"
            ).redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader().readText()
            require(proc.waitFor() == 0) { "keytool failed: $out" }
            val ks = java.security.KeyStore.getInstance("PKCS12")
            p12.inputStream().use { ks.load(it, pass) }
            val tmf = javax.net.ssl.TrustManagerFactory.getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm()).apply { init(ks) }
            val ssl = javax.net.ssl.SSLContext.getInstance("TLSv1.2").apply { init(null, tmf.trustManagers, null) }

            val port = java.net.ServerSocket(0).use { it.localPort }
            val server = PcServer("127.0.0.1", port, ks, pass, available = { ledgerAvailable }, api = api, asset = { null })
            server.start()
            try {
                // Pair a real HTTPS session
                val code = server.invite()
                val client = java.net.http.HttpClient.newBuilder().sslContext(ssl).build()
                fun req(path: String, headers: Map<String, String> = emptyMap()): Pair<Int, String> {
                    val b = java.net.http.HttpRequest.newBuilder(java.net.URI.create("https://127.0.0.1:$port$path"))
                        .POST(java.net.http.HttpRequest.BodyPublishers.noBody())
                    headers.forEach { (k, v) -> b.header(k, v) }
                    val r = client.send(b.build(), java.net.http.HttpResponse.BodyHandlers.ofString())
                    return r.statusCode() to r.body()
                }
                // Pair via raw TLS socket so Origin header is sent cleanly
                fun tlsPost(path: String, headers: Map<String, String>): Pair<Int, String> {
                    val sock = ssl.socketFactory.createSocket("127.0.0.1", port) as javax.net.ssl.SSLSocket
                    sock.use { s ->
                        val w = s.outputStream.bufferedWriter()
                        w.write("POST $path HTTP/1.1\r\nHost: 127.0.0.1:$port\r\nOrigin: https://127.0.0.1:$port\r\nContent-Length: 0\r\n")
                        headers.forEach { (k, v) -> w.write("$k: $v\r\n") }
                        w.write("\r\n")
                        w.flush()
                        val r = s.inputStream.bufferedReader()
                        val status = r.readLine().split(" ")[1].toInt()
                        var len = 0
                        while (true) {
                            val line = r.readLine() ?: break
                            if (line.isEmpty()) break
                            if (line.startsWith("Content-Length:", ignoreCase = true)) len = line.substringAfter(":").trim().toInt()
                        }
                        val buf = CharArray(len)
                        var read = 0
                        while (read < len) {
                            val n = r.read(buf, read, len - read)
                            if (n < 0) break
                            read += n
                        }
                        return status to String(buf, 0, read)
                    }
                }
                val (s1, pendingToken) = tlsPost("/pair", mapOf("X-Code" to code))
                assertEquals(200, s1)
                server.decide(requireNotNull(server.waiting()), true)
                val (s2, sessionToken) = tlsPost("/approval", mapOf("Authorization" to "Bearer $pendingToken"))
                assertEquals(200, s2)
                assertEquals(1, server.connected().size)

                // Commit one attachment and stage a second uncommitted attachment
                val committed = api.stageAttachment(sessionToken, "draft-keep-01", "keep.png", "image/png", syntheticPng("keep"))
                val row = Line(
                    type = Type.EXPENSE, day = now().toLocalDate().toString(), time = "09:30",
                    account = base.cash.id, amount = "150.00", category = base.read().categories.first().id,
                    note = "Keep on shutdown", attachmentIds = listOf(committed.id), draftKey = "draft-keep-01"
                )
                assertEquals("committed", api.submit(Json.encodeToString(Mutation(id(), 0, rows = listOf(row))), sessionToken))
                val uncommitted = api.stageAttachment(sessionToken, "draft-drop-02", "drop.png", "image/png", syntheticPng("drop"))

                // Simulate Desktop.onDestroy() / lock / Wi-Fi loss: storage becomes unavailable BEFORE revoke() & stop()
                ledgerAvailable = false
                try {
                    server.revoke()
                } finally {
                    server.stop()
                }
                assertFalse("HTTPS listener must be stopped even when ledger is unavailable", server.isAlive)
                assertTrue("Port must be immediately rebindable after shutdown", runCatching { java.net.ServerSocket(port).use { true } }.getOrDefault(false))
                assertTrue("Committed attachment must never be deleted when ledger is locked", File(dir, committed.id).isFile)
                assertTrue("Uncommitted attachment marker remains for safe sweep after unlock", File(dir, "${uncommitted.id}.staged").isFile)

                // After unlock and restart, new LedgerApi sweeps the uncommitted file safely
                ledgerAvailable = true
                val nextApi = LedgerApi(gatedRepo, receipts = Receipts(dir))
                assertEquals(1, nextApi.recoverStagedAttachments())
                assertFalse(File(dir, uncommitted.id).isFile)
                assertTrue(File(dir, committed.id).isFile)
            } finally {
                if (server.isAlive) server.stop()
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
