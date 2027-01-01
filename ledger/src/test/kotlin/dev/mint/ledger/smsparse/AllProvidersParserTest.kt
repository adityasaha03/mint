package dev.mint.ledger.smsparse

import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId

class AllProvidersParserTest {

    private val dhaka = ZoneId.of("Asia/Dhaka")
    private val receiptMs = Instant.parse("2026-12-31T08:00:00Z").toEpochMilli()

    @Test
    fun allTenProvidersPositiveSyntheticCandidates() {
        val cases = listOf(
            Triple(ProviderKey.BKASH, "bKash", "bKash: Payment Tk 450.00 to ABC Restaurant successful. Balance Tk 5,250.00. TrxID AX00129 on 2026-12-31 08:30"),
            Triple(ProviderKey.NAGAD, "Nagad", "Nagad: Cash-Out Tk 2,000.00 successful. Fee Tk 24.00. Balance Tk 3,100.00. TrxID NG00991 on 2026-12-31 09:15"),
            Triple(ProviderKey.ROCKET, "Rocket", "Rocket: A/C **0123 debited BDT 1,200.00. Fee Tk 5.00. Bal Tk 15,000.00. Txn ID RK00999 on 2026-12-31 10:00"),
            Triple(ProviderKey.UPAY, "Upay", "Upay: Paid BDT 350.00 to Campus Mart successful. Balance BDT 1,650.00. TrxID UP00441 on 2026-12-31 11:00"),
            Triple(ProviderKey.DBBL, "DBBL", "DBBL: A/C **4412 debited BDT 5,000.00 ATM withdrawal. Fee BDT 0.00. Avail Bal BDT 25,000.00 on 2026-12-31 11:30"),
            Triple(ProviderKey.CITY_BANK, "CityBank", "City Bank: Card *5521 purchase BDT 2,400.00 at Book Store on 2026-12-31 12:00. Avail Bal BDT 40,000.00."),
            Triple(ProviderKey.BRAC_BANK, "BRAC Bank", "BRAC Bank: A/C **7711 credited BDT 35,000.00 on 2026-12-31 12:15. Avail Bal BDT 70,000.00. Ref 001199."),
            Triple(ProviderKey.EASTERN_BANK, "EBL", "Eastern Bank: Card *8810 spent BDT 1,800.00 at Pharmacy on 2026-12-31 12:30. Avail Bal BDT 30,000.00."),
            Triple(ProviderKey.ISLAMI_BANK, "IBBL", "Islami Bank: A/C **9901 deposited BDT 10,000.00 on 2026-12-31 12:45. Avail Bal BDT 55,000.00. Ref 002211."),
            Triple(ProviderKey.ONE_BANK, "ONE Bank", "ONE Bank: A/C **0042 debited BDT 750.00 on 2026-12-31 13:00. Avail Bal BDT 24,250.00. Ref 003311.")
        )

        for ((provider, sender, body) in cases) {
            val res = SmsParser.parse(SmsInput(provider, sender, body, receiptMs, dhaka))
            assertEquals("Provider $provider failed", SmsClassification.CANDIDATE, res.classification)
            val expected = if (provider == ProviderKey.ONE_BANK) MatcherKind.PROVIDER_SPECIFIC else MatcherKind.GENERIC_FALLBACK
            assertEquals("Provider $provider match classification", expected, res.matcherKind)
            if (expected == MatcherKind.GENERIC_FALLBACK) assertTrue(res.uncertain)
            assertNotNull("Provider $provider missing amount", res.amount)
            assertEquals("BDT", res.currency)
            assertTrue("Provider $provider must always require review", res.requiresReview)
        }
    }

    @Test
    fun sharedAlertStructureRemainsGenericAcrossRecognizedProviders() {
        val bankBody = "Your account ***0042 was debited BDT 100 on 2026-12-31 13:15."
        for ((provider, sender) in listOf(ProviderKey.CITY_BANK to "City Bank", ProviderKey.BRAC_BANK to "BRAC Bank")) {
            val result = SmsParser.parse(SmsInput(provider, sender, bankBody, receiptMs, dhaka))
            assertEquals(SmsClassification.CANDIDATE, result.classification)
            assertTrue(result.providerRecognized)
            assertEquals(MatcherKind.GENERIC_FALLBACK, result.matcherKind)
            assertEquals(SmsReasonCode.MATCHED_GENERIC_FALLBACK, result.reasonCode)
            assertEquals(BigDecimal("100"), result.amount)
            assertTrue(result.uncertain)
            assertTrue(result.requiresReview)
        }
        val walletBody = "Payment Tk 100 successful. Balance Tk 900 on 2026-12-31 13:15."
        for ((provider, sender) in listOf(ProviderKey.BKASH to "bKash", ProviderKey.UPAY to "Upay")) {
            val result = SmsParser.parse(SmsInput(provider, sender, walletBody, receiptMs, dhaka))
            assertEquals(SmsClassification.CANDIDATE, result.classification)
            assertTrue(result.providerRecognized)
            assertEquals(MatcherKind.GENERIC_FALLBACK, result.matcherKind)
            assertTrue(result.uncertain)
            assertTrue(result.requiresReview)
        }
    }

    @Test
    fun crossProviderIsolationRejectsMismatchedBankHeaders() {
        val bracUnderDbbl = SmsParser.parse(
            SmsInput(
                ProviderKey.DBBL,
                "BRAC Bank",
                "BRAC Bank Alert: A/C **1122 debited BDT 500.00 on 2026-12-31 10:00. Balance BDT 10,000.00.",
                receiptMs,
                dhaka
            )
        )
        assertEquals(SmsClassification.UNSUPPORTED, bracUnderDbbl.classification)
        assertEquals(SmsReasonCode.UNSUPPORTED_PROVIDER_MISMATCH, bracUnderDbbl.reasonCode)
        assertNull(bracUnderDbbl.amount)
    }

    @Test
    fun negativeAmbiguousUnsupportedAndSecurityRedactionGuards() {
        // Oversized input bounded
        val huge = SmsParser.parse(SmsInput(ProviderKey.BKASH, "bKash", "A".repeat(5000), receiptMs, dhaka))
        assertEquals(SmsClassification.IGNORED, huge.classification)
        assertEquals(SmsReasonCode.IGNORED_EMPTY_OR_OVERSIZED, huge.reasonCode)

        // Unsupported currency
        val jpy = SmsParser.parse(
            SmsInput(ProviderKey.CITY_BANK, "CityBank", "City Bank: Card *5521 purchase JPY 4500 at Shop on 2026-12-31 10:00.", receiptMs, dhaka)
        )
        assertEquals(SmsClassification.UNSUPPORTED, jpy.classification)
        assertEquals(SmsReasonCode.UNSUPPORTED_CURRENCY, jpy.reasonCode)

        // Multiple principal amounts -> AMBIGUOUS
        val multi = SmsParser.parse(
            SmsInput(ProviderKey.BKASH, "bKash", "bKash: Paid Tk 400 and Tk 600 to Cafe on 2026-12-31 10:00.", receiptMs, dhaka)
        )
        assertEquals(SmsClassification.AMBIGUOUS, multi.classification)
        assertEquals(SmsReasonCode.AMBIGUOUS_MULTIPLE_AMOUNTS, multi.reasonCode)

        // Conflicting direction (both debited and credited) -> AMBIGUOUS
        val conflictDir = SmsParser.parse(
            SmsInput(ProviderKey.DBBL, "DBBL", "DBBL: A/C **1234 debited and credited BDT 1,000.00 on 2026-12-31 10:00.", receiptMs, dhaka)
        )
        assertEquals(SmsClassification.AMBIGUOUS, conflictDir.classification)
        assertEquals(SmsReasonCode.AMBIGUOUS_DIRECTION, conflictDir.reasonCode)

        // Conflicting dates -> AMBIGUOUS
        val conflictDate = SmsParser.parse(
            SmsInput(ProviderKey.ONE_BANK, "ONE Bank", "ONE Bank: A/C **0042 debited BDT 1,000.00 on 2026-12-30 value date 2026-12-31.", receiptMs, dhaka)
        )
        assertEquals(SmsClassification.AMBIGUOUS, conflictDate.classification)
        assertEquals(SmsReasonCode.AMBIGUOUS_CONFLICTING_TIME, conflictDate.reasonCode)

        // Invalid date (Feb 30) falls back to receipt with warning
        val badDate = SmsParser.parse(
            SmsInput(ProviderKey.NAGAD, "Nagad", "Nagad: Paid BDT 200.00 to Cafe on 2026-02-30 10:00. Balance BDT 800.00.", receiptMs, dhaka)
        )
        assertEquals(TimeProvenance.RECEIPT_FALLBACK, badDate.timeProvenance)
        assertTrue(badDate.uncertain)

        // No raw body retained in result or warnings
        val secretSentinel = "PRIVATE-RAW-TAIL-99999"
        val res = SmsParser.parse(
            SmsInput(ProviderKey.ONE_BANK, "ONE Bank", "ONE Bank: A/C **0042 debited BDT 300.00 on 2026-12-31 12:00 $secretSentinel", receiptMs, dhaka)
        )
        assertFalse(res.toString().contains(secretSentinel))
    }
}
