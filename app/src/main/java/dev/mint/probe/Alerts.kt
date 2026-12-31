package dev.mint.probe

import android.content.*
import android.provider.Telephony
import java.util.concurrent.Executors

val tasks=Executors.newSingleThreadExecutor()
fun Context.options()=getSharedPreferences("settings",0)
fun Context.sender()=options().getString("sender","") ?: ""
fun Context.catchUp():String {
    val target=sender()
    require(target.isNotEmpty())
    val found=mutableListOf<Proposal>()
    contentResolver.query(Telephony.Sms.Inbox.CONTENT_URI,arrayOf("body"),"address = ?",
        arrayOf(target),"date DESC")!!.use {
        while(it.moveToNext()){
            val result=AlertRule.parse("MINTLAB",it.getString(0).orEmpty(),true)
            if(result.decision==Decision.SUGGEST) found.add(result)
        }
    }
    check(target==sender())
    val outcomes=found.reversed().groupingBy{Store.suggest(this,it)}.eachCount()
    return "Selected lab messages · $outcomes"
}
class Alerts:BroadcastReceiver(){
    override fun onReceive(c:Context,i:Intent){
        if(i.action!=Telephony.Sms.Intents.SMS_RECEIVED_ACTION || !c.ready())return
        val sender=c.sender()
        if(sender.isBlank())return
        val parts=Telephony.Sms.Intents.getMessagesFromIntent(i)
        if(parts.isEmpty() || parts.any{it.originatingAddress!=sender})return
        val p=AlertRule.parse("MINTLAB",parts.joinToString(""){it.messageBody.orEmpty()},true)
        if(p.decision!=Decision.SUGGEST)return
        val pending=goAsync()
        tasks.execute{
            try { if(c.ready() && c.sender()==sender) Store.suggest(c,p) }
            catch(_:Exception){ /* Explicit rescan after unlock. */ }
            finally {pending.finish()}
        }
    }
}
fun Context.processDue():String {
    val due=options().getLong("due",0)
    if(due==0L || due>System.currentTimeMillis())return "No due event"
    return Store.use(this){
        if(it.add(Entry("due-$due",500))==-1L)"Already posted" else "Posted once"
    }
}
class Due:BroadcastReceiver(){
    override fun onReceive(c:Context,i:Intent){
        val pending=goAsync()
        tasks.execute{
            try {if(c.ready()) c.processDue()}
            catch(_:Exception){ /* Durable due time remains for retry. */ }
            finally {pending.finish()}
        }
    }
}
