package dev.mint.mobile

import android.content.Context
import android.net.Uri
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal fun identity(keys: KeyStore): X509Certificate {
    val key = keys.aliases().toList().single { keys.isKeyEntry(it) }
    val certificate = keys.getCertificate(key) as X509Certificate
    certificate.checkValidity()
    require(certificate.basicConstraints < 0 && certificate.extendedKeyUsage?.contains("1.3.6.1.5.5.7.3.1") == true)
    return certificate
}

private fun loadIdentity(c: Context, uri: Uri): ByteArray {
    val out = ByteArrayOutputStream()
    requireNotNull(c.contentResolver.openInputStream(uri)).use { input ->
        val buffer = ByteArray(4096)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(count + out.size() <= 65536)
            out.write(buffer, 0, count)
        }
    }
    return out.toByteArray()
}

@Composable fun ImportIdentity(vm: MintModel, uri: Uri) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var fingerprint by remember { mutableStateOf("") }
    var verified by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    LaunchedEffect(uri) {
        try { fingerprint = withContext(Dispatchers.IO) { hash(loadIdentity(context, uri)) } }
        catch (_: Exception) { vm.certificateUri = null; vm.error = "Choose a valid identity file." }
    }
    Sheet({ if (!working) vm.certificateUri = null }) {
        Heading("Verify PC Manager identity")
        Small("Compare the complete phone file SHA-256 with your private computer before replacing the current identity.")
        Panel { Text(fingerprint, color = mint.text) }
        Check("The fingerprints match", verified) { verified = it }
        MintField("Identity password", password, { password = it }, password = true)
        MintButton(
            text = "Install encrypted identity",
            onClick = {
                working = true
                val pass = password.toCharArray()
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            val bytes = loadIdentity(context, uri)
                            require(hash(bytes) == fingerprint)
                            val store = KeyStore.getInstance("PKCS12")
                            store.load(bytes.inputStream(), pass)
                            identity(store)
                            check(Desktop.server == null && context.ready())
                            val tmp = File.createTempFile("identity", ".tmp", context.filesDir)
                            try {
                                tmp.outputStream().use { it.write(bytes); it.fd.sync() }
                                Files.move(tmp.toPath(), File(context.filesDir, "lab.p12").toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                            } finally { tmp.delete() }
                        }
                        vm.certificateUri = null
                        vm.error = "Identity saved. Start a session from PC Manager."
                    } catch (_: Exception) { vm.error = "Check the identity, expiry and password. Stop PC Manager before importing." }
                    finally { pass.fill(' '); working = false }
                }
            },
            enabled = verified && fingerprint.isNotEmpty() && !working && password.length >= 10,
            loading = working,
            modifier = full
        )
    }
}
