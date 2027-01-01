package dev.mint.mobile

import android.app.KeyguardManager
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.room.*
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import dev.mint.ledger.*
import java.util.concurrent.Callable
import java.io.ByteArrayOutputStream

@Entity data class Block(@PrimaryKey val position:Int,val content:ByteArray)
@Entity data class Head(@PrimaryKey val slot:Int,val revision:Long)
@Entity data class Scratch(@PrimaryKey val slot:Int,val content:ByteArray)
@Dao interface Pages {
    @Query("SELECT content FROM Scratch WHERE slot=1") fun draft():ByteArray?
    @Insert(onConflict=OnConflictStrategy.REPLACE) fun put(scratch:Scratch)
    @Query("DELETE FROM Scratch") fun discard()
    @Query("SELECT * FROM Head WHERE slot=1") fun head():Head?
    @Query("SELECT * FROM Block ORDER BY position") fun pages():List<Block>
    @Insert fun insert(block:Block)
    @Insert(onConflict=OnConflictStrategy.REPLACE) fun set(head:Head)
    @Query("DELETE FROM Block") fun clear()
}
@androidx.room.Database(entities=[Head::class,Block::class,Scratch::class],version=2)
abstract class Database:RoomDatabase(){abstract fun pages():Pages}

fun Context.ready() = getSystemService(KeyguardManager::class.java).isDeviceSecure &&
    !getSystemService(KeyguardManager::class.java).isDeviceLocked &&
    getSystemService(android.os.UserManager::class.java).isUserUnlocked

val migration1to2=object:androidx.room.migration.Migration(1,2){
    override fun migrate(db:androidx.sqlite.db.SupportSQLiteDatabase){
        db.execSQL("CREATE TABLE IF NOT EXISTS Scratch (slot INTEGER NOT NULL, content BLOB NOT NULL, PRIMARY KEY(slot))")
    }
}

// The KTX edit helper drops the synchronous commit result needed to fail closed.
@android.annotation.SuppressLint("UseKtx")
class Storage(private val context:Context,private val remote:Boolean=false,private val allowed:()->Boolean={true}):Repository {
    private val alias="mint-mobile-v1"
    private fun key(c:Context):ByteArray {
        check(c.ready())
        val prefs=c.getSharedPreferences("wrapped",0)
        val ks=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val aes=Cipher.getInstance("AES/GCM/NoPadding")
        val blob=prefs.getString("blob",null)
        if(blob!=null){
            val bytes=Base64.decode(blob,Base64.NO_WRAP)
            aes.init(Cipher.DECRYPT_MODE,ks.getKey(alias,null),GCMParameterSpec(128,bytes.copyOf(12)))
            return aes.doFinal(bytes,12,bytes.size-12)
        }
        check(!c.getDatabasePath("mint.db").exists())
        val generator=KeyGenerator.getInstance("AES","AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes("GCM").setEncryptionPaddings("NoPadding").setKeySize(256)
            .setUnlockedDeviceRequired(true).build())
        aes.init(Cipher.ENCRYPT_MODE,generator.generateKey())
        val raw=ByteArray(32).also(SecureRandom()::nextBytes)
        check(aes.iv.size==12)
        check(prefs.edit().putString("blob",Base64.encodeToString(aes.iv+aes.doFinal(raw),Base64.NO_WRAP)).commit())
        return raw
    }
    private fun <T> transaction(action:(Pages)->T):T=synchronized(Database::class.java){
        System.loadLibrary("sqlcipher")
        val secret=key(context)
        try {
            val db=Room.databaseBuilder(context,Database::class.java,"mint.db")
                .addMigrations(migration1to2).openHelperFactory(SupportOpenHelperFactory(secret)).build()
            try {
                return db.runInTransaction(Callable{
                    check(context.ready() && allowed())
                    action(db.pages()).also{check(context.ready() && allowed())}
                })
            }finally{db.close()}
        }finally{secret.fill(0)}
    }
    private fun load(dao:Pages):Book{
        val head=requireNotNull(dao.head())
        val buffer=ByteArrayOutputStream()
        dao.pages().forEachIndexed{i,p->check(i==p.position);buffer.write(p.content)}
        val base=Vault.decode(buffer.toByteArray()).also{check(it.sequence==head.revision)}
        // Reads legacy inline drafts until the next committed change.
        return dao.draft()?.let{base.copy(draft=Vault.draft(it))} ?: base
    }
    private fun persist(dao:Pages,book:Book):Book{
        val bytes=Vault.encode(book.verified().copy(draft=null))
        dao.discard()
        book.draft?.let{dao.put(Scratch(1,Vault.draftBytes(it)))}
        require(bytes.size<=Vault.limit-52){"Ledger is too large for this build"}
        dao.clear()
        val size=256*1024
        for(i in bytes.indices step size)dao.insert(Block(i/size,bytes.copyOfRange(i,minOf(i+size,bytes.size))))
        dao.set(Head(1,book.sequence))
        check(load(dao)==book)
        return book
    }
    override fun read():Book{
        val marker=context.getSharedPreferences("wrapped",0)
        val book=transaction{dao->
            if(dao.head()==null){
                check(!marker.getBoolean("initialized",false) && dao.pages().isEmpty()){"Ledger is missing. No reset performed."}
                persist(dao,Book.initial())
            }else load(dao)
        }
        check(marker.edit().putBoolean("initialized",true).commit())
        return book
    }
    override fun saveDraft(expected:Long,draft:Form)=transaction{dao->
        check(dao.head()?.revision==expected)
        dao.put(Scratch(1,Vault.draftBytes(draft)))
    }
    override fun commit(expected:Long,next:Book)=synchronized(Database::class.java){
        transaction{dao->
        check(dao.head()?.revision==expected){"Ledger changed. Reopen Mint."}
        val draft=if(remote)load(dao).draft else next.draft
        persist(dao,next.copy(sequence=Math.incrementExact(expected),draft=draft))
        }.also{saved->
            runCatching{Alerts.sync(context,saved)}
            runCatching{AutomaticBackup.enqueue(context,saved.sequence)}
        }
    }
}
