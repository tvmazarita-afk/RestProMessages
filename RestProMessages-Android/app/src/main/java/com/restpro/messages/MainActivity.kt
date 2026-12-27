package com.restpro.messages

import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.restpro.messages.data.local.TransferDatabase
import com.restpro.messages.data.local.TransferEntity
import com.restpro.messages.sync.PairedTransferSyncWorker
import androidx.lifecycle.viewmodel.compose.viewModel
import com.restpro.messages.ui.MessagesViewModel
import com.restpro.messages.ui.MessagesUiState
import com.restpro.messages.network.AppReleaseInfo
import com.restpro.messages.network.AppUpdateRepository
import com.restpro.messages.BuildConfig
import android.net.Uri
import kotlinx.coroutines.launch

private val ink = Color(0xFF20243A)
private val navy = Color(0xFF25264B)
private val purple = Color(0xFF6B5CE7)
private val green = Color(0xFF159B78)
private val orange = Color(0xFFE39A32)
private val page = Color(0xFFF7F7FA)
private val gray = Color(0xFF85899A)
private enum class Tab(val title: String) { HOME("الرئيسية"), TRANSFERS("التحويلات"), STATS("الإحصائيات"), UPDATES("التحديثات"), SETTINGS("الإعدادات") }

class MainActivity : ComponentActivity() {
    private var smsPermissionGranted by mutableStateOf(false)

    private val askSms = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        smsPermissionGranted = granted
        val message = if (granted) {
            "تم تفعيل استقبال الرسائل بنجاح"
        } else {
            "لم يتم منح الإذن. لن يستطيع التطبيق استقبال رسائل التحويلات."
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshSmsPermission()
        window.statusBarColor = android.graphics.Color.rgb(37, 38, 75)
        window.navigationBarColor = android.graphics.Color.rgb(247, 247, 250)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = purple, secondary = green, background = page)) {
                MessagesApp(smsPermissionGranted) { requestSmsPermission() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshSmsPermission()
    }

    private fun refreshSmsPermission() {
        smsPermissionGranted =
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECEIVE_SMS) ==
                PackageManager.PERMISSION_GRANTED
    }

    private fun requestSmsPermission() {
        if (smsPermissionGranted) {
            Toast.makeText(this, "صلاحية استقبال الرسائل مفعّلة بالفعل", Toast.LENGTH_SHORT).show()
            return
        }

        val prefs = getSharedPreferences("restpro_messages", MODE_PRIVATE)
        val requestedBefore = prefs.getBoolean("sms_permission_requested", false)
        val shouldExplain = shouldShowRequestPermissionRationale(Manifest.permission.RECEIVE_SMS)

        if (requestedBefore && !shouldExplain) {
            Toast.makeText(
                this,
                "تم رفض الإذن سابقًا. فعّله من إعدادات التطبيق للسماح باستقبال الرسائل.",
                Toast.LENGTH_LONG
            ).show()
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.fromParts("package", packageName, null)
            })
            return
        }

        prefs.edit().putBoolean("sms_permission_requested", true).apply()
        askSms.launch(Manifest.permission.RECEIVE_SMS)
    }
}

@Composable
private fun MessagesApp(smsGranted: Boolean, requestSms: () -> Unit) {
    val context = LocalContext.current
    val pairingVm: MessagesViewModel = viewModel()
    val pairingState by pairingVm.state.collectAsState()
    val dao = remember { TransferDatabase.getInstance(context).transferDao() }
    val transfers by dao.observeAll().collectAsState(initial = emptyList())
    val prefs = remember { context.getSharedPreferences("restpro_messages", 0) }
    var tab by remember { mutableStateOf(Tab.HOME) }
    var server by remember { mutableStateOf(prefs.getString("server_url", "") ?: "") }
    var pairingCode by remember { mutableStateOf(prefs.getString("pairing_code", "") ?: "") }
    var autoSync by remember { mutableStateOf(prefs.getBoolean("auto_sync", true)) }
    var updateChecking by remember { mutableStateOf(false) }
    var updateMessage by remember { mutableStateOf("لم يتم فحص التحديثات بعد.") }
    var latestRelease by remember { mutableStateOf<AppReleaseInfo?>(null) }
    val updateRepository = remember { AppUpdateRepository() }
    val updateScope = rememberCoroutineScope()
    LaunchedEffect(server, pairingCode) { pairingVm.updateHost(server); pairingVm.updateCode(pairingCode) }
    LaunchedEffect(pairingState.pairing) {
        if (pairingState.pairing != null) {
            pairingCode = ""
            prefs.edit().remove("pairing_code").apply()
        }
    }
    val totalAmount = transfers.sumOf { it.amount.replace(",", "").toDoubleOrNull() ?: 0.0 }
    val pending = transfers.count { it.syncStatus != "SYNCED" }
    val synced = transfers.size - pending

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Scaffold(containerColor = page, bottomBar = {
            NavigationBar(containerColor = Color.White, tonalElevation = 5.dp) {
                Tab.values().forEach { item ->
                    NavigationBarItem(selected = tab == item, onClick = { tab = item },
                        icon = { Text(when (item) { Tab.HOME -> "⌂"; Tab.TRANSFERS -> "↔"; Tab.STATS -> "▥"; Tab.UPDATES -> "↻"; Tab.SETTINGS -> "⚙" }, fontSize = 21.sp) },
                        label = { Text(item.title, fontSize = 10.sp) })
                }
            }
        }) { padding ->
            when (tab) {
                Tab.HOME -> HomePage(Modifier.padding(padding), transfers, totalAmount, pending, synced, smsGranted,
                    pairingState.pairing != null, { tab = Tab.TRANSFERS }, requestSms)
                Tab.TRANSFERS -> TransfersPage(Modifier.padding(padding), transfers)
                Tab.STATS -> StatsPage(Modifier.padding(padding), transfers, totalAmount, pending, synced)
                Tab.UPDATES -> UpdatesPage(Modifier.padding(padding), BuildConfig.VERSION_NAME, updateChecking, updateMessage, latestRelease,
                    { if (!updateChecking) updateScope.launch {
                        updateChecking = true
                        updateMessage = "جاري فحص آخر إصدار..."
                        try {
                            latestRelease = updateRepository.checkLatest()
                            val latest = latestRelease
                            updateMessage = when {
                                latest == null -> "لا يوجد إصدار منشور حتى الآن."
                                AppUpdateRepository.isNewer(latest.tagName, BuildConfig.VERSION_NAME) -> "يتوفر تحديث جديد."
                                else -> "أنت تستخدم أحدث إصدار منشور."
                            }
                        } catch (error: Exception) {
                            updateMessage = error.message ?: "تعذر فحص التحديثات. حاول مرة أخرى."
                        } finally { updateChecking = false }
                    } },
                    { release ->
                        if (!context.packageManager.canRequestPackageInstalls()) {
                            Toast.makeText(context, "اسمح للتطبيق بتثبيت التحديثات من هذه الصفحة ثم اضغط تنزيل وتثبيت مرة أخرى.", Toast.LENGTH_LONG).show()
                            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                        } else {
                            updateScope.launch {
                                try {
                                    updateMessage = "جاري تنزيل التحديث والتحقق منه..."
                                    val apk = updateRepository.downloadApk(context, release)
                                    val apkUri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
                                    val installIntent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(apkUri, "application/vnd.android.package-archive")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(installIntent)
                                    updateMessage = "تم تجهيز التحديث. أكّد التثبيت في نافذة Android."
                                } catch (error: Exception) {
                                    updateMessage = error.message ?: "تعذر تنزيل التحديث."
                                    Toast.makeText(context, updateMessage, Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    })
                Tab.SETTINGS -> SettingsPage(Modifier.padding(padding), server, pairingCode, autoSync, smsGranted,
                    { server = it }, { pairingCode = it.filter(Char::isDigit).take(8) }, { autoSync = it; prefs.edit().putBoolean("auto_sync", it).apply(); if (it) PairedTransferSyncWorker.ensurePeriodicScheduled(context) else PairedTransferSyncWorker.cancelPeriodic(context) },
                    {
                        val cleanServer = server.trim().trimEnd('/')
                        val cleanCode = pairingCode.trim()
                        if (cleanServer.isBlank() || cleanCode.length != 8 || !cleanCode.all(Char::isDigit)) {
                            Toast.makeText(context, "راجع عنوان الكمبيوتر وتأكد أن كود الاقتران 8 أرقام", Toast.LENGTH_LONG).show()
                        } else {
                            prefs.edit().putString("server_url", cleanServer)
                                .putString("pairing_code", cleanCode).putBoolean("auto_sync", autoSync).apply()
                            if (autoSync) PairedTransferSyncWorker.ensurePeriodicScheduled(context) else PairedTransferSyncWorker.cancelPeriodic(context)
                            pairingVm.updateHost(cleanServer)
                            pairingVm.updateCode(cleanCode)
                            pairingVm.initiatePairing()
                            Toast.makeText(context, "بدأ طلب الاقتران. أكمل التأكيد من الهاتف والكمبيوتر.", Toast.LENGTH_LONG).show()
                        }
                    }, requestSms, {
                        prefs.edit().putString("server_url", server.trim().trimEnd('/'))
                            .putString("pairing_code", pairingCode).putBoolean("auto_sync", autoSync).apply()
                        pairingVm.syncNow()
                    }, pairingState, { pairingVm.initiatePairing() }, { pairingVm.confirmOnPhone(it) }, { pairingVm.refreshConnection() })
            }
        }
    }
}

@Composable
private fun Header() {
    Column(Modifier.fillMaxWidth().background(navy, RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp))
        .padding(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 54.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(.13f)), contentAlignment = Alignment.Center) {
                Text("R", color = Color.White, fontWeight = FontWeight.Black, fontSize = 27.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("RestPro", color = Color.White.copy(.68f), fontSize = 11.sp)
                Text("Messages", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp)
            }
            Text("التحويلات الواردة", color = Color(0xFFBDB8FF), fontSize = 11.sp)
        }
        Spacer(Modifier.height(23.dp))
        Text("متابعة تحويلاتك بسهولة", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Text("كل الرسائل المستلمة محفوظة في سجل واحد", color = Color.White.copy(.72f), fontSize = 12.sp)
    }
}

@Composable
private fun HomePage(modifier: Modifier, transfers: List<TransferEntity>, total: Double, pending: Int, synced: Int,
    smsGranted: Boolean, paired: Boolean, openTransfers: () -> Unit, requestSms: () -> Unit) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Header()
        val instaTransfers = transfers.filter { it.provider.equals("INSTAPAY", true) }
        val cashTransfers = transfers.filter { it.provider.equals("VODAFONE_CASH", true) }
        val instaTotal = instaTransfers.sumOf { it.amount.replace(",", "").toDoubleOrNull() ?: 0.0 }
        val cashTotal = cashTransfers.sumOf { it.amount.replace(",", "").toDoubleOrNull() ?: 0.0 }
        val instaPending = instaTransfers.count { it.syncStatus != "SYNCED" }
        val cashPending = cashTransfers.count { it.syncStatus != "SYNCED" }
        Column(Modifier.offset(y = (-34).dp).padding(horizontal = 16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SummaryCard("إجمالي InstaPay", money(instaTotal), instaTransfers.size.toString() + " عملية", "I", purple, Modifier.weight(1f))
                SummaryCard("إجمالي Vodafone Cash", money(cashTotal), cashTransfers.size.toString() + " عملية", "V", Color(0xFFE34C62), Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SummaryCard("عمليات InstaPay المعلقة", instaPending.toString(), "عملية لم تتم مزامنتها", "◷", purple, Modifier.weight(1f))
                SummaryCard("عمليات الكاش المعلقة", cashPending.toString(), "عملية لم تتم مزامنتها", "◷", Color(0xFFE34C62), Modifier.weight(1f))
            }
            Row(Modifier.padding(top = 21.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("أحدث التحويلات", fontSize = 17.sp, color = ink, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = openTransfers) { Text("عرض السجل") }
            }
            if (transfers.isEmpty()) EmptyState("لا توجد تحويلات حتى الآن", "عند استلام تحويل وارد، ستظهر تفاصيله هنا.")
            else transfers.take(4).forEach { TransferRow(it) }
            Spacer(Modifier.height(12.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(15.dp)) {
                    Text("حالة التطبيق", color = ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    StatusRow("استقبال الرسائل", if (smsGranted) "مفعّل" else "يحتاج إذن", smsGranted)
                    StatusRow("بيانات الاقتران", if (paired) "تم إدخالها" else "لم يكتمل الإعداد", paired)
                    StatusRow("التحويلات المعلقة", pending.toString(), pending == 0)
                    if (!smsGranted) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = requestSms, modifier = Modifier.fillMaxWidth()) { Text("تفعيل استقبال الرسائل") }
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
        }
    }
}

@Composable
private fun BrandMark(provider: String, size: androidx.compose.ui.unit.Dp = 38.dp) {
    val insta = provider.equals("INSTAPAY", true) || provider.equals("InstaPay", true)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Image(
            painter = painterResource(if (insta) R.drawable.instapay_brand_mark else R.drawable.vodafone_cash_brand_mark),
            contentDescription = if (insta) "InstaPay logo" else "Vodafone Cash logo",
            modifier = Modifier.size(size)
        )
        if (insta) {
            Text(
                "INSTAPAY",
                color = Color(0xFF552080),
                fontSize = (size.value * .34f).sp,
                fontWeight = FontWeight.Black,
                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                maxLines = 1
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy((-3).dp)) {
                Text("vodafone", color = Color(0xFFE60000), fontSize = (size.value * .34f).sp,
                    fontWeight = FontWeight.Bold, maxLines = 1)
                Text("cash", color = Color(0xFFE60000), fontSize = (size.value * .30f).sp,
                    fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun BrandTitle(provider: String, subtitle: String? = null) {
    Column {
        BrandMark(provider, 40.dp)
        if (subtitle != null) Text(subtitle, color = gray, fontSize = 10.sp)
    }
}

@Composable
private fun SummaryCard(title: String, value: String, note: String, symbol: String, accent: Color, modifier: Modifier) {
    val insta = title.contains("InstaPay", true)
    val cash = title.contains("Vodafone", true) || title.contains("الكاش")
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(17.dp), elevation = CardDefaults.cardElevation(1.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (insta || cash) BrandMark(if (insta) "INSTAPAY" else "VODAFONE_CASH", 34.dp)
                else Box(Modifier.size(31.dp).clip(RoundedCornerShape(10.dp)).background(accent.copy(.12f)), contentAlignment = Alignment.Center) {
                    Text(symbol, color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(7.dp))
                Text(title, color = gray, fontSize = 10.sp, lineHeight = 14.sp)
            }
            Spacer(Modifier.height(12.dp))
            Text(value, color = ink, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Text(note, color = gray, fontSize = 10.sp)
        }
    }
}

@Composable
private fun TransfersPage(modifier: Modifier, transfers: List<TransferEntity>) {
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 18.dp)) {
        Text("سجل التحويلات", color = ink, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Text("كل التحويلات الواردة في قائمة واحدة", color = gray, fontSize = 12.sp)
        Spacer(Modifier.height(16.dp))
        if (transfers.isEmpty()) EmptyState("السجل فارغ", "ستظهر هنا كل عملية واردة يتعرف عليها التطبيق.")
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) { items(transfers, key = { it.id }) { TransferRow(it) } }
    }
}

@Composable
private fun TransferRow(item: TransferEntity) {
    val insta = item.provider.equals("INSTAPAY", true)
    val provider = if (insta) "InstaPay" else "Vodafone Cash"
    val accent = if (insta) purple else Color(0xFFE34C62)
    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            BrandMark(if (insta) "INSTAPAY" else "VODAFONE_CASH", 42.dp)
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(item.senderName.ifBlank { item.senderPhone.ifBlank { "اسم المرسل غير متاح" } }, color = ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(3.dp))
                Text(provider + "  •  " + item.transactionDate + " " + item.transactionTime, color = gray, fontSize = 9.sp)
                if (item.transactionId.isNotBlank()) Text("رقم العملية: " + item.transactionId, color = gray, fontSize = 9.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(item.amount + " ج.م", color = green, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(if (item.syncStatus == "SYNCED") "تم الإرسال" else "بانتظار الإرسال",
                    color = if (item.syncStatus == "SYNCED") green else orange, fontSize = 9.sp)
            }
        }
    }
}

@Composable
private fun StatsPage(modifier: Modifier, transfers: List<TransferEntity>, total: Double, pending: Int, synced: Int) {
    val instaTransfers = transfers.filter { it.provider.equals("INSTAPAY", true) }
    val cashTransfers = transfers.filter { it.provider.equals("VODAFONE_CASH", true) }
    val instaTotal = instaTransfers.sumOf { it.amount.replace(",", "").toDoubleOrNull() ?: 0.0 }
    val cashTotal = cashTransfers.sumOf { it.amount.replace(",", "").toDoubleOrNull() ?: 0.0 }
    val instaPending = instaTransfers.count { it.syncStatus != "SYNCED" }
    val cashPending = cashTransfers.count { it.syncStatus != "SYNCED" }
    val instaSynced = instaTransfers.size - instaPending
    val cashSynced = cashTransfers.size - cashPending
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("إحصائيات التحويلات", color = ink, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Text("كل وسيلة تحويل لها إجماليها وعملياتها بشكل مستقل", color = gray, fontSize = 12.sp)
        Spacer(Modifier.height(17.dp))
        BrandTitle("INSTAPAY", "إحصائيات التحويلات الواردة")
        Spacer(Modifier.height(8.dp))
        SummaryCard("إجمالي مبالغ InstaPay", money(instaTotal), instaTransfers.size.toString() + " عملية", "I", purple, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SummaryCard("معلق", instaPending.toString(), "عملية", "◷", orange, Modifier.weight(1f))
            SummaryCard("تمت مزامنته", instaSynced.toString(), "عملية", "✓", green, Modifier.weight(1f))
        }
        Spacer(Modifier.height(18.dp))
        BrandTitle("VODAFONE_CASH", "إحصائيات التحويلات الواردة")
        Spacer(Modifier.height(8.dp))
        SummaryCard("إجمالي مبالغ Vodafone Cash", money(cashTotal), cashTransfers.size.toString() + " عملية", "V", Color(0xFFE34C62), Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SummaryCard("معلق", cashPending.toString(), "عملية", "◷", orange, Modifier.weight(1f))
            SummaryCard("تمت مزامنته", cashSynced.toString(), "عملية", "✓", green, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SettingsPage(modifier: Modifier, server: String, code: String, auto: Boolean, smsGranted: Boolean,
    onServer: (String) -> Unit, onCode: (String) -> Unit, onAuto: (Boolean) -> Unit,
    save: () -> Unit, requestSms: () -> Unit, syncNow: () -> Unit, pairingState: MessagesUiState,
    startPairing: () -> Unit, confirmPairing: (Boolean) -> Unit, refreshPairing: () -> Unit) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("الإعدادات", color = ink, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Text("ربط التطبيق ببرنامج RestPro على الكمبيوتر", color = gray, fontSize = 12.sp)
        Spacer(Modifier.height(17.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text("اقتران الكمبيوتر", color = ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("اكتب عنوان الكمبيوتر وكود الاقتران الظاهر داخل RestPro Desktop.", color = gray, fontSize = 11.sp)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(value = server, onValueChange = onServer, modifier = Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text("عنوان الكمبيوتر (IP والمنفذ)") },
                    placeholder = { Text("https://192.168.1.10:8765") })
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(value = code, onValueChange = onCode, modifier = Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text("كود الاقتران — 8 أرقام") }, placeholder = { Text("00000000") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    leadingIcon = { Text("⌁", color = purple, fontSize = 20.sp) })
                Text(code.length.toString() + "/8 أرقام", color = if (code.length == 8) green else gray,
                    fontSize = 10.sp, modifier = Modifier.align(Alignment.End))
            }
        }
        Spacer(Modifier.height(11.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("المزامنة التلقائية", color = ink, fontWeight = FontWeight.Bold)
                    Text("إرسال التحويلات الواردة وإعادة المحاولة عند عودة الاتصال", color = gray, fontSize = 10.sp)
                }
                Switch(checked = auto, onCheckedChange = onAuto)
            }
        }
        Spacer(Modifier.height(11.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text("صلاحيات الهاتف", color = ink, fontWeight = FontWeight.Bold)
                StatusRow("استقبال الرسائل القصيرة", if (smsGranted) "مفعّل" else "غير مفعّل", smsGranted)
                if (!smsGranted) OutlinedButton(onClick = requestSms, modifier = Modifier.fillMaxWidth()) { Text("منح صلاحية استقبال الرسائل") }
            }
        }
        Spacer(Modifier.height(15.dp))
        Button(onClick = save, enabled = server.isNotBlank() && code.length == 8 && !pairingState.busy && pairingState.pairing == null && pairingState.activeSession == null,
            modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(13.dp)) { Text(if (pairingState.busy) "جارٍ تنفيذ الاقتران..." else "بدء الاقتران") }
        if (pairingState.activeSession != null) {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(top = 10.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("كود التحقق", color = gray, fontSize = 12.sp)
                    Text(pairingState.activeSession!!.verificationCode, color = purple, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp)
                    Text("راجع الكود الظاهر على الكمبيوتر ثم أكّد من الهاتف.", color = gray, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { confirmPairing(true) }, enabled = !pairingState.busy, modifier = Modifier.weight(1f)) { Text("تأكيد") }
                        OutlinedButton(onClick = { confirmPairing(false) }, enabled = !pairingState.busy, modifier = Modifier.weight(1f)) { Text("رفض") }
                    }
                }
            }
        }
        if (pairingState.pairing != null) {
            StatusRow("اقتران الكمبيوتر", if (pairingState.connected) "متصل" else "تم الاقتران - غير متصل", pairingState.connected)
            OutlinedButton(onClick = refreshPairing, enabled = !pairingState.busy, modifier = Modifier.fillMaxWidth()) { Text("فحص اتصال الكمبيوتر") }
        }
        pairingState.error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp) }
        pairingState.status?.let { Text(it, color = purple, fontSize = 11.sp) }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = syncNow, enabled = server.isNotBlank() && code.length == 8,
            modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(13.dp)) { Text("مزامنة التحويلات الآن") }
        Spacer(Modifier.height(14.dp))
        Text("إتمام الاقتران والتحقق من الكود يتطلب تفعيل خدمة الاقتران المقابلة داخل RestPro Desktop.", color = gray, fontSize = 10.sp, lineHeight = 15.sp)
        Spacer(Modifier.height(20.dp))
    }
}

 
@Composable
private fun UpdatesPage(
    modifier: Modifier,
    currentVersion: String,
    checking: Boolean,
    message: String,
    release: AppReleaseInfo?,
    checkUpdates: () -> Unit,
    installUpdate: (AppReleaseInfo) -> Unit
) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("تحديثات التطبيق", color = ink, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Text("التحديث اختياري، ولن يتم تثبيته دون اختيارك.", color = gray, fontSize = 12.sp)
        Spacer(Modifier.height(16.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("الإصدار الحالي", color = gray, fontSize = 11.sp)
                Text(currentVersion, color = ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Text(message, color = purple, fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                Button(onClick = checkUpdates, enabled = !checking, modifier = Modifier.fillMaxWidth()) {
                    Text(if (checking) "جاري الفحص..." else "فحص وجود تحديث")
                }
            }
        }
        if (release != null) {
            Spacer(Modifier.height(12.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("آخر إصدار: " + release.releaseName, color = ink, fontWeight = FontWeight.Bold)
                    Text(release.tagName, color = gray, fontSize = 11.sp)
                    if (release.notes.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text("تفاصيل التحديث", color = ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(release.notes.take(2500), color = gray, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { if (release.apkUrl != null) installUpdate(release) else installUpdate(release) },
                        enabled = release.apkUrl != null, modifier = Modifier.fillMaxWidth()) {
                        Text("تنزيل وتثبيت التحديث")
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("بعد تنزيل ملف APK، سيطلب Android موافقتك على التثبيت. لا تحذف التطبيق الحالي؛ التحديث المتوافق يحافظ على بياناتك واقترانك.", color = gray, fontSize = 11.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun StatusRow(label: String, value: String, good: Boolean) {
    Row(Modifier.fillMaxWidth().padding(top = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(if (good) green else orange))
        Spacer(Modifier.width(8.dp))
        Text(label, color = gray, fontSize = 11.sp, modifier = Modifier.weight(1f))
        Text(value, color = if (good) green else orange, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun EmptyState(title: String, description: String) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(17.dp)) {
        Column(Modifier.fillMaxWidth().padding(25.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("↔", color = purple, fontSize = 30.sp)
            Spacer(Modifier.height(7.dp))
            Text(title, color = ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(description, color = gray, fontSize = 11.sp)
        }
    }
}

private fun money(value: Double): String = String.format(java.util.Locale.US, "%,.2f", value)
