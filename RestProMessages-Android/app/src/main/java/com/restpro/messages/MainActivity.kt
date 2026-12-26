package com.restpro.messages

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.restpro.messages.data.local.TransferDatabase
import com.restpro.messages.ui.MessagesViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { MessagesScreen() } }
    }
}

@Composable
private fun MessagesScreen(vm: MessagesViewModel = viewModel()) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val state by vm.state.collectAsState()
    val servers by vm.discoveredServers.collectAsState()
    val db = remember { TransferDatabase.getInstance(context) }
    val transfers by db.transferDao().observeAll().collectAsState(initial = emptyList())
    var smsAllowed by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        smsAllowed = ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("RestPro Messages", style = MaterialTheme.typography.headlineMedium)
        Text(if (state.pairing == null) "غير مقترن" else if (state.connected) "متصل بـ ${state.pairing.serverName}" else "غير متصل")
        if (state.pairing == null) {
            Text("اقتران الكمبيوتر", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(state.host, vm::updateHost, Modifier.fillMaxWidth(), label = { Text("IP + Port") }, placeholder = { Text("192.168.1.4:8765") })
            OutlinedTextField(state.code, vm::updateCode, Modifier.fillMaxWidth(), label = { Text("كود الاقتران (8 أرقام)") })
            OutlinedTextField(state.deviceName, vm::updateDeviceName, Modifier.fillMaxWidth(), label = { Text("اسم الهاتف") })
            Text("أجهزة RestPro المكتشفة")
            servers.forEach { s -> OutlinedButton(onClick = { vm.selectServer(s) }, Modifier.fillMaxWidth()) { Text("${s.serviceName} — ${s.host}:${s.port}") } }
            Button(onClick = vm::initiatePairing, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text(if (state.busy) "جارٍ الاتصال..." else "بدء الاقتران") }
            state.activeSession?.let { s ->
                Text("كود التحقق: ${s.verificationCode}", style = MaterialTheme.typography.headlineSmall)
                Text("أكد الكود على الكمبيوتر ثم اضغط تأكيد.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.confirmOnPhone(true) }, enabled = !state.busy, modifier = Modifier.weight(1f)) { Text("تأكيد") }
                    OutlinedButton(onClick = { vm.confirmOnPhone(false) }, enabled = !state.busy, modifier = Modifier.weight(1f)) { Text("إلغاء") }
                }
            }
        } else {
            Text("الكمبيوتر: ${state.pairing.serverName}")
            Text(if (state.config.transfersEnabled) "استقبال التحويلات مفعّل من الكمبيوتر" else "استقبال التحويلات غير مفعّل من الكمبيوتر")
            Button(onClick = vm::syncNow, modifier = Modifier.fillMaxWidth()) { Text("مزامنة الآن") }
            OutlinedButton(onClick = vm::refreshConnection, modifier = Modifier.fillMaxWidth()) { Text("فحص الاتصال") }
            Text("آخر مزامنة: ${state.lastSync}")
        }
        if (!smsAllowed) {
            Text("صلاحية استقبال الرسائل مطلوبة")
            Button(onClick = { permission.launch(Manifest.permission.RECEIVE_SMS) }) { Text("تفعيل استقبال الرسائل") }
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        state.status?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        state.lastError?.let { Text("آخر خطأ مزامنة: $it", color = MaterialTheme.colorScheme.error) }
        Text("سجل التحويلات (${transfers.size})", style = MaterialTheme.typography.titleLarge)
        transfers.forEach { item ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("${item.provider} — ${item.amount} جنيه", style = MaterialTheme.typography.titleMedium)
                    Text(item.senderName.ifBlank { "مرسل غير محدد" })
                    Text("رقم العملية: ${item.transactionId}")
                    Text("الحالة: ${item.syncStatus}")
                }
            }
        }
    }
}
