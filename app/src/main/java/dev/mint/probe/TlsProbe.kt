package dev.mint.probe

import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.Response.Status
import java.security.KeyStore
import java.security.SecureRandom
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

/** Disposable synthetic data only. One paired browser per invitation. */
class TlsProbe(private val address:String, port:Int, keys:KeyStore, password:CharArray,
               val idleMs:Long = 120000, val available:()->Boolean = {true},
               val read:()->String, val write:(Long,Long,String)->String) : NanoHTTPD(address,port) {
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
            override fun close(){synchronized(this@TlsProbe){streams.remove(id)}}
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
    @Synchronized fun invite():String {
        sessions.entries.removeAll { it.value <= now() }
        check(sessions.size < 2)
        attempts=5
        deadline=now()+60000
        return (10000000+random.nextInt(90000000)).toString().also { invitation=it }
    }
    @Synchronized fun revoke() { sessions.clear(); invitation=null }
    private fun reply(status:Status, text:String, mime:String="text/plain") =
        newFixedLengthResponse(status,mime,text).apply {
            addHeader("Cache-Control","no-store")
            addHeader("Content-Security-Policy","default-src 'none'; connect-src 'self'; script-src 'self'; frame-ancestors 'none'; base-uri 'none'")
            addHeader("X-Content-Type-Options","nosniff")
        }
    @Synchronized override fun serve(s:IHTTPSession):Response {
        val h=s.headers
        val denied=reply(Status.FORBIDDEN,"locked")
        if(h["host"]!=authority || !available()) return denied
        if(s.method==Method.GET && s.uri=="/") return reply(Status.OK,html,"text/html")
        if(s.method==Method.GET && s.uri=="/lab.js") return reply(Status.OK,js,"application/javascript")
        if(s.method!=Method.POST || h["origin"]!="https://$authority") return denied
        if(s.uri=="/pair" && invitation!=null && now()<deadline && attempts-- > 0 && h["x-code"]==invitation){
            invitation=null
            val session=java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))
            sessions[session]=now()+idleMs
            return reply(Status.OK,session)
        }
        val session=h["authorization"]?.takeIf { it.startsWith("Bearer ") }?.substring(7) ?: return denied
        if ((sessions[session] ?: 0L)<=now()) return denied
        if(s.uri=="/events")return notices(session)
        if(s.uri!="/watch") sessions[session]=now()+idleMs
        return try {
            when(s.uri){
                "/read","/watch" -> reply(Status.OK,read())
                "/write" -> {
                    val rev=h["x-rev"]?.toLongOrNull() ?: return denied
                    val amount=h["x-amount"]?.toLongOrNull() ?: return denied
                    val op=h["x-operation"] ?: return denied
                    if(amount !in 1..9999999999L || !op.matches(Regex("[a-z0-9-]{8,48}"))) return denied
                    val result=write(rev,amount,op)
                    if(result=="saved")changed()
                    reply(if(result=="conflict") Status.CONFLICT else Status.OK,result)
                }
                else -> denied
            }
        } catch (_:Exception) { reply(Status.INTERNAL_ERROR,"unavailable") }
    }
    companion object {
        const val html="""<!doctype html><meta charset=utf-8><title>Mint lab</title>
<h1>Mint · synthetic data only</h1><label>Invitation <input type=password id=code></label><button id=pair>Pair</button>
<p id=value>Locked</p><button id=read>Refresh</button>
<label>Minor units <input type=number id=amount></label><button id=save>Save</button><p id=msg></p>
<script src="/lab.js"></script>"""
        const val js="""
const el=id=>document.getElementById(id);
let heartbeat=0, token='',rev=-1,op='',pending='',busy=false;
function lock(){token='';op='';pending='';el('code').value='';rev=-1;el('value').textContent='Locked';el('amount').value=''}
async function call(path,headers={}){
 const r=await fetch('/'+path,{method:'POST',headers:{Authorization:'Bearer '+token,...headers}});
 if(r.status===409)throw Error('Conflict. Refresh and review your correction.');
 if(!r.ok){lock();throw Error('Unavailable. Pair again.')}
 return await r.text()
}
async function action(fn){
 if(busy)return;busy=true;
 try{await fn()}catch(e){el('msg').textContent=e.message;if(e instanceof TypeError)lock()}finally{busy=false}
}
setInterval(()=>{
 if(token && performance.now()-heartbeat>4000){lock();el('msg').textContent='Lost connection. Verify the current value before retrying.'}
},500)
async function listen(id){
 try{
  const r=await fetch('/events',{method:'POST',headers:{Authorization:'Bearer '+id}});
  if(!r.ok)throw Error();
  const reader=r.body.getReader(),decoder=new TextDecoder();
  let text='';
  while(token===id){
   const part=await reader.read();
   if(part.done || token!==id)break;
   heartbeat=performance.now();
   text+=decoder.decode(part.value,{stream:true});
   const records=text.split('\n\n');text=records.pop();
   if(records.some(x=>x.startsWith('data:')) && token===id){
    const v=await call('watch');
    if(token===id && v.split(',')[0]!=rev)el('msg').textContent='Changed. Refresh to review.';
   }
  }
 }catch(e){}finally{if(token===id){lock();el('msg').textContent='Disconnected. Pair and verify before retrying.'}}
}
async function refresh(){const id=token;const v=await call('read');if(!id||id!==token)return;rev=v.split(',')[0];el('value').textContent=v;el('msg').textContent='Current revision, minor units'}
el('pair').onclick=()=>action(async()=>{const code=el('code').value;el('code').value='';lock();token=await call('pair',{'X-Code':code});heartbeat=performance.now();await refresh();if(token)listen(token)});
el('read').onclick=()=>action(refresh);
el('save').onclick=()=>action(async()=>{
 const amt=el('amount').value;
 if(!/^[1-9][0-9]{0,9}$/.test(amt))throw Error('Use positive minor units');
 if(pending!==rev+','+amt){op=crypto.randomUUID();pending=rev+','+amt}
 await call('write',{'X-Rev':rev,'X-Amount':amt,'X-Operation':op});await refresh()
});
window.onpagehide=lock;
"""
    }
}
