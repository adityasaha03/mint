package dev.mint.bridge.benchmarks

import org.junit.Assert.*
import org.junit.Test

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
    }
}
