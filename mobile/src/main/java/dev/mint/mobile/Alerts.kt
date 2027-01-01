package dev.mint.mobile

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import dev.mint.ledger.*

object Alerts {
    private const val channel = "mint-reminders"
    private const val id = 7094
    fun prefs(c: Context) = c.getSharedPreferences("alerts", Context.MODE_PRIVATE)
    fun allowed(c: Context) = Build.VERSION.SDK_INT < 33 ||
        c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    // A notification failure must never roll back or retry an already committed payment.
    fun sync(c: Context, b: Book) {
        runCatching {
            val p = prefs(c)
            val manager = c.getSystemService(NotificationManager::class.java)
            val at = now()
            val items = if (p.getBoolean("enabled", false) && allowed(c) && manager.areNotificationsEnabled())
                b.reminders(at.toLocalDate()).filter { p.getBoolean(it.kind.name, true) } else emptyList()
            if (items.isEmpty() || inQuietHours(at.hour, p.getInt("start", 22), p.getInt("end", 8)) ||
                System.currentTimeMillis() < p.getLong("until", 0)
            ) {
                manager.cancel(id)
                if (items.isEmpty()) p.edit().remove("last").apply()
                return
            }
            val token = at.toLocalDate().toString() + items.map { it.key }.sorted().hashCode()
            if (p.getString("last", null) == token) return
            manager.createNotificationChannel(NotificationChannel(channel, "Planning reminders", NotificationManager.IMPORTANCE_DEFAULT))
            val intent = Intent(c, MainActivity::class.java).setAction("dev.mint.REMINDERS")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val open = PendingIntent.getActivity(c, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val notification = Notification.Builder(c, channel).setSmallIcon(R.drawable.mint)
                .setContentTitle("Mint").setContentText("Unlock Mint to review your reminders.")
                .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_SECRET).setTimeoutAfter(24 * 60 * 60 * 1000L).build()
            if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            manager.notify(id, notification)
            p.edit().putString("last", token).apply()
        }
    }
}

@Composable fun AlertSheet(b: Book, move: (String) -> Unit) {
    val c = LocalContext.current
    val p = Alerts.prefs(c)
    var enabled by remember { mutableStateOf(p.getBoolean("enabled", false)) }
    var allowed by remember { mutableStateOf(Alerts.allowed(c)) }
    var start by remember { mutableStateOf(p.getInt("start", 22).toString()) }
    var end by remember { mutableStateOf(p.getInt("end", 8).toString()) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        allowed = ok
        Alerts.sync(c, b)
    }
    Sheet({ move("") }) {
        Heading("Reminders")
        val items = remember(b) { b.reminders() }
        if (items.isEmpty()) Small("Nothing due.")
        items.forEach { n ->
            val target = when (n.kind) {
                NoticeKind.BANK -> "bank"
                NoticeKind.INSTALLMENTS -> "installments"
                NoticeKind.BUDGET -> "budget"
                NoticeKind.SAVINGS -> "goals"
                NoticeKind.LOANS -> "loans"
                NoticeKind.SMS -> "sms"
                NoticeKind.CARDS, NoticeKind.SUMMARY -> ""
                else -> "rules"
            }
            if (n.kind == NoticeKind.SUMMARY) Small(n.label) else if (target.isEmpty()) Small(n.label + " · See Accounts")
            else PairRow(n.label, "›") { move(target) }
        }
        MintDivider()
        Check("Private Android reminders", enabled) { on ->
            enabled = on
            p.edit().putBoolean("enabled", on).apply()
            if (on && !Alerts.allowed(c) && Build.VERSION.SDK_INT >= 33) request.launch(Manifest.permission.POST_NOTIFICATIONS)
            else Alerts.sync(c, b)
        }
        if (enabled) {
            if (!allowed || !c.getSystemService(NotificationManager::class.java).areNotificationsEnabled())
                Small("Notifications are blocked. Reminders remain available here.")
            Small("Checks run after unlock and periodically when the device is unlocked. Delivery can be delayed.")
            NoticeKind.entries.forEach { k ->
                var active by remember { mutableStateOf(p.getBoolean(k.name, true)) }
                Check(k.pretty(), active) { active = it; p.edit().putBoolean(k.name, it).apply(); Alerts.sync(c, b) }
            }
            Field("Quiet from (Dhaka hour 0–23)", start) { start = it }
            Field("Quiet until (same hour disables)", end) { end = it }
            MintButton(
                text = "Save hours",
                onClick = {
                    p.edit().putInt("start", start.toInt()).putInt("end", end.toInt()).remove("last").apply()
                    Alerts.sync(c, b); move("")
                },
                enabled = (start.toIntOrNull() ?: -1) in 0..23 && (end.toIntOrNull() ?: -1) in 0..23,
                modifier = full
            )
            MintOutlineButton(
                text = "Snooze for one hour",
                onClick = {
                    p.edit().putLong("until", System.currentTimeMillis() + 3600000L).remove("last").apply()
                    Alerts.sync(c, b); move("")
                },
                modifier = full
            )
        }
    }
}
