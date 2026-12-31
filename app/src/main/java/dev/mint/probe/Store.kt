package dev.mint.probe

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

@Entity data class Entry(@PrimaryKey val id:String,val amount:Long,val revision:Long=0)
@Dao interface Records {
    @Update fun replaceDemo(e:Entry)
    @Insert(onConflict=OnConflictStrategy.IGNORE) fun add(e:Entry):Long
    @Query("SELECT * FROM Entry WHERE id=:id") fun get(id:String):Entry?
    @Query("SELECT COUNT(*) FROM Entry WHERE id LIKE 'sms-%'") fun proposals():Int
    @Query("UPDATE Entry SET amount=:amount, revision=revision+1 WHERE id='demo' AND revision=:rev")
    fun edit(rev:Long,amount:Long):Int
    @Query("SELECT * FROM Entry ORDER BY id") fun all():List<Entry>
}
@Database(entities=[Entry::class],version=1)
abstract class Ledger:RoomDatabase(){abstract fun records():Records}

fun Context.ready() = getSystemService(KeyguardManager::class.java).isDeviceSecure &&
    !getSystemService(KeyguardManager::class.java).isDeviceLocked &&
    getSystemService(android.os.UserManager::class.java).isUserUnlocked

object Store {
    private const val alias="mint-lab"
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
        check(!c.getDatabasePath("lab.db").exists())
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
    @Synchronized fun <T> use(c:Context, action:(Records)->T):T {
        System.loadLibrary("sqlcipher")
        val raw=key(c)
        try {
            val db=Room.databaseBuilder(c.applicationContext,Ledger::class.java,"lab.db")
                .openHelperFactory(SupportOpenHelperFactory(raw)).build()
            try {
                return db.runInTransaction(java.util.concurrent.Callable {
                    check(c.ready())
                    val dao=db.records()
                    dao.add(Entry("demo",100))
                    action(dao).also { check(c.ready()) }
                })
            } finally { db.close() }
        } finally { raw.fill(0) }
    }
    fun read(c:Context)=use(c){it.get("demo")!!.run{"$revision,$amount"}}
    fun write(c:Context,rev:Long,amount:Long,id:String)=use(c){
        val op=Entry("op-$id",amount,rev)
        val old=it.get(op.id)
        when {
            old==op -> "replayed"
            old!=null || it.edit(rev,amount)!=1 -> "conflict"
            else -> { check(it.add(op)!=-1L); "saved" }
        }
    }
    fun suggest(c:Context,p:Proposal):String {
        if(p.decision!=Decision.SUGGEST) return p.decision.name
        return use(c){
            val row=Entry("sms-"+p.reference,p.amount!!)
            when(it.get(row.id)){
                null -> {it.add(row); "New proposal"}
                row -> "Duplicate"
                else -> "Conflicting reference"
            }
        }
    }
}
