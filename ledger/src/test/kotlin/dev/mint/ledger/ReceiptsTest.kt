package dev.mint.ledger

import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class ReceiptsTest {
    @Test fun protectedFiles(){
        val root=Files.createTempDirectory("mint-test").toFile()
        try{
            val from=Receipts(root.resolve("source"))
            val bytes="Synthetic receipt".toByteArray()
            val file=from.add("receipt.txt","text/plain",bytes)
            val cash=Account("Cash",Kind.CASH,100000,0)
            val b=Book.initial().save(cash)
            val e=Entry(cash.id,Type.EXPENSE,1000,3,0,b.categories[0].id,attachments=listOf(file))
            val linked=b.post(e)
            assertTrue(e.duplicate().attachments.isEmpty())
            val key="test password".toCharArray()
            val archive=Vault.export(from.pack(linked),key)
            val to=Receipts(root.resolve("second"))
            val restored=to.stage(Vault.inspect(archive,key))
            assertEquals(linked,restored)
            assertArrayEquals(bytes,to.read(file))
            val original=root.resolve("source/"+file.id)
            assertFalse(original.readBytes().contentEquals(bytes))
            original.writeBytes(original.readBytes().also{it[20]=(it[20].toInt() xor 1).toByte()})
            assertThrows(javax.crypto.AEADBadTagException::class.java){from.pack(linked)}
            original.delete()
            assertThrows(java.io.FileNotFoundException::class.java){from.pack(linked)}
            assertThrows(IllegalArgumentException::class.java){to.stage(linked)}
        }finally{root.deleteRecursively()}
    }
}
