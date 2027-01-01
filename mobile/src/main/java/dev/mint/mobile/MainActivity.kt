package dev.mint.mobile

import android.app.Application
import android.app.KeyguardManager
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.mint.ledger.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream

class MintModel(private val app:Application):AndroidViewModel(app){
    private var pcRestore:ByteArray?=null
    fun receiveBackup(bytes:ByteArray){pcRestore=bytes;file=Uri.EMPTY to false}
    fun cancelFile(){pcRestore=null;file=null}
    var backupFolder by mutableStateOf<Uri?>(null)
    var launcher by mutableStateOf("")
    var certificateUri by mutableStateOf<Uri?>(null)
    var importUri by mutableStateOf<Uri?>(null)
    var pendingReport:ByteArray?=null
    fun finishReport(uri:Uri?){
        val data=pendingReport?:return
        pendingReport=null
        if(uri==null){data.fill(0);return}
        viewModelScope.launch{
            val ok=withContext(Dispatchers.IO+NonCancellable){
                try{
                    val r=app.contentResolver
                    requireNotNull(r.openOutputStream(uri,"wt")).use{it.write(data)}
                    requireNotNull(r.openInputStream(uri)).use{source->
                        val buf=ByteArray(16384)
                        var pos=0
                        while(true){
                            val n=source.read(buf)
                            if(n<0)break
                            for(i in 0 until n)check(data[pos++]==buf[i])
                        }
                        check(pos==data.size)
                    }
                    true
                }catch(_:Exception){
                    runCatching{android.provider.DocumentsContract.deleteDocument(app.contentResolver,uri)}
                    false
                }finally{data.fill(0)}
            }
            if(!ok)error="Report write failed. Check the destination for an incomplete file."
        }
    }
    private val receipts=Receipts(java.io.File(app.filesDir,"receipts"))
    var incoming by mutableStateOf<Uri?>(null)
    var outgoing by mutableStateOf<Uri?>(null)
    var requestedId:String?=null
    private val storage:Repository=Storage(app)
    private val writes=Mutex()
    var book by mutableStateOf<Book?>(null)
        private set
    var openSms by mutableStateOf(false)
    var sharedText by mutableStateOf("")
    var openAlerts by mutableStateOf(false)
    var error by mutableStateOf("")
    var busy by mutableStateOf(false)
    var file by mutableStateOf<Pair<Uri,Boolean>?>(null)
    var stagedRevision:Long = -1
    var staged by mutableStateOf<Book?>(null)
    init {viewModelScope.launch{RecoveryWorker.events.collect{external()}}}
    private var pending:Job?=null
    private var epoch=0
    private var latest:Form?=null
    fun endSession(){endPc(app);lock()}
    fun external(){
        val ticket=epoch
        viewModelScope.launch{
            writes.withLock{
                if(ticket!=epoch || book==null)return@withLock
                try{
                    val latestBook=withContext(Dispatchers.IO){storage.read()}
                    if(ticket==epoch && latestBook.sequence>(book?.sequence?:Long.MAX_VALUE))book=latestBook
                }catch(_:Exception){if(ticket==epoch)error="Refresh required. Lock and reopen Mint."}
            }
        }
    }
    fun lock(){
        val before=book
        val draft=latest
        val preserve=!busy && draft!=null && before!=null
        pending?.cancel()
        epoch++
        latest=null
        staged=null
        if(pcRestore!=null)cancelFile()
        error=""
        book=null
        busy=false
        if(preserve){
            viewModelScope.launch{
                writes.withLock{
                    runCatching{
                        withContext(Dispatchers.IO){
                            val stored=storage.read()
                            if(stored.sequence==before.sequence && stored.draft!=draft)
                                storage.saveDraft(before.sequence,draft)
                        }
                    }.onFailure { if(book==null)error="Could not save the last draft. Unlock to check." }
                }
            }
        }
    }
    fun unlock(){
        if(busy)return
        val ticket=epoch
        busy=true
        viewModelScope.launch{
            try{
                val loaded=writes.withLock{withContext(Dispatchers.IO){
                    val before=storage.read()
                    val caught=app.recoverInbox(before).catchUp()
                    if(caught===before)Alerts.sync(app,before)
                    if(caught===before)before else storage.commit(before.sequence,caught).also{pcUpdated()}
                }}
                if(ticket==epoch && app.ready()){book=loaded;latest=null}
            }catch(_:Exception){if(ticket==epoch)error="Could not open the encrypted ledger. Check your screen lock and storage. No data was reset."}
            finally{if(ticket==epoch)busy=false}
        }
    }
    fun change(next:(Book)->Book,done:()->Unit={}){
        if(busy || book==null)return
        val ticket=epoch
        pending?.cancel()
        busy=true
        error=""
        viewModelScope.launch{
            try{
                writes.withLock{
                    if(ticket!=epoch)return@withLock
                    val prior=book ?: return@withLock
                    val saved=withContext(Dispatchers.IO){
                        val result=next(prior)
                        storage.commit(prior.sequence,result)
                    }
                    pcUpdated()
                    if(ticket==epoch){book=saved;latest=null;done()}
                }
            }catch(e:Exception){if(ticket==epoch)error=problem(e)}
            finally{if(ticket==epoch)busy=false}
        }
    }
    private fun problem(e:Exception)=when(e){
        is ArithmeticException -> "Amount is too large"
        is IllegalArgumentException, is IllegalStateException -> e.message?.takeIf{it.length<100} ?: "Check the fields"
        else -> "Could not save. Check available space and unlock the device."
    }
    fun storeDraft(form:Form,wait:Long=500){
        if(book==null || busy)return
        latest=form
        val ticket=epoch
        pending?.cancel()
        pending=viewModelScope.launch{
            delay(wait)
            writes.withLock{
                val base=book ?: return@withLock
                if(ticket!=epoch || busy || base.draft==form)return@withLock
                try{
                    withContext(NonCancellable+Dispatchers.IO){storage.saveDraft(base.sequence,form)}
                    if(ticket==epoch){book=base.copy(draft=form)}
                }catch(_:Exception){if(ticket==epoch)error="Draft could not be saved. Check storage."}
            }
        }
    }
    fun handleReceipt(){
        val uri=incoming ?: outgoing ?: return
        val data=book ?: return
        if(busy)return
        val adding=incoming!=null
        val exportId=requestedId
        incoming=null
        outgoing=null
        requestedId=null
        busy=true
        val ticket=epoch
        viewModelScope.launch{
            try{
                val saved=writes.withLock{
                    withContext(Dispatchers.IO){
                        val resolver=app.contentResolver
                        if(adding){
                            val draft=requireNotNull(data.draft)
                            val field=android.provider.OpenableColumns.DISPLAY_NAME
                            val name=resolver.query(uri,arrayOf(field),null,null,null)?.use{
                                if(it.moveToFirst())it.getString(0) else null
                            } ?: "Receipt"
                            val bytes=requireNotNull(resolver.openInputStream(uri)).use{it.readLimited(Receipts.maxFile)}
                            val attachment=try{receipts.add(name,resolver.getType(uri)?:"application/octet-stream",bytes)}
                                finally{bytes.fill(0)}
                            val revised=draft.copy(base=draft.base.copy(attachments=draft.base.attachments+attachment))
                            storage.commit(data.sequence,data.copy(draft=revised))
                        }else{
                            val receipt=data.files().first{it.id==exportId}
                            val bytes=receipts.read(receipt)
                            try{requireNotNull(resolver.openOutputStream(uri,"wt")).use{it.write(bytes)}}
                            finally{bytes.fill(0)}
                            data
                        }
                    }
                }
                if(ticket==epoch){book=saved;error=if(adding)"Receipt attached. Tap + to resume your draft." else "Copy saved outside Mint."}
            }catch(_:Exception){if(ticket==epoch)error="File unavailable or too large. Limit 4 MiB each and 12 MiB total. Ledger unchanged."}
            finally{if(ticket==epoch)busy=false}
        }
    }
    fun transferFile(password:CharArray){
        val (uri,export)=file ?: return
        val data=book ?: return
        if(busy)return
        busy=true
        val ticket=epoch
        viewModelScope.launch{
            try{
                val preview=withContext(Dispatchers.IO){
                    val resolver=app.contentResolver
                    if(export){
                        val packed=receipts.pack(data.portable())
                        val bytes=Vault.export(packed,password)
                        check(Vault.inspect(bytes,password)==packed)
                        requireNotNull(resolver.openOutputStream(uri,"wt")).use{it.write(bytes)}
                        requireNotNull(resolver.openInputStream(uri)).use{check(it.readLimited().contentEquals(bytes))}
                        null
                    }else{
                        val bytes=if(uri==Uri.EMPTY)requireNotNull(pcRestore) else requireNotNull(resolver.openInputStream(uri)).use{it.readLimited()}
                        receipts.stage(Vault.inspect(bytes,password).portable())
                    }
                }
                if(ticket==epoch){cancelFile();stagedRevision=data.sequence;staged=preview;error=if(export)"Encrypted backup verified" else ""}
            }catch(_:Exception){if(ticket==epoch)error="Check your password, backup file and storage. Ledger unchanged."}
            finally{password.fill(' ');if(ticket==epoch)busy=false}
        }
    }
    private fun java.io.InputStream.readLimited(max:Int=Vault.limit):ByteArray{
        val output=ByteArrayOutputStream()
        val buffer=ByteArray(32768)
        while(true){
            val count=read(buffer)
            if(count<0)break
            require(output.size()+count<=max)
            output.write(buffer,0,count)
        }
        return output.toByteArray()
    }
}

class MainActivity:ComponentActivity(){
    private val model:MintModel by viewModels()
    private val auth=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){
        if(it.resultCode==RESULT_OK)model.unlock()
    }
    private val report=registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){model.finishReport(it)}
    fun saveReport(bytes:ByteArray,extension:String){
        model.pendingReport=bytes
        try{report.launch("Mint-report."+extension)}catch(e:Exception){model.finishReport(null);throw e}
    }
    private val export=registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){
        if(it!=null)model.file=it to true
    }
    private val restore=registerForActivityResult(ActivityResultContracts.OpenDocument()){
        if(it!=null)model.file=it to false
    }
    private val folder=registerForActivityResult(ActivityResultContracts.OpenDocumentTree()){model.backupFolder=it}
    fun selectFolder(){folder.launch(null)}
    private val identityFile=registerForActivityResult(ActivityResultContracts.OpenDocument()){model.certificateUri=it}
    fun chooseIdentity(){identityFile.launch(arrayOf("*/*"))}
    private val historyFile=registerForActivityResult(ActivityResultContracts.OpenDocument()){model.importUri=it}
    fun importHistory(){historyFile.launch(arrayOf("*/*"))}
    private val attach=registerForActivityResult(ActivityResultContracts.OpenDocument()){model.incoming=it}
    private val download=registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){model.outgoing=it}
    fun attachFile(){attach.launch(arrayOf("*/*"))}
    fun downloadFile(file:Attachment){
        model.requestedId=file.id
        download.launch(file.name.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._ -]"),"_"))
    }
    @Suppress("DEPRECATION")
    private fun authenticate(){
        val request=getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent("Unlock Mint","Confirm your screen lock")
        if(request==null)model.error="Set up a device screen lock first" else auth.launch(request)
    }
    private fun launchAction(action:String?){
        val target=action?.removePrefix("dev.mint.")?:return
        if(target in setOf("expense","income","transfer","overview","accounts","recent"))model.launcher=target
    }
    override fun onNewIntent(intent:android.content.Intent){super.onNewIntent(intent);launchAction(intent.action)}
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        if(savedInstanceState==null)launchAction(intent.action)
        RecoveryWorker.register(applicationContext)
        if(savedInstanceState==null && intent.action==android.content.Intent.ACTION_SEND && intent.type=="text/plain"){
            model.sharedText=intent.getCharSequenceExtra(android.content.Intent.EXTRA_TEXT)?.take(4096)?.toString().orEmpty()
            intent.removeExtra(android.content.Intent.EXTRA_TEXT)
            model.openSms=true
        }
        if(savedInstanceState==null && intent.action=="dev.mint.REMINDERS")model.openAlerts=true
        setContent{Mint(model,::authenticate){save->
            if(save)export.launch("Mint-"+now().toLocalDate()+".mint") else restore.launch(arrayOf("*/*"))
        }}
    }
    override fun onStop(){
        if(!isChangingConfigurations)model.lock()
        super.onStop()
    }
}
