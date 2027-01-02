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
    val receiptsDir=java.nio.file.Files.createTempDirectory("mint-host-receipts").toFile()
    val receipts=Receipts(receiptsDir)
    val server=PcServer("127.0.0.1",18443,keys,password,api=LedgerApi(repo,receipts=receipts),asset={File("desktop/dist",it).readText()})
    server.start()
    println("1")
    while(true)when(readLine()){
        "export"->{server.authorizeBackup(server.connected().single(),Vault.export(receipts.pack(repo.read().portable()),"test-password".toCharArray()));println("ok")}
        "upload"->{server.authorizeBackup(server.connected().single(),null);println("ok")}
        "inspect"->{
            val bytes=requireNotNull(server.uploaded(server.connected().single(),true))
            val restoreDir=java.nio.file.Files.createTempDirectory("mint-host-restore").toFile()
            val restored=Receipts(restoreDir).stage(Vault.inspect(bytes,"test-password".toCharArray()).portable())
            val ok=restored==repo.read().portable() && restored.files().all{a->Receipts(restoreDir).read(a).contentEquals(receipts.read(a))}
            restoreDir.deleteRecursively()
            println(ok)
        }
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
        "recovery"->{
            val base=repo.read()
            val old=now().minusMonths(4).withDayOfMonth(1)
            val first=old.toLocalDate().plusMonths(1)
            val expense=base.categories.first{it.type==Type.EXPENSE}.id
            val setup=base.subscribe("Manual match",repo.bank.id,expense,1100,first,Cadence.MONTHLY,Posting.AUTOMATIC,at=old)
                .subscribe("Missed trial",repo.bank.id,expense,1200,first,Cadence.MONTHLY,Posting.AUTOMATIC,true,at=old)
                .subscribe("Paused dates",repo.bank.id,expense,1300,first,Cadence.MONTHLY,Posting.AUTOMATIC,at=old)
            val paused=setup.ruleState(setup.rules.last().id,"pause",old)
            val manual=Entry(repo.bank.id,Type.EXPENSE,1100,first.toEpochDay(),477,expense)
            val frozen=paused.post(manual).copy(rules=paused.rules.map{
                if(it.name in setOf("Manual match","Missed trial","Paused dates"))it.copy(count=3) else it
            })
            repo.commit(base.sequence,Vault.decode(Vault.encode(frozen)))
            server.changed()
            println("ok")
        }
        "sms"->{repo.receive();server.changed();println("ok")}
        "moreSms"->{repo.receive(976);repo.receive(977);server.changed();println("ok")}
        "confirmSms"->{repo.confirmOnPhone();server.changed();println("ok")}
        "analysis"->{
            val before=repo.read()
            val d=now().toLocalDate().withDayOfMonth(1).minusMonths(1)
            val food=before.categories.first().id
            val row=Entry(repo.bank.id,Type.EXPENSE,537500,d.toEpochDay(),900,food,tags=setOf("at21"),merchant="Test Cafe")
            val next=before.post(row.duplicate().copy(day=d.minusMonths(1).toEpochDay(),amount=2500000),true)
                .post(row,true).post(row.duplicate().copy(amount=1612500,category=before.categories[1].id),true)
            repo.commit(before.sequence,next);server.changed();println("ok")
        }
        "count"->println(repo.read().posted.size)
        null->break
        else->{server.revoke();println("locked")}
    }
    server.stop()
}
