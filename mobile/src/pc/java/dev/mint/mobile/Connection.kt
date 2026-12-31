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
import kotlinx.coroutines.delay

fun pcUpdated(){Desktop.server?.changed()}
fun endPc(context:Context){
    Desktop.server?.revoke()
    context.stopService(Intent(context,Desktop::class.java))
}

@Composable fun ObservePc(vm:MintModel){DisposableEffect(vm){Desktop.observer={vm.external()};onDispose{Desktop.observer=null}}}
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
    var active by remember{mutableStateOf(false)}
    LaunchedEffect(Unit){
        while(true){
            val server=Desktop.server
            active=server!=null
            status=Desktop.status
            pending=server?.waiting()
            clients=server?.connected().orEmpty()
            if(!active||pending!=null)invite=""
            delay(700)
        }
    }
    Sheet({open=false}){
        Heading("PC Manager")
        Small(status)
        if(!active){
            Small("Use only a private Wi-Fi network. Install your test HTTPS identity first. Sessions stop on screen off or after 15 minutes.")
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
            clients.forEach{client->PairRow(client,"Revoke"){Desktop.server?.disconnect(client)}}
            TextButton({endPc(ctx)}){Text("Stop PC Manager")}
        }
    }
}
