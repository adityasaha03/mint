package dev.mint.bridge

import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.Response.Status
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext


class PcServer(private val address:String, port:Int, keys:KeyStore, password:CharArray,
               val idleMs:Long = 120000, val available:()->Boolean = {true},
               val api:LedgerApi, val asset:(String)->String?,val onWrite:()->Unit={},
               val inviteTtlMs:Long = 60000, val trustedTtlMs:Long = 7L*24*60*60*1000) : NanoHTTPD(address,port) {
    // Compression can buffer change events until the connection closes.
    override fun useGzipWhenAccepted(response:Response)=false
    private val authority = "$address:$port"
    private val random = SecureRandom()
    private val sessions=mutableMapOf<String,Long>()
    private val streams=mutableSetOf<String>()
    @Volatile private var generation=0L
    @Synchronized fun changed(){generation++}
    @Synchronized private fun active(id:String)=available() && (sessions[id] ?: 0L)>now()
    private fun notices(id:String):Response {
        if(!streams.add(id))return reply(Status.CONFLICT,"already streaming")
        val source=object:java.io.InputStream(){
            var last=-1L
            var current=java.io.ByteArrayInputStream(ByteArray(0))
            override fun read():Int{
                val b=ByteArray(1)
                return if(read(b,0,1)<0)-1 else b[0].toInt() and 255
            }
            override fun read(b:ByteArray,off:Int,len:Int):Int{
                if(len==0)return 0
                if(current.available()==0){
                    if(last>=0)try{Thread.sleep(650)}catch(_:InterruptedException){return -1}
                    if(!active(id))return -1
                    val version=generation
                    val line=if(last!=version)"data: $version\n\n" else ": alive\n\n"
                    last=version
                    current=java.io.ByteArrayInputStream(line.toByteArray())
                }
                return current.read(b,off,len)
            }
            override fun close(){synchronized(this@PcServer){streams.remove(id)}}
        }
        return newChunkedResponse(Status.OK,"text/event-stream",source).apply{
            addHeader("X-Content-Type-Options","nosniff")
            addHeader("Cache-Control","no-store")
        }
    }
    private var invitation:String? = null
    private var attempts = 0
    private var deadline = 0L
    private fun now() = System.nanoTime()/1000000
    init {
        val factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        factory.init(keys,password)
        val context = SSLContext.getInstance("TLS")
        context.init(factory.keyManagers,null,random)
        makeSecure(context.serverSocketFactory,arrayOf("TLSv1.2"))
    }
    private var pending:String?=null
    private var client:String?=null
    private var approved=false
    private val labels=mutableMapOf<String,String>()
    private data class TrustedDevice(val label:String,val tokenHash:ByteArray,val expiresAtMs:Long)
    private val trusted=mutableMapOf<String,TrustedDevice>()
    private data class Grant(val session:String,val until:Long,val upload:Boolean,var bytes:ByteArray?)
    private var transfer:Grant?=null
    private fun sha256(value:String):ByteArray=MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
    @Synchronized fun enrollTrusted(label:String):String{
        cleanup()
        require(trustedTtlMs in 1L..(30L*24*60*60*1000)){"Remembered device lifetime must be bounded (max 30 days)"}
        val session=labels.entries.singleOrNull{it.value==label}?.key?:error("Approve an active session before remembering device")
        require(active(session))
        val reconnectToken=secret()
        trusted[label]=TrustedDevice(label,sha256(reconnectToken),now()+trustedTtlMs)
        return reconnectToken
    }
    @Synchronized fun trustedDevices():List<String>{cleanup();return trusted.keys.toList()}
    @Synchronized fun revokeTrusted(label:String){trusted.remove(label);disconnect(label)}
    @Synchronized fun authorizeBackup(label:String,encrypted:ByteArray?){
        cleanup()
        val session=labels.entries.single{it.value==label}.key
        require(active(session))
        transfer=Grant(session,now()+60000,encrypted==null,encrypted)
    }
    @Synchronized fun uploaded(label:String,take:Boolean=false):ByteArray?{
        cleanup()
        val g=transfer?:return null
        if(!g.upload || labels[g.session]!=label || !active(g.session))return null
        return g.bytes?.takeIf{it.isNotEmpty()}?.also{if(take)transfer=null}
    }
    private fun backup(key:String,s:IHTTPSession):Response{
        val blocked=reply(Status.CONFLICT,"Authorize this transfer on the phone first")
        val g=synchronized(this){
            cleanup()
            transfer?.takeIf{it.session==key && active(key)}?:return blocked
        }
        if(s.uri=="/v1/backup"){
            val bytes=synchronized(this){
                if(g.upload || transfer!==g)return blocked
                transfer=null
                requireNotNull(g.bytes)
            }
            return newFixedLengthResponse(Status.OK,"application/octet-stream",bytes.inputStream(),bytes.size.toLong()).apply{
                addHeader("Cache-Control","no-store")
                addHeader("X-Content-Type-Options","nosniff")
                addHeader("Connection","close")
            }
        }
        val length=s.headers["content-length"]?.toIntOrNull()?:return blocked
        if(length !in 52..dev.mint.ledger.Vault.limit || s.headers["transfer-encoding"]!=null ||
            s.headers["content-type"]!="application/octet-stream")return blocked
        synchronized(this){
            if(!g.upload || transfer!==g || g.bytes!=null)return blocked
            g.bytes=byteArrayOf()
        }
        val bytes=ByteArray(length)
        java.io.DataInputStream(s.inputStream).readFully(bytes)
        require(bytes.copyOf(8).contentEquals("MINTBD01".toByteArray()))
        synchronized(this){
            cleanup()
            if(transfer!==g || !active(key))return blocked
            g.bytes=bytes
        }
        return reply(Status.OK,"Review the encrypted file on your phone")
    }
    private fun secret()=java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))
    private fun cleanup(){
        val expired=sessions.filterValues{it<=now()}.keys.toList()
        expired.forEach{sessions.remove(it);labels.remove(it);runCatching{api.cleanupSessionAttachments(it)}}
        trusted.entries.removeAll{it.value.expiresAtMs<=now()}
        transfer?.let{if(it.until<=now() || it.session !in sessions)transfer=null}
        if(now()>=deadline)clearRequest()
    }
    private fun clearRequest(){pending=null;client=null;approved=false;invitation=null}
    @Synchronized fun invite():String{
        cleanup()
        check(sessions.size<2)
        clearRequest()
        attempts=5
        deadline=now()+inviteTtlMs
        return (10000000+random.nextInt(90000000)).toString().also{invitation=it}
    }
    @Synchronized fun waiting():String?{cleanup();return if(approved)null else client}
    @Synchronized fun decide(label:String,accept:Boolean){
        cleanup()
        if(client==null || label!=client)return
        if(accept)approved=true else clearRequest()
    }
    @Synchronized fun connected():List<String>{cleanup();return labels.values.toList()}
    @Synchronized fun disconnect(label:String){
        val ids=labels.filterValues{it==label}.keys.toList()
        ids.forEach{sessions.remove(it);labels.remove(it);runCatching{api.cleanupSessionAttachments(it)}}
    }
    @Synchronized fun revoke(){
        val ids=sessions.keys.toList()
        transfer=null;sessions.clear();labels.clear();trusted.clear();clearRequest()
        ids.forEach{runCatching{api.cleanupSessionAttachments(it)}}
    }
    private fun reply(status:Status,body:String,mime:String="text/plain")=
        newFixedLengthResponse(status,"$mime; charset=utf-8",body).apply{
            addHeader("Cache-Control","no-store")
            addHeader("Content-Security-Policy","default-src 'none'; connect-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data: blob:; frame-src blob:; object-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'")
            addHeader("X-Content-Type-Options","nosniff")
            addHeader("Referrer-Policy","no-referrer")
            addHeader("Connection","close")
        }
    private fun attachmentUpload(key:String,s:IHTTPSession):Response{
        val length=s.headers["content-length"]?.toIntOrNull()
            ?: return reply(Status.BAD_REQUEST,"Missing attachment length")
        if(length !in 1..dev.mint.ledger.Receipts.maxFile || s.headers["transfer-encoding"]!=null){
            return reply(Status.BAD_REQUEST,"Attachment must be 1 byte to 4 MiB")
        }
        val draftKey=s.headers["x-draft-key"].orEmpty()
        val rawName=s.headers["x-file-name"].orEmpty()
        val decodedName=runCatching{java.net.URLDecoder.decode(rawName,"UTF-8")}.getOrDefault(rawName)
        val mime=s.headers["content-type"].orEmpty()
        val bytes=ByteArray(length)
        java.io.DataInputStream(s.inputStream).readFully(bytes)
        if(!active(key)){bytes.fill(0);return reply(Status.FORBIDDEN,"Locked")}
        val info=api.stageAttachment(key,draftKey,decodedName,mime,bytes)
        return reply(Status.OK,api.encodeAttachmentInfo(info),"application/json")
    }
    private fun attachmentDownload(key:String,s:IHTTPSession):Response{
        val req=api.decodeDownloadRequest(body(s))
        if(!active(key))return reply(Status.FORBIDDEN,"Locked")
        val (info,bytes)=api.downloadAttachment(key,req.id,req.entryId,req.draftKey)
        val safeFilename=info.name.replace('"','_').replace('\\','_')
        return newFixedLengthResponse(Status.OK,info.mediaType,bytes.inputStream(),bytes.size.toLong()).apply{
            addHeader("Cache-Control","no-store")
            addHeader("X-Content-Type-Options","nosniff")
            addHeader("Content-Security-Policy","default-src 'none'")
            addHeader("Referrer-Policy","no-referrer")
            addHeader("Content-Disposition","attachment; filename=\"$safeFilename\"")
            addHeader("Connection","close")
        }
    }
    private fun body(s:IHTTPSession):String{
        val length=s.headers["content-length"]?.toIntOrNull() ?: error("Missing length")
        require(length in 1..524288 && s.headers["transfer-encoding"]==null)
        require(s.headers["content-type"]=="application/json")
        val bytes=ByteArray(length)
        java.io.DataInputStream(s.inputStream).readFully(bytes)
        return bytes.decodeToString(throwOnInvalidSequence=true)
    }
    override fun serve(s:IHTTPSession):Response{
        val h=s.headers
        val denied=reply(Status.FORBIDDEN,"Locked")
        if(h["host"]!=authority || !available())return denied
        if(s.method==Method.GET){
            val path=if(s.uri=="/")"index.html" else s.uri.removePrefix("/")
            val type=when{
                path=="index.html"->"text/html"
                path.matches(Regex("assets/[A-Za-z0-9_-]+[.]js"))->"application/javascript"
                path.matches(Regex("assets/[A-Za-z0-9_-]+[.]css"))->"text/css"
                else->return denied
            }
            return reply(Status.OK,asset(path) ?: return denied,type)
        }
        if(s.method!=Method.POST || h["origin"]!="https://$authority")return denied
        val key=h["authorization"]?.takeIf{it.startsWith("Bearer ")}?.substring(7)
        synchronized(this){
            cleanup()
            if(s.uri=="/pair" && invitation!=null && attempts-- > 0 && invitation==h["x-code"]){
                invitation=null
                val token=secret()
                client=s.remoteIpAddress+" · "+token.takeLast(6)
                pending=token
                return reply(Status.OK,token)
            }
            if(key==null)return denied
            if(s.uri=="/reconnect"){
                val presented=sha256(key)
                val matched=trusted.values.firstOrNull{MessageDigest.isEqual(it.tokenHash,presented)}
                    ?: return denied
                val existing=labels.filterValues{it==matched.label}.keys.toList()
                if(sessions.size-existing.size>=2)return denied
                existing.forEach{old->
                    sessions.remove(old)
                    labels.remove(old)
                    if(transfer?.session==old)transfer=null
                    runCatching{api.cleanupSessionAttachments(old)}
                }
                val token=secret()
                sessions[token]=now()+idleMs
                labels[token]=matched.label
                return reply(Status.OK,token)
            }
            if(s.uri=="/approval" && key==pending){
                if(!approved)return reply(Status.OK,"waiting")
                val token=secret()
                sessions[token]=now()+idleMs
                labels[token]=client!!
                clearRequest()
                return reply(Status.OK,token)
            }
            if(key !in sessions)return denied
            if(s.uri=="/events")return notices(key)
            if(s.uri=="/end"){
                sessions.remove(key);labels.remove(key)
                runCatching{api.cleanupSessionAttachments(key)}
                return reply(Status.OK,"ended")
            }
            if(s.uri!="/v1/watch")sessions[key]=now()+idleMs
        }
        return try{
            val result=when(s.uri){
                "/v1/backup","/v1/restore"->backup(key!!,s)
                "/v1/attachments/upload"->attachmentUpload(key!!,s)
                "/v1/attachments/discard"->{
                    val req=api.decodeDiscardRequest(body(s))
                    api.discardAttachment(key!!,req.draftKey,req.id)
                    reply(Status.OK,"discarded")
                }
                "/v1/attachments/download"->attachmentDownload(key!!,s)
                "/v1/book","/v1/watch"->reply(Status.OK,api.snapshot(),"application/json")
                "/v1/split"->reply(Status.OK,api.splitPreview(body(s)),"application/json")
                "/v1/import"->reply(Status.OK,api.previewImport(body(s)),"application/json")
                "/v1/report"->reply(Status.OK,api.report(body(s)))
                "/v1/budgets"->reply(Status.OK,api.budgetPreview(body(s)),"application/json")
                "/v1/bulk-preview"->reply(Status.OK,api.previewBulkEdit(body(s)),"application/json")
                "/v1/receipt"->reply(Status.OK,api.receipt(h["x-operation"].orEmpty()))
                "/v1/commit"->{
                    val input=body(s)
                    if(!active(key!!))return denied
                    val outcome=api.submit(input,key)
                    changed()
                    onWrite()
                    reply(Status.OK,outcome)
                }
                else->return denied
            }
            if(active(key!!))result else denied
        }catch(_:Conflict){reply(Status.CONFLICT,"Ledger changed. Review your draft before saving again.")}
        catch(e:IllegalArgumentException){
            val msg=e.message
            val exposed=msg?.takeIf{
                it.startsWith("Row ") || it.startsWith("Item ") || it.contains("Select ") || it.contains("Choose ") ||
                    it.contains("Attachment",true) || it.contains("Upload",true) || it.contains("draft",true)
            }
            reply(Status.BAD_REQUEST,exposed ?: "Check the values and try again.")
        }
        catch(_:Exception){reply(Status.INTERNAL_ERROR,"Unable to verify save. Reconnect to check.")}
    }
}
