package dev.mint.ledger

import dev.mint.ledger.smsparse.ProviderKey
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

/** End-to-end production SMS intake tests covering G9 parser integration, ONE Bank, and safety gates. */
class SmsIntegrationTest {

    private val receivedMs = Instant.parse("2026-12-31T08:00:00Z").toEpochMilli() // 14:00 Asia/Dhaka

    @Test
    fun oneBankEndToEndIntakeReviewPairAndPrivacyGuards() {
        val oneBankAcc = Account("ONE Bank", Kind.BANK, 3_000_000L, 19_000)
        val bkashAcc = Account("bKash", Kind.WALLET, 500_000L, 19_000)
        val oneBankSvc = Service("ONE Bank", "ONE Bank, ONEBANK", oneBankAcc.id, mode = Intake.SUGGEST, suffix = "0042", since = 0)
        val bkashSvc = Service("bKash", "bKash", bkashAcc.id, mode = Intake.SUGGEST, since = 0)
        val base = Book.initial().save(oneBankAcc).save(bkashAcc)
            .copy(inbox = Inbox().service(oneBankSvc).service(bkashSvc))
        val food = base.categories.first { it.name == "Food" }.id

        assertEquals(ProviderKey.ONE_BANK, providerKeyFor("ONE Bank"))
        assertEquals(ProviderKey.ONE_BANK, providerKeyFor("OK Wallet"))

        // 1. ONE Bank debit with leading-zero masked account & reference -> queued for review, never auto-posted
        val secretTail = "RAW-PRIVATE-SMS-SENTINEL-8881"
        val debitSms = "ONE Bank: Your A/C ***0042 has been debited BDT 4,500.00 on 2026-12-31 13:15. Avail Bal BDT 25,500.00. Ref 004512. $secretTail"
        val sig = requireNotNull(base.interpret("ONE Bank", debitSms, receivedMs))
        assertEquals(oneBankAcc.id, sig.account)
        assertEquals(Type.EXPENSE, sig.type)
        assertEquals(450_000L, sig.amount)
        assertEquals(2_550_000L, sig.balance)
        assertEquals("0042", sig.suffix)
        assertEquals("004512", sig.reference)
        assertFalse(sig.inferredTime)

        val queued = base.intake(sig, live = true)
        assertEquals(1, queued.inbox.pending)
        assertTrue("Suggest-mode ONE Bank alert must never auto-post", queued.posted.isEmpty())
        val encoded = Vault.encode(queued).decodeToString()
        assertFalse("Raw SMS text must never persist into vault", secretTail in encoded)

        // Confirm review proposal -> exact balance & zero discrepancy against reported ৳25,500
        val confirmed = queued.acceptSignal(sig.id, Entry(oneBankAcc.id, Type.EXPENSE, 450_000L, sig.day, sig.minute, food, note = "ONE Bank debit"))
        assertEquals(0, confirmed.inbox.pending)
        assertEquals(2_550_000L, confirmed.balances().getValue(oneBankAcc.id))
        assertEquals(0L, confirmed.discrepancy(sig))

        // 2. Mixed-currency fee & conflicting times -> flagged uncertain and excluded/deferred for review
        val mixedFee = requireNotNull(
            base.interpret("ONE Bank", "ONE Bank: Your A/C ***0042 has been debited BDT 4,500.00 on 2026-12-31 13:15. Fee USD 25.00.", receivedMs)
        )
        assertEquals(450_000L, mixedFee.amount)
        assertEquals(0L, mixedFee.fee) // USD fee excluded rather than conflated as BDT
        assertTrue(mixedFee.uncertain)

        val conflictingTimes = requireNotNull(
            base.interpret("ONE Bank", "ONE Bank: Your A/C ***0042 has been debited BDT 4,500.00 on 2026-12-31 13:15 at 19:40.", receivedMs)
        )
        assertTrue(conflictingTimes.inferredTime)
        assertTrue(conflictingTimes.uncertain)

        // 3. OTP, failed, promo, balance-only, and mismatched provider alerts rejected cleanly
        assertNull(base.interpret("ONE Bank", "ONE Bank OTP 482910 for BDT 5,000.00 payment. Do not share.", receivedMs))
        assertNull(base.interpret("ONE Bank", "ONE Bank: Your available balance for A/C **0042 is BDT 25,000.00.", receivedMs))
        assertNull(base.interpret("ONE Bank", "City Bank Alert: Your A/C **0042 debited BDT 1,200.00 on 2026-12-31 11:00.", receivedMs))

        // 4. Identical generic alert tested across multiple provider keys remains uncertain & never auto-posts
        val genericBody = "Paid BDT 500.00 for lunch on 2026-12-31 12:00."
        for (providerName in listOf("ONE Bank", "bKash", "DBBL", "City Bank")) {
            val svc = Service(providerName, providerName, oneBankAcc.id, mode = Intake.AUTOMATIC, since = 0)
            val rule = PatternRule(svc.id, "lunch", food, trusted = true)
            val b = Book.initial().save(oneBankAcc).copy(inbox = Inbox().service(svc).pattern(rule))
            val genericSig = requireNotNull(b.interpret(providerName, genericBody, receivedMs))
            assertTrue("Generic alert under $providerName must stay uncertain", genericSig.uncertain)
            assertNotEquals("Trusted rule", genericSig.basis)
            val afterIntake = b.intake(genericSig, live = true)
            assertTrue("Generic alert under $providerName must NEVER auto-post", afterIntake.posted.isEmpty())
            assertEquals(1, afterIntake.inbox.pending)
        }
    }

    @Test
    fun anchoredGrammarWithTrustedRuleRemainsReviewOnlyForGenericFallback() {
        val bkashAcc = Account("bKash", Kind.WALLET, 500_000L, 19_000)
        val svc = Service("bKash", "bKash", bkashAcc.id, mode = Intake.AUTOMATIC, since = 0)
        val base = Book.initial().save(bkashAcc)
        val food = base.categories.first { it.name == "Food" }.id
        val rule = PatternRule(svc.id, "ABC Restaurant", food, trusted = true)
        val book = base.copy(inbox = Inbox().service(svc).pattern(rule))

        // Exact review reproduction: 2025-01-01 09:00 Asia/Dhaka = 2025-01-01T03:00:00Z
        val dhakaAt = Instant.parse("2025-01-01T03:00:00Z").toEpochMilli()
        val sms = "Payment Tk 450.00 to ABC Restaurant successful. TrxID AX129 Ref lunch 2025-01-01 08:30"
        val sig = requireNotNull(book.interpret("bKash", sms, dhakaAt))
        assertEquals(45_000L, sig.amount)
        assertEquals("ABC Restaurant", sig.merchant)
        assertTrue("Generic fallback must stay uncertain", sig.uncertain)
        assertNotEquals("Trusted rule", sig.basis)

        val afterIntake = book.intake(sig, live = true)
        assertTrue("Generic fallback must NEVER auto-post even in AUTOMATIC mode with trusted rule", afterIntake.posted.isEmpty())
        assertEquals(1, afterIntake.inbox.pending)
        assertEquals(Review.PENDING, afterIntake.inbox.items.single().state)
    }

    @Test
    fun unrepresentableAndOverflowingFeesForceUncertaintyWhileAbsentFeeIsClean() {
        val oneBankAcc = Account("ONE Bank", Kind.BANK, 1_000_000L, 19_000)
        val oneBankSvc = Service("ONE Bank", "ONE Bank", oneBankAcc.id, mode = Intake.SUGGEST, suffix = "0042", since = 0)
        val book = Book.initial().save(oneBankAcc).copy(inbox = Inbox().service(oneBankSvc))
        val dhakaAt = Instant.parse("2025-01-01T03:00:00Z").toEpochMilli()

        // 1. Fractional-poisha fee (exact review reproduction)
        val fractionalSms = "ONE Bank: Your A/C ***0042 has been debited BDT 100.00 on 2025-01-01 08:30. Fee BDT 0.001."
        val fracSig = requireNotNull(book.interpret("ONE Bank", fractionalSms, dhakaAt))
        assertEquals(10_000L, fracSig.amount)
        assertEquals(0L, fracSig.fee)
        assertTrue("Unrepresentable fractional-poisha fee must force uncertainty", fracSig.uncertain)
        assertTrue("Basis must surface the unrepresentable fee reason: ${fracSig.basis}", fracSig.basis.contains("fee", ignoreCase = true) && fracSig.basis.contains("0.001"))
        val afterFrac = book.intake(fracSig, live = true)
        assertEquals(1, afterFrac.inbox.pending)
        assertTrue(afterFrac.posted.isEmpty())

        // 2. Overflowing fee
        val overflowSms = "ONE Bank: Your A/C ***0042 has been debited BDT 100.00 on 2025-01-01 08:30. Fee BDT 99999999999999999999.00."
        val overSig = requireNotNull(book.interpret("ONE Bank", overflowSms, dhakaAt))
        assertEquals(10_000L, overSig.amount)
        assertEquals(0L, overSig.fee)
        assertTrue("Overflowing fee must force uncertainty", overSig.uncertain)
        assertTrue("Basis must surface overflowing fee reason: ${overSig.basis}", overSig.basis.contains("fee", ignoreCase = true))

        // 3. Genuinely absent fee -> fee=0 with NO unrepresentable-fee warning
        val noFeeSms = "ONE Bank: Your A/C ***0042 has been debited BDT 100.00 on 2025-01-01 08:30. Avail Bal BDT 9,900.00."
        val cleanSig = requireNotNull(book.interpret("ONE Bank", noFeeSms, dhakaAt))
        assertEquals(10_000L, cleanSig.amount)
        assertEquals(0L, cleanSig.fee)
        assertFalse("Absent fee must not produce an unrepresentable-fee warning: ${cleanSig.basis}", cleanSig.basis.contains("fee", ignoreCase = true))
    }
}
