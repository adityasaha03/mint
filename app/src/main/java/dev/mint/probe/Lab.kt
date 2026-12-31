package dev.mint.probe

import android.Manifest.permission.*
import android.app.*
import android.content.*
import android.os.*
import android.text.InputType
import android.view.WindowManager
import android.widget.*
import java.util.UUID

class Lab:Activity(){
    private lateinit var report:TextView
    private lateinit var service:TextView
    private lateinit var layout:LinearLayout
    private var revision=-1L
    private var shared:Proposal?=null
    private fun button(name:String,job:()->Unit){
        layout.addView(Button(this).apply{
            text=name
            setOnClickListener {try{job()}catch(_:Exception){report.text=getString(R.string.blocked)}}
        })
    }
    private fun input(label:String)=EditText(this).apply{
        hint=label
        isSingleLine=true
        isSaveEnabled=false
        this@Lab.layout.addView(this)
    }
    private fun test(job:()->String){
        report.text=getString(R.string.working)
        tasks.execute{
            val result=try{job()}catch(e:Exception){"Blocked · "+e.javaClass.simpleName}
            runOnUiThread {if(!isDestroyed && ready()) report.text=result else report.text=getString(R.string.blocked)}
        }
    }
    private fun refresh()=test {
        Store.use(this){
            val row=it.get("demo")!!
            val count=it.all().count{e->e.id.startsWith("due-")}
            runOnUiThread {revision=row.revision}
            "Revision ${row.revision} · ${row.amount} minor units · ${it.proposals()} proposals · $count due postings"
        }
    }
    private fun permission(name:String){
        button(name.substringAfterLast('.')) {
            if(checkSelfPermission(name)==android.content.pm.PackageManager.PERMISSION_GRANTED)report.text=getString(R.string.granted)
            else requestPermissions(arrayOf(name),8)
        }
    }
    override fun onRequestPermissionsResult(code:Int,names:Array<out String>,grants:IntArray){
        super.onRequestPermissionsResult(code,names,grants)
        report.text=if(grants.firstOrNull()==android.content.pm.PackageManager.PERMISSION_GRANTED)getString(R.string.granted) else getString(R.string.denied)
    }
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        layout=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(30,90,30,110)}
        report=TextView(this).apply{textSize=17f;text=getString(R.string.synthetic)}
        val root=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL
            setPadding(28,100,28,32)
            addView(TextView(this@Lab).apply{text=getString(R.string.title);textSize=24f})
            addView(report)
            addView(ScrollView(this@Lab).apply{addView(layout)})
        }
        setContentView(root)
        button("Read encrypted demo"){refresh()}
        val amount=input("Positive minor units")
        button("Save against displayed revision"){
            val proposed=amount.text.toString().toLong()
            require(proposed in 1..9999999999L && revision>=0)
            val expected=revision
            test{ Store.write(this,expected,proposed,UUID.randomUUID().toString()).also { if(it=="saved") Desktop.server?.changed() }+" · refresh before editing again" }
        }
        val sender=input("Exact test sender or blank to disable").apply{setText(sender())}
        button("Select test sender"){
            val name=sender.text.toString().trim()
            require(name.isEmpty() || name=="MINTLAB" || name.matches(Regex("[+]?[0-9]{4,15}")))
            options().edit().putString("sender",name).apply()
            report.text=if(name.isEmpty())getString(R.string.disabled) else getString(R.string.selected)
        }
        permission(RECEIVE_SMS)
        permission(READ_SMS)
        button("Recover from selected inbox"){test{catchUp()}}
        if(intent.action==Intent.ACTION_SEND){
            shared=AlertRule.parse("MINTLAB",intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty(),true)
            intent.removeExtra(Intent.EXTRA_TEXT)
            button("Review shared alert · ${shared?.decision} · ${shared?.amount ?: "—"}"){
                test{Store.suggest(this,shared!!)}
            }
        }
        button("Schedule one lab event in 60 seconds"){
            val due=System.currentTimeMillis()+60000
            check(options().edit().putLong("due",due).commit())
            getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,due,
                PendingIntent.getBroadcast(this,1,Intent(this,Due::class.java),PendingIntent.FLAG_IMMUTABLE))
            report.text=getString(R.string.scheduled)
        }
        button("Recover due event"){test{processDue()}}
        button("Export encrypted demo once"){test{exportDemo()}}
        val recovery=input("Separate recovery key").apply{
            inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill=android.view.View.IMPORTANT_FOR_AUTOFILL_NO
        }
        button("Restore into empty demo"){
            val key=recovery.text.toString().trim()
            recovery.text.clear()
            test{restoreDemo(key)}
        }
        if(Build.VERSION.SDK_INT>=33)permission(POST_NOTIFICATIONS)
        service=TextView(this)
        layout.addView(service)
        val password=input("Lab PKCS12 password").apply{
            inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill=android.view.View.IMPORTANT_FOR_AUTOFILL_NO
        }
        button("Start on private Wi-Fi"){
            check(getSystemService(NotificationManager::class.java).areNotificationsEnabled())
            Desktop.password=password.text.toString().toCharArray()
            password.text.clear()
            startForegroundService(Intent(this,Desktop::class.java))
            report.text=getString(R.string.check_pc)
        }
        button("Check PC status"){service.text=Desktop.status;report.text=Desktop.status}
        button("Invite browser for 60 seconds"){
            report.text=Desktop.server?.invite() ?: getString(R.string.unavailable)
        }
        button("Revoke both tabs"){Desktop.server?.revoke();report.text=getString(R.string.revoked)}
        button("Stop PC service"){
            stopService(Intent(this,Desktop::class.java))
            report.text=getString(R.string.stop_requested)
        }
    }
    override fun onStop(){super.onStop();report.text=getString(R.string.refresh)}
}
