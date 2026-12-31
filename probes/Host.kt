import dev.mint.probe.TlsProbe
import java.security.KeyStore
import java.io.File

fun main(args:Array<String>){
    val start = System.nanoTime()
    val password=System.getenv("LAB_PASSWORD").toCharArray()
    val keys=KeyStore.getInstance("PKCS12")
    File(args[0]).inputStream().use { keys.load(it,password) }
    var rev=0L
    var amount=100L
    val ops=mutableMapOf<String,Pair<Long,Long>>()
    val server=TlsProbe("127.0.0.1",18443,keys,password,3500,
        read={"$rev,$amount"},write={old,value,id->
            when {
                ops[id]==Pair(old,value) -> "replayed"
                old!=rev || id in ops -> "conflict"
                else -> { ops[id]=old to value; rev++; amount=value; "saved" }
            }
        })
    server.start()
    println((System.nanoTime()-start)/1000000)
    while(true) when(readLine()){
        "invite" -> println(server.invite())
        "stop",null -> break
        else -> {server.revoke();println("locked")}
    }
    server.stop()
}
