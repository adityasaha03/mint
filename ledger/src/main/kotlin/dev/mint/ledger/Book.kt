@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
package dev.mint.ledger

import kotlinx.serialization.Serializable
import kotlinx.serialization.EncodeDefault
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import java.lang.Math.addExact
import java.lang.Math.subtractExact

fun id() = UUID.randomUUID().toString()
fun now(): LocalDateTime = LocalDateTime.now(ZoneId.of("Asia/Dhaka"))

enum class Kind { CASH, WALLET, BANK, SAVINGS, CARD, DEBT;
    val liability get() = this==CARD || this==DEBT
}
enum class Type { EXPENSE, INCOME, TRANSFER, REFUND, ADJUSTMENT }
enum class Status { POSTED, PLANNED, TRASH }

@Serializable data class Account(
    val name:String, val kind:Kind, val opening:Long=0, @EncodeDefault(EncodeDefault.Mode.ALWAYS) val day:Long=now().toLocalDate().toEpochDay(),
    val group:String="", val archived:Boolean=false, val id:String=id()
)
@Serializable data class Category(
    val name:String, val type:Type, val parent:String?=null,
    val archived:Boolean=false, val id:String=id()
)
@Serializable data class Attachment(val id:String, val name:String, val size:Long, val mediaType:String,val secret:String)
@Serializable data class Entry(
    val account:String, val type:Type, val amount:Long, val day:Long, val minute:Int,
    val category:String?=null, val destination:String?=null, val fee:Long=0,
    val deducted:Boolean=false, val purchase:String?=null, val decrease:Boolean=false,
    val split:Map<String,Long> = emptyMap(), val note:String="", val tags:Set<String> = emptySet(),
    val star:Boolean=false, val status:Status=Status.POSTED, val id:String=id(),
    val version:Int=0, val operation:String=id(), @EncodeDefault(EncodeDefault.Mode.ALWAYS) val recorded:Long=System.currentTimeMillis(),
    val attachments:List<Attachment> = emptyList(), val merchant:String="", val reference:String="",val exchange:Exchange?=null
) {
    val date:LocalDate get()=LocalDate.ofEpochDay(day)
    val expense:Long get()=when(type){
        Type.EXPENSE -> amount
        Type.REFUND -> -amount
        Type.TRANSFER -> fee
        else -> 0
    }
    val income:Long get()=if(type==Type.INCOME)amount else 0
    val received:Long get()=if(deducted)subtractExact(amount,fee) else amount
    fun legs():Map<String,Long> = when(type){
        Type.TRANSFER -> mapOf(account to -addExact(received,fee), requireNotNull(destination) to received)
        Type.ADJUSTMENT -> mapOf(account to if(decrease)-amount else amount)
        Type.EXPENSE -> mapOf(account to -amount)
        else -> mapOf(account to amount)
    }
    fun next()=copy(version=Math.incrementExact(version),operation=id(),recorded=System.currentTimeMillis())
    fun duplicate()=copy(id=id(),version=0,operation=id(),recorded=System.currentTimeMillis(),
        attachments=emptyList(),reference="",status=Status.POSTED)
}

@Serializable data class Form(
    val base:Entry, val expression:String="", val feeText:String="", val tagText:String="",
    val second:String?=null, val secondAmount:String="", val overrideFunds:Boolean=false,val signalId:String?=null,val distinctPayment:Boolean=false
)
data class Totals(val income:Long,val spending:Long) {
    val surplus:Long get()=subtractExact(income,spending)
}
fun Iterable<Entry>.totals()=filter{it.status==Status.POSTED}.fold(Totals(0,0)){ t,e->
    Totals(addExact(t.income,e.income),addExact(t.spending,e.expense))
}

@Serializable data class Book(
    val accounts:List<Account> = emptyList(), val categories:List<Category> = emptyList(),
    val history:List<Entry> = emptyList(), val draft:Form?=null, val theme:String="System",
    val lastAccount:String?=null, val sequence:Long=0,
    val memos:Map<Long,String> = emptyMap(),val filters:Map<String,Search> = emptyMap(),
    val enclosures:Map<String,String> = emptyMap(), val desktopReceipts:Map<String,String> = emptyMap(),
    val display:DisplayOptions=DisplayOptions(),
    val imported:Map<String,String> = emptyMap(),
    val loans:List<Loan> = emptyList(),val bills:List<Bill> = emptyList(),
    val goals:List<Goal> = emptyList(),
    val budgets:List<Budget> = emptyList(),
    val agreements:List<BankPlan> = emptyList(),val bankEvents:List<BankEvent> = emptyList(),
    val cards:List<CardTerms> = emptyList(), val statements:List<CardStatement> = emptyList(),
    val installments:List<Installment> = emptyList(),
    val rules:List<Rule> = emptyList(), val dues:List<Due> = emptyList(),val inbox:Inbox=Inbox(),val fx:Currencies=Currencies()
) {
    val current:List<Entry> get()=history.associateBy{it.id}.values.toList()
    val posted:List<Entry> get()=current.filter{it.status==Status.POSTED}
    fun account(key:String)=accounts.firstOrNull{it.id==key} ?: error("Choose a valid account")
    fun category(key:String?)=categories.firstOrNull{it.id==key} ?: error("Choose a valid category")
    fun label(key:String?):String{
        val c=category(key)
        return c.parent?.let{category(it).name+" › "}.orEmpty()+c.name
    }
    fun title(e:Entry):String=when(e.type){
        Type.TRANSFER -> account(e.account).name+" → "+account(e.destination!!).name
        Type.ADJUSTMENT -> "Adjustment"
        Type.REFUND -> "Refund · "+label(e.category)
        else -> label(e.category)
    }
    fun balances(through:Long=Long.MAX_VALUE):Map<String,Long>{
        val b=accounts.associate{it.id to if(it.day<=through)it.opening else 0L}.toMutableMap()
        posted.filter{it.day<=through}.sortedWith(compareBy({it.day},{it.minute},{it.id})).forEach{ e->
            e.legs().forEach{(k,v)-> b[k]=addExact(b.getValue(k),v)}
        }
        return b
    }
    fun worth()=balances().values.fold(0L,::addExact)
    fun save(a:Account):Book{
        require(loans.none{it.id==a.id}){"Use Loans to manage this balance"}
        require(a.name.isNotBlank() && accounts.none{it.id!=a.id && it.name.equals(a.name,true)}){"Use a unique account name"}
        val old=accounts.indexOfFirst{it.id==a.id}
        return copy(accounts=accounts.toMutableList().apply{if(old<0)add(a) else set(old,a)}).verified()
    }
    fun save(c:Category):Book{
        val old=categories.indexOfFirst{it.id==c.id}
        return copy(categories=categories.toMutableList().apply{if(old<0)add(c) else set(old,c)}).verified()
    }
    fun merge(from:String,to:String):Book{
        require(from!=to && category(from).type==category(to).type && !category(to).archived)
        require(rules.none{!it.cancelled && (it.template.category==from || from in it.template.split)}){"Cancel affected schedules before merging"}
        require(categories.none{it.parent==from}){"Move child categories first"}
        require(draft==null){"Finish or discard the open draft first"}
        val changes=current.filter{it.category==from || from in it.split}.map{e->
            val split=e.split.toMutableMap()
            split.remove(from)?.let{split[to]=addExact(split[to]?:0,it)}
            e.next().copy(category=if(e.category==from)to else e.category, split=if(split.size==1)emptyMap() else split)
        }
        require(!(budgets.any{it.category==from} && budgets.any{it.category==to})){"Resolve both category limits before merging"}
        return copy(bills=bills.map{if(it.category==from)it.copy(category=to) else it},budgets=budgets.map{if(it.category==from)it.copy(category=to) else it},
            agreements=agreements.map{if(it.category==from)it.copy(category=to) else it},
            history=history+changes,filters=filters.mapValues{(_,s)->if(s.category==from)s.copy(category=to) else s},categories=categories.map{if(it.id==from)it.copy(archived=true) else it}).verified()
    }
    fun post(input:Entry, allowNegative:Boolean=false):Book{
        val e=input.copy(note=input.note.trim(), tags=input.tags.map{it.trim()}.filter{it.isNotBlank()}.toSet())
        history.find{it.operation==e.operation}?.let{
            require(it==e){"Request changed. Reload the entry."}
            return this
        }
        val previous=history.lastOrNull{it.id==e.id}
        require(e.version==(previous?.version ?: -1)+1){"This entry changed. Reload before saving."}
        if(e.status!=Status.TRASH){
            for(k in listOfNotNull(e.account,e.destination)){
                require(!account(k).archived || loans.any{it.id==k} || (previous!=null && k in previous.legs())){"Restore the account first"}
            }
            for(k in listOfNotNull(e.category)+e.split.keys){
                require(!category(k).archived || previous?.category==k || previous?.split?.containsKey(k)==true){"Restore the category first"}
            }
        }
        val updated=copy(history=history+e,lastAccount=e.account).verified()
        if(!allowNegative && goals.isNotEmpty()){
            val previousBalances=balances()
            val newBalances=updated.balances()
            for(k in goals.map{it.account}.distinct()){
                val remaining=newBalances.getValue(k)
                require(remaining>=reserved(k) || remaining>=previousBalances.getValue(k)){"Reserved savings would be spent. Release funds or confirm override in Details."}
            }
        }
        if(e.status==Status.POSTED && !allowNegative){
            val after=updated.balances(e.day)
            val before=balances(e.day)
            after.forEach{(k,value)->
                require(fx.unit(k)!="BDT" || account(k).kind.liability || value>=0 || value>=before.getValue(k)){"Insufficient funds. Confirm the override in Details."}
            }
        }
        return updated
    }
    fun reconcile(key:String,day:Long,reported:Long,reason:String,confirmed:Boolean):Book{
        require(confirmed && reason.isNotBlank()){"Review the difference and add a reason"}
        val delta=subtractExact(reported,balances(day).getValue(key))
        require(delta!=0L){"Balance already matches"}
        return post(Entry(key,Type.ADJUSTMENT,if(delta<0)Math.negateExact(delta) else delta,day,1439,
            note=reason,decrease=delta<0),true)
    }
    fun verified():Book {
        require(sequence>=0 && theme in listOf("Light","Dark","System"))
        require(accounts.all{it.id.isNotBlank() && it.name.isNotBlank() && it.opening!=Long.MIN_VALUE})
        require(accounts.distinctBy{it.id}.size==accounts.size && accounts.distinctBy{it.name.lowercase()}.size==accounts.size)
        accounts.forEach{LocalDate.ofEpochDay(it.day)}
        require(categories.distinctBy{it.id}.size==categories.size)
        require(categories.distinctBy{Triple(it.parent,it.type,it.name.lowercase())}.size==categories.size){"Category already exists"}
        categories.forEach{c->
            require(c.name.isNotBlank() && c.id.isNotBlank() && c.type in listOf(Type.EXPENSE,Type.INCOME))
            c.parent?.let{val p=category(it);require(p.type==c.type && p.parent==null && p.id!=c.id){"Invalid parent or category cycle"}}
        }
        val versions=mutableMapOf<String,Int>()
        val operations=mutableSetOf<String>()
        history.forEach{e->
            require(e.id.isNotBlank() && e.operation.isNotBlank() && operations.add(e.operation))
            require(e.version==(versions[e.id]?:-1)+1)
            versions[e.id]=e.version
            require(e.amount>0 && e.minute in 0..1439 && e.fee>=0){"Enter a positive amount and valid time"}
            LocalDate.ofEpochDay(e.day)
            require(e.type==Type.TRANSFER || (e.destination==null && e.fee==0L && !e.deducted))
            require((e.type==Type.REFUND)==(e.purchase!=null))
            require(!e.decrease || e.type==Type.ADJUSTMENT)
            require(e.split.isEmpty() || (e.type==Type.EXPENSE && e.category in e.split &&
                e.split.values.all{it>0} && e.split.values.fold(0L,::addExact)==e.amount)){"Split must match the full amount"}
            e.split.keys.forEach{require(category(it).type==Type.EXPENSE)}
            when(e.type){
                Type.TRANSFER -> require(e.category==null && e.account!=e.destination && e.received>0){"Choose two different accounts and check the fee"}
                Type.ADJUSTMENT -> require(e.category==null && e.note.isNotBlank()){"Add a reason"}
                Type.REFUND -> require(category(e.category).type==Type.EXPENSE)
                else -> require(category(e.category).type==e.type){"Choose a matching category"}
            }
            e.legs().keys.forEach{account(it)}
        }
        val latest=current.associateBy{it.id}
        verifyInstallments(latest)
        verifyCurrency()
        verifyCards()
        verifyBank(latest)
        verifyGoals(latest)
        verifyLoans(latest)
        verifyBills(latest)
        require(budgets.distinctBy{it.category}.size==budgets.size && budgets.distinctBy{it.id}.size==budgets.size)
        budgets.forEach{it.category?.let{key->require(category(key).type==Type.EXPENSE)}}
        val refunded=mutableMapOf<String,Long>()
        latest.values.filter{it.status!=Status.TRASH}.forEach{e->
            e.legs().keys.forEach{require(account(it).day<=e.day){"Date precedes opening. Review the opening balance and date in Accounts."}}
            if(e.type==Type.REFUND){
                val p=latest[e.purchase] ?: error("Missing purchase")
                require(p.type==Type.EXPENSE && p.status==Status.POSTED && p.day<=e.day && p.category==e.category && p.account==e.account){"Review linked refunds first"}
                val sum=addExact(refunded[p.id]?:0,e.amount)
                require(sum<=p.amount){"Refund exceeds purchase"}
                refunded[p.id]=sum
            }
        }
        require(files().sumOf{it.size}<=Receipts.maxTotal){"Attachments exceed 12 MiB"}
        require(rules.distinctBy{it.id}.size==rules.size && dues.distinctBy{it.key}.size==dues.size)
        val rulesById=rules.associateBy{it.id}
        rules.forEach{rule->
            rule.template.legs().keys.forEach{account(it)}
            rule.template.category?.let{category(it)}
            require(rule.index>=0)
        }
        dues.forEach{d->require(d.rule in rulesById && (d.entry==null || d.entry in latest))}
        memos.keys.forEach{LocalDate.ofEpochDay(it)}
        filters.values.forEach{q->q.account?.let{account(it)};q.category?.let{category(it)}}
        worth()
        return this
    }
    companion object {
        fun initial():Book=Book(categories=listOf("Food","Transport","Shopping","Bills","Health","Entertainment","Education","Other")
            .map{Category(it,Type.EXPENSE)}+listOf("Salary","Tuition","Interest","Other").map{Category(it,Type.INCOME)})
    }
}
