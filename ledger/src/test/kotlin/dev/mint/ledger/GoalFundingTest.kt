package dev.mint.ledger

import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate

class GoalFundingTest{
    val day=LocalDate.parse("2025-01-31")
    val bank=Account("Current",Kind.BANK,2500,day.toEpochDay())
    val stash=Account("Savings",Kind.SAVINGS,0,day.toEpochDay())
    val g=Goal("Trip",2200,stash.id,monthly=1000,next=day.toEpochDay(),funding=bank.id)
    val b=Book.initial().save(bank).save(stash).saveGoal(g)
    @Test fun scheduledFunding(){
        val after=b.recoverGoals(day.plusMonths(2))
        assertEquals(2200L,after.goals.single().saved)
        assertEquals(listOf(1000L,1000L,200L),after.posted.map{it.amount})
        assertEquals(listOf(31,28,31),after.posted.map{it.date.dayOfMonth})
        assertEquals(2500L,after.worth())
        assertEquals(0L,after.posted.totals().spending)
        assertEquals(after,after.recoverGoals(day.plusYears(1)))
    }
    @Test fun waitsForReview(){
        val manual=b.post(Entry(bank.id,Type.TRANSFER,1000,day.toEpochDay(),720,destination=stash.id))
        assertEquals(manual,manual.recoverGoals(day))
        val poor=b.save(bank.copy(opening=1))
        assertEquals(poor,poor.recoverGoals(day))
    }
}
