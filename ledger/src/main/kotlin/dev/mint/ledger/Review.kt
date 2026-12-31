package dev.mint.ledger

import java.time.LocalDate
import kotlin.math.abs

private fun Signal.sameScope(s:Signal)=service==s.service && account==s.account && suffix==s.suffix
private fun Signal.sameId(s:Signal)=sameScope(s) && external.isNotEmpty() && external==s.external
private fun Signal.near(s:Signal)=amount!=null && amount==s.amount && abs(day-s.day)<=3
private fun Signal.debit()=type==Type.EXPENSE || type==Type.TRANSFER
fun Book.counterparts(s:Signal)=inbox.items.filter{
    it.state==Review.PENDING && it.account!=null && s.account!=null && it.account!=s.account &&
        it.currency=="BDT" && s.currency=="BDT" && it.near(s) &&
        ((it.debit() && s.type==Type.INCOME) || (it.type==Type.INCOME && s.debit()))
}
fun Book.candidates(s:Signal):List<Entry> = posted.mapNotNull{e->
    val leg=e.legs()[s.account]?:return@mapNotNull null
    if((s.debit() && leg>0) || (s.type in listOf(Type.INCOME,Type.REFUND) && leg<0))return@mapNotNull null
    val exact=s.external.isNotBlank() && e.reference.equals(s.external,true)
    if(!exact && (abs(e.day-s.day)>3 || s.amount !in listOf(e.amount,e.received,abs(leg))))return@mapNotNull null
    val score=(if(exact)100 else 0)+(if(e.day==s.day)4 else 0)+(if(abs(e.minute-s.minute)<=10)2 else 0)+
        (if(s.merchant.isNotBlank() && s.merchant.equals(e.merchant,true))8 else 0)
    e to score
}.sortedByDescending{it.second}.map{it.first}

fun Book.discrepancy(s:Signal):Long?{
    val key=s.account?:return null
    if(s.balance==null || s.currency!="BDT")return null
    val a=accounts.find{it.id==key && it.day<=s.day}?:return null
    return runCatching{
        val value=posted.filter{it.day<s.day || it.day==s.day && it.minute<=s.minute}
            .fold(a.opening){n,e->Math.addExact(n,e.legs()[key]?:0)}
        Math.subtractExact(s.balance,value)
    }.getOrNull()
}

fun Book.hasAlert(rule:Rule,day:Long)=inbox.items.any{s->
    s.day==day && s.account==rule.template.account && s.amount==rule.price(day) &&
        (s.type==rule.template.type || s.type==null || rule.template.type==Type.TRANSFER && s.debit()) &&
        (s.state==Review.PENDING || s.link?.let{k->posted.any{it.id==k}}==true)
}
private fun Book.scheduleRisk(s:Signal)=rules.any{r->r.template.account==s.account &&
    (r.next()?.toEpochDay()?.let{abs(it-s.day)<=3 && r.price(it)==s.amount}==true ||
        dues.any{it.rule==r.id && abs(it.day-s.day)<=3 && r.price(it.day)==s.amount})}

fun Book.intake(s:Signal,live:Boolean=false):Book{
    val source=inbox.services.singleOrNull{it.id==s.service && it.mode!=Intake.OFF}?:return this
    val old=inbox.items.find{it.fingerprint==s.fingerprint || (it.fingerprint==s.fingerprint.substringBefore("#") && "#" in s.fingerprint) ||
        (it.sameId(s) && it.type==s.type && it.amount==s.amount && it.currency==s.currency && it.fee==s.fee)}
    if(old!=null){
        if(old.channels.containsAll(s.channels))return this
        return copy(inbox=inbox.copy(items=inbox.items.map{if(it.id==old.id)it.copy(channels=it.channels+s.channels) else it}))
    }
    val next=copy(inbox=inbox.copy(items=inbox.items+s))
    if(!live || source.mode!=Intake.AUTOMATIC || s.basis!="Trusted rule" || s.uncertain ||
        s.channels!=setOf(Channel.SMS) || s.type !in listOf(Type.EXPENSE,Type.INCOME) || s.fee!=0L ||
        s.day>now().toLocalDate().toEpochDay() || s.category==null || s.account==null || s.amount==null ||
        candidates(s).isNotEmpty() || scheduleRisk(s) || inbox.items.any{it.sameId(s) || it.near(s)})return next
    val entry=Entry(s.account,s.type!!,s.amount,s.day,s.minute,s.category,merchant=s.merchant,note=s.merchant,
        reference=s.external,tags=s.tags)
    return runCatching{
        val confirmed=next.acceptSignal(s.id,entry,automatic=true)
        if(s.balance!=null && confirmed.discrepancy(s)!=0L)next else confirmed
    }.getOrDefault(next)
}
private fun Book.pendingSignal(id:String)=requireNotNull(inbox.items.find{it.id==id && it.state==Review.PENDING}){
    "Already reviewed. Refresh the inbox."
}
private fun Book.replace(s:Signal)=copy(inbox=inbox.copy(items=inbox.items.map{if(it.id==s.id)s else it}))
fun Book.ignoreSignal(id:String)=replace(pendingSignal(id).copy(state=Review.IGNORED))
fun Book.linkSignal(id:String,entry:String):Book{
    val s=pendingSignal(id)
    val e=posted.single{it.id==entry}
    val leg=s.account?.let{e.legs()[it]}
    require(s.account==null || (leg!=null && when{
        s.debit()->leg<0
        s.type in listOf(Type.INCOME,Type.REFUND)->leg>0
        else->true
    })){"Select a matching account and direction"}
    return replace(s.copy(state=Review.LINKED,link=entry)).resolveSignalDue(e)
}
private fun Book.resolveSignalDue(e:Entry):Book{
    val due=dues.singleOrNull{d->d.waiting && d.day==e.day && matches(rules.single{it.id==d.rule},d.day).any{it.id==e.id}}
    return if(due==null)this else decideDue(due.key,"link",e.id)
}
fun Book.acceptSignal(id:String,e:Entry,other:String?=null,charge:Long=0,automatic:Boolean=false,
                      separate:Boolean=false,allowNegative:Boolean=false):Book{
    val s=pendingSignal(id)
    require(s.currency=="BDT"){"Foreign amounts require manual conversion and linking"}
    require(e.status==Status.POSTED && e.version==0 && e.type!=Type.ADJUSTMENT && e.day<=now().toLocalDate().toEpochDay())
    require(charge>=0 && (charge==0L || e.type in listOf(Type.EXPENSE,Type.INCOME)))
    require(inbox.items.none{it.id!=s.id && it.sameId(s) && it.link!=null && it.state!=Review.UNDONE}){"This service ID is already linked"}
    val possible=candidates(s)
    require(possible.none{s.external.isNotEmpty() && it.reference.equals(s.external,true)}){"Link the existing transaction ID"}
    require(separate || possible.isEmpty()){"Review matches or confirm a separate payment"}
    var result=post(e,allowNegative)
    val fee=if(charge>0)Entry(e.account,Type.EXPENSE,charge,e.day,e.minute,
        categories.first{!it.archived && it.type==Type.EXPENSE && it.name=="Other"}.id,note="Service fee") else null
    if(fee!=null)result=result.post(fee,allowNegative)
    val item=s.copy(link=e.id,state=if(automatic)Review.AUTO else Review.POSTED,feeEntry=fee?.id)
    result=result.replace(item)
    if(other!=null){
        val p=pendingSignal(other)
        require(p in counterparts(s) && e.type==Type.TRANSFER && e.received==s.amount && !e.deducted)
        val debit=if(s.debit())s else p
        val credit=if(s.debit())p else s
        require(e.account==debit.account && e.destination==credit.account && e.fee==debit.fee && credit.fee==0L)
        require(candidates(p).isEmpty()){"Link the existing transfer first"}
        result=result.replace(p.copy(link=e.id,state=Review.LINKED))
    }
    if(!automatic && s.merchant.isNotBlank() && e.category!=null && s.type==e.type && e.account==s.account)
        result=result.copy(inbox=result.inbox.copy(learned=result.inbox.learned+(s.memoryKey() to Learned(e.category,e.tags))))
    return result.resolveSignalDue(e)
}
fun Book.pairSignals(id:String,other:String):Book{
    val s=pendingSignal(id)
    val p=pendingSignal(other)
    val from=if(s.debit())s else p
    val to=if(s.debit())p else s
    return acceptSignal(id,Entry(requireNotNull(from.account),Type.TRANSFER,requireNotNull(from.amount),
        from.day,from.minute,destination=to.account,fee=from.fee,reference=from.external,note=from.merchant),other)
}
fun Book.undoSignal(id:String):Book{
    val s=inbox.items.single{it.id==id && it.state==Review.AUTO}
    val e=posted.single{it.id==s.link}
    require(e.version==0 && inbox.items.count{it.link==e.id}==1 && dues.none{it.entry==e.id}){"Linked or edited. Review the transaction first."}
    return post(e.next().copy(status=Status.TRASH),true).replace(s.copy(state=Review.UNDONE))
}
