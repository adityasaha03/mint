package dev.mint.mobile

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.*
import dev.mint.ledger.archive

fun pcUpdated(){Desktop.server?.changed()}
fun endPc(context:Context){
    Desktop.server?.revoke()
    context.stopService(Intent(context,Desktop::class.java))
}

@Composable fun ObservePc(vm:MintModel){
    if(vm.book!=null)vm.certificateUri?.let{ImportIdentity(vm,it)}
    DisposableEffect(vm){Desktop.observer={vm.external()};onDispose{Desktop.observer=null}}}
@Composable fun PcSettings(vm:MintModel){
    val ctx=LocalContext.current
    var open by remember{mutableStateOf(false)}
    PairRow("PC Manager","Open"){open=true}
    if(!open)return
    val notifications=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){
        if(!it)vm.error="Enable notifications to show the active PC session"
    }
    var password by remember{mutableStateOf("")}
    var invite by remember{mutableStateOf("")}
    var status by remember{mutableStateOf(Desktop.status)}
    var pending by remember{mutableStateOf<String?>(null)}
    var clients by remember{mutableStateOf(emptyList<String>())}
    var selected by remember{mutableStateOf("")}
    var received by remember{mutableStateOf(false)}
    var active by remember{mutableStateOf(false)}
    LaunchedEffect(Unit){
        while(true){
            val server=Desktop.server
            active=server!=null
            status=Desktop.status
            pending=server?.waiting()
            clients=server?.connected().orEmpty()
            received=server?.uploaded(selected)!=null
            if(!active||pending!=null)invite=""
            delay(700)
        }
    }
    Sheet({open=false}){
        Heading("PC Manager")
        Small(status)
        if(!active){
            Small("Use only a private Wi-Fi network. Install your test HTTPS identity first. Sessions stop on screen off or after 15 minutes.")
            val activity=androidx.activity.compose.LocalActivity.current as MainActivity
            TextButton({activity.chooseIdentity()}){Text("Import encrypted HTTPS identity")}
            OutlinedTextField(password,{password=it},full,singleLine=true,label={Text("Certificate password")},visualTransformation=PasswordVisualTransformation())
            Button({
                if(!ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled()){
                    if(Build.VERSION.SDK_INT>=33)notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    else vm.error="Enable notifications first"
                }else{
                    Desktop.password=password.toCharArray()
                    password=""
                    try{ctx.startForegroundService(Intent(ctx,Desktop::class.java))}
                    catch(_:Exception){Desktop.password?.fill(' ');Desktop.password=null;vm.error="Cannot start PC Manager"}
                }
            },enabled=password.isNotEmpty()){Text("Start on Wi-Fi")}
        }else{
            Small("Open the displayed HTTPS address. Verify the browser certificate and match the request below.")
            if(invite.isNotBlank()) Heading(invite)
            Button({invite=runCatching{Desktop.server?.invite()}.getOrNull().orEmpty()},enabled=clients.size<2){Text("Invite for 60 seconds")}
            pending?.let{label->
                Text("Approve $label?")
                Button({Desktop.server?.decide(label,true)}){Text("Approve this browser")}
                TextButton({Desktop.server?.decide(label,false)}){Text("Deny request")}
            }
            clients.forEach{client->
                PairRow(client,"Revoke"){Desktop.server?.disconnect(client)}
                TextButton({selected=if(selected==client)"" else client}){Text("Backup transfer")}
                if(selected==client)key(client){BackupAccess(vm,client,received){open=false}}
            }
            TextButton({endPc(ctx)}){Text("Stop PC Manager")}
        }
    }
}

@Composable private fun BackupAccess(vm:MintModel,client:String,ready:Boolean,close:()->Unit){
    val ctx=LocalContext.current.applicationContext
    val scope=rememberCoroutineScope()
    var password by remember{mutableStateOf("")}
    var repeat by remember{mutableStateOf("")}
    var working by remember{mutableStateOf(false)}
    val server=Desktop.server?:return
    Small("One encrypted transfer for $client within 60 seconds. Never enter the backup password on PC.")
    if(ready){
        Button({server.uploaded(client,true)?.let{vm.receiveBackup(it);close()}}){Text("Inspect received backup")}
    }else{
        OutlinedTextField(password,{password=it},full,label={Text("New backup password")},singleLine=true,visualTransformation=PasswordVisualTransformation())
        OutlinedTextField(repeat,{repeat=it},full,label={Text("Repeat password")},singleLine=true,visualTransformation=PasswordVisualTransformation())
        Button({
            working=true
            scope.launch{
                val pass=password.toCharArray()
                try{
                    val bytes=withContext(Dispatchers.IO){
                        dev.mint.ledger.Receipts(java.io.File(ctx.filesDir,"receipts")).archive(Storage(ctx).read(),pass)
                    }
                    server.authorizeBackup(client,bytes)
                    password="";repeat=""
                    vm.error="Download the backup on the selected PC within 60 seconds."
                }catch(_:Exception){vm.error="Could not prepare backup. Check storage and connection."}
                finally{pass.fill(' ');working=false}
            }
        },enabled=!working && password.length in 10..256 && password==repeat){Text("Allow encrypted download")}
        TextButton({runCatching{server.authorizeBackup(client,null)}.onSuccess{vm.error="Send an encrypted backup from PC within 60 seconds."}.onFailure{vm.error="Session expired"}},enabled=!working){Text("Allow one restore upload")}
    }
}
