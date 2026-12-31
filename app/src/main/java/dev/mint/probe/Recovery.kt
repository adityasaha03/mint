package dev.mint.probe

import android.content.Context
import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64

/** Lab export contains only the synthetic Room rows. No device keys or permission state. */
fun Context.exportDemo():String {
    val rows=Store.use(this){it.all()}
    val stream=ByteArrayOutputStream()
    DataOutputStream(stream).use { out->
        out.writeInt(rows.size)
        rows.forEach {out.writeUTF(it.id);out.writeLong(it.amount);out.writeLong(it.revision)}
    }
    val key=Archive.newKey()
    try {
        val sealed=Archive.seal(stream.toByteArray(),key)
        check(sealed.size<=1048576 && rows.size<=10000)
        val tmp=File(filesDir,"backup.tmp")
        tmp.writeBytes(sealed)
        check(Archive.open(tmp.readBytes(),key).contentEquals(stream.toByteArray()))
        val destination=File(filesDir,"lab.bin")
        check(!destination.exists())
        Files.move(tmp.toPath(),destination.toPath(),StandardCopyOption.ATOMIC_MOVE)
        return "Save this separate recovery key now · "+Base64.getEncoder().encodeToString(key)
    } finally {key.fill(0)}
}

fun Context.restoreDemo(encoded:String):String {
    val file=File(filesDir,"lab.bin")
    require(file.length() in 36..1048576)
    val key=Base64.getDecoder().decode(encoded)
    val bytes=try{ Archive.open(file.readBytes(),key) }finally{key.fill(0)}
    val rows=DataInputStream(ByteArrayInputStream(bytes)).use { data->
        val size=data.readInt()
        require(size in 1..10000)
        val list=List(size){Entry(data.readUTF(),data.readLong(),data.readLong())}
        require(data.available()==0 && list.count{it.id=="demo"}==1)
        require(list.all{it.amount>0 && it.revision>=0})
        list
    }
    return Store.use(this){ dao->
        check(dao.all()==listOf(Entry("demo",100)))
        rows.forEach {
            if(it.id=="demo") dao.replaceDemo(it)
            else check(dao.add(it)!=-1L)
        }
        check(dao.all()==rows)
        "Restored ${rows.size} lab rows"
    }
}
