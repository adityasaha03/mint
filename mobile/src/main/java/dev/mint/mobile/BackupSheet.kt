package dev.mint.mobile

import android.net.Uri
import androidx.compose.runtime.*
import androidx.compose.material3.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import dev.mint.ledger.*
import kotlinx.coroutines.*

@Composable fun BackupSheet(vm:MintModel,folder:Uri){
    val c=LocalContext.current.applicationContext
    val scope=rememberCoroutineScope()
    var weekly by remember{mutableIntStateOf(1)}
    var changes by remember{mutableStateOf("5")}
    var keep by remember{mutableStateOf("5")}
    var password by remember{mutableStateOf("")}
    var repeat by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    Sheet({if(!busy)vm.backupFolder=null}){
        Heading("Automatic backups")
        Small("Choose a dedicated local or USB folder. Backups survive uninstall. Save your password separately. Mint keeps a device-protected copy for scheduled work.")
        Small("Runs when the device is unlocked, at the selected interval or change limit, whichever comes first. Older verified copies rotate only in this folder.")
        Pills(listOf("Daily","Weekly"),weekly){weekly=it}
        Field("Ledger changes · 1 to 10000",changes){changes=it}
        Field("Copies to keep · 2 to 30",keep){keep=it}
        OutlinedTextField(password,{password=it},full,label={Text("Backup password · 10+ characters")},singleLine=true,visualTransformation=PasswordVisualTransformation())
        OutlinedTextField(repeat,{repeat=it},full,label={Text("Repeat password")},singleLine=true,visualTransformation=PasswordVisualTransformation())
        Button({
            busy=true
            val policy=BackupPolicy(if(weekly==1)7 else 1,changes.toInt(),keep.toInt())
            scope.launch{
                try{
                    withContext(Dispatchers.IO){AutomaticBackup.enable(c,folder,password,policy)}
                    vm.backupFolder=null
                }catch(_:Exception){vm.error="Choose a writable device or USB folder and check your screen lock."}
                finally{busy=false}
            }
        },enabled=!busy && password.length in 10..256 && password==repeat && (changes.toIntOrNull()?:0) in 1..10000 && (keep.toIntOrNull()?:0) in 2..30){Text("Enable and back up")}
    }
}
