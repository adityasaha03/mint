package dev.mint.ledger

data class BackupPolicy(val days:Int,val changes:Int,val keep:Int){
    init{require(days in setOf(1,7) && changes in 1..10000 && keep in 2..30)}
    fun due(last:Long,revision:Long,time:Long,current:Long)=last<=0L || current<revision ||
        current-revision>=changes || time-last>=days*86400000L
    fun expired(previous:List<String>,verified:String)=(listOf(verified)+previous).distinct().drop(keep)
}

/** A portable copy carries financial history, never a live device authorization. */
fun Book.portable()=copy(desktopReceipts=emptyMap(),inbox=inbox.copy(cursors=emptyMap(),
    services=inbox.services.map{it.copy(mode=Intake.OFF)},
    patterns=inbox.patterns.map{it.copy(trusted=false)}))

fun Receipts.archive(book:Book,password:CharArray):ByteArray{
    val packed=pack(book.portable())
    val bytes=Vault.export(packed,password)
    check(Vault.inspect(bytes,password)==packed)
    return bytes
}
