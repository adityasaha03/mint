package dev.mint.mobile

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.mint.ledger.*
import kotlinx.coroutines.*

@Composable fun FxSheet(vm: MintModel, b: Book, close: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val codes = b.fx.digits.keys.toList()
    val accounts = b.accounts.filterNot { it.archived }
    var tab by remember { mutableIntStateOf(0) }
    var day by remember { mutableLongStateOf(now().toLocalDate().toEpochDay()) }
    var code by remember { mutableStateOf("USD") }
    var rate by remember { mutableStateOf("") }
    var precision by remember { mutableStateOf("2") }
    var from by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("") }
    Sheet(close) {
        Heading("Currencies")
        MintSegmentControl(listOf("Rates", "Accounts", "Transaction"), tab, onSelect = { tab = it })
        if (vm.error.isNotEmpty()) Small(vm.error)
        if (tab == 0) {
            Small("Report currency · ledger booked in BDT")
            Pills(codes, codes.indexOf(b.fx.reporting)) { i -> vm.change({ it.copy(fx = it.fx.copy(reporting = codes[i])) }) }
            Small("Rate effective from")
            DateButton(day) { day = it }
            Pills(codes, codes.indexOf(code)) { code = codes[it]; rate = ""; precision = b.fx.digits[code].toString() }
            Field("Currency code", code) { code = it.uppercase(); precision = (b.fx.digits[code] ?: 2).toString(); rate = "" }
            if (code !in codes) Field("Decimal places · 0 to 6", precision) { precision = it }
            Field("BDT for one $code", rate) { rate = it }
            if (c.permitted(android.Manifest.permission.INTERNET)) {
                var url by remember { mutableStateOf("") }
                Field("Optional HTTPS rate feed", url) { url = it }
                Small("Use a BDT-base JSON feed with a rates object. Only the URL is requested. Verify before saving.")
                MintOutlineButton(
                    text = "Fetch quote",
                    onClick = {
                        val key = code
                        val address = url
                        scope.launch {
                            status = "Fetching…"
                            val value = runCatching { withContext(Dispatchers.IO) { fetchRate(address, key) } }.getOrNull()
                            if (code == key && url == address && value != null) { rate = value; status = "Check the quote and effective date." }
                            else status = "Quote unavailable. Enter a manual rate."
                        }
                    },
                    enabled = url.startsWith("https://"),
                    modifier = full
                )
                if (status.isNotEmpty()) Small(status)
            }
            MintButton("Save rate", { vm.change({ it.copy(fx = it.fx.add(Quote(code, day, rate), precision.toInt())) }) { rate = "" } }, full, enabled = code != "BDT")
            b.fx.quotes.asReversed().forEach { PairRow(it.code + " · " + it.day.date().pretty(), it.rate + " BDT") }
        } else if (accounts.isEmpty()) Small("Create an account first.")
        else {
            Pills(accounts.map { it.name }, from) { from = it }
            val a = accounts[from.coerceAtMost(accounts.lastIndex)]
            val unit = b.fx.unit(a.id)
            if (tab == 1) {
                Small("Set denomination before recording a balance or transaction.")
                Pills(codes, codes.indexOf(unit)) { i -> vm.change({ it.denominate(a.id, codes[i]) }) }
                Panel {
                    PairRow("Balance", unit + " " + b.nativeBalance(a.id))
                    PairRow("Current valuation", b.valuation(a.id)?.let(::money) ?: "Missing FX")
                    PairRow("Book value", money(b.balances().getValue(a.id)))
                }
            } else key(a.id) {
                val types = listOf(Type.EXPENSE, Type.INCOME, Type.TRANSFER)
                var type by remember { mutableStateOf(Type.EXPENSE) }
                MintSegmentControl(types.map { it.pretty() }, types.indexOf(type), onSelect = { type = types[it] })
                key(type) {
                    val options = if (unit == "BDT" && type != Type.TRANSFER) codes else listOf(unit)
                    var currency by remember { mutableStateOf(options.first()) }
                    Pills(options, options.indexOf(currency)) { currency = options[it] }
                    val targets = accounts.filter { it.id != a.id }
                    val cats = b.categories.filter { !it.archived && it.type == type }
                    var index by remember { mutableIntStateOf(0) }
                    Pills(if (type == Type.TRANSFER) targets.map { "To " + it.name } else cats.map { b.label(it.id) }, index) { index = it }
                    val to = if (type == Type.TRANSFER) targets.getOrNull(index)?.id else null
                    val target = to?.let { b.fx.unit(it) } ?: "BDT"
                    var amount by remember { mutableStateOf("") }
                    var fee by remember { mutableStateOf("") }
                    var note by remember { mutableStateOf("") }
                    var minute by remember { mutableIntStateOf(now().toLocalTime().toSecondOfDay() / 60) }
                    Row(full.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DateButton(day) { day = it }
                        TimeButton(minute) { minute = it }
                    }
                    Field("Amount · $currency", amount) { amount = it }
                    var r by remember(currency, day) { mutableStateOf(b.fx.rate(currency, day).orEmpty()) }
                    var t by remember(target, day) { mutableStateOf(b.fx.rate(target, day).orEmpty()) }
                    if (currency != "BDT") Field("BDT per $currency", r) { r = it }
                    if (target != "BDT" && target != currency) Field("BDT per $target", t) { t = it }
                    if (type == Type.TRANSFER) Field("Additional fee · $currency", fee) { fee = it }
                    Field("Note (optional)", note) { note = it }
                    val spec = Foreign(a.id, currency, amount, day, type, cats.getOrNull(index)?.id, to, r, t, fee, note, minute)
                    val row = runCatching { b.foreign(spec) }.getOrNull()
                    if (row == null) Small("Check dates, rate and decimal precision.")
                    else {
                        Small(row.exchange!!.description())
                        PairRow("Booked", money(row.amount))
                        MintButton("Confirm transaction", { vm.change({ require(it.sequence == b.sequence); it.post(row) }, close) }, full)
                    }
                }
            }
        }
    }
}

private fun fetchRate(url: String, code: String): String {
    val conn = java.net.URL(url).openConnection() as javax.net.ssl.HttpsURLConnection
    try {
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 6000
        conn.readTimeout = 6000
        require(conn.responseCode == 200)
        val buffer = ByteArray(65537)
        var size = 0
        conn.inputStream.use { input ->
            while (size < buffer.size) {
                val n = input.read(buffer, size, buffer.size - size)
                if (n < 0) break
                size += n
            }
        }
        require(size < buffer.size)
        val data = org.json.JSONObject(String(buffer, 0, size, Charsets.UTF_8))
        require(data.optString("base", data.optString("base_code")) == "BDT")
        val price = data.getJSONObject("rates").getString(code).toBigDecimal()
        require(price.signum() > 0)
        return java.math.BigDecimal.ONE.divide(price, 10, java.math.RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString()
    } finally { conn.disconnect() }
}
