package dev.mint.mobile

import android.content.*
import android.net.Uri
import android.provider.DocumentsContract
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.work.*
import dev.mint.ledger.*
import java.io.File
import java.security.KeyStore
import java.util.Base64
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec

private const val alias="mint-auto-export-v1"
private const val job="mint-automatic-backup"
private fun Context.config()=getSharedPreferences(job,Context.MODE_PRIVATE)
private fun SharedPreferences.policy()=BackupPolicy(getInt("days",7),getInt("changes",5),getInt("keep",5))

object AutomaticBackup{
    private fun key(create:Boolean):SecretKey{
        val keys=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        if(keys.containsAlias(alias))return keys.getKey(alias,null) as SecretKey
        require(create)
        return KeyGenerator.getInstance("AES","AndroidKeyStore").apply{
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").setKeySize(256)
                .setUnlockedDeviceRequired(true).build())
        }.generateKey()
    }
    fun status(c:Context)=c.config().getString("status","Off")?:"Off"
    fun history(c:Context)=c.config().getString("names","").orEmpty().lines().filter{it.isNotEmpty()}
    private val flags=Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION
    @Synchronized fun enable(c:Context,tree:Uri,password:String,policy:BackupPolicy){
        require(c.ready() && password.length in 10..256 && DocumentsContract.isTreeUri(tree))
        require(tree.authority=="com.android.externalstorage.documents"){"Choose device or USB storage"}
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key(true))
        val raw=password.toByteArray()
        val wrapped=try{Base64.getEncoder().encodeToString(cipher.iv+cipher.doFinal(raw))}finally{raw.fill(0)}
        val p=c.config()
        val old=p.getString("tree",null)
        c.contentResolver.takePersistableUriPermission(tree,flags)
        val edit=p.edit()
        if(old!=tree.toString())edit.clear()
        check(edit.putString("tree",tree.toString()).putString("secret",wrapped).putLong("last",0)
            .putInt("days",policy.days).putInt("changes",policy.changes).putInt("keep",policy.keep)
            .putString("status","First backup queued").commit())
        if(old!=null && old!=tree.toString())runCatching{c.contentResolver.releasePersistableUriPermission(Uri.parse(old),flags)}
        enqueue(c,0)
    }
    @Synchronized fun disable(c:Context){
        val p=c.config()
        val uri=p.getString("tree",null)
        check(p.edit().clear().commit())
        WorkManager.getInstance(c).cancelUniqueWork(job)
        if(uri!=null)runCatching{c.contentResolver.releasePersistableUriPermission(Uri.parse(uri),flags)}
        KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry(alias)}
    }
    fun enqueue(c:Context,revision:Long){
        val p=c.config()
        if(p.contains("tree") && p.policy().due(p.getLong("last",0),p.getLong("revision",0),System.currentTimeMillis(),revision)){
            WorkManager.getInstance(c).enqueueUniqueWork(job,ExistingWorkPolicy.KEEP,OneTimeWorkRequestBuilder<BackupWorker>().build())
        }
    }
    @Synchronized fun save(c:Context):Boolean{
        val p=c.config()
        val tree=p.getString("tree",null)?.let(Uri::parse)?:return true
        if(!c.ready())return false
        val resolver=c.contentResolver
        var partial:Uri?=null
        try{
            val data=Storage(c,true).read()
            val policy=p.policy()
            val time=System.currentTimeMillis()
            if(!policy.due(p.getLong("last",0),p.getLong("revision",0),time,data.sequence))return true
            val wrapped=Base64.getDecoder().decode(p.getString("secret",""))
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,key(false),GCMParameterSpec(128,wrapped.copyOf(12)))
            val raw=cipher.doFinal(wrapped,12,wrapped.size-12)
            val password=try{Charsets.UTF_8.decode(java.nio.ByteBuffer.wrap(raw)).let{chars->CharArray(chars.remaining()).also{chars.get(it)}}}finally{raw.fill(0)}
            val bytes=try{Receipts(File(c.filesDir,"receipts")).archive(data,password)}finally{password.fill(' ')}
            check(c.ready())
            val folder=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree))
            val name="Mint-"+now().toLocalDate()+"-"+time+".mint"
            val uri=requireNotNull(DocumentsContract.createDocument(resolver,folder,"application/octet-stream",name))
            partial=uri
            requireNotNull(resolver.openOutputStream(uri,"wt")).use{it.write(bytes)}
            requireNotNull(resolver.openInputStream(uri)).use{stream->
                val reader=java.io.DataInputStream(stream)
                val buf=ByteArray(8192)
                for(i in bytes.indices step buf.size){
                    val size=minOf(buf.size,bytes.size-i)
                    reader.readFully(buf,0,size)
                    check((0 until size).all{buf[it]==bytes[i+it]})
                }
                check(reader.read()==-1)
            }
            val prior=p.getString("uris","").orEmpty().lines().filter{it.isNotEmpty()}
            val all=(listOf(uri.toString())+prior).distinct()
            val names=listOf(name)+history(c)
            fun record(items:List<String>,note:String){
                check(p.edit().putLong("last",time).putLong("revision",data.sequence)
                    .putString("uris",items.joinToString("\n")).putString("names",items.joinToString("\n"){names[all.indexOf(it)]})
                    .putString("status",note+" · "+now().toLocalDate()).commit())
            }
            record(all,"Verified")
            partial=null
            val removed=policy.expired(prior,uri.toString()).filterIndexed{index,old->
                // A provider may reuse a document URI. Never remove a replacement file.
                val target=Uri.parse(old)
                val expected=names[policy.keep+index]
                runCatching{
                    val actual=resolver.query(target,arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),null,null,null)?.use{
                        if(it.moveToFirst())it.getString(0) else null
                    }
                    actual==expected && DocumentsContract.deleteDocument(resolver,target)
                }.getOrDefault(false)
            }
            val kept=all-removed.toSet()
            record(kept,if(kept.size>policy.keep)"Verified · review older files" else "Verified")
            return true
        }catch(_:Exception){
            partial?.let{runCatching{DocumentsContract.deleteDocument(resolver,it)}}
            p.edit().putString("status","Failed · check folder, free space and screen lock").apply()
            return false
        }
    }
}
class BackupWorker(context:Context,params:WorkerParameters):Worker(context,params){
    override fun doWork()=if(AutomaticBackup.save(applicationContext))Result.success()
        else if(runAttemptCount<3)Result.retry() else Result.failure()
}
