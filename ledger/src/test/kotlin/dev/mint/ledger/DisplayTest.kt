package dev.mint.ledger

import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate

class DisplayTest{
    @Test fun boundaries(){
        val today=LocalDate.parse("2025-01-01")
        val week=window(today,ViewPeriod.WEEK,0,0,6)
        assertEquals(LocalDate.parse("2024-12-28"),LocalDate.ofEpochDay(week.first))
        assertEquals(7,week.count())
        val style=DisplayOptions(fixed=true,clock12=true)
        assertEquals("৳1,200.00",style.amount(120000))
        assertEquals("12:00 AM",style.time(0))
        assertFalse(style.copy(mask=true).amount(12345).any{it.isDigit()})
    }
}
