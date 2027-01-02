package dev.mint.ledger

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Only the per-file key and metadata are in Room. Ciphertext is stored in a private directory. */
class Receipts(private val dir:File){
    companion object { const val maxFile=4*1024*1024; const val maxTotal=12*1024*1024 }
    private val random=SecureRandom()
    private fun path(a:Attachment):File{
        require(a.id.matches(Regex("[0-9a-f-]{36}")) && a.size in 1..maxFile.toLong())
        return File(dir,a.id)
    }
    private fun crypt(mode:Int,a:Attachment,iv:ByteArray,bytes:ByteArray):ByteArray{
        val key=Base64.getDecoder().decode(a.secret)
        require(key.size==32)
        return try{
            Cipher.getInstance("AES/GCM/NoPadding").run{
                init(mode,SecretKeySpec(key,"AES"),GCMParameterSpec(128,iv))
                updateAAD(a.id.toByteArray())
                doFinal(bytes)
            }
        }finally{key.fill(0)}
    }
    private fun marker(attachmentId:String):File=File(dir,"$attachmentId.staged")
    fun add(name:String,mime:String,bytes:ByteArray):Attachment{
        require(bytes.size in 1..maxFile){"Attachment must be 1 byte to 4 MiB"}
        val a=Attachment(id(),name.take(160),bytes.size.toLong(),mime,Base64.getEncoder().encodeToString(ByteArray(32).also(random::nextBytes)))
        val iv=ByteArray(12).also(random::nextBytes)
        install(a,iv+crypt(Cipher.ENCRYPT_MODE,a,iv,bytes))
        return a
    }
    /** Writes a crash-safe staged marker before persisting ciphertext so interrupted uploads can be recovered after restart. */
    fun addStaged(name:String,mime:String,bytes:ByteArray):Attachment{
        require(bytes.size in 1..maxFile){"Attachment must be 1 byte to 4 MiB"}
        val a=Attachment(id(),name.take(160),bytes.size.toLong(),mime,Base64.getEncoder().encodeToString(ByteArray(32).also(random::nextBytes)))
        check(dir.isDirectory || dir.mkdirs())
        val mark=marker(a.id)
        val tmpMark=File.createTempFile("mint-stage",null,dir)
        try{
            tmpMark.outputStream().use{it.write(a.id.toByteArray());it.fd.sync()}
            Files.move(tmpMark.toPath(),mark.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
        }finally{tmpMark.delete()}
        val iv=ByteArray(12).also(random::nextBytes)
        return try{
            install(a,iv+crypt(Cipher.ENCRYPT_MODE,a,iv,bytes))
            a
        }catch(e:Throwable){
            mark.delete()
            throw e
        }
    }
    fun clearStagedMarker(attachmentId:String){
        if(!attachmentId.matches(Regex("[0-9a-f-]{36}")))return
        marker(attachmentId).delete()
    }
    private fun install(a:Attachment,blob:ByteArray){
        val output=path(a)
        require(blob.size.toLong()==a.size+28)
        decrypt(a,blob).fill(0)
        check(dir.isDirectory || dir.mkdirs())
        if(output.exists()){
            check(output.readBytes().contentEquals(blob)){"Attachment conflict"}
            return
        }
        val tmp=File.createTempFile("mint",null,dir)
        try{
            tmp.outputStream().use{it.write(blob);it.fd.sync()}
            Files.move(tmp.toPath(),output.toPath(),StandardCopyOption.ATOMIC_MOVE)
        }finally{tmp.delete()}
    }
    private fun decrypt(a:Attachment,blob:ByteArray):ByteArray{
        require(blob.size.toLong()==a.size+28)
        return crypt(Cipher.DECRYPT_MODE,a,blob.copyOf(12),blob.copyOfRange(12,blob.size))
    }
    fun read(a:Attachment)=decrypt(a,path(a).readBytes())
    /** Deletes an unreferenced ciphertext file only when its ID is absent from [book]. */
    fun removeUnreferenced(attachmentId:String,book:Book):Boolean{
        if(!attachmentId.matches(Regex("[0-9a-f-]{36}")))return false
        if(book.files().any{it.id==attachmentId}){
            marker(attachmentId).delete()
            return false
        }
        val target=File(dir,attachmentId)
        val deleted=target.isFile && target.delete()
        if(deleted || !target.exists())marker(attachmentId).delete()
        return deleted
    }
    /** Sweeps crash-orphaned staged files while preserving committed, draft and active writes. */
    fun sweepStagedOrphans(book:Book,activeStagedIds:Set<String> = emptySet()):Int{
        if(!dir.isDirectory)return 0
        val referenced=book.files().map{it.id}.toSet()
        var removed=0
        dir.listFiles()?.forEach{file->
            val name=file.name
            // Temporary files can belong to a concurrent Android receipt write. Their
            // owner removes them; a PC recovery sweep cannot establish that they are idle.
            if(!name.endsWith(".staged"))return@forEach
            val attachmentId=name.removeSuffix(".staged")
            if(!attachmentId.matches(Regex("[0-9a-f-]{36}")))return@forEach
            if(attachmentId in activeStagedIds)return@forEach
            if(attachmentId in referenced){
                file.delete()
            }else{
                val data=File(dir,attachmentId)
                val deleted=data.isFile && data.delete()
                if(deleted)removed++
                if(deleted || !data.exists())file.delete()
            }
        }
        return removed
    }
    fun pack(b:Book):Book{
        val files=b.files()
        require(files.sumOf{it.size}<=maxTotal){"Backup attachment limit reached"}
        return b.copy(enclosures=files.associate{a->
            val bytes=path(a).readBytes()
            decrypt(a,bytes).fill(0)
            a.id to Base64.getEncoder().encodeToString(bytes)
        })
    }
    fun stage(b:Book):Book{
        val all=b.files()
        require(all.map{it.id}.toSet()==b.enclosures.keys && all.sumOf{it.size}<=maxTotal)
        all.forEach{a->install(a,Base64.getDecoder().decode(b.enclosures.getValue(a.id)))}
        return b.copy(enclosures=emptyMap())
    }
}
fun Book.files():List<Attachment>{
    val files=history.flatMap{it.attachments}+draft?.base?.attachments.orEmpty()
    val distinct=files.distinctBy{it.id}
    require(files.distinct().size==distinct.size)
    return distinct
}
