package dev.mint.ledger

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.Base64

/** Validates that docs/user-guide/examples/sample-import.csv stages cleanly with the production importer. */
class DocsSampleImportFixtureTest {

    @Test
    fun sampleImportCsvStagesConfirmsAndDeduplicatesOnSecondPreview() {
        val sampleFile = listOf(
            File("../docs/user-guide/examples/sample-import.csv"),
            File("docs/user-guide/examples/sample-import.csv")
        ).first { it.isFile }

        val encoded = Base64.getEncoder().encodeToString(sampleFile.readBytes())
        val req = ImportRequest(data = encoded, source = "Generic", dates = "ISO")

        val first = Book.initial().stageImport(req)
        assertTrue("Expected zero staging issues, got: ${first.review.issues}", first.review.issues.isEmpty())
        assertEquals(6, first.review.accepted)
        assertEquals(0, first.review.linked)
        assertEquals(0, first.review.skipped)

        val committed = first.confirm(first.review.sequence)
        val balances = committed.balances()
        val sampleCash = committed.accounts.single { it.name == "Sample Cash" }
        val sampleBank = committed.accounts.single { it.name == "Sample Bank" }
        assertEquals(645_000L, balances.getValue(sampleCash.id))
        assertEquals(3_099_000L, balances.getValue(sampleBank.id))

        // Second preview against the committed ledger must link all 6 rows cleanly as already imported
        val second = committed.stageImport(req)
        assertTrue("Expected zero issues on second preview, got: ${second.review.issues}", second.review.issues.isEmpty())
        assertEquals(0, second.review.accepted)
        assertEquals(6, second.review.linked)
        assertEquals(0, second.review.skipped)
    }
}
