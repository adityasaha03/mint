package dev.mint.ledger.smsparse

import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Dedicated synthetic acceptance suite for ONE Bank (Bangladesh) under ProviderKey.ONE_BANK.
 * Uses synthetic labels and fixtures only; makes no claim of certified production templates.
 */
class OneBankParserTest {

    private val dhaka = ZoneId.of("Asia/Dhaka")
    private val receiptMs = Instant.parse("2026-12-31T08:00:00Z").toEpochMilli() // 14:00 Asia/Dhaka

    private fun parseOneBank(body: String, sender: String = "ONE Bank"): SmsResult =
        SmsParser.parse(SmsInput(ProviderKey.ONE_BANK, sender, body, receiptMs, dhaka))

    @Test
    fun maskedAccountDebitAndCredit() {
        val debit = parseOneBank(
            "ONE Bank: Your A/C ***0042 has been debited BDT 4,500.00 on 2026-12-31 13:15. Avail Bal BDT 25,500.00. Ref 004512."
        )
        assertEquals(ProviderKey.ONE_BANK, debit.provider)
        assertEquals(SmsClassification.CANDIDATE, debit.classification)
        assertEquals(MatcherKind.PROVIDER_SPECIFIC, debit.matcherKind)
        assertEquals(SmsEventKind.DEBIT, debit.eventKind)
        assertEquals(SmsDirection.OUTFLOW, debit.direction)
        assertEquals(BigDecimal("4500.00"), debit.amount)
        assertEquals("BDT", debit.currency)
        assertNull(debit.fee)
        assertEquals(BigDecimal("25500.00"), debit.balance)
        assertEquals("0042", debit.maskedAccountHint) // preserves leading zeros
        assertEquals("004512", debit.reference) // preserves leading zeros
        assertEquals(LocalDate.of(2026, 12, 31), debit.localDate)
        assertEquals(LocalTime.of(13, 15), debit.localTime)
        assertEquals(TimeProvenance.MESSAGE_DATE_AND_TIME, debit.timeProvenance)
        assertFalse(debit.uncertain)
        assertTrue(debit.requiresReview)

        val credit = parseOneBank(
            "ONE Bank PLC: A/C xxxx0042 credited Tk 18,000.00 on 30-Dec-2026 09:45 AM. Available Balance Tk 43,500.00. Txn ID 009182."
        )
        assertEquals(SmsClassification.CANDIDATE, credit.classification)
        assertEquals(SmsEventKind.CREDIT, credit.eventKind)
        assertEquals(SmsDirection.INFLOW, credit.direction)
        assertEquals(BigDecimal("18000.00"), credit.amount)
        assertEquals(BigDecimal("43500.00"), credit.balance)
        assertEquals("009182", credit.transactionId)
        assertEquals(LocalDate.of(2026, 12, 30), credit.localDate)
        assertEquals(LocalTime.of(9, 45), credit.localTime)
    }

    @Test
    fun cardPurchaseAndCreditLimitDistinctFromAmount() {
        val res = parseOneBank(
            "ONE Bank Card *0421 purchase Tk 1,250.50 at Dhaka Books on 2026-12-30 16:20. Credit Limit Tk 100,000.00. Avail Bal Tk 82,000.00. Ref 001122.",
            sender = "ONEBANK"
        )
        assertEquals(SmsClassification.CANDIDATE, res.classification)
        assertEquals(SmsEventKind.PURCHASE, res.eventKind)
        assertEquals(SmsDirection.OUTFLOW, res.direction)
        assertEquals(BigDecimal("1250.50"), res.amount)
        assertEquals(BigDecimal("82000.00"), res.balance)
        assertEquals("Dhaka Books", res.merchant)
        assertEquals("0421", res.maskedAccountHint)
        assertEquals("001122", res.reference)
    }

    @Test
    fun atmWithdrawalWithSeparateFee() {
        val res = parseOneBank(
            "ONE Bank: ATM withdrawal BDT 5,000.00 from A/C **0042 on 2026-12-31 11:10. Fee BDT 15.00. Avail Bal BDT 20,485.00. TrxID 007788."
        )
        assertEquals(SmsClassification.CANDIDATE, res.classification)
        assertEquals(SmsEventKind.WITHDRAWAL, res.eventKind)
        assertEquals(SmsDirection.TRANSFER, res.direction)
        assertEquals(BigDecimal("5000.00"), res.amount)
        assertEquals(BigDecimal("15.00"), res.fee)
        assertEquals(BigDecimal("20485.00"), res.balance)
        assertEquals("007788", res.transactionId)
    }

    @Test
    fun inboundAndOutboundTransfers() {
        val outbound = parseOneBank(
            "ONE Bank: Fund Transfer BDT 10,000.00 to Demo Recipient from A/C **0042 successful on 2026-12-31 10:05. Fee BDT 10.00. Avail Bal BDT 15,000.00. Ref 008811."
        )
        assertEquals(SmsClassification.CANDIDATE, outbound.classification)
        assertEquals(SmsEventKind.TRANSFER_OUT, outbound.eventKind)
        assertEquals(SmsDirection.TRANSFER, outbound.direction)
        assertEquals(BigDecimal("10000.00"), outbound.amount)
        assertEquals(BigDecimal("10.00"), outbound.fee)

        val inbound = parseOneBank(
            "ONE Bank: Inward transfer BDT 7,500.00 credited to A/C **0042 on 2026-12-31 12:00. Avail Bal BDT 22,500.00. Ref 008822."
        )
        assertEquals(SmsClassification.CANDIDATE, inbound.classification)
        assertEquals(SmsEventKind.TRANSFER_IN, inbound.eventKind)
        assertEquals(SmsDirection.INFLOW, inbound.direction)
        assertEquals(BigDecimal("7500.00"), inbound.amount)
    }

    @Test
    fun feeOnlyAmbiguityAndReversalNeedsReview() {
        val feeOnly = parseOneBank(
            "ONE Bank: A/C **0042 debited Fee BDT 15.00 on 2026-12-31 12:30. Avail Bal BDT 19,985.00."
        )
        assertEquals(SmsClassification.AMBIGUOUS, feeOnly.classification)
        assertEquals(SmsReasonCode.AMBIGUOUS_FEE_ONLY, feeOnly.reasonCode)
        assertNull(feeOnly.amount)
        assertEquals(BigDecimal("15.00"), feeOnly.fee)
        assertTrue(feeOnly.uncertain)

        val reversal = parseOneBank(
            "ONE Bank: Transaction reversed BDT 1,250.00 on A/C **0042 on 2026-12-31 13:00. Avail Bal BDT 21,235.00. Ref 009911."
        )
        assertEquals(SmsClassification.AMBIGUOUS, reversal.classification)
        assertEquals(SmsReasonCode.AMBIGUOUS_REVERSAL_NEEDS_REVIEW, reversal.reasonCode)
        assertEquals(SmsEventKind.REVERSAL, reversal.eventKind)
        assertEquals(SmsDirection.REVERSAL, reversal.direction)
        assertTrue(reversal.uncertain)

        val refund = parseOneBank(
            "ONE Bank: Refunded BDT 400.00 to Card *0421 at Dhaka Books on 2026-12-31 13:10. Avail Bal BDT 21,635.00."
        )
        assertEquals(SmsClassification.CANDIDATE, refund.classification)
        assertEquals(SmsEventKind.REFUND, refund.eventKind)
        assertEquals(SmsDirection.INFLOW, refund.direction)
        assertEquals(BigDecimal("400.00"), refund.amount)
    }

    @Test
    fun bengaliDigitsAndMissingTimeWithExplicitDate() {
        val bengali = parseOneBank(
            "ONE Bank: A/C **০০৪২ ডেবিট টাকা ১,৫০০.০০ তারিখ 2026-12-31। ব্যালেন্স টাকা ২৩,৫০০.০০। Ref ০০৫৫৬৬।"
        )
        assertEquals(SmsClassification.CANDIDATE, bengali.classification)
        assertEquals(BigDecimal("1500.00"), bengali.amount)
        assertEquals(BigDecimal("23500.00"), bengali.balance)
        assertEquals("0042", bengali.maskedAccountHint)
        assertEquals("005566", bengali.reference)
        assertEquals(LocalDate.of(2026, 12, 31), bengali.localDate)
        assertEquals(TimeProvenance.MESSAGE_DATE_ONLY, bengali.timeProvenance)
        assertTrue(bengali.uncertain)
    }

    @Test
    fun genericFallbackLabelWhenBrandOmitted() {
        val generic = parseOneBank(
            "Your A/C **0042 debited BDT 900.00 on 2026-12-31 12:15. Avail Bal BDT 14,100.00.",
            sender = "UNKNOWN-SENDER"
        )
        assertEquals(SmsClassification.CANDIDATE, generic.classification)
        assertEquals(MatcherKind.GENERIC_FALLBACK, generic.matcherKind)
        assertEquals(SmsReasonCode.MATCHED_GENERIC_FALLBACK, generic.reasonCode)
        assertTrue(generic.uncertain)
    }

    @Test
    fun oneBankNegativeCasesIgnoredOrIsolated() {
        val otpWithAmount = parseOneBank("ONE Bank OTP 482910 for BDT 5,000.00 payment. Do not share this code.")
        assertEquals(SmsClassification.IGNORED, otpWithAmount.classification)
        assertEquals(SmsReasonCode.IGNORED_OTP_OR_VERIFICATION, otpWithAmount.reasonCode)
        assertNull(otpWithAmount.amount)

        val promo = parseOneBank("ONE Bank Special Offer! Enjoy 15% cashback offer up to BDT 1,000 on card spend.")
        assertEquals(SmsClassification.IGNORED, promo.classification)
        assertEquals(SmsReasonCode.IGNORED_MARKETING_OR_PROMO, promo.reasonCode)
        assertNull(promo.amount)

        val failed = parseOneBank("ONE Bank: Payment BDT 2,500.00 from A/C **0042 failed due to insufficient funds.")
        assertEquals(SmsClassification.IGNORED, failed.classification)
        assertEquals(SmsReasonCode.IGNORED_FAILED_OR_DECLINED, failed.reasonCode)
        assertNull(failed.amount)

        val balanceOnly = parseOneBank("ONE Bank: Your available balance for A/C **0042 is BDT 25,000.00.")
        assertEquals(SmsClassification.IGNORED, balanceOnly.classification)
        assertEquals(SmsReasonCode.IGNORED_BALANCE_ONLY, balanceOnly.reasonCode)
        assertNull(balanceOnly.amount)

        val pending = parseOneBank("ONE Bank: Your transfer of BDT 3,000.00 is pending processing.")
        assertEquals(SmsClassification.IGNORED, pending.classification)
        assertEquals(SmsReasonCode.IGNORED_PENDING_OR_PROCESSING, pending.reasonCode)
        assertNull(pending.amount)

        // Different bank near-match isolated safely
        val otherBank = parseOneBank(
            "City Bank Alert: Your A/C **9988 debited BDT 1,200.00 on 2026-12-31 11:00. Avail Bal BDT 50,000.00.",
            sender = "CityBank"
        )
        assertEquals(SmsClassification.UNSUPPORTED, otherBank.classification)
        assertEquals(SmsReasonCode.UNSUPPORTED_PROVIDER_MISMATCH, otherBank.reasonCode)
        assertNull(otherBank.amount)
    }

    @Test
    fun mixedCurrencyFeeAndBalanceMarkedAmbiguousAndExcluded() {
        val mixedFee = parseOneBank(
            "ONE Bank: Your A/C ***0042 has been debited BDT 4,500.00 on 2026-12-31 13:15. Fee USD 25.00."
        )
        assertEquals(SmsClassification.AMBIGUOUS, mixedFee.classification)
        assertEquals(SmsReasonCode.AMBIGUOUS_CONFLICTING_CURRENCY, mixedFee.reasonCode)
        assertEquals(BigDecimal("4500.00"), mixedFee.amount)
        assertEquals("BDT", mixedFee.currency)
        assertNull("Mismatched USD fee must be excluded rather than treated as BDT", mixedFee.fee)
        assertNull(mixedFee.feeCurrency)
        assertTrue(mixedFee.uncertain)
        assertTrue(mixedFee.requiresReview)

        val mixedBalance = parseOneBank(
            "ONE Bank: Your A/C ***0042 has been debited BDT 4,500.00 on 2026-12-31 13:15. Avail Bal USD 250.00."
        )
        assertEquals(SmsClassification.AMBIGUOUS, mixedBalance.classification)
        assertEquals(SmsReasonCode.AMBIGUOUS_CONFLICTING_CURRENCY, mixedBalance.reasonCode)
        assertNull("Mismatched USD balance must be excluded rather than treated as BDT", mixedBalance.balance)
        assertNull(mixedBalance.balanceCurrency)
        assertTrue(mixedBalance.uncertain)

        val sameCurrency = parseOneBank(
            "ONE Bank: ATM withdrawal BDT 5,000.00 from A/C **0042 on 2026-12-31 11:10. Fee BDT 15.00. Avail Bal BDT 20,485.00."
        )
        assertEquals(SmsClassification.CANDIDATE, sameCurrency.classification)
        assertEquals("BDT", sameCurrency.feeCurrency)
        assertEquals("BDT", sameCurrency.balanceCurrency)
    }

    @Test
    fun conflictingTimesFlaggedWhileRepeatedEquivalentTimesAccepted() {
        val conflicting = parseOneBank(
            "ONE Bank: Your A/C ***0042 has been debited BDT 4,500.00 on 2026-12-31 13:15 at 19:40."
        )
        assertEquals(SmsClassification.AMBIGUOUS, conflicting.classification)
        assertEquals(SmsReasonCode.AMBIGUOUS_CONFLICTING_TIME, conflicting.reasonCode)
        assertTrue(conflicting.uncertain)
        assertTrue(conflicting.requiresReview)

        val repeatedSameTime = parseOneBank(
            "ONE Bank: Your A/C ***0042 has been debited BDT 4,500.00 on 2026-12-31 13:15 (01:15 PM). Avail Bal BDT 25,500.00."
        )
        assertEquals(SmsClassification.CANDIDATE, repeatedSameTime.classification)
        assertEquals(LocalTime.of(13, 15), repeatedSameTime.localTime)
        assertEquals(TimeProvenance.MESSAGE_DATE_AND_TIME, repeatedSameTime.timeProvenance)
        assertFalse(repeatedSameTime.uncertain)
    }

    @Test
    fun bareBrandMentionWithoutProviderStructureUsesGenericFallback() {
        val bareBrand = parseOneBank(
            "Paid BDT 500.00 for lunch via ONE Bank on 2026-12-31 12:00.",
            sender = "ONE Bank"
        )
        assertEquals(SmsClassification.CANDIDATE, bareBrand.classification)
        assertTrue("Provider should still be marked recognized", bareBrand.providerRecognized)
        assertEquals(MatcherKind.GENERIC_FALLBACK, bareBrand.matcherKind)
        assertEquals(SmsReasonCode.MATCHED_GENERIC_FALLBACK, bareBrand.reasonCode)
        assertTrue(bareBrand.uncertain)
    }
}
