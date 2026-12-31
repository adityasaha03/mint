package dev.mint.bridge

import dev.mint.ledger.*
import java.io.File
import java.security.KeyStore

class Memory:Repository {
    val day=now().toLocalDate().withDayOfMonth(1).toEpochDay()
    val cash=Account("Cash",Kind.CASH,200000,day-365)
    val bank=Account("DBBL",Kind.BANK,3000000,day-365)
    private var state=Book.initial().save(cash).save(bank)
        .save(Account("bKash",Kind.WALLET,450000,day-365))
        .save(Account("City Bank",Kind.BANK,1600000,day-365))
        .save(Account("Visa",Kind.CARD,-800000,day-365))
    @Synchronized override fun read()=state
    override fun saveDraft(expected:Long,draft:Form)=error("No mobile drafts here")
    @Synchronized override fun commit(expected:Long,next:Book):Book {
        check(state.sequence==expected)
        state=next.verified().copy(sequence=expected+1)
        return state
    }
}
fun main(args:Array<String>){
    val password=System.getenv("LAB_PASSWORD").toCharArray()
    val keys=KeyStore.getInstance("PKCS12")
    File(args[0]).inputStream().use{keys.load(it,password)}
    val repo=Memory()
    val b=repo.read()
    val seed=listOf("Food","Transport","Shopping").zip(listOf(45000L,25000L,10000L))
        .foldIndexed(b){i,book,(name,n)-> book.post(Entry(repo.cash.id,Type.EXPENSE,n,repo.day,800-i,
            book.categories.first{it.name==name}.id,note=if(i==0)"Chicken biryani" else ""))}
    repo.commit(0,seed)
    val server=PcServer("127.0.0.1",18443,keys,password,api=LedgerApi(repo),asset={File("desktop/dist",it).readText()})
    server.start()
    println("1")
    while(true)when(readLine()){
        "invite"->println(server.invite())
        "approve"->{server.waiting()?.let{server.decide(it,true)};println("ok")}
        "deny"->{server.waiting()?.let{server.decide(it,false)};println("ok")}
        "phone"->{val base=repo.read();repo.commit(base.sequence,base.post(base.posted[0].next().copy(note="Phone edit")));server.changed();println("ok")}
        "purchase"->{
            val base=repo.read().save(repo.bank.copy(opening=8000000))
            val card=base.accounts.single{it.kind==Kind.CARD}
            repo.commit(base.sequence,base.post(Entry(card.id,Type.EXPENSE,6000000,repo.day,660,
                base.categories.first{it.name=="Shopping"}.id)))
            server.changed()
            println("ok")
        }
        "count"->println(repo.read().posted.size)
        null->break
        else->{server.revoke();println("locked")}
    }
    server.stop()
}
