package dev.mint.ledger.smsparse

import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

enum class ProviderKey(val displayName: String) {
    BKASH("bKash"),
    NAGAD("Nagad"),
    ROCKET("Rocket"),
    UPAY("Upay"),
    DBBL("DBBL"),
    CITY_BANK("City Bank"),
    BRAC_BANK("BRAC Bank"),
    EASTERN_BANK("Eastern Bank"),
    ISLAMI_BANK("Islami Bank"),
    ONE_BANK("ONE Bank (Bangladesh)"),
    GENERIC("Generic")
}

enum class SmsClassification {
    CANDIDATE,
    AMBIGUOUS,
    IGNORED,
    UNSUPPORTED
}

enum class MatcherKind {
    PROVIDER_SPECIFIC,
    GENERIC_FALLBACK,
    NONE
}

enum class SmsEventKind {
    PURCHASE,
    WITHDRAWAL,
    DEPOSIT,
    DEBIT,
    CREDIT,
    TRANSFER_OUT,
    TRANSFER_IN,
    MERCHANT_PAYMENT,
    CHARGE,
    REFUND,
    REVERSAL
}

enum class SmsDirection {
    OUTFLOW,
    INFLOW,
    TRANSFER,
    REVERSAL
}

enum class TimeProvenance {
    MESSAGE_DATE_AND_TIME,
    MESSAGE_DATE_ONLY,
    RECEIPT_FALLBACK
}

enum class SmsReasonCode {
    MATCHED_PROVIDER_PATTERN,
    MATCHED_GENERIC_FALLBACK,
    IGNORED_EMPTY_OR_OVERSIZED,
    IGNORED_OTP_OR_VERIFICATION,
    IGNORED_MARKETING_OR_PROMO,
    IGNORED_FAILED_OR_DECLINED,
    IGNORED_PENDING_OR_PROCESSING,
    IGNORED_BALANCE_ONLY,
    IGNORED_NON_TRANSACTIONAL,
    AMBIGUOUS_DIRECTION,
    AMBIGUOUS_MULTIPLE_AMOUNTS,
    AMBIGUOUS_FEE_ONLY,
    AMBIGUOUS_REVERSAL_NEEDS_REVIEW,
    AMBIGUOUS_CONFLICTING_TIME,
    AMBIGUOUS_CONFLICTING_CURRENCY,
    AMBIGUOUS_MISSING_AMOUNT,
    UNSUPPORTED_CURRENCY,
    UNSUPPORTED_PROVIDER_MISMATCH,
    UNSUPPORTED_FORMAT
}

data class SmsInput(
    val provider: ProviderKey,
    val senderLabel: String,
    val body: String,
    val receivedAtMillis: Long,
    val zoneId: ZoneId = ZoneId.of("Asia/Dhaka")
)

/**
 * Structured extraction output. Never retains raw message bodies, never invents zero
 * amounts/fees, never generates persistent IDs, and never authorizes automatic posting.
 */
data class SmsResult(
    val provider: ProviderKey,
    val classification: SmsClassification,
    val reasonCode: SmsReasonCode,
    val matcherKind: MatcherKind = MatcherKind.NONE,
    val providerRecognized: Boolean = false,
    val eventKind: SmsEventKind? = null,
    val direction: SmsDirection? = null,
    val amount: BigDecimal? = null,
    val currency: String? = null,
    val fee: BigDecimal? = null,
    val feeCurrency: String? = null,
    val balance: BigDecimal? = null,
    val balanceCurrency: String? = null,
    val merchant: String? = null,
    val maskedAccountHint: String? = null,
    val transactionId: String? = null,
    val reference: String? = null,
    val localDate: LocalDate? = null,
    val localTime: LocalTime? = null,
    val timeProvenance: TimeProvenance = TimeProvenance.RECEIPT_FALLBACK,
    val uncertain: Boolean = true,
    val requiresReview: Boolean = true,
    val warnings: List<String> = emptyList()
)
