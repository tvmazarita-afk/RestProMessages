package com.restpro.messages

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.restpro.messages.data.local.TransferDatabase
import com.restpro.messages.data.local.TransferEntity
import com.restpro.messages.sync.SyncScheduler

private val ink = Color(0xFF19213A)
private val navy = Color(0xFF202B55)
private val purple = Color(0xFF6657D9)
private val mint = Color(0xFF16A783)
private val amber = Color(0xFFE5A23B)
private val bg = Color(0xFFF4F5FB)
private val muted = Color(0xFF78819A)
private enum class Tab(val label: String) { HOME("الرئيسية"), LOG("التحويلات"), STATS("الإحصائيات"), SETTINGS("الإعدادات") }

class MainActivity : ComponentActivity() {
    private val askSms = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(32, 43, 85)
        window.navigationBarColor = android.graphics.Color.rgb(244, 245, 251)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = purple, secondary = mint, background = bg)) {
                val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
                AppShell(granted) { askSms.launch(Manifest.permission.RECEIVE_SMS) }
            }
        }
    }
}

@Composable
private fun AppShell(sms: Boolean, requestSms: () -> Unit) {
    val context = LocalContext.current
    val dao = remember { TransferDatabase.getInstance(context).transferDao() }
    val transfers by dao.observeAll().collectAsState(initial = emptyList())
    val prefs = remember { context.getSharedPreferences("restpro_messages", 0) }
    var tab by remember { mutableStateOf(Tab.HOME) }
    var url by remember { mutableStateOf(prefs.getString("server_url", "") ?: "") }
    var auto by remember { mutableStateOf(prefs.getBoolean("auto_sync", true)) }
    val pending = transfers.count { it.syncStatus != "SYNCED" }
    val total = transfers.sumOf { it.amount.replace(",", "").toDoubleOrNull() ?: 0.0 }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Scaffold(containerColor = bg, bottomBar = {
            NavigationBar(containerColor = Color.White) {
                Tab.values().forEach { t ->
                    NavigationBarItem(selected = tab == t, onClick = { tab = t },
                        icon = { Text(when(t) { Tab.HOME -> "⌂"; Tab.LOG -> "↔"; Tab.STATS -> "▥"; Tab.SETTINGS -> "⚙" }, fontSize = 21.sp) },
                        label = { Text(t.label, fontSize = 10.sp) })
                }
            }
        }) { padding ->
            when(tab) {
                Tab.HOME -> HomeScreen(Modifier.padding(padding), transfers, total, pending, sms, url.isNotBlank(), { tab = Tab.LOG }, requestSms)
                Tab.LOG -> LogScreen(Modifier.padding(padding), transfers)
                Tab.STATS -> StatsScreen(Modifier.padding(padding), transfers, total, pending)
                Tab.SETTINGS -> SettingsScreen(Modifier.padding(padding), url, auto, sms, { url = it }, { auto = it },
                    {
                        prefs.edit().putString("server_url", url.trim().trimEnd('/')).putBoolean("auto_sync", auto).apply()
                        if (auto && url.isNotBlank()) SyncScheduler.schedule(context) else SyncScheduler.cancel(context)
                    }, requestSms, {
                        prefs.edit().putString("server_url", url.trim().trimEnd('/')).putBoolean("auto_sync", auto).apply()
                        SyncScheduler.runNow(context)
                    })
            }
        }
    }
}

@Composable
private fun BrandHeader() {
    Column(Modifier.fillMaxWidth().background(navy, RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)).padding(22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha=.14f)), contentAlignment = Alignment.Center) {
                Text("R", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text("RestPro", color = Color.White.copy(alpha=.7f), fontSize = 11.sp)
                Text("Messages", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            }
            Text("● نشط", color = Color(0xFF80E5C6), fontSize = 11.sp)
        }
        Spacer(Modifier.height(22.dp))
        Text("كل تحويل في مكانه", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Text("متابعة التحويلات والأداء لحظة بلحظة", color = Color.White.copy(alpha=.72f), fontSize = 12.sp)
        Spacer(Modifier.height(22.dp))
    }
}

@Composable
private fun HomeScreen(modifier: Modifier, data: List<TransferEntity>, total: Double, pending: Int, sms: Boolean, connected: Boolean, openLog: () -> Unit, requestSms: () -> Unit) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BrandHeader()
        Column(Modifier.offset(y=(-38).dp).padding(horizontal=15.dp)) {
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                MetricCard("إجمالي الوارد", fmt(total), "جنيه", "⇣", mint, Modifier.weight(1f))
                MetricCard("التحويلات الواردة", data.size.toString(), "عملية", "↔", purple, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                MetricCard("تحويلات معلقة", pending.toString(), "بانتظار المزامنة", "◷", amber, Modifier.weight(1f))
                MetricCard("عمليات حديثة", data.take(5).size.toString(), "آخر العمليات", "▤", Color(0xFF3987D8), Modifier.weight(1f))
            }
            Spacer(Modifier.height(17.dp))
            Text("ملخص الطلبات", color=ink, fontSize=16.sp, fontWeight=FontWeight.Bold)
            Card(Modifier.padding(top=9.dp), colors=CardDefaults.cardColors(containerColor=Color.White), shape=RoundedCornerShape(17.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text("إحصائيات الطلبات من RestPro", color=ink, fontWeight=FontWeight.Bold)
                    Text("تظهر الأرقام بعد ربط بيانات الطلبات من برنامج الكمبيوتر.", color=muted, fontSize=11.sp)
                    Row(Modifier.padding(top=12.dp), horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                        OrderTile("إجمالي الأوردرات", Modifier.weight(1f))
                        OrderTile("المكتملة", Modifier.weight(1f))
                        OrderTile("المعلقة", Modifier.weight(1f))
                    }
                }
            }
            Row(Modifier.padding(top=17.dp), verticalAlignment=Alignment.CenterVertically) {
                Text("آخر التحويلات", color=ink, fontSize=16.sp, fontWeight=FontWeight.Bold, modifier=Modifier.weight(1f))
                TextButton(onClick=openLog) { Text("عرض الكل") }
            }
            if (data.isEmpty()) EmptyCard("لا توجد تحويلات بعد", "ستظهر هنا الرسائل الواردة التي يتعرف عليها التطبيق")
            else data.take(4).forEach { TransferItem(it) }
            Card(Modifier.padding(top=10.dp), colors=CardDefaults.cardColors(containerColor=Color.White), shape=RoundedCornerShape(17.dp)) {
                Column(Modifier.padding(15.dp)) {
                    Text("حالة النظام", color=ink, fontWeight=FontWeight.Bold)
                    StateLine("استقبال الرسائل", if(sms) "مفعّل" else "يحتاج صلاحية", sms)
                    StateLine("الربط مع RestPro", if(connected) "العنوان محفوظ" else "لم يتم إعداد الخادم", connected)
                    StateLine("المزامنة", if(pending==0) "لا توجد عناصر معلقة" else "$pending عناصر معلقة", pending==0)
                    if (!sms) Button(onClick=requestSms, modifier=Modifier.fillMaxWidth()) { Text("تفعيل استقبال الرسائل") }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun MetricCard(title: String, value: String, hint: String, glyph: String, accent: Color, modifier: Modifier) {
    Card(modifier, colors=CardDefaults.cardColors(containerColor=Color.White), shape=RoundedCornerShape(18.dp), elevation=CardDefaults.cardElevation(2.dp)) {
        Column(Modifier.fillMaxWidth().padding(13.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(accent.copy(alpha=.12f)), contentAlignment=Alignment.Center) { Text(glyph, color=accent, fontSize=18.sp) }
                Spacer(Modifier.weight(1f))
                Text(title, color=muted, fontSize=10.sp)
            }
            Spacer(Modifier.height(12.dp))
            Text(value, color=ink, fontSize=23.sp, fontWeight=FontWeight.ExtraBold)
            Text(hint, color=muted, fontSize=10.sp)
        }
    }
}

@Composable
private fun OrderTile(label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(11.dp)).background(bg).padding(8.dp)) {
        Text("—", color=purple, fontSize=21.sp, fontWeight=FontWeight.Bold)
        Text(label, color=muted, fontSize=9.sp)
    }
}

@Composable
private fun TransferItem(t: TransferEntity) {
    Card(Modifier.fillMaxWidth().padding(bottom=8.dp), colors=CardDefaults.cardColors(containerColor=Color.White), shape=RoundedCornerShape(15.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment=Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(purple.copy(alpha=.1f)), contentAlignment=Alignment.Center) {
                Text(if(t.provider=="INSTAPAY") "I" else "V", color=purple, fontWeight=FontWeight.Bold, fontSize=17.sp)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(t.senderName.ifBlank { t.senderPhone.ifBlank { "مرسل غير معروف" } }, color=ink, fontSize=12.sp, fontWeight=FontWeight.Bold)
                Text(if(t.provider=="INSTAPAY") "InstaPay" else "Vodafone Cash", color=muted, fontSize=10.sp)
                Text("رقم العملية: " + t.transactionId, color=muted, fontSize=9.sp)
            }
            Column(horizontalAlignment=Alignment.End) {
                Text(t.amount + " ج.م", color=mint, fontWeight=FontWeight.Bold, fontSize=13.sp)
                Text(if(t.syncStatus=="SYNCED") "تمت المزامنة" else "معلقة", color=if(t.syncStatus=="SYNCED") mint else amber, fontSize=10.sp)
            }
        }
    }
}

@Composable
private fun LogScreen(modifier: Modifier, data: List<TransferEntity>) {
    Column(modifier.fillMaxSize().padding(15.dp)) {
        Text("سجل التحويلات", color=ink, fontSize=23.sp, fontWeight=FontWeight.Bold)
        Text("كل العمليات الواردة المحفوظة على الهاتف", color=muted, fontSize=12.sp)
        Spacer(Modifier.height(14.dp))
        if(data.isEmpty()) EmptyCard("السجل فارغ", "ستظهر هنا التحويلات المستلمة")
        else LazyColumn { items(data, key={it.id}) { TransferItem(it) } }
    }
}

@Composable
private fun StatsScreen(modifier: Modifier, data: List<TransferEntity>, total: Double, pending: Int) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(15.dp)) {
        Text("الإحصائيات", color=ink, fontSize=23.sp, fontWeight=FontWeight.Bold)
        Text("ملخص أداء التحويلات المسجلة", color=muted, fontSize=12.sp)
        Spacer(Modifier.height(16.dp))
        MetricCard("إجمالي المبالغ الواردة", fmt(total), "جنيه مصري", "⇣", mint, Modifier.fillMaxWidth())
        Spacer(Modifier.height(9.dp))
        MetricCard("عدد التحويلات", data.size.toString(), "عملية مسجلة", "↔", purple, Modifier.fillMaxWidth())
        Spacer(Modifier.height(9.dp))
        MetricCard("بانتظار المزامنة", pending.toString(), "عملية تحتاج إرسالًا", "◷", amber, Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        Text("إحصائيات الطلبات ستظهر بعد ربط بيانات الطلبات من RestPro.", color=muted, fontSize=12.sp)
    }
}

@Composable
private fun SettingsScreen(modifier: Modifier, url: String, auto: Boolean, sms: Boolean, onUrl:(String)->Unit, onAuto:(Boolean)->Unit, save:()->Unit, requestSms:()->Unit, syncNow:()->Unit) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(15.dp)) {
        Text("الإعدادات", color=ink, fontSize=23.sp, fontWeight=FontWeight.Bold)
        Text("استقبال الرسائل والاتصال والمزامنة", color=muted, fontSize=12.sp)
        Spacer(Modifier.height(15.dp))
        Card(colors=CardDefaults.cardColors(containerColor=Color.White), shape=RoundedCornerShape(17.dp)) {
            Column(Modifier.padding(15.dp)) {
                Text("الاتصال بنظام RestPro", color=ink, fontWeight=FontWeight.Bold)
                OutlinedTextField(value=url, onValueChange=onUrl, modifier=Modifier.fillMaxWidth(), singleLine=true, label={Text("عنوان خادم الكمبيوتر")}, placeholder={Text("https://192.168.1.10:8765")})
                Text("يلزم دعم الكمبيوتر لواجهة استقبال التحويلات قبل بدء الإرسال الفعلي.", color=muted, fontSize=10.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        Card(colors=CardDefaults.cardColors(containerColor=Color.White), shape=RoundedCornerShape(17.dp)) {
            Row(Modifier.padding(15.dp), verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("المزامنة التلقائية", color=ink, fontWeight=FontWeight.Bold)
                    Text("إعادة المحاولة في الخلفية عند توفر الإنترنت", color=muted, fontSize=10.sp)
                }
                Switch(checked=auto, onCheckedChange=onAuto)
            }
        }
        Spacer(Modifier.height(10.dp))
        Card(colors=CardDefaults.cardColors(containerColor=Color.White), shape=RoundedCornerShape(17.dp)) {
            Column(Modifier.padding(15.dp)) {
                Text("صلاحيات الهاتف", color=ink, fontWeight=FontWeight.Bold)
                StateLine("استقبال الرسائل القصيرة", if(sms) "مفعّل" else "غير مفعّل", sms)
                if(!sms) OutlinedButton(onClick=requestSms, modifier=Modifier.fillMaxWidth()) { Text("منح صلاحية استقبال الرسائل") }
            }
        }
        Spacer(Modifier.height(15.dp))
        Button(onClick=save, modifier=Modifier.fillMaxWidth().height(50.dp)) { Text("حفظ الإعدادات") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick=syncNow, modifier=Modifier.fillMaxWidth().height(48.dp)) { Text("محاولة المزامنة الآن") }
        Spacer(Modifier.height(15.dp))
        Text("RestPro Messages • إصدار التطوير", color=muted, fontSize=10.sp)
    }
}

@Composable
private fun StateLine(label:String, value:String, good:Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical=6.dp), verticalAlignment=Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if(good) mint else amber))
        Spacer(Modifier.width(8.dp))
        Text(label, color=muted, fontSize=11.sp, modifier=Modifier.weight(1f))
        Text(value, color=if(good) mint else amber, fontSize=11.sp, fontWeight=FontWeight.SemiBold)
    }
}

@Composable
private fun EmptyCard(title:String, description:String) {
    Card(Modifier.fillMaxWidth(), colors=CardDefaults.cardColors(containerColor=Color.White), shape=RoundedCornerShape(17.dp)) {
        Column(Modifier.fillMaxWidth().padding(23.dp), horizontalAlignment=Alignment.CenterHorizontally) {
            Text("▤", color=purple, fontSize=32.sp)
            Text(title, color=ink, fontWeight=FontWeight.Bold)
            Text(description, color=muted, fontSize=11.sp)
        }
    }
}
private fun fmt(n:Double)=String.format(java.util.Locale.US,"%,.2f",n)
