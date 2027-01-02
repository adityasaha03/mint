package dev.mint.mobile

import dev.mint.bridge.*

import android.app.*
import android.content.*
import android.net.*
import android.os.*
import java.io.File
import java.net.Inet4Address
import java.security.KeyStore
import java.util.concurrent.Executors

class Desktop: Service(){
    companion object {
        @Volatile var observer:(()->Unit)?=null
        @Volatile var server:PcServer?=null
        @Volatile var status="Off"
        @Volatile var password:CharArray?=null
        private const val channel="desktop"
    }
    private val net by lazy {getSystemService(ConnectivityManager::class.java)}
    private val worker=Executors.newSingleThreadExecutor()
    private val main=Handler(Looper.getMainLooper())
    private val expire=Runnable{halt()}
    @Volatile private var running=false
    private var network:Network?=null
    private var address:String?=null
    private fun ip(n:Network?):String?{
        if(n==null || net.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)!=true) return null
        return net.getLinkProperties(n)?.linkAddresses?.map{it.address}
            ?.firstOrNull{it is Inet4Address && it.isSiteLocalAddress}?.hostAddress
    }
    private fun valid()= running && ready() && net.activeNetwork==network && address==ip(network) &&
        getSystemService(PowerManager::class.java).isInteractive
    private val changes=object:ConnectivityManager.NetworkCallback(){
        override fun onLost(n:Network){ if(n==network) halt() }
        override fun onAvailable(n:Network){ if(n!=network) halt() }
        override fun onLinkPropertiesChanged(n:Network,p:LinkProperties){
            if(n==network && p.linkAddresses.none{it.address.hostAddress==address}) halt()
        }
    }
    private val screen=object:BroadcastReceiver(){
        override fun onReceive(c:Context,i:Intent){halt()}
    }
    private fun halt(){running=false;stopSelf()}
    override fun onBind(i:Intent?)=null
    override fun onStartCommand(i:Intent?,flags:Int,id:Int):Int{
        val pass=password
        password=null
        if(running){pass?.fill(' ');return START_NOT_STICKY}
        try{
            val nm=getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(channel,"PC Manager",NotificationManager.IMPORTANCE_LOW))
            startForeground(42,Notification.Builder(this,channel).setSmallIcon(android.R.drawable.ic_lock_lock)
                .setOngoing(true).setContentTitle("Mint · PC session")
                .setContentIntent(PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE))
                .build())
            network=net.activeNetwork
            val host=requireNotNull(ip(network))
            address=host
            running=true
            check(valid())
            registerReceiver(screen,IntentFilter(Intent.ACTION_SCREEN_OFF))
            net.registerDefaultNetworkCallback(changes)
            requireNotNull(pass)
            status="Starting"
            worker.execute {
                try{
                    val keys=KeyStore.getInstance("PKCS12")
                    File(filesDir,"lab.p12").inputStream().use {keys.load(it,pass)}
                    require(identity(keys).subjectAlternativeNames.any{it[0]==7 && it[1]==host})
                    val tls=PcServer(host,18443,keys,pass,available={valid()},
                        api=LedgerApi(Storage(applicationContext,true){valid()},dev.mint.ledger.Receipts(File(filesDir,"receipts"))){valid()},
                        asset={path->runCatching{assets.open(path).bufferedReader().use{it.readText()}}.getOrNull()},
                        onWrite={main.post{observer?.invoke()}})
                    check(valid())
                    tls.start()
                    main.post {
                        if(!valid()){tls.stop();halt()}
                        else {server=tls;status="https://$host:18443"}
                    }
                } catch(_:Exception){status="Check lab certificate, Wi-Fi and permissions";halt()}
                finally{pass.fill(' ')}
            }
            main.postDelayed(expire,15*60000L)
        }catch(_:Exception){pass?.fill(' ');status="Start blocked";halt()}
        return START_NOT_STICKY
    }
    override fun onDestroy(){
        running=false
        main.removeCallbacks(expire)
        runCatching {net.unregisterNetworkCallback(changes)}
        runCatching {unregisterReceiver(screen)}
        val old=server
        server=null
        if(old!=null) {status="Off";worker.execute{try{old.revoke()}finally{old.stop()}}}
        worker.shutdown()
        super.onDestroy()
    }
}
