package dev.mint.ledger

import org.junit.Test
import org.junit.Assert.*

class LargeVaultTest{
    @Test fun compressedAndLegacy(){
        val cash=Account("Test",Kind.CASH,200000,15000)
        val b=Book.initial().save(cash)
        val big=b.copy(history=List(10000){Entry(cash.id,Type.EXPENSE,10,15001,5,b.categories.first().id)})
        assertEquals(b,Vault.decode(Vault.encode(b)))
        val bytes=Vault.encode(big)
        assertEquals(31,bytes.first().toInt())
        assertEquals(big,Vault.decode(bytes))
        assertThrows(Exception::class.java){Vault.decode(bytes.copyOf(bytes.size-6))}
    }
}
