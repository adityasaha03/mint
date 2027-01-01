package dev.mint.ledger.calculators

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

enum class DayCountConvention(val basisDays: Int, val label: String) {
    ACTUAL_365(365, "Actual/365 fixed"),
    ACTUAL_360(360, "Actual/360"),
    THIRTY_360(360, "30/360"),
    LEAP_366(366, "Actual/366 leap year")
}

enum class BillingInterval(val periodsPerYear: Int, val label: String) {
    DAILY(365, "Daily (365/year)"),
    WEEKLY(52, "Weekly (52/year)"),
    BIWEEKLY(26, "Bi-weekly (26/year)"),
    MONTHLY(12, "Monthly (12/year)"),
    QUARTERLY(4, "Quarterly (4/year)"),
    SEMIANNUAL(2, "Semi-annual (2/year)"),
    YEARLY(1, "Yearly (1/year)")
}

data class InterestResult(
    val principal: BigDecimal,
    val grossInterest: BigDecimal,
    val withholding: BigDecimal,
    val netInterest: BigDecimal,
    val totalAmount: BigDecimal,
    val assumptions: List<String>
)

data class AmortizationRow(
    val installmentNumber: Int,
    val openingPrincipal: BigDecimal,
    val payment: BigDecimal,
    val principal: BigDecimal,
    val interest: BigDecimal,
    val endingPrincipal: BigDecimal
)

data class LoanScheduleResult(
    val principal: BigDecimal,
    val monthlyPayment: BigDecimal,
    val totalInterest: BigDecimal,
    val processingFee: BigDecimal,
    val totalPrincipalPaid: BigDecimal,
    val totalCashOutflow: BigDecimal,
    val rows: List<AmortizationRow>,
    val assumptions: List<String>
)

data class EarlySettlementResult(
    val paidInstallments: Int,
    val remainingPrincipal: BigDecimal,
    val accruedInterest: BigDecimal,
    val settlementFee: BigDecimal,
    val totalPayoff: BigDecimal,
    val assumptions: List<String>
)

data class SavingsProjectionResult(
    val initialDeposit: BigDecimal,
    val totalContributions: BigDecimal,
    val totalInterestEarned: BigDecimal,
    val finalBalance: BigDecimal,
    val assumptions: List<String>
)

data class ContributionRequirementResult(
    val targetAmount: BigDecimal,
    val initialDeposit: BigDecimal,
    val periodicContribution: BigDecimal,
    val totalPeriods: Int,
    val alreadyMet: Boolean,
    val assumptions: List<String>
)

data class CreditUtilizationResult(
    val outstanding: BigDecimal,
    val creditLimit: BigDecimal,
    val availableCredit: BigDecimal,
    val utilizationPercent: BigDecimal,
    val overLimit: Boolean,
    val overLimitBy: BigDecimal,
    val assumptions: List<String>
)

enum class RepaymentStatus { PAID_OFF, NON_AMORTIZING, EXCEEDED_MONTH_CAP }

data class RepaymentProjectionResult(
    val status: RepaymentStatus,
    val monthsTaken: Int,
    val totalPrincipalPaid: BigDecimal,
    val totalInterestPaid: BigDecimal,
    val totalPaid: BigDecimal,
    val remainingBalance: BigDecimal,
    val finalPayment: BigDecimal,
    val rows: List<AmortizationRow>,
    val assumptions: List<String>
)

data class SubscriptionProjectionResult(
    val intervalPrice: BigDecimal,
    val interval: BillingInterval,
    val monthlyEquivalent: BigDecimal,
    val annualEquivalent: BigDecimal,
    val assumptions: List<String>
)

data class EffectiveRateResult(
    val nominalAnnualRatePercent: BigDecimal,
    val compoundingPeriodsPerYear: Int,
    val effectiveAnnualRatePercent: BigDecimal,
    val assumptions: List<String>
)

/**
 * Pure, side-effect-free financial calculators using exact BigDecimal arithmetic.
 * Compatible with Android API 28+, JVM 17/21, and Mint's local-first accounting rules.
 */
object FinanceCalculators {

    private val MC = MathContext(24, RoundingMode.HALF_EVEN)
    private val HUNDRED = BigDecimal("100")
    private val TWELVE = BigDecimal("12")
    private const val MAX_TERM_MONTHS = 1200
    private const val MAX_PERIODS = 3650
    private val MAX_MONEY = BigDecimal("1000000000000000") // 10^15 major units

    private fun validateMoney(value: BigDecimal, name: String, allowZero: Boolean = true) {
        require(value.abs() <= MAX_MONEY) { "$name exceeds supported magnitude" }
        if (allowZero) require(value.signum() >= 0) { "$name must be non-negative" }
        else require(value.signum() > 0) { "$name must be positive" }
    }

    private fun validateRate(ratePercent: BigDecimal, name: String = "annualRatePercent") {
        require(ratePercent.signum() >= 0 && ratePercent <= BigDecimal("1000")) {
            "$name must be between 0 and 1000 percent"
        }
    }

    private fun validateScale(scale: Int) {
        require(scale in 0..6) { "scale must be between 0 and 6" }
    }

    private fun BigDecimal.roundMoney(scale: Int): BigDecimal =
        this.setScale(scale, RoundingMode.HALF_EVEN)

    private fun validateAndRoundMoney(
        value: BigDecimal,
        name: String,
        scale: Int,
        allowZero: Boolean = true
    ): BigDecimal {
        validateMoney(value, name, allowZero)
        val rounded = value.roundMoney(scale)
        if (!allowZero) {
            require(rounded.signum() > 0) {
                "$name ($value) rounds to zero at scale $scale; supply a representable positive value"
            }
        }
        return rounded
    }

    fun simpleInterest(
        principal: BigDecimal,
        annualRatePercent: BigDecimal,
        days: Int,
        dayCount: DayCountConvention = DayCountConvention.ACTUAL_365,
        withholdingPercent: BigDecimal = BigDecimal.ZERO,
        scale: Int = 2
    ): InterestResult {
        validateScale(scale)
        validateMoney(principal, "principal", allowZero = true)
        validateRate(annualRatePercent)
        require(days in 0..36600) { "days must be between 0 and 36600" }
        require(withholdingPercent.signum() >= 0 && withholdingPercent <= HUNDRED) {
            "withholdingPercent must be between 0 and 100"
        }

        val p = principal.roundMoney(scale)
        val rate = annualRatePercent.divide(HUNDRED, MC)
        val yearFraction = BigDecimal(days).divide(BigDecimal(dayCount.basisDays), MC)
        val gross = p.multiply(rate, MC).multiply(yearFraction, MC).roundMoney(scale)
        val withheld = gross.multiply(withholdingPercent, MC).divide(HUNDRED, MC).roundMoney(scale)
        val net = gross.subtract(withheld).roundMoney(scale)
        val total = p.add(net).roundMoney(scale)

        return InterestResult(
            principal = p,
            grossInterest = gross,
            withholding = withheld,
            netInterest = net,
            totalAmount = total,
            assumptions = listOf(
                "Simple interest on ${dayCount.label} basis over $days day(s)",
                "HALF_EVEN rounding at scale $scale; generic estimate does not guarantee issuer bank terms"
            )
        )
    }

    fun compoundInterest(
        principal: BigDecimal,
        annualRatePercent: BigDecimal,
        periodsPerYear: Int,
        totalPeriods: Int,
        withholdingPercent: BigDecimal = BigDecimal.ZERO,
        scale: Int = 2
    ): InterestResult {
        validateScale(scale)
        validateMoney(principal, "principal", allowZero = true)
        validateRate(annualRatePercent)
        require(periodsPerYear in 1..365) { "periodsPerYear must be between 1 and 365" }
        require(totalPeriods in 0..MAX_PERIODS) { "totalPeriods must be between 0 and $MAX_PERIODS" }
        require(withholdingPercent.signum() >= 0 && withholdingPercent <= HUNDRED) {
            "withholdingPercent must be between 0 and 100"
        }

        val p = principal.roundMoney(scale)
        val gross = if (annualRatePercent.signum() == 0 || totalPeriods == 0 || p.signum() == 0) {
            BigDecimal.ZERO.roundMoney(scale)
        } else {
            val periodRate = annualRatePercent.divide(HUNDRED, MC).divide(BigDecimal(periodsPerYear), MC)
            val factor = BigDecimal.ONE.add(periodRate, MC).pow(totalPeriods, MC)
            p.multiply(factor, MC).subtract(p, MC).roundMoney(scale)
        }
        val withheld = gross.multiply(withholdingPercent, MC).divide(HUNDRED, MC).roundMoney(scale)
        val net = gross.subtract(withheld).roundMoney(scale)
        val total = p.add(net).roundMoney(scale)

        return InterestResult(
            principal = p,
            grossInterest = gross,
            withholding = withheld,
            netInterest = net,
            totalAmount = total,
            assumptions = listOf(
                "Compound interest: $periodsPerYear period(s)/year across $totalPeriods total period(s)",
                "Withholding applied once on total gross interest; HALF_EVEN rounding at scale $scale"
            )
        )
    }

    fun flatRateEmi(
        principal: BigDecimal,
        annualRatePercent: BigDecimal,
        months: Int,
        processingFee: BigDecimal = BigDecimal.ZERO,
        scale: Int = 2
    ): LoanScheduleResult {
        validateScale(scale)
        val p = validateAndRoundMoney(principal, "principal", scale, allowZero = false)
        validateRate(annualRatePercent)
        require(months in 1..MAX_TERM_MONTHS) { "months must be between 1 and $MAX_TERM_MONTHS" }
        val fee = validateAndRoundMoney(processingFee, "processingFee", scale, allowZero = true)
        val years = BigDecimal(months).divide(TWELVE, MC)
        val totalInterest = p.multiply(annualRatePercent, MC).divide(HUNDRED, MC).multiply(years, MC).roundMoney(scale)

        val basePrincipal = p.divide(BigDecimal(months), scale, RoundingMode.HALF_EVEN)
        val baseInterest = totalInterest.divide(BigDecimal(months), scale, RoundingMode.HALF_EVEN)

        val rows = ArrayList<AmortizationRow>(months)
        var remaining = p
        var interestRemaining = totalInterest

        for (i in 1..months) {
            val isLast = i == months
            val prinPart = if (isLast) remaining else basePrincipal.min(remaining)
            val intPart = if (isLast) interestRemaining else baseInterest.min(interestRemaining)
            val payment = prinPart.add(intPart).roundMoney(scale)
            val ending = remaining.subtract(prinPart).roundMoney(scale)
            rows.add(AmortizationRow(i, remaining, payment, prinPart, intPart, ending))
            remaining = ending
            interestRemaining = interestRemaining.subtract(intPart).roundMoney(scale)
        }

        val totalPrincipalPaid = rows.fold(BigDecimal.ZERO) { acc, r -> acc.add(r.principal) }.roundMoney(scale)
        val totalInterestPaid = rows.fold(BigDecimal.ZERO) { acc, r -> acc.add(r.interest) }.roundMoney(scale)
        val totalCash = totalPrincipalPaid.add(totalInterestPaid).add(fee).roundMoney(scale)

        return LoanScheduleResult(
            principal = p,
            monthlyPayment = rows.first().payment,
            totalInterest = totalInterestPaid,
            processingFee = fee,
            totalPrincipalPaid = totalPrincipalPaid,
            totalCashOutflow = totalCash,
            rows = rows,
            assumptions = listOf(
                "Flat-rate interest computed on initial principal over $months month(s)",
                "Processing fee kept separate from principal and interest; final installment absorbs rounding residual"
            )
        )
    }

    fun reducingBalanceEmi(
        principal: BigDecimal,
        annualRatePercent: BigDecimal,
        months: Int,
        processingFee: BigDecimal = BigDecimal.ZERO,
        scale: Int = 2
    ): LoanScheduleResult {
        validateScale(scale)
        val p = validateAndRoundMoney(principal, "principal", scale, allowZero = false)
        validateRate(annualRatePercent)
        require(months in 1..MAX_TERM_MONTHS) { "months must be between 1 and $MAX_TERM_MONTHS" }
        val fee = validateAndRoundMoney(processingFee, "processingFee", scale, allowZero = true)

        if (annualRatePercent.signum() == 0) {
            return flatRateEmi(p, BigDecimal.ZERO, months, fee, scale).copy(
                assumptions = listOf(
                    "Reducing-balance EMI at 0% annual rate across $months month(s)",
                    "Processing fee kept separate; final installment absorbs rounding residual"
                )
            )
        }
        val monthlyRate = annualRatePercent.divide(HUNDRED, MC).divide(TWELVE, MC)
        val onePlusR = BigDecimal.ONE.add(monthlyRate, MC)
        val pow = onePlusR.pow(months, MC)
        val numerator = p.multiply(monthlyRate, MC).multiply(pow, MC)
        val denominator = pow.subtract(BigDecimal.ONE, MC)
        val nominalEmi = numerator.divide(denominator, MC).roundMoney(scale)

        val rows = ArrayList<AmortizationRow>(months)
        var remaining = p
        for (i in 1..months) {
            val interest = remaining.multiply(monthlyRate, MC).roundMoney(scale)
            val isLast = i == months
            val prinPart = if (isLast) {
                remaining
            } else {
                val tentative = nominalEmi.subtract(interest).roundMoney(scale)
                require(tentative.signum() > 0) { "Nominal EMI does not amortize principal" }
                tentative.min(remaining)
            }
            val payment = prinPart.add(interest).roundMoney(scale)
            val ending = remaining.subtract(prinPart).roundMoney(scale)
            rows.add(AmortizationRow(i, remaining, payment, prinPart, interest, ending))
            remaining = ending
        }

        val totalPrincipalPaid = rows.fold(BigDecimal.ZERO) { acc, r -> acc.add(r.principal) }.roundMoney(scale)
        val totalInterestPaid = rows.fold(BigDecimal.ZERO) { acc, r -> acc.add(r.interest) }.roundMoney(scale)
        val totalCash = totalPrincipalPaid.add(totalInterestPaid).add(fee).roundMoney(scale)

        return LoanScheduleResult(
            principal = p,
            monthlyPayment = nominalEmi,
            totalInterest = totalInterestPaid,
            processingFee = fee,
            totalPrincipalPaid = totalPrincipalPaid,
            totalCashOutflow = totalCash,
            rows = rows,
            assumptions = listOf(
                "Reducing-balance monthly amortization at nominal annual rate / 12 across $months month(s)",
                "Processing fee kept separate; final installment reconciles remaining principal to exact zero"
            )
        )
    }

    fun remainingPrincipalAfter(schedule: LoanScheduleResult, paidInstallments: Int): BigDecimal {
        require(paidInstallments in 0..schedule.rows.size) {
            "paidInstallments ($paidInstallments) must be between 0 and ${schedule.rows.size}"
        }
        return if (paidInstallments == 0) schedule.principal else schedule.rows[paidInstallments - 1].endingPrincipal
    }

    fun earlySettlement(
        schedule: LoanScheduleResult,
        paidInstallments: Int,
        accruedInterest: BigDecimal = BigDecimal.ZERO,
        settlementFee: BigDecimal = BigDecimal.ZERO,
        scale: Int = 2
    ): EarlySettlementResult {
        validateScale(scale)
        validateMoney(accruedInterest, "accruedInterest", allowZero = true)
        validateMoney(settlementFee, "settlementFee", allowZero = true)
        val remaining = remainingPrincipalAfter(schedule, paidInstallments).roundMoney(scale)
        val accrued = accruedInterest.roundMoney(scale)
        val fee = settlementFee.roundMoney(scale)
        val total = remaining.add(accrued).add(fee).roundMoney(scale)
        return EarlySettlementResult(
            paidInstallments = paidInstallments,
            remainingPrincipal = remaining,
            accruedInterest = accrued,
            settlementFee = fee,
            totalPayoff = total,
            assumptions = listOf(
                "Early settlement after $paidInstallments paid installment(s) of ${schedule.rows.size}",
                "Principal, accrued interest, and settlement fee are reported separately; confirm actual bank payoff quote"
            )
        )
    }

    fun savingsGrowth(
        initialDeposit: BigDecimal,
        periodicContribution: BigDecimal,
        annualRatePercent: BigDecimal,
        periodsPerYear: Int,
        totalPeriods: Int,
        depositAtBeginning: Boolean = false,
        scale: Int = 2
    ): SavingsProjectionResult {
        validateScale(scale)
        validateMoney(initialDeposit, "initialDeposit", allowZero = true)
        validateMoney(periodicContribution, "periodicContribution", allowZero = true)
        validateRate(annualRatePercent)
        require(periodsPerYear in 1..365) { "periodsPerYear must be between 1 and 365" }
        require(totalPeriods in 0..MAX_PERIODS) { "totalPeriods must be between 0 and $MAX_PERIODS" }

        val init = initialDeposit.roundMoney(scale)
        val contrib = periodicContribution.roundMoney(scale)
        val totalContribs = contrib.multiply(BigDecimal(totalPeriods), MC).roundMoney(scale)
        val periodRate = annualRatePercent.divide(HUNDRED, MC).divide(BigDecimal(periodsPerYear), MC)

        var balance = init
        for (p in 1..totalPeriods) {
            if (depositAtBeginning) balance = balance.add(contrib, MC)
            if (periodRate.signum() > 0) balance = balance.add(balance.multiply(periodRate, MC), MC)
            if (!depositAtBeginning) balance = balance.add(contrib, MC)
        }
        val finalBal = balance.roundMoney(scale)
        val interest = finalBal.subtract(init).subtract(totalContribs).roundMoney(scale)

        return SavingsProjectionResult(
            initialDeposit = init,
            totalContributions = totalContribs,
            totalInterestEarned = interest,
            finalBalance = finalBal,
            assumptions = listOf(
                "Savings projection over $totalPeriods period(s) at $periodsPerYear period(s)/year",
                if (depositAtBeginning) "Contributions deposited at beginning of each period (annuity due)"
                else "Contributions deposited at end of each period (ordinary annuity)"
            )
        )
    }

    fun requiredPeriodicContribution(
        targetAmount: BigDecimal,
        initialDeposit: BigDecimal,
        annualRatePercent: BigDecimal,
        periodsPerYear: Int,
        totalPeriods: Int,
        depositAtBeginning: Boolean = false,
        scale: Int = 2
    ): ContributionRequirementResult {
        validateScale(scale)
        val target = validateAndRoundMoney(targetAmount, "targetAmount", scale, allowZero = false)
        val init = validateAndRoundMoney(initialDeposit, "initialDeposit", scale, allowZero = true)
        validateRate(annualRatePercent)
        require(periodsPerYear in 1..365) { "periodsPerYear must be between 1 and 365" }
        require(totalPeriods in 1..MAX_PERIODS) { "totalPeriods must be between 1 and $MAX_PERIODS" }
        val periodRate = annualRatePercent.divide(HUNDRED, MC).divide(BigDecimal(periodsPerYear), MC)
        val growthFactor = if (periodRate.signum() == 0) BigDecimal.ONE else BigDecimal.ONE.add(periodRate, MC).pow(totalPeriods, MC)
        val futureOfInitial = init.multiply(growthFactor, MC)
        val shortfall = target.subtract(futureOfInitial, MC)

        if (shortfall.signum() <= 0) {
            return ContributionRequirementResult(
                targetAmount = target,
                initialDeposit = init,
                periodicContribution = BigDecimal.ZERO.roundMoney(scale),
                totalPeriods = totalPeriods,
                alreadyMet = true,
                assumptions = listOf("Initial deposit and projected compounding already meet or exceed target")
            )
        }

        val required = if (periodRate.signum() == 0) {
            shortfall.divide(BigDecimal(totalPeriods), scale, RoundingMode.CEILING)
        } else {
            var annuityFactor = growthFactor.subtract(BigDecimal.ONE, MC).divide(periodRate, MC)
            if (depositAtBeginning) annuityFactor = annuityFactor.multiply(BigDecimal.ONE.add(periodRate, MC), MC)
            shortfall.divide(annuityFactor, scale, RoundingMode.CEILING)
        }

        return ContributionRequirementResult(
            targetAmount = target,
            initialDeposit = init,
            periodicContribution = required,
            totalPeriods = totalPeriods,
            alreadyMet = false,
            assumptions = listOf(
                "Rounded UP (CEILING) at scale $scale so contributions do not fall short of target",
                if (depositAtBeginning) "Annuity due (beginning-of-period deposit)" else "Ordinary annuity (end-of-period deposit)"
            )
        )
    }

    fun creditUtilization(
        outstandingBalance: BigDecimal,
        creditLimit: BigDecimal,
        scale: Int = 2
    ): CreditUtilizationResult {
        validateScale(scale)
        val out = validateAndRoundMoney(outstandingBalance, "outstandingBalance", scale, allowZero = true)
        val lim = validateAndRoundMoney(creditLimit, "creditLimit", scale, allowZero = false)
        val diff = lim.subtract(out).roundMoney(scale)
        val over = diff.signum() < 0
        val util = out.multiply(HUNDRED, MC).divide(lim, scale, RoundingMode.HALF_EVEN)

        return CreditUtilizationResult(
            outstanding = out,
            creditLimit = lim,
            availableCredit = if (over) BigDecimal.ZERO.roundMoney(scale) else diff,
            utilizationPercent = util,
            overLimit = over,
            overLimitBy = if (over) diff.abs().roundMoney(scale) else BigDecimal.ZERO.roundMoney(scale),
            assumptions = listOf("Utilization = outstanding / limit * 100 rounded HALF_EVEN at scale $scale")
        )
    }

    fun cappedCreditRepayment(
        balance: BigDecimal,
        annualRatePercent: BigDecimal,
        fixedMonthlyPayment: BigDecimal,
        maxMonths: Int = 600,
        scale: Int = 2
    ): RepaymentProjectionResult {
        validateScale(scale)
        val startBal = validateAndRoundMoney(balance, "balance", scale, allowZero = true)
        validateRate(annualRatePercent)
        val paymentCap = validateAndRoundMoney(fixedMonthlyPayment, "fixedMonthlyPayment", scale, allowZero = false)
        require(maxMonths in 1..MAX_TERM_MONTHS) { "maxMonths must be between 1 and $MAX_TERM_MONTHS" }
        if (startBal.signum() == 0) {
            return RepaymentProjectionResult(
                status = RepaymentStatus.PAID_OFF,
                monthsTaken = 0,
                totalPrincipalPaid = BigDecimal.ZERO.roundMoney(scale),
                totalInterestPaid = BigDecimal.ZERO.roundMoney(scale),
                totalPaid = BigDecimal.ZERO.roundMoney(scale),
                remainingBalance = BigDecimal.ZERO.roundMoney(scale),
                finalPayment = BigDecimal.ZERO.roundMoney(scale),
                rows = emptyList(),
                assumptions = listOf("Starting balance is zero")
            )
        }

        val monthlyRate = annualRatePercent.divide(HUNDRED, MC).divide(TWELVE, MC)
        val firstInterest = startBal.multiply(monthlyRate, MC).roundMoney(scale)
        if (paymentCap <= firstInterest && monthlyRate.signum() > 0) {
            return RepaymentProjectionResult(
                status = RepaymentStatus.NON_AMORTIZING,
                monthsTaken = 0,
                totalPrincipalPaid = BigDecimal.ZERO.roundMoney(scale),
                totalInterestPaid = BigDecimal.ZERO.roundMoney(scale),
                totalPaid = BigDecimal.ZERO.roundMoney(scale),
                remainingBalance = startBal,
                finalPayment = BigDecimal.ZERO.roundMoney(scale),
                rows = emptyList(),
                assumptions = listOf(
                    "Monthly payment ($paymentCap) does not exceed first-month interest ($firstInterest); balance cannot amortize"
                )
            )
        }

        val rows = ArrayList<AmortizationRow>()
        var remaining = startBal
        for (m in 1..maxMonths) {
            val interest = remaining.multiply(monthlyRate, MC).roundMoney(scale)
            val payoffThisMonth = remaining.add(interest).roundMoney(scale)
            val payment = paymentCap.min(payoffThisMonth)
            val prinPaid = payment.subtract(interest).roundMoney(scale)
            val ending = remaining.subtract(prinPaid).roundMoney(scale)
            rows.add(AmortizationRow(m, remaining, payment, prinPaid, interest, ending))
            remaining = ending
            if (remaining.signum() == 0) break
        }

        val totalPrin = rows.fold(BigDecimal.ZERO) { acc, r -> acc.add(r.principal) }.roundMoney(scale)
        val totalInt = rows.fold(BigDecimal.ZERO) { acc, r -> acc.add(r.interest) }.roundMoney(scale)
        val totalPaid = totalPrin.add(totalInt).roundMoney(scale)
        val status = if (remaining.signum() == 0) RepaymentStatus.PAID_OFF else RepaymentStatus.EXCEEDED_MONTH_CAP

        return RepaymentProjectionResult(
            status = status,
            monthsTaken = rows.size,
            totalPrincipalPaid = totalPrin,
            totalInterestPaid = totalInt,
            totalPaid = totalPaid,
            remainingBalance = remaining,
            finalPayment = rows.last().payment,
            rows = rows,
            assumptions = listOf(
                "Capped at $maxMonths month(s); monthly interest = balance * annualRate / 12",
                "Partial final payment caps overpayment to exact remaining payoff"
            )
        )
    }

    fun subscriptionEquivalent(
        intervalPrice: BigDecimal,
        interval: BillingInterval,
        scale: Int = 2
    ): SubscriptionProjectionResult {
        validateScale(scale)
        validateMoney(intervalPrice, "intervalPrice", allowZero = true)
        val price = intervalPrice.roundMoney(scale)
        val annual = price.multiply(BigDecimal(interval.periodsPerYear), MC).roundMoney(scale)
        val monthly = annual.divide(TWELVE, scale, RoundingMode.HALF_EVEN)
        return SubscriptionProjectionResult(
            intervalPrice = price,
            interval = interval,
            monthlyEquivalent = monthly,
            annualEquivalent = annual,
            assumptions = listOf(
                "${interval.label}; monthly equivalent = annual / 12 rounded HALF_EVEN (projection only)"
            )
        )
    }

    fun nominalToEffectiveAnnualRate(
        nominalAnnualRatePercent: BigDecimal,
        compoundingPeriodsPerYear: Int,
        scale: Int = 4
    ): EffectiveRateResult {
        validateScale(scale)
        validateRate(nominalAnnualRatePercent, "nominalAnnualRatePercent")
        require(compoundingPeriodsPerYear in 1..365) { "compoundingPeriodsPerYear must be between 1 and 365" }

        val effective = if (nominalAnnualRatePercent.signum() == 0) {
            BigDecimal.ZERO.roundMoney(scale)
        } else {
            val r = nominalAnnualRatePercent.divide(HUNDRED, MC)
            val perPeriod = r.divide(BigDecimal(compoundingPeriodsPerYear), MC)
            val factor = BigDecimal.ONE.add(perPeriod, MC).pow(compoundingPeriodsPerYear, MC)
            factor.subtract(BigDecimal.ONE, MC).multiply(HUNDRED, MC).roundMoney(scale)
        }

        return EffectiveRateResult(
            nominalAnnualRatePercent = nominalAnnualRatePercent.roundMoney(scale),
            compoundingPeriodsPerYear = compoundingPeriodsPerYear,
            effectiveAnnualRatePercent = effective,
            assumptions = listOf("EAR = ((1 + r/m)^m - 1) * 100 with m = $compoundingPeriodsPerYear")
        )
    }
}
