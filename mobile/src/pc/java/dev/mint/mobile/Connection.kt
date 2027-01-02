package dev.mint.mobile

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import dev.mint.ledger.archive

fun pcUpdated() { Desktop.server?.changed() }
fun endPc(context: Context) {
    Desktop.server?.revoke()
    context.stopService(Intent(context, Desktop::class.java))
}

@Composable fun ObservePc(vm: MintModel) {
    if (vm.book != null) vm.certificateUri?.let { ImportIdentity(vm, it) }
    DisposableEffect(vm) { Desktop.observer = { vm.external() }; onDispose { Desktop.observer = null } }
}

@Composable fun PcSettings(vm: MintModel) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val running = Desktop.server != null
    MintCard {
        MintListRow(
            title = "PC Manager",
            subtitle = if (running) Desktop.status else "Connect desktop browser over private Wi-Fi",
            badge = if (running) "Active" else null,
            glyph = MintGlyph.LAPTOP,
            onClick = { open = true }
        )
    }
    if (!open) return
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (!it) vm.error = "Enable notifications to show the active PC session"
    }
    var password by remember { mutableStateOf("") }
    var invite by remember { mutableStateOf("") }
    var status by remember { mutableStateOf(Desktop.status) }
    var pending by remember { mutableStateOf<String?>(null) }
    var clients by remember { mutableStateOf(emptyList<String>()) }
    var selected by remember { mutableStateOf("") }
    var received by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            val server = Desktop.server
            active = server != null
            status = Desktop.status
            pending = server?.waiting()
            clients = server?.connected().orEmpty()
            received = server?.uploaded(selected) != null
            if (!active || pending != null) invite = ""
            delay(700)
        }
    }
    Sheet({ open = false }) {
        Heading("PC Manager")
        Small(status)
        if (!active) {
            Small("Use only a private Wi-Fi network. Install your test HTTPS identity first. Sessions stop on screen off or after 15 minutes.")
            val activity = androidx.activity.compose.LocalActivity.current as MainActivity
            MintOutlineButton("Import encrypted HTTPS identity", { activity.chooseIdentity() }, full)
            MintField("Certificate password", password, { password = it }, password = true)
            MintButton(
                text = "Start on Wi-Fi",
                onClick = {
                    if (!ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
                        if (Build.VERSION.SDK_INT >= 33) notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        else vm.error = "Enable notifications first"
                    } else {
                        Desktop.password = password.toCharArray()
                        password = ""
                        try { ctx.startForegroundService(Intent(ctx, Desktop::class.java)) }
                        catch (_: Exception) { Desktop.password?.fill(' '); Desktop.password = null; vm.error = "Cannot start PC Manager" }
                    }
                },
                enabled = password.isNotEmpty(),
                modifier = full
            )
        } else {
            Small("Open the displayed HTTPS address. Verify the browser certificate and match the request below.")
            if (invite.isNotBlank()) Heading(invite)
            MintButton("Invite for 60 seconds", { invite = runCatching { Desktop.server?.invite() }.getOrNull().orEmpty() }, full, enabled = clients.size < 2)
            pending?.let { label ->
                Panel {
                    Text("Approve $label?", color = mint.text, fontWeight = FontWeight.SemiBold)
                    Row(full, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MintButton("Approve", { Desktop.server?.decide(label, true) }, Modifier.weight(1f))
                        MintOutlineButton("Deny", { Desktop.server?.decide(label, false) }, Modifier.weight(1f), danger = true)
                    }
                }
            }
            clients.forEach { client ->
                MintDivider()
                PairRow(client, "Revoke") { Desktop.server?.disconnect(client) }
                MintOutlineButton("Backup transfer", { selected = if (selected == client) "" else client }, full)
                if (selected == client) key(client) { BackupAccess(vm, client, received) { open = false } }
            }
            MintOutlineButton("Stop PC Manager", { endPc(ctx) }, full, danger = true)
        }
    }
}

@Composable private fun BackupAccess(vm: MintModel, client: String, ready: Boolean, close: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    val server = Desktop.server ?: return
    Small("One encrypted transfer for $client within 60 seconds. Never enter the backup password on PC.")
    if (ready) {
        MintButton("Inspect received backup", { server.uploaded(client, true)?.let { vm.receiveBackup(it); close() } }, full)
    } else {
        MintField("New backup password", password, { password = it }, password = true)
        MintField("Repeat password", repeat, { repeat = it }, password = true)
        MintButton(
            text = "Allow encrypted download",
            onClick = {
                working = true
                scope.launch {
                    val pass = password.toCharArray()
                    try {
                        val bytes = withContext(Dispatchers.IO) {
                            dev.mint.ledger.Receipts(java.io.File(ctx.filesDir, "receipts")).archive(Storage(ctx).read(), pass)
                        }
                        server.authorizeBackup(client, bytes)
                        password = ""; repeat = ""
                        vm.error = "Download the backup on the selected PC within 60 seconds."
                    } catch (_: Exception) { vm.error = "Could not prepare backup. Check storage and connection." }
                    finally { pass.fill(' '); working = false }
                }
            },
            enabled = !working && password.length in 10..256 && password == repeat,
            loading = working,
            modifier = full
        )
        MintOutlineButton(
            text = "Allow one restore upload",
            onClick = {
                runCatching { server.authorizeBackup(client, null) }
                    .onSuccess { vm.error = "Send an encrypted backup from PC within 60 seconds." }
                    .onFailure { vm.error = "Session expired" }
            },
            enabled = !working,
            modifier = full
        )
    }
}
