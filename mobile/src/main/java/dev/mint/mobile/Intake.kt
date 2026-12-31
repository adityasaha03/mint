package dev.mint.mobile

import android.Manifest
import android.app.Notification
import android.content.*
import android.content.pm.PackageManager
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.work.*
import dev.mint.ledger.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*

fun Context.access()=getSharedPreferences("intake",Context.MODE_PRIVATE)
fun Context.permitted(name:String)=checkSelfPermission(name)==PackageManager.PERMISSION_GRANTED
fun Context.reading()=access().getBoolean("read",false) && permitted(Manifest.permission.READ_SMS)
fun Context.receiving()=access().getBoolean("receive",false) && permitted(Manifest.permission.RECEIVE_SMS)
private fun Context.active()=ready() && getDatabasePath("mint.db").exists()
// Fetch headers before requesting any message body. Use the provider row ID for
// incremental scans so a delayed insert with an older timestamp remains eligible.
fun Context.scan(book:Book,from:Long?=null,until:Long=System.currentTimeMillis(),after:Long=0):Scan{
    val empty=Scan(book,false,after)
    if(!reading())return empty
    val scope=book.scope(from,until,after)?:return empty
    val uri=Telephony.Sms.Inbox.CONTENT_URI
    val headers=mutableListOf<Header>()
    requireNotNull(contentResolver.query(uri,arrayOf("_id","address","date"),"_id > ? AND date >= ? AND date <= ?",
        arrayOf(scope.after.toString(),scope.from.toString(),scope.until.toString()),"_id ASC")).use{rows->
        while(headers.size<=150 && rows.moveToNext()){
            headers.add(Header(rows.getLong(0),rows.getString(1).orEmpty(),rows.getLong(2)))
        }
    }
    val result=book.readPage(scope,headers){id->
        check(reading())
        requireNotNull(contentResolver.query(uri,arrayOf("body"),"_id = ?",arrayOf(id.toString()),null)).use{
            if(it.moveToFirst())it.getString(0).orEmpty() else ""
        }
    }
    return if(reading())result else empty
}
fun Context.recoverInbox(b:Book):Book{
    if(!reading())return b
    return runCatching{
        val batch=scan(b)
        if(batch.more)queueScan()
        batch.book
    }.getOrDefault(b)
}
fun Context.queueScan(){
    val work=OneTimeWorkRequestBuilder<RecoveryWorker>().setInitialDelay(5,TimeUnit.SECONDS).build()
    WorkManager.getInstance(this).enqueueUniqueWork("mint-inbox",ExistingWorkPolicy.APPEND_OR_REPLACE,work)
}
private fun Context.processAlert(sender:String,at:Long,channel:Channel,readText:()->String){
    fun enabled()=if(channel==Channel.SMS)receiving() else access().getBoolean("notifications",false)
    if(!enabled() || !active())return
    repeat(3){
        val storage=Storage(this,true){enabled()}
        val book=storage.read()
        if(book.inbox.services.none{it.accepts(sender,channel) && it.since<=at})return
        val s=book.interpret(sender,readText(),at,channel)?:return
        if(book.inbox.services.none{it.id==s.service && it.since<=at})return
        val after=book.intake(s,live=true)
        if(after===book)return
        try{
            storage.commit(book.sequence,after)
            pcUpdated()
            RecoveryWorker.events.tryEmit(Unit)
            return
        }catch(_:IllegalStateException){if(!enabled())return}
    }
}
class IncomingSms:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        if(intent.action!=Telephony.Sms.Intents.SMS_RECEIVED_ACTION || !context.receiving())return
        val pending=goAsync()
        CoroutineScope(Dispatchers.IO).launch{
            try{
                val parts=Telephony.Sms.Intents.getMessagesFromIntent(intent)
                val sender=parts.firstOrNull()?.originatingAddress?:return@launch
                if(parts.any{it.originatingAddress!=sender})return@launch
                context.applicationContext.processAlert(sender,System.currentTimeMillis(),Channel.SMS){
                    parts.joinToString(""){it.messageBody.orEmpty()}
                }
            }catch(_:Exception){/* The optional inbox scan handles missed deliveries. */}
            finally{pending.finish()}
        }
    }
}
class PaymentListener:NotificationListenerService(){
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    override fun onNotificationPosted(sbn:StatusBarNotification){
        if(!access().getBoolean("notifications",false) || sbn.packageName==packageName)return
        if(sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY!=0)return
        scope.launch{
            runCatching{
                processAlert(sbn.packageName,sbn.postTime,Channel.NOTIFICATION){
                    val extras=sbn.notification.extras
                    (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?:extras.getCharSequence(Notification.EXTRA_TEXT)).toString()
                }
            }
        }
    }
    override fun onDestroy(){scope.cancel();super.onDestroy()}
}
