package dev.mint.bridge

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.security.KeyStore
import java.time.Duration
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory

/**
 * Real-TLS integration and threat-scenario suite for PcServer pairing, Origin/Host checks,
 * challenge rate-limit/expiry, session cap, lock/idle/revocation enforcement, and bounded
 * remembered-device enrollment (without ever bypassing TLS certificate verification).
 */
class PcServerSecurityTest {

    private fun disposableKeystore(dir: File, password: CharArray): Pair<KeyStore, SSLContext> {
        val p12 = File(dir, "test-server.p12")
        val keytool = File(System.getProperty("java.home"), "bin/keytool" + if (System.getProperty("os.name").startsWith("Win")) ".exe" else "")
        val proc = ProcessBuilder(
            keytool.absolutePath,
            "-genkeypair",
            "-alias", "minttest",
            "-keyalg", "RSA",
            "-keysize", "2048",
            "-storetype", "PKCS12",
            "-keystore", p12.absolutePath,
            "-storepass", String(password),
            "-keypass", String(password),
            "-dname", "CN=127.0.0.1",
            "-ext", "SAN=ip:127.0.0.1",
            "-validity", "1"
        ).redirectErrorStream(true).start()
        val out = proc.inputStream.bufferedReader().readText()
        require(proc.waitFor() == 0) { "keytool failed: $out" }

        val ks = KeyStore.getInstance("PKCS12")
        p12.inputStream().use { ks.load(it, password) }

        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(ks)
        val ssl = SSLContext.getInstance("TLSv1.2")
        ssl.init(null, tmf.trustManagers, null)
        return ks to ssl
    }

    private fun post(
        ssl: SSLContext,
        port: Int,
        path: String,
        headers: Map<String, String> = emptyMap(),
        origin: String? = "https://127.0.0.1:$port",
        body: String = ""
    ): Pair<Int, String> {
        val client = HttpClient.newBuilder()
            .sslContext(ssl)
            .connectTimeout(Duration.ofSeconds(5))
            .build()
        val reqBuilder = HttpRequest.newBuilder()
            .uri(URI.create("https://127.0.0.1:$port$path"))
            .timeout(Duration.ofSeconds(5))
            .POST(HttpRequest.BodyPublishers.ofString(body))
        if (origin != null) reqBuilder.header("Origin", origin)
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        val res = client.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString())
        return res.statusCode() to res.body()
    }

    @Test
    fun enforcesOriginRateLimitExpiryLockRevocationAndBoundedRememberedDeviceTrust() {
        val dir = Files.createTempDirectory("mint-m6-tls").toFile()
        val password = "test-p12-password".toCharArray()
        var server: PcServer? = null
        try {
            val (ks, ssl) = disposableKeystore(dir, password)
            val port = ServerSocket(0).use { it.localPort }
            var unlocked = true
            val store = Memory()
            server = PcServer(
                address = "127.0.0.1",
                port = port,
                keys = ks,
                password = password,
                idleMs = 60_000L,
                available = { unlocked },
                api = LedgerApi(store) { unlocked },
                asset = { null },
                inviteTtlMs = 5_000L,
                trustedTtlMs = 300L
            )
            server.start()

            // 1. Spoofed or missing Origin rejected with 403
            val validCode = server.invite()
            assertEquals(403, post(ssl, port, "/pair", mapOf("X-Code" to validCode), origin = "https://evil.example").first)
            assertEquals(403, post(ssl, port, "/pair", mapOf("X-Code" to validCode), origin = null).first)

            // 2. Wrong invite codes exhaust 5-attempt limit and lock out even the original code
            repeat(5) {
                assertEquals(403, post(ssl, port, "/pair", mapOf("X-Code" to "00000000")).first)
            }
            assertEquals(403, post(ssl, port, "/pair", mapOf("X-Code" to validCode)).first)

            // 3. Denial blocks approval cleanly
            val deniedCode = server.invite()
            val (pairStatus, pendingToken) = post(ssl, port, "/pair", mapOf("X-Code" to deniedCode))
            assertEquals(200, pairStatus)
            val waitingLabel = requireNotNull(server.waiting())
            server.decide(waitingLabel, accept = false)
            assertEquals(403, post(ssl, port, "/approval", mapOf("Authorization" to "Bearer $pendingToken")).first)

            // 4. Approved pairing -> reads /v1/book, enrolls remembered device, respects lock & revoke
            val goodCode = server.invite()
            val (_, reqToken) = post(ssl, port, "/pair", mapOf("X-Code" to goodCode))
            val label = requireNotNull(server.waiting())
            assertEquals("waiting", post(ssl, port, "/approval", mapOf("Authorization" to "Bearer $reqToken")).second)
            server.decide(label, accept = true)
            val (appStatus, sessionToken) = post(ssl, port, "/approval", mapOf("Authorization" to "Bearer $reqToken"))
            assertEquals(200, appStatus)
            assertNotEquals("waiting", sessionToken)

            val (bookStatus, bookBody) = post(ssl, port, "/v1/book", mapOf("Authorization" to "Bearer $sessionToken"))
            assertEquals(200, bookStatus)
            assertTrue(bookBody.contains("\"sequence\""))

            // Enroll remembered device with bounded TTL (300ms in this test)
            val reconnectToken = server.enrollTrusted(label)
            assertEquals(listOf(label), server.trustedDevices())

            // Ending session invalidates sessionToken immediately
            assertEquals(200, post(ssl, port, "/end", mapOf("Authorization" to "Bearer $sessionToken")).first)
            assertEquals(403, post(ssl, port, "/v1/book", mapOf("Authorization" to "Bearer $sessionToken")).first)

            // Lock blocks reconnect even with valid remembered-device token
            unlocked = false
            assertEquals(403, post(ssl, port, "/reconnect", mapOf("Authorization" to "Bearer $reconnectToken")).first)
            unlocked = true

            // Reconnect succeeds while unlocked and within bounded TTL
            val (recStatus, nextSession) = post(ssl, port, "/reconnect", mapOf("Authorization" to "Bearer $reconnectToken"))
            assertEquals(200, recStatus)
            assertEquals(200, post(ssl, port, "/v1/book", mapOf("Authorization" to "Bearer $nextSession")).first)

            // Per-device revocation invalidates BOTH remembered trust and active session immediately
            server.revokeTrusted(label)
            assertTrue(server.trustedDevices().isEmpty())
            assertEquals(403, post(ssl, port, "/v1/book", mapOf("Authorization" to "Bearer $nextSession")).first)
            assertEquals(403, post(ssl, port, "/reconnect", mapOf("Authorization" to "Bearer $reconnectToken")).first)

            // Re-pair and verify bounded TTL expiry automatically drops remembered device
            val c2 = server.invite()
            val (_, r2) = post(ssl, port, "/pair", mapOf("X-Code" to c2))
            val l2 = requireNotNull(server.waiting())
            server.decide(l2, accept = true)
            val (_, s2) = post(ssl, port, "/approval", mapOf("Authorization" to "Bearer $r2"))
            val rt2 = server.enrollTrusted(l2)
            assertEquals(200, post(ssl, port, "/end", mapOf("Authorization" to "Bearer $s2")).first)
            Thread.sleep(360)
            assertEquals(403, post(ssl, port, "/reconnect", mapOf("Authorization" to "Bearer $rt2")).first)
            assertTrue(server.trustedDevices().isEmpty())
        } finally {
            server?.stop()
            password.fill(' ')
            dir.deleteRecursively()
        }
    }

    @Test
    fun repeatedReconnectReplacesPriorSessionWithoutDuplicatesAndSupportsBackupAndRevocation() {
        val dir = Files.createTempDirectory("mint-m6-reconnect-dedup").toFile()
        val password = "test-p12-password".toCharArray()
        var server: PcServer? = null
        try {
            val (ks, ssl) = disposableKeystore(dir, password)
            val port = ServerSocket(0).use { it.localPort }
            val store = Memory()
            server = PcServer(
                address = "127.0.0.1",
                port = port,
                keys = ks,
                password = password,
                idleMs = 60_000L,
                available = { true },
                api = LedgerApi(store) { true },
                asset = { null },
                inviteTtlMs = 5_000L,
                trustedTtlMs = 60_000L
            )
            server.start()

            // Pair device A and enroll remembered trust
            val codeA = server.invite()
            val (_, reqA) = post(ssl, port, "/pair", mapOf("X-Code" to codeA))
            val labelA = requireNotNull(server.waiting())
            server.decide(labelA, accept = true)
            val (_, sessionA0) = post(ssl, port, "/approval", mapOf("Authorization" to "Bearer $reqA"))
            val reconnectTokenA = server.enrollTrusted(labelA)

            // End initial session
            assertEquals(200, post(ssl, port, "/end", mapOf("Authorization" to "Bearer $sessionA0")).first)
            assertTrue(server.connected().isEmpty())

            // Call /reconnect twice in a row with the same remembered-device token (retry / duplicate tab)
            val (status1, sessionA1) = post(ssl, port, "/reconnect", mapOf("Authorization" to "Bearer $reconnectTokenA"))
            assertEquals(200, status1)
            val (status2, sessionA2) = post(ssl, port, "/reconnect", mapOf("Authorization" to "Bearer $reconnectTokenA"))
            assertEquals(200, status2)
            assertNotEquals(sessionA1, sessionA2)

            // Only one active session must exist for labelA; prior sessionA1 is revoked immediately
            assertEquals(listOf(labelA), server.connected())
            assertEquals(403, post(ssl, port, "/v1/book", mapOf("Authorization" to "Bearer $sessionA1")).first)
            assertEquals(200, post(ssl, port, "/v1/book", mapOf("Authorization" to "Bearer $sessionA2")).first)

            // Backup authorization must succeed cleanly without duplicate-label crash
            server.authorizeBackup(labelA, null)

            // Session cap must NOT be exhausted by repeated reconnect: a second distinct device B can still pair
            val codeB = server.invite()
            val (_, reqB) = post(ssl, port, "/pair", mapOf("X-Code" to codeB))
            val labelB = requireNotNull(server.waiting())
            server.decide(labelB, accept = true)
            val (appB, sessionB) = post(ssl, port, "/approval", mapOf("Authorization" to "Bearer $reqB"))
            assertEquals(200, appB)
            assertEquals(2, server.connected().size)

            // Reconnecting device A again while 2 sessions are active still replaces A cleanly (does not falsely hit cap)
            val (status3, sessionA3) = post(ssl, port, "/reconnect", mapOf("Authorization" to "Bearer $reconnectTokenA"))
            assertEquals(200, status3)
            assertEquals(2, server.connected().size)
            assertEquals(403, post(ssl, port, "/v1/book", mapOf("Authorization" to "Bearer $sessionA2")).first)
            assertEquals(200, post(ssl, port, "/v1/book", mapOf("Authorization" to "Bearer $sessionA3")).first)

            // Revoking device A disconnects A's latest session + trust while leaving device B intact
            server.revokeTrusted(labelA)
            assertEquals(listOf(labelB), server.connected())
            assertEquals(403, post(ssl, port, "/v1/book", mapOf("Authorization" to "Bearer $sessionA3")).first)
            assertEquals(403, post(ssl, port, "/reconnect", mapOf("Authorization" to "Bearer $reconnectTokenA")).first)
            assertEquals(200, post(ssl, port, "/v1/book", mapOf("Authorization" to "Bearer $sessionB")).first)
        } finally {
            server?.stop()
            password.fill(' ')
            dir.deleteRecursively()
        }
    }
}
