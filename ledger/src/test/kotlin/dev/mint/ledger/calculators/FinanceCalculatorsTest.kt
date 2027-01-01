package dev.mint.ledger.calculators

import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

class FinanceCalculatorsTest {

    private fun bd(s: String) = BigDecimal(s)

    @Test
    fun simpleAndCompoundInterestHandCalculatedExamples() {
        // 100,000 at 6% for 365 days Actual/365 with 10% withholding -> 6,000 gross, 600 withheld, 5,400 net
        val simple = FinanceCalculators.simpleInterest(
            principal = bd("100000"),
            annualRatePercent = bd("6"),
            days = 365,
            dayCount = DayCountConvention.ACTUAL_365,
            withholdingPercent = bd("10")
        )
        assertEquals(bd("6000.00"), simple.grossInterest)
        assertEquals(bd("600.00"), simple.withholding)
        assertEquals(bd("5400.00"), simple.netInterest)
        assertEquals(bd("105400.00"), simple.totalAmount)

        // 100,000 at 12% compounded monthly for 2 months: 100000 * (1.01^2 - 1) = 2,010.00
        val compound = FinanceCalculators.compoundInterest(
            principal = bd("100000"),
            annualRatePercent = bd("12"),
            periodsPerYear = 12,
            totalPeriods = 2
        )
        assertEquals(bd("2010.00"), compound.grossInterest)
        assertEquals(bd("102010.00"), compound.totalAmount)

        // Zero rate & zero term
        val zero = FinanceCalculators.compoundInterest(bd("5000"), bd("0"), 12, 12)
        assertEquals(bd("0.00"), zero.grossInterest)
        assertEquals(bd("5000.00"), zero.totalAmount)
    }

    @Test
    fun flatRateEmiHandCalculatedAndResidualReconciliation() {
        // Prompt example 1: 1,200 principal at 0% over 12 installments -> 100.00 each
        val zeroInterest = FinanceCalculators.flatRateEmi(bd("1200"), bd("0"), 12)
        assertEquals(bd("100.00"), zeroInterest.monthlyPayment)
        assertEquals(bd("0.00"), zeroInterest.totalInterest)
        assertEquals(bd("1200.00"), zeroInterest.totalPrincipalPaid)
        assertTrue(zeroInterest.rows.all { it.payment == bd("100.00") })
        assertEquals(bd("0.00"), zeroInterest.rows.last().endingPrincipal)

        // Prompt example 2: 1,200 principal at 12% flat over 12 months -> interest 144.00, 12 payments of 112.00
        val flat12 = FinanceCalculators.flatRateEmi(bd("1200"), bd("12"), 12)
        assertEquals(bd("144.00"), flat12.totalInterest)
        assertEquals(bd("112.00"), flat12.monthlyPayment)
        assertEquals(12, flat12.rows.size)
        assertTrue(flat12.rows.all { it.payment == bd("112.00") })
        assertEquals(bd("1200.00"), flat12.totalPrincipalPaid)
        assertEquals(bd("1344.00"), flat12.totalCashOutflow)

        // Uneven principal residual: 100 over 3 months at 0% -> 33.33, 33.33, 33.34
        val uneven = FinanceCalculators.flatRateEmi(bd("100"), bd("0"), 3, processingFee = bd("10"))
        assertEquals(listOf(bd("33.33"), bd("33.33"), bd("33.34")), uneven.rows.map { it.principal })
        assertEquals(bd("100.00"), uneven.totalPrincipalPaid)
        assertEquals(bd("10.00"), uneven.processingFee)
        assertEquals(bd("110.00"), uneven.totalCashOutflow)
    }

    @Test
    fun reducingBalanceEmiScheduleRemainingAndEarlySettlement() {
        // 10,000 at 12% annual (1%/month) for 12 months:
        // Analytical EMI = 10000 * 0.01 * 1.01^12 / (1.01^12 - 1) = 888.48788678... -> 888.49
        val sched = FinanceCalculators.reducingBalanceEmi(bd("10000"), bd("12"), 12, processingFee = bd("250"))
        assertEquals(bd("888.49"), sched.monthlyPayment)
        assertEquals(12, sched.rows.size)
        assertEquals(bd("10000.00"), sched.totalPrincipalPaid)
        assertEquals(bd("0.00"), sched.rows.last().endingPrincipal)
        // Month 1 exact check: interest = 100.00, principal = 788.49, ending = 9211.51
        assertEquals(bd("100.00"), sched.rows[0].interest)
        assertEquals(bd("788.49"), sched.rows[0].principal)
        assertEquals(bd("9211.51"), sched.rows[0].endingPrincipal)
        assertEquals(bd("250.00"), sched.processingFee)

        // Remaining principal after 1st payment and early settlement
        assertEquals(bd("9211.51"), FinanceCalculators.remainingPrincipalAfter(sched, 1))
        assertEquals(bd("10000.00"), FinanceCalculators.remainingPrincipalAfter(sched, 0))
        assertEquals(bd("0.00"), FinanceCalculators.remainingPrincipalAfter(sched, 12))

        val settlement = FinanceCalculators.earlySettlement(
            schedule = sched,
            paidInstallments = 1,
            accruedInterest = bd("45.00"),
            settlementFee = bd("100.00")
        )
        assertEquals(bd("9211.51"), settlement.remainingPrincipal)
        assertEquals(bd("9356.51"), settlement.totalPayoff)
    }

    @Test
    fun savingsGrowthAndRequiredContribution() {
        // 0% rate: 1,000 initial + 500 x 12 = 7,000.00
        val zeroRate = FinanceCalculators.savingsGrowth(bd("1000"), bd("500"), bd("0"), 12, 12)
        assertEquals(bd("7000.00"), zeroRate.finalBalance)
        assertEquals(bd("0.00"), zeroRate.totalInterestEarned)

        // Annuity due earns strictly more than ordinary annuity at positive rate
        val ordinary = FinanceCalculators.savingsGrowth(bd("0"), bd("1000"), bd("12"), 12, 12, depositAtBeginning = false)
        val due = FinanceCalculators.savingsGrowth(bd("0"), bd("1000"), bd("12"), 12, 12, depositAtBeginning = true)
        assertTrue(due.finalBalance > ordinary.finalBalance)
        // Ordinary annuity hand check: 1000 * ((1.01^12 - 1)/0.01) = 12,682.503 -> 12,682.50
        assertEquals(bd("12682.50"), ordinary.finalBalance)

        // Required contribution to reach 12,682.50 in 12 months at 12% = 1,000.00 (CEILING safe)
        val req = FinanceCalculators.requiredPeriodicContribution(bd("12682.50"), bd("0"), bd("12"), 12, 12)
        assertFalse(req.alreadyMet)
        assertEquals(bd("1000.00"), req.periodicContribution)

        // Already met
        val met = FinanceCalculators.requiredPeriodicContribution(bd("5000"), bd("6000"), bd("6"), 12, 6)
        assertTrue(met.alreadyMet)
        assertEquals(bd("0.00"), met.periodicContribution)
    }

    @Test
    fun creditUtilizationAndCappedRepaymentIncludingNonAmortizing() {
        val util = FinanceCalculators.creditUtilization(bd("8000"), bd("20000"))
        assertEquals(bd("40.00"), util.utilizationPercent)
        assertEquals(bd("12000.00"), util.availableCredit)
        assertFalse(util.overLimit)

        val over = FinanceCalculators.creditUtilization(bd("8000"), bd("7500"))
        assertTrue(over.overLimit)
        assertEquals(bd("500.00"), over.overLimitBy)
        assertEquals(bd("0.00"), over.availableCredit)

        // Non-amortizing detection: 10,000 at 24% (2%/month = 200 interest) with payment 200 -> NON_AMORTIZING
        val stuck = FinanceCalculators.cappedCreditRepayment(bd("10000"), bd("24"), bd("200"))
        assertEquals(RepaymentStatus.NON_AMORTIZING, stuck.status)
        assertEquals(0, stuck.monthsTaken)

        // Overpayment in month 1 caps final payment to exact balance + interest (no negative balance)
        val singleShot = FinanceCalculators.cappedCreditRepayment(bd("1000"), bd("12"), bd("5000"))
        assertEquals(RepaymentStatus.PAID_OFF, singleShot.status)
        assertEquals(1, singleShot.monthsTaken)
        assertEquals(bd("1010.00"), singleShot.finalPayment)
        assertEquals(bd("0.00"), singleShot.remainingBalance)

        // Month cap reached
        val capped = FinanceCalculators.cappedCreditRepayment(bd("10000"), bd("12"), bd("300"), maxMonths = 5)
        assertEquals(RepaymentStatus.EXCEEDED_MONTH_CAP, capped.status)
        assertEquals(5, capped.monthsTaken)
        assertTrue(capped.remainingBalance > BigDecimal.ZERO)
    }

    @Test
    fun subscriptionEquivalentsAndEffectiveAnnualRate() {
        val yearly = FinanceCalculators.subscriptionEquivalent(bd("1200"), BillingInterval.YEARLY)
        assertEquals(bd("1200.00"), yearly.annualEquivalent)
        assertEquals(bd("100.00"), yearly.monthlyEquivalent)

        val weekly = FinanceCalculators.subscriptionEquivalent(bd("100"), BillingInterval.WEEKLY)
        assertEquals(bd("5200.00"), weekly.annualEquivalent)
        assertEquals(bd("433.33"), weekly.monthlyEquivalent)

        // 12% nominal compounded monthly -> (1.01^12 - 1)*100 = 12.6825%
        val ear = FinanceCalculators.nominalToEffectiveAnnualRate(bd("12"), 12)
        assertEquals(bd("12.6825"), ear.effectiveAnnualRatePercent)
    }

    @Test
    fun invalidInputsFailClearly() {
        assertThrows(IllegalArgumentException::class.java) { FinanceCalculators.flatRateEmi(bd("0"), bd("12"), 12) }
        assertThrows(IllegalArgumentException::class.java) { FinanceCalculators.flatRateEmi(bd("-100"), bd("12"), 12) }
        assertThrows(IllegalArgumentException::class.java) { FinanceCalculators.flatRateEmi(bd("1000"), bd("-1"), 12) }
        assertThrows(IllegalArgumentException::class.java) { FinanceCalculators.flatRateEmi(bd("1000"), bd("12"), 0) }
        assertThrows(IllegalArgumentException::class.java) { FinanceCalculators.creditUtilization(bd("100"), bd("0")) }
        assertThrows(IllegalArgumentException::class.java) { FinanceCalculators.nominalToEffectiveAnnualRate(bd("12"), 0) }
        assertThrows(IllegalArgumentException::class.java) { FinanceCalculators.simpleInterest(bd("100"), bd("5"), -1) }
        assertThrows(IllegalArgumentException::class.java) { FinanceCalculators.simpleInterest(bd("100"), bd("5"), 10, scale = 9) }
    }

    @Test
    fun positiveInputsValidatedAfterRoundingAcrossScales0_2_6() {
        // Exact Codex review repros at scale 2
        assertThrows(IllegalArgumentException::class.java) {
            FinanceCalculators.creditUtilization(bd("1"), bd("0.001"), scale = 2)
        }
        assertThrows(IllegalArgumentException::class.java) {
            FinanceCalculators.flatRateEmi(bd("0.001"), bd("0"), 2, processingFee = bd("0"), scale = 2)
        }
        assertThrows(IllegalArgumentException::class.java) {
            FinanceCalculators.reducingBalanceEmi(bd("0.004"), bd("0"), 2, scale = 2)
        }
        assertThrows(IllegalArgumentException::class.java) {
            FinanceCalculators.requiredPeriodicContribution(bd("0.004"), bd("0"), bd("0"), 12, 2, scale = 2)
        }
        assertThrows(IllegalArgumentException::class.java) {
            FinanceCalculators.cappedCreditRepayment(bd("10"), bd("0"), bd("0.004"), scale = 2)
        }

        // Smallest representable positive units and values immediately below them at scales 0, 2, 6
        val cases = listOf(
            Triple(0, bd("1"), bd("0.49")),
            Triple(2, bd("0.01"), bd("0.004")),
            Triple(6, bd("0.000001"), bd("0.0000004"))
        )
        for ((scale, minUnit, belowUnit) in cases) {
            // Below smallest unit rejected cleanly (no division-by-zero ArithmeticException or zero-principal schedule)
            assertThrows(IllegalArgumentException::class.java) {
                FinanceCalculators.creditUtilization(minUnit, belowUnit, scale = scale)
            }
            assertThrows(IllegalArgumentException::class.java) {
                FinanceCalculators.flatRateEmi(belowUnit, bd("0"), 2, processingFee = bd("0"), scale = scale)
            }
            assertThrows(IllegalArgumentException::class.java) {
                FinanceCalculators.reducingBalanceEmi(belowUnit, bd("0"), 2, processingFee = bd("0"), scale = scale)
            }
            assertThrows(IllegalArgumentException::class.java) {
                FinanceCalculators.requiredPeriodicContribution(belowUnit, bd("0"), bd("0"), 12, 2, scale = scale)
            }
            assertThrows(IllegalArgumentException::class.java) {
                FinanceCalculators.cappedCreditRepayment(minUnit, bd("0"), belowUnit, scale = scale)
            }

            // Smallest representable unit accepted with preserved valid zero interest
            val util = FinanceCalculators.creditUtilization(minUnit, minUnit, scale = scale)
            assertEquals(bd("100").setScale(scale), util.utilizationPercent)

            val flat = FinanceCalculators.flatRateEmi(minUnit, bd("0"), 2, processingFee = bd("0"), scale = scale)
            assertEquals(minUnit, flat.principal)
            assertEquals(minUnit, flat.totalPrincipalPaid)
            assertEquals(BigDecimal.ZERO.setScale(scale), flat.totalInterest)

            val red = FinanceCalculators.reducingBalanceEmi(minUnit, bd("0"), 2, processingFee = bd("0"), scale = scale)
            assertEquals(minUnit, red.totalPrincipalPaid)
            assertEquals(BigDecimal.ZERO.setScale(scale), red.totalInterest)
        }
    }
}
