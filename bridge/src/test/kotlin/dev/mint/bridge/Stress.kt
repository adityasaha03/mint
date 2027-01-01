package dev.mint.ledger

import java.time.LocalDate
import kotlin.system.measureTimeMillis

/** Opt-in host workload, run with the bridge host test classpath. */
fun main(args:Array<String>){
    val size=args.firstOrNull()?.toInt()?:146000
    require(size in 1..146000)
    val start=LocalDate.parse("2010-01-01").toEpochDay()
    val cash=Account("Test cash",Kind.CASH,5000000000L,start)
    val b=Book.initial().save(cash)
    val book=b.copy(history=List(size){i->
        Entry(cash.id,Type.EXPENSE,1000,start+i/40,i%1440,b.categories.first().id,note="Test payment $i")
    })
    fun timed(name:String,block:()->Unit){
        val ms=measureTimeMillis(block)
        println("$name $ms ms")
    }
    println("Rows $size")
    timed("Verify"){check(book.verified().worth()==cash.opening-size*1000L)}
    timed("Search"){check(book.search(start..start+4000,Search(text="Test payment "+(size-1))).single().amount==1000L)}
    timed("Analyze"){check(book.analyze(ScopeReport("2010-01")).rows.size==minOf(size,1240))}
    lateinit var data:ByteArray
    timed("Encode"){data=Vault.encode(book)}
    println("Storage bytes "+data.size)
    check(data.size<=Vault.limit-52)
    timed("Reopen"){check(Vault.decode(data)==book)}
    val password="synthetic-only".toCharArray()
    timed("Encrypted recovery"){check(Vault.inspect(Vault.export(book,password),password)==book)}
}
