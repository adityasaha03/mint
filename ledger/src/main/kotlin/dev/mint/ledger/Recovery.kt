package dev.mint.ledger

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class BackupPolicy(val days:Int,val changes:Int,val keep:Int){
    init{require(days in setOf(1,7) && changes in 1..10000 && keep in 2..30)}
    fun due(last:Long,revision:Long,time:Long,current:Long)=last<=0L || current<revision ||
        current-revision>=changes || time-last>=days*86400000L
    fun expired(previous:List<String>,verified:String)=(listOf(verified)+previous).distinct().drop(keep)
}

/**
 * Returns trashed entries eligible for safe permanent removal under [DisplayOptions.trashRetentionDays].
 * When `trashRetentionDays == 0`, automatic expiry is disabled (manual retention forever).
 * Entries referenced by active installments, loans, bills, dues, inbox links, or posted refunds are never eligible.
 */
fun Book.expiredTrash(today:LocalDate=now().toLocalDate()):List<Entry>{
    val retention=display.trashRetentionDays
    if(retention<=0)return emptyList()
    val cutoff=today.minusDays(retention.toLong())
    val protectedIds=buildSet{
        installments.forEach{p->add(p.purchase);p.down?.let(::add);addAll(p.payments)}
        loans.forEach{l->add(l.issue);l.payments.forEach{s->add(s.entry);s.interestEntry?.let(::add)}}
        bills.forEach{b->b.purchase?.let(::add);b.refunds.mapNotNull{it.entry}.forEach(::add)}
        dues.mapNotNull{it.entry}.forEach(::add)
        inbox.items.forEach{s->s.link?.let(::add);s.feeEntry?.let(::add)}
        current.filter{it.status!=Status.TRASH}.mapNotNull{it.purchase}.forEach(::add)
    }
    return current.filter{e->
        if(e.status!=Status.TRASH || e.id in protectedIds)return@filter false
        val trashedDate=Instant.ofEpochMilli(e.recorded).atZone(ZoneId.of("Asia/Dhaka")).toLocalDate()
        !trashedDate.isAfter(cutoff)
    }
}

/** Safely purges expired unreferenced trash revision chains and returns a verified [Book]. */
fun Book.purgeExpiredTrash(today:LocalDate=now().toLocalDate()):Book{
    val removable=expiredTrash(today).map{it.id}.toSet()
    if(removable.isEmpty())return this
    return copy(history=history.filterNot{it.id in removable}).verified()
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
