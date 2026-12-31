package dev.mint.ledger

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class RecoveryOracleTest {
    private val start=LocalDate.parse("2024-01-31")
    private val bank=Account("Current",Kind.BANK,10000000,start.toEpochDay())
    private val base=Book.initial().save(bank)
    private val income=base.categories.first{it.type==Type.INCOME}.id
    private val expense=base.categories.first{it.type==Type.EXPENSE}.id

    @Test fun sixMonthsWithRenewalsAndInterest(){
        val dates=listOf("2024-02-29","2024-03-31","2024-04-30","2024-05-31","2024-06-30","2024-07-31").map{LocalDate.parse(it)}
        val plan=BankPlan("Monthly credit",bank.id,income,BankKind.EARNED,start.toEpochDay(),
            rates=mapOf(start.toEpochDay() to "6"),automatic=true)
        val fee=BankPlan("Half year",bank.id,expense,BankKind.FIXED_FEE,start.toEpochDay(),months=6,fixed=50000,automatic=true)
        val scheduled=base.addBank(plan).addBank(fee)
        val finalTime=dates.last().atTime(18,0)
        val offline=scheduled.catchUp(finalTime)
        val incremental=dates.fold(scheduled){b,d->b.catchUp(d.atTime(18,0))}
        // Independent recurrence for a 6% simple annual rate with monthly credits.
        var principal=10000000L
        val expected=dates.map{d->
            val credit=principal.toBigDecimal().divide(200.toBigDecimal(),0,java.math.RoundingMode.HALF_EVEN).longValueExact()
            principal+=credit
            d.toEpochDay() to credit
        }
        for(book in listOf(offline,incremental)){
            assertEquals(expected,book.posted.filter{it.type==Type.INCOME}.map{it.day to it.amount})
            assertEquals(principal-50000,book.worth())
            assertEquals(7,book.bankEvents.size)
            assertEquals(book,Vault.decode(Vault.encode(book)).catchUp(finalTime))
        }
    }

    @Test fun manualConfirmationClearsReminder(){
        val b=base.subscribe("Trial",bank.id,expense,5000,start.plusDays(1),Cadence.MONTHLY,
            Posting.REVIEW,true,at=start.atStartOfDay())
        assertEquals(1,b.reminders(start).size)
        val due=b.catchUp(start.plusDays(1).atTime(10,0))
        assertEquals(1,due.reminders(start.plusDays(1)).size)
        val paid=due.decideDue(due.dues.single().key,"post")
        assertTrue(paid.reminders(start.plusDays(1)).isEmpty())
        val cancelled=paid.ruleState(paid.rules.single().id,"cancel",start.plusDays(1).atTime(11,0))
        assertTrue(cancelled.reminders(start.plusMonths(3)).isEmpty())
        assertEquals(1,cancelled.catchUp(start.plusYears(1).atStartOfDay()).posted.size)
    }
}
