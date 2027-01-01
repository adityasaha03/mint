package dev.mint.bridge.benchmarks

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Fast smoke verification only; full performance workloads are strictly opt-in via CLI. */
class BenchmarkSmokeTest {

    @Test
    fun smokeMixedAndSingleAccountWorkloadsValidateCleanly() {
        val mixed = BenchmarkRunner.run(
            BenchmarkConfig(
                size = 100,
                profile = WorkloadProfile.MIXED.name,
                seed = 42L,
                warmups = 0,
                repetitions = 1,
                commit = "smoke-test"
            )
        )
        assertTrue("Expected mixed smoke benchmark to validate", mixed.validated)
        assertTrue(mixed.operations.all { it.status == "PASS" })
        assertTrue("MIXED workload must attach real receipt metadata", mixed.workload.attachmentMetadataCount > 0)
        assertEquals(
            "Simulated attachment bytes must reconcile strictly to attached metadata",
            mixed.workload.attachmentMetadataCount * 24_000L,
            mixed.workload.simulatedAttachmentPayloadBytes
        )
        assertTrue("MIXED workload must exercise real FX postings", mixed.workload.fxTransactionCount > 0)
        assertTrue(mixed.workload.encodedStorageBytes != null && mixed.workload.encodedStorageBytes!! > 0)
        assertTrue(BenchmarkRunner.toJson(mixed).contains("\"validated\": true"))
        assertTrue(BenchmarkRunner.toCsv(mixed).contains("verify_and_worth,PASS"))

        val single = BenchmarkRunner.run(
            BenchmarkConfig(
                size = 100,
                profile = WorkloadProfile.SINGLE_ACCOUNT.name,
                seed = 42L,
                warmups = 0,
                repetitions = 1,
                commit = "smoke-test"
            )
        )
        assertTrue("Expected single-account smoke benchmark to validate", single.validated)
        assertEquals(0, single.workload.attachmentMetadataCount)
        assertEquals(0L, single.workload.simulatedAttachmentPayloadBytes)
        assertEquals(0, single.workload.fxTransactionCount)
    }

    @Test
    fun failedValidationWritesDiagnosticOutputsAndReturnsNonzeroExitCode() {
        val tmpDir = Files.createTempDirectory("mint-g12-diag").toFile()
        try {
            val jsonFile = File(tmpDir, "diag.json")
            val csvFile = File(tmpDir, "diag.csv")
            val passing = BenchmarkRunner.run(
                BenchmarkConfig(size = 100, profile = WorkloadProfile.MIXED.name, seed = 42L, warmups = 0, repetitions = 1)
            )
            assertEquals(0, writeDiagnosticOutputs(passing, jsonFile.absolutePath, csvFile.absolutePath))
            assertTrue(jsonFile.isFile && jsonFile.readText().contains("\"validated\": true"))
            assertTrue(csvFile.isFile && csvFile.readText().contains("verify_and_worth,PASS"))

            val failing = passing.copy(validated = false, warnings = passing.warnings + "Synthetic validation failure")
            val failJson = File(tmpDir, "fail.json")
            val failCsv = File(tmpDir, "fail.csv")
            assertEquals(1, writeDiagnosticOutputs(failing, failJson.absolutePath, failCsv.absolutePath))
            assertTrue("Diagnostic JSON must be written before nonzero exit", failJson.isFile && failJson.readText().contains("\"validated\": false"))
            assertTrue("Diagnostic CSV must be written before nonzero exit", failCsv.isFile && failCsv.readText().contains("verify_and_worth"))
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
