package dev.mint.bridge.benchmarks

import dev.mint.ledger.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.lang.management.ManagementFactory
import java.time.LocalDate
import kotlin.random.Random
import kotlin.system.measureNanoTime

enum class WorkloadProfile { SINGLE_ACCOUNT, MIXED }

@Serializable
data class BenchmarkConfig(
    val size: Int = 1_000,
    val profile: String = WorkloadProfile.MIXED.name,
    val seed: Long = 20261231L,
    val warmups: Int = 1,
    val repetitions: Int = 3,
    val commit: String = "unknown"
)

@Serializable
data class OperationSample(
    val name: String,
    val status: String,
    val elapsedMs: List<Double>,
    val medianMs: Double? = null,
    val note: String = ""
)

@Serializable
data class WorkloadMetrics(
    val requestedTransactions: Int,
    val historyRecords: Int,
    val postedTransactions: Int,
    val accountCount: Int,
    val scheduleCount: Int,
    val fxQuoteCount: Int,
    val fxTransactionCount: Int,
    val attachmentMetadataCount: Int,
    val simulatedAttachmentPayloadBytes: Long,
    val encodedStorageBytes: Long? = null,
    val storageLimitBytes: Int = Vault.limit
)

@Serializable
data class RuntimeEnvironment(
    val commit: String,
    val osName: String,
    val osArch: String,
    val availableProcessors: Int,
    val javaVersion: String,
    val jvmInputArguments: List<String>,
    val maxHeapBytes: Long,
    val memoryMeasurementMethod: String,
    val executionScopeNote: String
)

@Serializable
data class BenchmarkReport(
    val config: BenchmarkConfig,
    val environment: RuntimeEnvironment,
    val workload: WorkloadMetrics,
    val operations: List<OperationSample>,
    val usedHeapBeforeBytes: Long,
    val usedHeapAfterBytes: Long,
    val validated: Boolean,
    val warnings: List<String>
)

object BenchmarkRunner {

    val SUPPORTED_SIZES: Set<Int> = setOf(100, 1_000, 10_000, 50_000, 146_000, 250_000)

    private val prettyJson = Json { prettyPrint = true }

    fun buildWorkload(config: BenchmarkConfig): Pair<Book, Long> {
        require(config.size in 1..250_000) { "Size must be between 1 and 250000" }
        val profile = WorkloadProfile.valueOf(config.profile.uppercase())
        val startDay = LocalDate.of(2010, 1, 1).toEpochDay()
        val rng = Random(config.seed)

        if (profile == WorkloadProfile.SINGLE_ACCOUNT) {
            val cash = Account("Benchmark Cash", Kind.CASH, 5_000_000_000L, startDay, id = "bench-cash")
            val base = Book.initial().save(cash)
            val catId = base.categories.first { it.type == Type.EXPENSE }.id
            val history = List(config.size) { i ->
                Entry(
                    account = cash.id,
                    type = Type.EXPENSE,
                    amount = 1_000L,
                    day = startDay + (i / 40),
                    minute = i % 1440,
                    category = catId,
                    note = "Synthetic baseline $i",
                    id = "bench-e-$i",
                    operation = "bench-op-$i"
                )
            }
            return base.copy(history = history) to 0L
        }

        // MIXED realistic workload: 5 BDT accounts + 1 USD account, revisions, schedules, FX quotes & postings, bounded attachment metadata
        val cash = Account("Cash", Kind.CASH, 2_000_000_000L, startDay - 30, id = "bench-cash")
        val bkash = Account("bKash", Kind.WALLET, 1_500_000_000L, startDay - 30, id = "bench-bkash")
        val dbbl = Account("DBBL", Kind.BANK, 8_000_000_000L, startDay - 30, id = "bench-dbbl")
        val city = Account("City Bank", Kind.BANK, 4_000_000_000L, startDay - 30, id = "bench-city")
        val visa = Account("Visa", Kind.CARD, -500_000L, startDay - 30, id = "bench-visa")
        val usdWallet = Account("USD Wallet", Kind.BANK, 0L, startDay - 30, id = "bench-usd")

        var fx = Currencies()
        fx = fx.add(Quote("USD", startDay - 30, "118.50"), 2)
        fx = fx.add(Quote("USD", startDay + 365, "121.00"), 2)
        fx = fx.add(Quote("EUR", startDay - 30, "129.25"), 2)

        val base = Book.initial()
            .save(cash).save(bkash).save(dbbl).save(city).save(visa).save(usdWallet)
            .copy(fx = fx)
            .denominate(usdWallet.id, "USD")

        val accounts = listOf(cash.id, bkash.id, dbbl.id, city.id, visa.id)
        val expCats = base.categories.filter { it.type == Type.EXPENSE }.map { it.id }
        val incCats = base.categories.filter { it.type == Type.INCOME }.map { it.id }

        val history = ArrayList<Entry>(config.size + config.size / 20 + 1)
        var simulatedAttachmentBytes = 0L

        for (i in 0 until config.size) {
            val day = startDay + (i / 25)
            val minute = (i * 17) % 1440
            val acc = accounts[i % accounts.size]
            val id = "bench-m-$i"
            val op = "bench-mop-$i"

            val entry = when {
                i == 0 -> base.foreign(
                    Foreign(
                        account = usdWallet.id,
                        code = "USD",
                        amount = "500000.00",
                        day = day,
                        type = Type.INCOME,
                        category = incCats[0],
                        note = "Synthetic FX funding $i",
                        minute = minute
                    )
                ).copy(id = id, operation = op)
                i % 10 == 0 -> Entry(
                    account = dbbl.id,
                    type = Type.INCOME,
                    amount = rng.nextLong(50_000, 250_000),
                    day = day,
                    minute = minute,
                    category = incCats[i % incCats.size],
                    note = "Synthetic income $i",
                    id = id,
                    operation = op
                )
                i % 10 == 9 -> Entry(
                    account = dbbl.id,
                    type = Type.TRANSFER,
                    amount = rng.nextLong(5_000, 30_000),
                    day = day,
                    minute = minute,
                    destination = bkash.id,
                    fee = 1_000L,
                    note = "Synthetic transfer $i",
                    id = id,
                    operation = op
                )
                i % 25 == 2 -> base.foreign(
                    Foreign(
                        account = usdWallet.id,
                        code = "USD",
                        amount = "12.50",
                        day = day,
                        type = Type.EXPENSE,
                        category = expCats[i % expCats.size],
                        note = "Synthetic FX expense $i",
                        minute = minute
                    )
                ).copy(id = id, operation = op)
                else -> {
                    val attachments = if (i % 50 == 1 && simulatedAttachmentBytes + 24_000L <= Receipts.maxTotal) {
                        simulatedAttachmentBytes += 24_000L
                        listOf(Attachment("att-$i", "receipt-$i.jpg", 24_000L, "image/jpeg", "synthetic-key-$i"))
                    } else emptyList()
                    Entry(
                        account = acc,
                        type = Type.EXPENSE,
                        amount = rng.nextLong(500, 15_000),
                        day = day,
                        minute = minute,
                        category = expCats[i % expCats.size],
                        note = if (i % 4 == 0) "" else "Synthetic expense $i · বাংলা",
                        merchant = if (i % 3 == 0) "Vendor ${i % 40}" else "",
                        tags = if (i % 5 == 0) setOf("bench", "tier${i % 3}") else emptySet(),
                        attachments = attachments,
                        id = id,
                        operation = op
                    )
                }
            }
            history.add(entry)

            // Add realistic revision history on 5% of BDT expense entries
            if (i % 20 == 1 && entry.type == Type.EXPENSE && entry.exchange == null) {
                history.add(
                    entry.copy(
                        version = 1,
                        operation = "$op-v1",
                        note = "Revised synthetic expense $i"
                    )
                )
            }
        }

        var assembled = base.copy(history = history)
        // Attach 2 synthetic recurring rules
        val seedExpense = history.firstOrNull { it.type == Type.EXPENSE && it.exchange == null }
        if (seedExpense != null) {
            val firstDue = LocalDate.ofEpochDay(seedExpense.day).plusMonths(1)
            assembled = assembled.schedule(seedExpense.id, "Synthetic monthly bill", firstDue, Cadence.MONTHLY, 1, Posting.REVIEW)
            assembled = assembled.schedule(seedExpense.id, "Synthetic subscription", firstDue, Cadence.MONTHLY, 1, Posting.REMINDER, subscription = true)
        }
        val actualAttachmentBytes = assembled.files().sumOf { it.size }
        return assembled to actualAttachmentBytes
    }

    fun run(config: BenchmarkConfig): BenchmarkReport {
        val warnings = mutableListOf<String>()
        if (config.size >= 250_000) {
            warnings.add("Exploratory 250,000-row workload may exceed production Vault.limit (${Vault.limit} bytes) or host heap; limits are NOT relaxed.")
        }
        if (config.repetitions < 5) {
            warnings.add("Sample size (${config.repetitions}) < 5: raw timings reported; percentiles omitted as statistically misleading.")
        }

        val rt = Runtime.getRuntime()
        val env = RuntimeEnvironment(
            commit = config.commit,
            osName = System.getProperty("os.name", "unknown"),
            osArch = System.getProperty("os.arch", "unknown"),
            availableProcessors = rt.availableProcessors(),
            javaVersion = System.getProperty("java.version", "unknown"),
            jvmInputArguments = ManagementFactory.getRuntimeMXBean().inputArguments,
            maxHeapBytes = rt.maxMemory(),
            memoryMeasurementMethod = "Runtime.totalMemory() - Runtime.freeMemory() before/after timed suite (approximate JVM heap snapshot; GC nondeterministic)",
            executionScopeNote = "Pure JVM in-memory ledger operations; excludes Android SQLCipher disk I/O, Keystore, Compose layout, and LAN TLS latency."
        )

        val (book, simulatedAttachmentBytes) = buildWorkload(config)
        val usedBefore = rt.totalMemory() - rt.freeMemory()
        val operations = mutableListOf<OperationSample>()
        var allValidated = true

        fun measureOp(name: String, block: () -> Unit): OperationSample {
            return try {
                repeat(config.warmups) { block() }
                val samples = List(config.repetitions) {
                    measureNanoTime { block() } / 1_000_000.0
                }
                val sorted = samples.sorted()
                val median = if (sorted.size >= 5) sorted[sorted.size / 2] else null
                OperationSample(name, "PASS", samples.map { Math.round(it * 100.0) / 100.0 }, median?.let { Math.round(it * 100.0) / 100.0 })
            } catch (e: OutOfMemoryError) {
                allValidated = false
                OperationSample(name, "OOM", emptyList(), note = e.message ?: "OutOfMemoryError")
            } catch (e: IllegalArgumentException) {
                val status = if ((e.message ?: "").contains("limit", ignoreCase = true) || (e.message ?: "").contains("large", ignoreCase = true)) {
                    "LIMIT_REJECTED"
                } else "ERROR"
                allValidated = false
                OperationSample(name, status, emptyList(), note = e.message ?: e::class.simpleName.orEmpty())
            } catch (e: Throwable) {
                allValidated = false
                OperationSample(name, "ERROR", emptyList(), note = "${e::class.simpleName}: ${e.message}")
            }
        }

        val startDay = LocalDate.of(2010, 1, 1).toEpochDay()
        val expCat = book.categories.first { it.type == Type.EXPENSE }.id
        val firstAccount = book.accounts.first().id
        val expectedWorth = book.balances().values.fold(0L, Math::addExact)
        val expectedRevisionCount = book.history.size

        operations += measureOp("verify_and_worth") {
            val verified = book.verified()
            check(verified.worth() == expectedWorth) { "Net worth mismatch" }
            check(verified.history.size == expectedRevisionCount) { "Revision count mismatch" }
        }

        operations += measureOp("create_single") {
            val next = book.post(Entry(firstAccount, Type.EXPENSE, 1_500L, startDay + 5, 600, category = expCat, note = "Timed create"))
            check(next.history.size == expectedRevisionCount + 1)
            check(next.worth() == expectedWorth - 1_500L)
        }

        val editableTarget = book.posted.last { it.type == Type.EXPENSE && it.exchange == null }
        operations += measureOp("edit_single") {
            val edited = book.post(editableTarget.next().copy(note = "Timed edit"), allowNegative = true)
            check(edited.history.size == expectedRevisionCount + 1)
            check(edited.worth() == expectedWorth)
        }

        operations += measureOp("batch_create_50") {
            var cur = book
            for (k in 0 until 50) {
                cur = cur.post(Entry(firstAccount, Type.EXPENSE, 100L, startDay + 10, k, category = expCat, note = "Batch $k"))
            }
            check(cur.history.size == expectedRevisionCount + 50)
            check(cur.worth() == expectedWorth - 5_000L)
        }

        val targetNote = book.posted.last { it.note.isNotBlank() }.note
        operations += measureOp("search_by_note") {
            val found = book.search(startDay..(startDay + 15_000), Search(text = targetNote))
            check(found.isNotEmpty()) { "Expected search hit for $targetNote" }
        }

        operations += measureOp("analyze_month") {
            val rep = book.analyze(ScopeReport("2010-01"))
            check(rep.rows.isNotEmpty()) { "Expected rows in 2010-01 report" }
        }

        var encodedBytes: ByteArray? = null
        val encodeSample = measureOp("vault_encode") {
            encodedBytes = Vault.encode(book)
            check(encodedBytes!!.size <= Vault.limit) { "Encoded payload exceeded production Vault.limit (${Vault.limit})" }
        }
        operations += encodeSample

        if (encodedBytes != null) {
            operations += measureOp("vault_reopen_equality") {
                val reopened = Vault.decode(encodedBytes!!)
                check(reopened == book) { "Decoded book did not match original" }
            }
        } else {
            operations += OperationSample("vault_reopen_equality", "SKIPPED", emptyList(), note = "Skipped because vault_encode did not succeed")
        }

        val pwd = "benchmark-synthetic-pass".toCharArray()
        var encrypted: ByteArray? = null
        operations += measureOp("backup_export") {
            encrypted = Vault.export(book, pwd)
        }
        if (encrypted != null) {
            operations += measureOp("backup_restore_equality") {
                val restored = Vault.inspect(encrypted!!, pwd)
                check(restored == book) { "Restored backup did not equal original book" }
            }
        } else {
            operations += OperationSample("backup_restore_equality", "SKIPPED", emptyList(), note = "Skipped because backup_export did not succeed")
        }

        val usedAfter = rt.totalMemory() - rt.freeMemory()

        val actualAttachments = book.files()
        val reconciledAttachmentBytes = actualAttachments.sumOf { it.size }
        if (reconciledAttachmentBytes != simulatedAttachmentBytes) {
            allValidated = false
            warnings.add("Attachment byte reconciliation failed: expected $simulatedAttachmentBytes, actual $reconciledAttachmentBytes")
        }
        if (WorkloadProfile.valueOf(config.profile.uppercase()) == WorkloadProfile.MIXED && config.size >= 50) {
            if (actualAttachments.isEmpty()) {
                allValidated = false
                warnings.add("MIXED workload expected attached receipt metadata but recorded 0 attachments")
            }
            if (book.posted.none { it.exchange != null }) {
                allValidated = false
                warnings.add("MIXED workload expected foreign-currency postings but recorded 0 FX entries")
            }
        }

        val workload = WorkloadMetrics(
            requestedTransactions = config.size,
            historyRecords = book.history.size,
            postedTransactions = book.posted.size,
            accountCount = book.accounts.size,
            scheduleCount = book.rules.size,
            fxQuoteCount = book.fx.quotes.size,
            fxTransactionCount = book.posted.count { it.exchange != null },
            attachmentMetadataCount = actualAttachments.size,
            simulatedAttachmentPayloadBytes = reconciledAttachmentBytes,
            encodedStorageBytes = encodedBytes?.size?.toLong(),
            storageLimitBytes = Vault.limit
        )

        return BenchmarkReport(
            config = config,
            environment = env,
            workload = workload,
            operations = operations,
            usedHeapBeforeBytes = usedBefore,
            usedHeapAfterBytes = usedAfter,
            validated = allValidated && operations.all { it.status == "PASS" },
            warnings = warnings
        )
    }

    fun toJson(report: BenchmarkReport): String = prettyJson.encodeToString(report)

    fun toCsv(report: BenchmarkReport): String = buildString {
        appendLine("size,profile,seed,operation,status,samples_ms,median_ms,note")
        for (op in report.operations) {
            val samples = op.elapsedMs.joinToString(";")
            val noteEscaped = "\"" + op.note.replace("\"", "\"\"") + "\""
            appendLine("${report.config.size},${report.config.profile},${report.config.seed},${op.name},${op.status},\"$samples\",${op.medianMs ?: ""},$noteEscaped")
        }
    }

    fun formatSummary(report: BenchmarkReport): String = buildString {
        appendLine("=== Mint Opt-In JVM Benchmark Summary ===")
        appendLine("Commit: ${report.environment.commit} | OS: ${report.environment.osName} (${report.environment.osArch}) | CPUs: ${report.environment.availableProcessors}")
        appendLine("Java: ${report.environment.javaVersion} | Max Heap: ${report.environment.maxHeapBytes / (1024 * 1024)} MiB")
        appendLine("Workload: size=${report.config.size}, profile=${report.config.profile}, seed=${report.config.seed}, warmups=${report.config.warmups}, reps=${report.config.repetitions}")
        appendLine("Records: posted=${report.workload.postedTransactions}, history=${report.workload.historyRecords}, accounts=${report.workload.accountCount}, rules=${report.workload.scheduleCount}, fxQuotes=${report.workload.fxQuoteCount}, fxTransactions=${report.workload.fxTransactionCount}")
        appendLine("Attachments: metadataCount=${report.workload.attachmentMetadataCount}, simulatedPayloadBytes=${report.workload.simulatedAttachmentPayloadBytes} (metadata embedded in Book; payload bytes reconciled from attached metadata)")
        appendLine("Encoded bytes: ${report.workload.encodedStorageBytes ?: "N/A"} / limit ${report.workload.storageLimitBytes}")
        appendLine("Scope: ${report.environment.executionScopeNote}")
        for (w in report.warnings) appendLine("WARNING: $w")
        appendLine()
        appendLine(String.format("%-26s %-15s %s", "Operation", "Status", "Elapsed ms (raw samples)"))
        for (op in report.operations) {
            val detail = if (op.elapsedMs.isNotEmpty()) op.elapsedMs.joinToString(", ") else op.note
            appendLine(String.format("%-26s %-15s %s", op.name, op.status, detail))
        }
        appendLine()
        appendLine("Validated: ${report.validated}")
    }
}

fun writeDiagnosticOutputs(report: BenchmarkReport, jsonOut: String?, csvOut: String?): Int {
    println(BenchmarkRunner.formatSummary(report))
    jsonOut?.let { File(it).apply { parentFile?.mkdirs(); writeText(BenchmarkRunner.toJson(report)) } }
    csvOut?.let { File(it).apply { parentFile?.mkdirs(); writeText(BenchmarkRunner.toCsv(report)) } }
    return if (report.validated) 0 else 1
}

fun executeCli(args: Array<String>): Int {
    var size = 1_000
    var profile = WorkloadProfile.MIXED.name
    var seed = 20261231L
    var warmups = 1
    var repetitions = 3
    var commit = System.getenv("GIT_COMMIT") ?: "unknown"
    var jsonOut: String? = null
    var csvOut: String? = null

    var i = 0
    while (i < args.size) {
        when (args[i]) {
            "--smoke" -> { size = 100; warmups = 0; repetitions = 1 }
            "--size" -> size = args[++i].toInt()
            "--profile" -> profile = args[++i].uppercase()
            "--seed" -> seed = args[++i].toLong()
            "--warmups" -> warmups = args[++i].toInt()
            "--reps" -> repetitions = args[++i].toInt()
            "--commit" -> commit = args[++i]
            "--json" -> jsonOut = args[++i]
            "--csv" -> csvOut = args[++i]
            "--help", "-h" -> {
                println("Usage: dev.mint.bridge.benchmarks.MintBenchmarkKt [--smoke] [--size 1000|10000|50000|146000|250000] [--profile SINGLE_ACCOUNT|MIXED] [--seed N] [--warmups N] [--reps N] [--commit SHA] [--json path] [--csv path]")
                return 0
            }
            else -> throw IllegalArgumentException("Unknown argument: ${args[i]}")
        }
        i++
    }

    val report = BenchmarkRunner.run(
        BenchmarkConfig(
            size = size,
            profile = profile,
            seed = seed,
            warmups = warmups,
            repetitions = repetitions,
            commit = commit
        )
    )
    return writeDiagnosticOutputs(report, jsonOut, csvOut)
}

fun main(args: Array<String>) {
    val exitCode = executeCli(args)
    if (exitCode != 0) kotlin.system.exitProcess(exitCode)
}
