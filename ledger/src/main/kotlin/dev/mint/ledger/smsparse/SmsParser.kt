package dev.mint.ledger.smsparse

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.ResolverStyle
import java.util.Locale

internal data class ProviderProfile(
    val key: ProviderKey,
    val brandTokens: List<String>,
    val senderHints: List<String>,
    val structuralPatterns: List<Regex>,
    val experimentalNote: String
)

internal object ProviderProfiles {
    private val mfsHeaderPattern = Regex(
        """(?i)(?:^|\b)(?:you\s+have\s+received|cash[\s-]*in|cash[\s-]*out|send\s+money|payment\s+of|payment\s+(?:tk\.?|bdt|৳)|paid\s+(?:tk\.?|bdt|৳)|received\s+(?:tk\.?|bdt|৳)|ক্যাশ\s*(?:ইন|আউট)|পেমেন্ট).*(?:trx\s*id|txn\s*id|balance|bal\.?|ব্যালেন্স)"""
    )
    private val bankAlertPattern = Regex(
        """(?i)\b(?:a/c|acct|account|card)\s*(?:no\.?|#|:|-)?\s*[xX*]{1,12}[- ]?[0-9]{3,8}\b.*(?:debited|credited|purchase|spent|deposited|withdraw(?:al|n)|transfer|reversed|refunded|ডেবিট|ক্রেডিট)|(?:debited|credited|purchase|spent|deposited|atm\s+withdraw(?:al|n)|fund\s*transfer|inward\s+transfer|transaction\s+reversed|refunded).*\b(?:a/c|acct|account|card)\s*(?:no\.?|#|:|-)?\s*[xX*]{1,12}[- ]?[0-9]{3,8}\b"""
    )
    private val oneBankPatterns = listOf(
        Regex("""(?i)^(?:one\s*bank(?:\s*plc)?|ok\s*wallet)\b[^.\n]{0,30}\b(?:a/c|acct|account|card|atm\s+withdraw(?:al|n)|fund\s*transfer|inward\s+transfer|transaction\s+reversed|refunded)\b"""),
        Regex("""(?i)^(?:one\s*bank(?:\s*plc)?|ok\s*wallet)\s*[:\-]\s*.*(?:debited|credited|purchase|withdraw(?:al|n)|transfer|reversed|refunded|ডেবিট|ক্রেডিট).*(?:a/c|card|bal(?:ance)?|ব্যালেন্স|ref|trx\s*id|txn\s*id)""")
    )

    val all: Map<ProviderKey, ProviderProfile> = listOf(
        ProviderProfile(ProviderKey.BKASH, listOf("bkash"), listOf("bkash", "16247"), listOf(mfsHeaderPattern), "Synthetic bKash patterns (experimental, review-only)"),
        ProviderProfile(ProviderKey.NAGAD, listOf("nagad"), listOf("nagad", "16167"), listOf(mfsHeaderPattern), "Synthetic Nagad patterns (experimental, review-only)"),
        ProviderProfile(ProviderKey.ROCKET, listOf("rocket", "dbbl mobile"), listOf("rocket", "16216"), listOf(mfsHeaderPattern, bankAlertPattern), "Synthetic Rocket patterns (experimental, review-only)"),
        ProviderProfile(ProviderKey.UPAY, listOf("upay"), listOf("upay", "16268"), listOf(mfsHeaderPattern), "Synthetic Upay patterns (experimental, review-only)"),
        ProviderProfile(ProviderKey.DBBL, listOf("dbbl", "dutch-bangla", "dutch bangla"), listOf("dbbl"), listOf(bankAlertPattern), "Synthetic DBBL patterns (experimental, review-only)"),
        ProviderProfile(ProviderKey.CITY_BANK, listOf("city bank", "citybank", "citytouch"), listOf("citybank", "city bank"), listOf(bankAlertPattern), "Synthetic City Bank patterns (experimental, review-only)"),
        ProviderProfile(ProviderKey.BRAC_BANK, listOf("brac bank", "bracbank", "astha"), listOf("bracbank", "brac bank"), listOf(bankAlertPattern), "Synthetic BRAC Bank patterns (experimental, review-only)"),
        ProviderProfile(ProviderKey.EASTERN_BANK, listOf("eastern bank", "ebl"), listOf("ebl", "eastern bank"), listOf(bankAlertPattern), "Synthetic Eastern Bank patterns (experimental, review-only)"),
        ProviderProfile(ProviderKey.ISLAMI_BANK, listOf("islami bank", "ibbl", "cellfin"), listOf("ibbl", "islami bank"), listOf(bankAlertPattern), "Synthetic Islami Bank patterns (experimental, review-only)"),
        ProviderProfile(ProviderKey.ONE_BANK, listOf("one bank", "onebank", "ok wallet", "one bank plc"), listOf("one bank", "onebank", "obl"), oneBankPatterns, "Synthetic ONE Bank Bangladesh profile (experimental, review-only)")
    ).associateBy { it.key }
}

/**
 * Pure, offline, side-effect-free SMS candidate parser with explicit provider dispatch
 * and dedicated ONE Bank (Bangladesh) handling. Never logs or returns raw SMS bodies.
 */
object SmsParser {

    private const val MAX_BODY_LENGTH = 4096

    // Hard-ignore guards evaluated before any financial field extraction
    private val otpRegex = Regex(
        """(?i)\b(o\.?\s*t\.?\s*p|one[\s-]*time\s*(?:password|passcode|pin|code)|verification\s*code|security\s*code|login\s*code|auth(?:entication)?\s*code|mpin|tpin|pin\s*(?:code|is|:)|do\s+not\s+share|never\s+share|expires?\s+in\s+\d+)\b|ওটিপি|ও[\s.-]*টি[\s.-]*পি|পিন|গোপন\s*কোড|যাচাই\s*কোড"""
    )
    private val marketingRegex = Regex(
        """(?i)\b(promo(?:tion(?:al)?)?|offer|discount|cashback\s+offer|win\s+up\s+to|bonus\s+up\s+to|pre[\s-]*approved|loan\s+offer|credit\s+offer|apply\s+now|enjoy\s+\d+%|flat\s+\d+%|up\s+to\s+\d+%)\b|অফার|ছাড়|বোনাস\s*অফার"""
    )
    private val failedRegex = Regex(
        """(?i)\b(failed|declined|unsuccessful|not\s+successful|not\s+completed|could\s+not\s+be\s+processed|rejected|cancelled|canceled|insufficient\s+(?:funds|balance)|invalid\s+(?:pin|card|account))\b|ব্যর্থ|বাতিল"""
    )
    private val pendingRegex = Regex(
        """(?i)\b(pending|under\s+process(?:ing)?|processing|in\s+progress|request(?:ed)?\s+for|awaiting\s+approval|will\s+be\s+(?:debited|credited|processed))\b|প্রক্রিয়াধীন"""
    )
    private val balanceOnlyRegex = Regex(
        """(?i)^(?:your\s+)?(?:[\w\s.*-]{0,40})?(?:available|current|account|ledger)?\s*(?:balance|bal)\s*(?:is|as\s+of|:|=)\s*(?:bdt|tk\.?|৳|টাকা|usd|eur|gbp|inr)?\s*[0-9,.]+"""
    )

    private val balanceCueRegex = Regex(
        """(?i)\b(?:available|current|account|ledger)?\s*(?:balance|bal\.?)\b|ব্যালেন্স"""
    )

    // Direction & event cues
    private val reversalRegex = Regex("""(?i)\b(revers(?:al|ed)|refund(?:ed)?|chargeback)\b|ফেরত""")
    private val atmRegex = Regex("""(?i)\b(atm\s+withdraw(?:al|n)?|cash[\s-]*out|cash\s+withdraw(?:al|n)?|withdrawn\s+from\s+atm)\b|ক্যাশ\s*আউট""")
    private val transferOutRegex = Regex("""(?i)\b(fund\s*transfer(?:red)?|npsb\s+(?:out|transfer)|beftn\s+(?:out|transfer)|rtgs\s+transfer|send\s+money|transferred\s+to|sent\s+(?:tk\.?|bdt|৳|\d))\b|পাঠিয়েছেন""")
    private val transferInRegex = Regex("""(?i)\b(received\s+(?:fund\s*)?(?:transfer|fund|money)|npsb\s+(?:in|credit)|beftn\s+(?:in|credit)|inward\s+(?:fund\s*)?transfer|incoming\s+(?:fund\s*)?transfer)\b""")
    private val merchantPurchaseRegex = Regex("""(?i)\b(card\s+(?:purchase|spent|transaction|payment)|pos\s+(?:purchase|txn|transaction)|e-?com(?:merce)?\s+(?:purchase|txn|payment)|payment\s+(?:of|to)|paid\s+(?:tk\.?|bdt|৳|\d)|purchase)\b|পেমেন্ট""")
    private val depositRegex = Regex("""(?i)\b(cash[\s-]*in|cash\s+deposit(?:ed)?|deposited)\b|ক্যাশ\s*ইন""")
    private val chargeRegex = Regex("""(?i)\b(service\s+charge|maintenance\s+fee|annual\s+fee|sms\s+charge|excise\s+duty)\b""")
    private val debitWordRegex = Regex("""(?i)\b(debited|debit|spent|paid|payment|purchase|withdrawn|withdrawal|sent|cash[\s-]*out|deducted|transferred\s+to)\b|ডেবিট|পেমেন্ট|প্রদান|পাঠিয়েছেন""")
    private val creditWordRegex = Regex("""(?i)\b(credited|credit(?!\s+(?:card|limit|offer))|received|deposit(?:ed)?|cash[\s-]*in)\b|ক্রেডিট|পেয়েছেন""")

    // Money token matcher: captures optional role label, explicit currency marker, and numeric token
    private val moneyRegex = Regex(
        """(?i)(available\s+bal(?:ance)?|avail\.?\s*bal(?:ance)?|current\s+bal(?:ance)?|prev(?:ious)?\s+bal(?:ance)?|credit\s+limit|avail(?:able)?\s+limit|balance|bal\.?|ব্যালেন্স|fee|charge|vat|চার্জ)?\s*[:=]?\s*(BDT|Tk\.?|৳|টাকা|USD|EUR|GBP|INR|JPY|AED|SAR|SGD|AUD|CAD|\$)\s*[:=]?\s*([0-9][0-9,]*(?:\.[0-9]+)?)|([0-9][0-9,]*(?:\.[0-9]+)?)\s*(BDT|Tk\.?|৳|টাকা|USD|EUR|GBP|INR)"""
    )
    private val supportedCurrencies = setOf("BDT", "USD", "EUR", "GBP", "INR")
    private val validNumberRegex = Regex("""^(?:\d+|\d{1,3}(?:,\d{3})+|\d{1,2}(?:,\d{2})+,\d{3})(?:\.\d{1,4})?$""")

    // Identifier extractors preserving leading zeros
    private val accountHintRegex = Regex("""(?i)\b(?:a/c|acct|account|card)\s*(?:no\.?|#|:|-)?\s*(?:[xX*]{1,12}[- ]?)?([0-9]{3,8})\b""")
    private val txnIdRegex = Regex("""(?i)\b(?:trx\s*id|txn\s*id|transaction\s*id|trxn\s*id|utr)\s*[:#-]?\s*([A-Za-z0-9_-]{4,40})\b""")
    private val refRegex = Regex("""(?i)\b(?:ref(?:erence)?(?:\s*no\.?)?|rrn)\s*[:#-]?\s*([A-Za-z0-9_-]{2,32})\b""")
    private val merchantRegex = Regex(
        """(?i)\b(?:at|to|from|merchant\s*[:=-])\s+([\p{L}0-9&'.*/-]+(?: [\p{L}0-9&'.*/-]+){0,4}?)(?=[.,;]|$|\s+(?:on|at|date|time|is|was|has|successful|successfully|fee|charge|bal|avail|available|trx|txn|ref|via|using|from|with)\b)"""
    )

    // Date and time patterns
    private val isoDateRegex = Regex("""\b(\d{4}-\d{2}-\d{2})\b""")
    private val dmySlashOrDashRegex = Regex("""\b(\d{1,2}[/-]\d{1,2}[/-]\d{4})\b""")
    private val dMonYRegex = Regex("""(?i)\b(\d{1,2}[-\s](?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[-\s]\d{4})\b""")
    private val time12Regex = Regex("""(?i)\b(\d{1,2}:\d{2}(?::\d{2})?\s*(?:AM|PM))\b""")
    private val time24Regex = Regex("""\b([01]?\d|2[0-3]):([0-5]\d)(?::([0-5]\d))?\b""")

    private val dMonYFormatter: DateTimeFormatter = DateTimeFormatterBuilder()
        .parseCaseInsensitive()
        .appendPattern("d-MMM-uuuu")
        .toFormatter(Locale.ENGLISH)
        .withResolverStyle(ResolverStyle.STRICT)

    private val dmyDashFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d-M-uuuu")
        .withResolverStyle(ResolverStyle.STRICT)

    fun parse(input: SmsInput): SmsResult {
        if (input.body.isBlank() || input.body.length > MAX_BODY_LENGTH) {
            return ignored(input.provider, SmsReasonCode.IGNORED_EMPTY_OR_OVERSIZED)
        }

        val text = normalizeDigits(input.body).replace(Regex("\\s+"), " ").trim()
        if (text.isEmpty()) {
            return ignored(input.provider, SmsReasonCode.IGNORED_EMPTY_OR_OVERSIZED)
        }

        // 1. Cross-provider mismatch isolation BEFORE extracting financial fields
        if (input.provider != ProviderKey.GENERIC) {
            val conflicting = detectConflictingProvider(input.provider, input.senderLabel, text)
            if (conflicting != null) {
                return SmsResult(
                    provider = input.provider,
                    classification = SmsClassification.UNSUPPORTED,
                    reasonCode = SmsReasonCode.UNSUPPORTED_PROVIDER_MISMATCH,
                    matcherKind = MatcherKind.NONE,
                    uncertain = true,
                    requiresReview = true,
                    warnings = listOf("Message text or sender references a different provider (${conflicting.displayName})")
                )
            }
        }

        // 2. Hard negative filters (must return zero financial fields)
        if (otpRegex.containsMatchIn(text)) {
            return ignored(input.provider, SmsReasonCode.IGNORED_OTP_OR_VERIFICATION)
        }
        if (marketingRegex.containsMatchIn(text)) {
            return ignored(input.provider, SmsReasonCode.IGNORED_MARKETING_OR_PROMO)
        }
        if (failedRegex.containsMatchIn(text)) {
            return ignored(input.provider, SmsReasonCode.IGNORED_FAILED_OR_DECLINED)
        }
        if (pendingRegex.containsMatchIn(text)) {
            return ignored(input.provider, SmsReasonCode.IGNORED_PENDING_OR_PROCESSING)
        }

        // 3. Extract money tokens and roles
        val rawTokens = extractMoneyTokens(text)
        val hasActionCue = debitWordRegex.containsMatchIn(text) ||
            creditWordRegex.containsMatchIn(text) ||
            reversalRegex.containsMatchIn(text) ||
            atmRegex.containsMatchIn(text) ||
            transferOutRegex.containsMatchIn(text) ||
            transferInRegex.containsMatchIn(text) ||
            chargeRegex.containsMatchIn(text) ||
            Regex("""(?i)\b(transaction|txn|transfer|লেনদেন)\b""").containsMatchIn(text)

        if (rawTokens.isEmpty()) {
            return ignored(input.provider, SmsReasonCode.IGNORED_NON_TRANSACTIONAL)
        }

        val principalTokens = rawTokens.filter { it.role == TokenRole.PRINCIPAL }
        val feeTokens = rawTokens.filter { it.role == TokenRole.FEE }
        val balanceTokens = rawTokens.filter { it.role == TokenRole.BALANCE }
        val limitTokens = rawTokens.filter { it.role == TokenRole.LIMIT }

        // Balance-only or limit-only alert with no transaction cue
        if (!hasActionCue) {
            if (
                balanceOnlyRegex.containsMatchIn(text) ||
                balanceCueRegex.containsMatchIn(text) ||
                (principalTokens.isEmpty() && feeTokens.isEmpty() && (balanceTokens.isNotEmpty() || limitTokens.isNotEmpty()))
            ) {
                return ignored(input.provider, SmsReasonCode.IGNORED_BALANCE_ONLY)
            }
            return ignored(input.provider, SmsReasonCode.IGNORED_NON_TRANSACTIONAL)
        }

        // Currency validation (explicit currency required; unsupported currencies rejected cleanly)
        val primaryCurrencies = (principalTokens.ifEmpty { feeTokens }).map { it.currency }.distinct()
        val allCurrencies = rawTokens.map { it.currency }.distinct()
        if (primaryCurrencies.any { it !in supportedCurrencies }) {
            return SmsResult(
                provider = input.provider,
                classification = SmsClassification.UNSUPPORTED,
                reasonCode = SmsReasonCode.UNSUPPORTED_CURRENCY,
                matcherKind = MatcherKind.NONE,
                providerRecognized = isProviderRecognized(input, text),
                currency = primaryCurrencies.firstOrNull(),
                uncertain = true,
                requiresReview = true,
                warnings = listOf("Unsupported or unrecognized currency code")
            )
        }
        val providerRecognized = isProviderRecognized(input, text)
        val matcherKind = resolveMatcherKind(input, text, providerRecognized)

        if (primaryCurrencies.size > 1) {
            return SmsResult(
                provider = input.provider,
                classification = SmsClassification.AMBIGUOUS,
                reasonCode = SmsReasonCode.AMBIGUOUS_CONFLICTING_CURRENCY,
                matcherKind = matcherKind,
                providerRecognized = providerRecognized,
                uncertain = true,
                requiresReview = true,
                warnings = listOf("Multiple conflicting currencies found in transaction tokens")
            )
        }

        // Validate numeric formatting of every parsed token
        val invalidNumber = rawTokens.any { it.value == null }
        val warnings = mutableListOf<String>()
        if (invalidNumber) warnings.add("At least one numeric token used an ambiguous or invalid separator")

        // Extract date/time with explicit provenance
        val timeInfo = extractDateTime(text, input.receivedAtMillis, input.zoneId)
        warnings.addAll(timeInfo.warnings)

        // Extract identifiers & metadata (preserving leading zeros)
        val accountHint = accountHintRegex.find(text)?.groupValues?.get(1)
        val txnId = txnIdRegex.find(text)?.groupValues?.get(1)
        val ref = refRegex.find(text)?.groupValues?.get(1)
        val merchant = extractMerchant(text)

        val principalCurrency = (principalTokens.firstOrNull() ?: feeTokens.firstOrNull())?.currency
        val rawFeeToken = feeTokens.singleOrNull()
        val rawBalanceToken = balanceTokens.lastOrNull()
        if (feeTokens.size > 1) warnings.add("Multiple fee tokens detected")
        if (balanceTokens.size > 1) warnings.add("Multiple balance tokens detected; used latest balance token")

        var mixedCurrencyConflict = false
        val fee: BigDecimal?
        val feeCurrency: String?
        if (rawFeeToken != null && principalTokens.isNotEmpty() && principalCurrency != null && rawFeeToken.currency != principalCurrency) {
            mixedCurrencyConflict = true
            fee = null
            feeCurrency = null
            warnings.add("Fee currency (${rawFeeToken.currency}) conflicts with transaction currency ($principalCurrency); fee excluded for manual review")
        } else {
            fee = rawFeeToken?.value
            feeCurrency = rawFeeToken?.currency
        }

        val balance: BigDecimal?
        val balanceCurrency: String?
        if (rawBalanceToken != null && principalCurrency != null && rawBalanceToken.currency != principalCurrency) {
            mixedCurrencyConflict = true
            balance = null
            balanceCurrency = null
            warnings.add("Balance currency (${rawBalanceToken.currency}) conflicts with transaction currency ($principalCurrency); balance excluded for manual review")
        } else {
            balance = rawBalanceToken?.value
            balanceCurrency = rawBalanceToken?.currency
        }
        if (allCurrencies.any { it !in supportedCurrencies }) {
            mixedCurrencyConflict = true
            warnings.add("Unsupported secondary currency detected in message; excluded for manual review")
        }

        // Fee-only ambiguity (e.g., fee mentioned without principal amount unless explicit standalone charge)
        if (principalTokens.isEmpty() && feeTokens.isNotEmpty()) {
            val isExplicitCharge = chargeRegex.containsMatchIn(text)
            if (!isExplicitCharge) {
                return SmsResult(
                    provider = input.provider,
                    classification = SmsClassification.AMBIGUOUS,
                    reasonCode = SmsReasonCode.AMBIGUOUS_FEE_ONLY,
                    matcherKind = matcherKind,
                    providerRecognized = providerRecognized,
                    eventKind = SmsEventKind.CHARGE,
                    direction = SmsDirection.OUTFLOW,
                    amount = null,
                    currency = feeTokens.first().currency,
                    fee = fee,
                    feeCurrency = feeCurrency,
                    balance = balance,
                    balanceCurrency = balanceCurrency,
                    merchant = merchant,
                    maskedAccountHint = accountHint,
                    transactionId = txnId,
                    reference = ref,
                    localDate = timeInfo.date,
                    localTime = timeInfo.time,
                    timeProvenance = timeInfo.provenance,
                    uncertain = true,
                    requiresReview = true,
                    warnings = warnings + "Only a fee/charge amount was found without a principal transaction amount"
                )
            }
        }

        // Multiple principal amounts -> ambiguous
        if (principalTokens.size > 1) {
            return SmsResult(
                provider = input.provider,
                classification = SmsClassification.AMBIGUOUS,
                reasonCode = SmsReasonCode.AMBIGUOUS_MULTIPLE_AMOUNTS,
                matcherKind = matcherKind,
                providerRecognized = providerRecognized,
                currency = principalTokens.first().currency,
                fee = fee,
                feeCurrency = feeCurrency,
                balance = balance,
                balanceCurrency = balanceCurrency,
                merchant = merchant,
                maskedAccountHint = accountHint,
                transactionId = txnId,
                reference = ref,
                localDate = timeInfo.date,
                localTime = timeInfo.time,
                timeProvenance = timeInfo.provenance,
                uncertain = true,
                requiresReview = true,
                warnings = warnings + "Multiple principal amounts detected; manual selection required"
            )
        }

        val amountToken = principalTokens.singleOrNull() ?: feeTokens.singleOrNull()
        val amount = amountToken?.value?.takeIf { it.signum() > 0 }
        val currency = amountToken?.currency
        if (amount == null) {
            return SmsResult(
                provider = input.provider,
                classification = SmsClassification.AMBIGUOUS,
                reasonCode = SmsReasonCode.AMBIGUOUS_MISSING_AMOUNT,
                matcherKind = matcherKind,
                providerRecognized = providerRecognized,
                currency = currency,
                fee = fee,
                feeCurrency = feeCurrency,
                balance = balance,
                balanceCurrency = balanceCurrency,
                merchant = merchant,
                maskedAccountHint = accountHint,
                transactionId = txnId,
                reference = ref,
                localDate = timeInfo.date,
                localTime = timeInfo.time,
                timeProvenance = timeInfo.provenance,
                uncertain = true,
                requiresReview = true,
                warnings = warnings + "Transaction amount could not be unambiguously parsed"
            )
        }

        // Classify event kind & direction conservatively
        val (eventKind, direction) = classifyEvent(text, principalTokens.isEmpty() && feeTokens.isNotEmpty())
        if (direction == null) {
            return SmsResult(
                provider = input.provider,
                classification = SmsClassification.AMBIGUOUS,
                reasonCode = SmsReasonCode.AMBIGUOUS_DIRECTION,
                matcherKind = matcherKind,
                providerRecognized = providerRecognized,
                eventKind = eventKind,
                direction = null,
                amount = amount,
                currency = currency,
                fee = fee,
                feeCurrency = feeCurrency,
                balance = balance,
                balanceCurrency = balanceCurrency,
                merchant = merchant,
                maskedAccountHint = accountHint,
                transactionId = txnId,
                reference = ref,
                localDate = timeInfo.date,
                localTime = timeInfo.time,
                timeProvenance = timeInfo.provenance,
                uncertain = true,
                requiresReview = true,
                warnings = warnings + "Conflicting or missing debit/credit direction"
            )
        }

        if (timeInfo.conflicting) {
            return SmsResult(
                provider = input.provider,
                classification = SmsClassification.AMBIGUOUS,
                reasonCode = SmsReasonCode.AMBIGUOUS_CONFLICTING_TIME,
                matcherKind = matcherKind,
                providerRecognized = providerRecognized,
                eventKind = eventKind,
                direction = direction,
                amount = amount,
                currency = currency,
                fee = if (principalTokens.isEmpty()) null else fee,
                feeCurrency = if (principalTokens.isEmpty()) null else feeCurrency,
                balance = balance,
                balanceCurrency = balanceCurrency,
                merchant = merchant,
                maskedAccountHint = accountHint,
                transactionId = txnId,
                reference = ref,
                localDate = timeInfo.date,
                localTime = timeInfo.time,
                timeProvenance = timeInfo.provenance,
                uncertain = true,
                requiresReview = true,
                warnings = warnings
            )
        }

        if (mixedCurrencyConflict) {
            return SmsResult(
                provider = input.provider,
                classification = SmsClassification.AMBIGUOUS,
                reasonCode = SmsReasonCode.AMBIGUOUS_CONFLICTING_CURRENCY,
                matcherKind = matcherKind,
                providerRecognized = providerRecognized,
                eventKind = eventKind,
                direction = direction,
                amount = amount,
                currency = currency,
                fee = if (principalTokens.isEmpty()) null else fee,
                feeCurrency = if (principalTokens.isEmpty()) null else feeCurrency,
                balance = balance,
                balanceCurrency = balanceCurrency,
                merchant = merchant,
                maskedAccountHint = accountHint,
                transactionId = txnId,
                reference = ref,
                localDate = timeInfo.date,
                localTime = timeInfo.time,
                timeProvenance = timeInfo.provenance,
                uncertain = true,
                requiresReview = true,
                warnings = warnings
            )
        }

        // Reversals always require explicit review and are never silent credits
        if (eventKind == SmsEventKind.REVERSAL) {
            warnings.add("Reversal requires manual linking to avoid a duplicate credit")
        }

        val hasCompletionCue = Regex("""(?i)\b(debited|credited|paid|received|sent|spent|withdrawn|deposited|successful|completed|refunded|reversed|charged)\b|ডেবিট|ক্রেডিট|পেমেন্ট|পেয়েছেন|পাঠিয়েছেন|ফেরত""")
            .containsMatchIn(text)

        val uncertain = invalidNumber ||
            !hasCompletionCue ||
            timeInfo.provenance != TimeProvenance.MESSAGE_DATE_AND_TIME ||
            eventKind == SmsEventKind.REVERSAL ||
            currency != "BDT" ||
            feeTokens.size > 1 ||
            balanceTokens.size > 1 ||
            matcherKind == MatcherKind.GENERIC_FALLBACK

        val reason = when {
            eventKind == SmsEventKind.REVERSAL -> SmsReasonCode.AMBIGUOUS_REVERSAL_NEEDS_REVIEW
            matcherKind == MatcherKind.PROVIDER_SPECIFIC -> SmsReasonCode.MATCHED_PROVIDER_PATTERN
            else -> SmsReasonCode.MATCHED_GENERIC_FALLBACK
        }
        val classification = if (eventKind == SmsEventKind.REVERSAL) {
            SmsClassification.AMBIGUOUS
        } else {
            SmsClassification.CANDIDATE
        }

        return SmsResult(
            provider = input.provider,
            classification = classification,
            reasonCode = reason,
            matcherKind = matcherKind,
            providerRecognized = providerRecognized,
            eventKind = eventKind,
            direction = direction,
            amount = amount,
            currency = currency,
            fee = if (principalTokens.isEmpty()) null else fee,
            feeCurrency = if (principalTokens.isEmpty()) null else feeCurrency,
            balance = balance,
            balanceCurrency = balanceCurrency,
            merchant = merchant,
            maskedAccountHint = accountHint,
            transactionId = txnId,
            reference = ref,
            localDate = timeInfo.date,
            localTime = timeInfo.time,
            timeProvenance = timeInfo.provenance,
            uncertain = uncertain,
            requiresReview = true,
            warnings = warnings
        )
    }

    internal fun normalizeDigits(input: String): String =
        input.map { ch -> if (ch in '০'..'৯') ('0'.code + (ch - '০')).toChar() else ch }.joinToString("")

    private fun ignored(provider: ProviderKey, reason: SmsReasonCode) = SmsResult(
        provider = provider,
        classification = SmsClassification.IGNORED,
        reasonCode = reason,
        matcherKind = MatcherKind.NONE,
        uncertain = false,
        requiresReview = false
    )

    private fun detectConflictingProvider(expected: ProviderKey, sender: String, text: String): ProviderKey? {
        val profile = ProviderProfiles.all[expected] ?: return null
        val lowerSender = sender.lowercase(Locale.ENGLISH)
        val lowerText = text.lowercase(Locale.ENGLISH)

        val matchesOwn = profile.brandTokens.any { lowerText.contains(it) } ||
            profile.senderHints.any { lowerSender.contains(it) }

        // Check if text/sender clearly identifies another provider's header/brand
        for ((otherKey, otherProfile) in ProviderProfiles.all) {
            if (otherKey == expected) continue
            // Allow counter-party mentions like "transfer to bKash" when own bank is explicitly branded
            val senderIsOther = otherProfile.senderHints.any { hint ->
                lowerSender.contains(hint) && !profile.senderHints.any { lowerSender.contains(it) }
            }
            val headerIsOther = otherProfile.brandTokens.any { token ->
                lowerText.startsWith(token) || lowerText.contains("$token alert") || lowerText.contains("your $token ")
            }
            if ((senderIsOther || headerIsOther) && !matchesOwn) {
                return otherKey
            }
        }
        return null
    }

    private fun isProviderRecognized(input: SmsInput, text: String): Boolean {
        if (input.provider == ProviderKey.GENERIC) return false
        val profile = ProviderProfiles.all[input.provider] ?: return false
        val lowerSender = input.senderLabel.lowercase(Locale.ENGLISH)
        val lowerText = text.lowercase(Locale.ENGLISH)
        return profile.brandTokens.any { lowerText.contains(it) } ||
            profile.senderHints.any { lowerSender.contains(it) }
    }

    private fun resolveMatcherKind(input: SmsInput, text: String, providerRecognized: Boolean): MatcherKind {
        if (input.provider == ProviderKey.GENERIC || !providerRecognized) return MatcherKind.GENERIC_FALLBACK
        val profile = ProviderProfiles.all[input.provider] ?: return MatcherKind.GENERIC_FALLBACK
        val hasStructuralMatch = profile.structuralPatterns.any { it.containsMatchIn(text) }
        return if (hasStructuralMatch) MatcherKind.PROVIDER_SPECIFIC else MatcherKind.GENERIC_FALLBACK
    }

    private enum class TokenRole { PRINCIPAL, FEE, BALANCE, LIMIT }
    private data class MoneyToken(val role: TokenRole, val currency: String, val value: BigDecimal?)

    private fun extractMoneyTokens(text: String): List<MoneyToken> {
        val out = mutableListOf<MoneyToken>()
        for (match in moneyRegex.findAll(text)) {
            val rawLabel = match.groupValues[1].lowercase(Locale.ENGLISH).trim()
            val rawCurrency = match.groupValues[2].ifEmpty { match.groupValues[5] }
            val rawNum = match.groupValues[3].ifEmpty { match.groupValues[4] }
            val currency = normalizeCurrency(rawCurrency)
            val role = when {
                rawLabel.contains("limit") -> TokenRole.LIMIT
                rawLabel.contains("bal") || rawLabel.contains("ব্যালেন্স") -> TokenRole.BALANCE
                rawLabel.contains("fee") || rawLabel.contains("charge") || rawLabel.contains("vat") || rawLabel.contains("চার্জ") -> TokenRole.FEE
                else -> {
                    // Check preceding 24 chars if role appeared before a trailing-currency token
                    val before = text.substring((match.range.first - 24).coerceAtLeast(0), match.range.first).lowercase(Locale.ENGLISH)
                    when {
                        before.contains("limit") -> TokenRole.LIMIT
                        before.contains("bal") || before.contains("ব্যালেন্স") -> TokenRole.BALANCE
                        before.contains("fee") || before.contains("charge") || before.contains("চার্জ") -> TokenRole.FEE
                        else -> TokenRole.PRINCIPAL
                    }
                }
            }
            val parsed = parseDecimal(rawNum)
            out.add(MoneyToken(role, currency, parsed))
        }
        return out
    }

    private fun normalizeCurrency(raw: String): String = when (raw.uppercase(Locale.ENGLISH).trimEnd('.')) {
        "TK", "BDT", "৳", "টাকা" -> "BDT"
        "$" -> "USD"
        else -> raw.uppercase(Locale.ENGLISH)
    }

    private fun parseDecimal(raw: String): BigDecimal? {
        if (!validNumberRegex.matches(raw)) return null
        return runCatching { BigDecimal(raw.replace(",", "")) }.getOrNull()
    }

    private fun classifyEvent(text: String, standaloneFee: Boolean): Pair<SmsEventKind?, SmsDirection?> {
        if (standaloneFee) return SmsEventKind.CHARGE to SmsDirection.OUTFLOW
        if (reversalRegex.containsMatchIn(text)) {
            val isRefund = Regex("""(?i)\brefund(?:ed)?\b|ফেরত""").containsMatchIn(text)
            return if (isRefund) SmsEventKind.REFUND to SmsDirection.INFLOW
            else SmsEventKind.REVERSAL to SmsDirection.REVERSAL
        }
        if (atmRegex.containsMatchIn(text)) return SmsEventKind.WITHDRAWAL to SmsDirection.TRANSFER
        if (transferInRegex.containsMatchIn(text)) return SmsEventKind.TRANSFER_IN to SmsDirection.INFLOW
        if (transferOutRegex.containsMatchIn(text)) return SmsEventKind.TRANSFER_OUT to SmsDirection.TRANSFER
        if (depositRegex.containsMatchIn(text)) return SmsEventKind.DEPOSIT to SmsDirection.INFLOW
        if (chargeRegex.containsMatchIn(text)) return SmsEventKind.CHARGE to SmsDirection.OUTFLOW

        val isDebit = debitWordRegex.containsMatchIn(text)
        val isCredit = creditWordRegex.containsMatchIn(text)
        if (isDebit && isCredit) return null to null
        if (isDebit) {
            val kind = if (merchantPurchaseRegex.containsMatchIn(text)) {
                if (Regex("""(?i)\bcard\b|\bpos\b|\bpurchase\b""").containsMatchIn(text)) SmsEventKind.PURCHASE
                else SmsEventKind.MERCHANT_PAYMENT
            } else SmsEventKind.DEBIT
            return kind to SmsDirection.OUTFLOW
        }
        if (isCredit) return SmsEventKind.CREDIT to SmsDirection.INFLOW
        return null to null
    }

    private fun extractMerchant(text: String): String? {
        val raw = merchantRegex.find(text)?.groupValues?.get(1)?.trim() ?: return null
        if (raw.isEmpty()) return null
        // Exclude pure date/account tokens mistakenly captured after "at"/"from"
        if (Regex("""^(?:a/c|acct|account|card|\d{1,2}[:/-]\d{2})""", RegexOption.IGNORE_CASE).containsMatchIn(raw)) {
            return null
        }
        return raw.take(64)
    }

    private data class TimeInfo(
        val date: LocalDate,
        val time: LocalTime,
        val provenance: TimeProvenance,
        val conflicting: Boolean,
        val warnings: List<String>
    )

    private fun extractDateTime(text: String, receivedAtMillis: Long, zoneId: ZoneId): TimeInfo {
        val receipt = Instant.ofEpochMilli(receivedAtMillis).atZone(zoneId)
        val foundDates = LinkedHashSet<LocalDate>()
        val warnings = mutableListOf<String>()

        for (m in isoDateRegex.findAll(text)) {
            runCatching { LocalDate.parse(m.groupValues[1]) }.getOrNull()?.let { foundDates.add(it) }
                ?: warnings.add("Ignored invalid ISO date token")
        }
        for (m in dMonYRegex.findAll(text)) {
            val normalized = m.groupValues[1].replace(' ', '-')
            runCatching { LocalDate.parse(normalized, dMonYFormatter) }.getOrNull()?.let { foundDates.add(it) }
                ?: warnings.add("Ignored invalid DD-MMM-YYYY date token")
        }
        for (m in dmySlashOrDashRegex.findAll(text)) {
            val normalized = m.groupValues[1].replace('/', '-')
            runCatching { LocalDate.parse(normalized, dmyDashFormatter) }.getOrNull()?.let { foundDates.add(it) }
                ?: warnings.add("Ignored invalid DD/MM/YYYY date token")
        }

        if (foundDates.size > 1) {
            return TimeInfo(
                date = receipt.toLocalDate(),
                time = receipt.toLocalTime().withSecond(0).withNano(0),
                provenance = TimeProvenance.RECEIPT_FALLBACK,
                conflicting = true,
                warnings = warnings + "Conflicting dates found in message"
            )
        }

        val parsedDate = foundDates.firstOrNull()
        val (parsedTime, conflictingTimes) = extractTimes(text)

        if (conflictingTimes) {
            return TimeInfo(
                date = parsedDate ?: receipt.toLocalDate(),
                time = receipt.toLocalTime().withSecond(0).withNano(0),
                provenance = if (parsedDate != null) TimeProvenance.MESSAGE_DATE_ONLY else TimeProvenance.RECEIPT_FALLBACK,
                conflicting = true,
                warnings = warnings + "Conflicting times found in message"
            )
        }

        return when {
            parsedDate != null && parsedTime != null -> TimeInfo(
                date = parsedDate,
                time = parsedTime,
                provenance = TimeProvenance.MESSAGE_DATE_AND_TIME,
                conflicting = false,
                warnings = warnings
            )
            parsedDate != null -> TimeInfo(
                date = parsedDate,
                time = receipt.toLocalTime().withSecond(0).withNano(0),
                provenance = TimeProvenance.MESSAGE_DATE_ONLY,
                conflicting = false,
                warnings = warnings + "Message had explicit date but no time; receipt time used"
            )
            else -> TimeInfo(
                date = receipt.toLocalDate(),
                time = receipt.toLocalTime().withSecond(0).withNano(0),
                provenance = TimeProvenance.RECEIPT_FALLBACK,
                conflicting = false,
                warnings = warnings + "Message had no explicit date; receipt timestamp used"
            )
        }
    }

    private fun extractTimes(text: String): Pair<LocalTime?, Boolean> {
        val found = LinkedHashSet<LocalTime>()
        val coveredRanges = mutableListOf<IntRange>()

        for (match in time12Regex.findAll(text)) {
            coveredRanges.add(match.range)
            val raw = match.groupValues[1].uppercase(Locale.ENGLISH).replace(Regex("\\s+"), " ").trim()
            val fmt = if (raw.count { it == ':' } == 2) {
                DateTimeFormatter.ofPattern("h:mm:ss a", Locale.ENGLISH)
            } else {
                DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
            }
            runCatching { LocalTime.parse(raw, fmt).withSecond(0).withNano(0) }.getOrNull()?.let { found.add(it) }
        }
        for (match in time24Regex.findAll(text)) {
            if (coveredRanges.any { match.range.first <= it.last && match.range.last >= it.first }) continue
            val h = match.groupValues[1].toIntOrNull() ?: continue
            val m = match.groupValues[2].toIntOrNull() ?: continue
            runCatching { LocalTime.of(h, m) }.getOrNull()?.let { found.add(it) }
        }

        return when {
            found.isEmpty() -> null to false
            found.size == 1 -> found.first() to false
            else -> null to true
        }
    }
}
