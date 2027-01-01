package dev.mint.ledger

import org.junit.Assert.*
import org.junit.Test

class BackupPolicyTest {
    @Test fun triggers(){
        val p=BackupPolicy(7,5,2)
        assertTrue(p.due(0,0,5,1))
        assertFalse(p.due(1,5,604800000,9))
        assertTrue(p.due(1,5,604800001,9))
        assertTrue(p.due(1,5,2,10))
        assertEquals(listOf("oldest"),p.expired(listOf("last","oldest"),"new"))
        assertThrows(IllegalArgumentException::class.java){BackupPolicy(7,0,2)}
    }
    @Test fun noInheritedTrust(){
        val s=Service("Wallet","wallet",null,Intake.AUTOMATIC)
        val b=Book.initial().copy(desktopReceipts=mapOf("key" to "hash"),inbox=Inbox(
            services=listOf(s),patterns=listOf(PatternRule(s.id,"pay","cat",trusted=true)),cursors=mapOf(s.id to 12L)))
        val copy=b.portable()
        assertTrue(copy.desktopReceipts.isEmpty() && copy.inbox.cursors.isEmpty())
        assertEquals(Intake.OFF,copy.inbox.services.single().mode)
        assertFalse(copy.inbox.patterns.single().trusted)
        assertEquals(Intake.AUTOMATIC,b.inbox.services.single().mode)
    }
}
