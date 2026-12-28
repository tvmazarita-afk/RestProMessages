
package com.restpro.messages

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import com.restpro.messages.data.local.TransferDatabase
import com.restpro.messages.data.local.TransferEntity

private val SafeGuardNavy = Color(0xFF14243A)
private val SafeGuardBlue = Color(0xFF4779ED)
private val SafeGuardGreen = Color(0xFF21B88A)
private val PageBackground = Color(0xFFF3F6FB)
private val CardBackground = Color(0xFFFFFFFF)
private val TextDark = Color(0xFF182235)
private val TextMuted = Color(0xFF718096)
private val BorderColor = Color(0xFFE7EDF5)

class MainActivity : ComponentActivity() {

    private val smsPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) {
            // Permission status is refreshed when the user checks again.
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = AndroidColor.rgb(20, 36, 58)
        window.navigationBarColor = AndroidColor.rgb(243, 246, 251)

        setContent {
            MaterialTheme {
                SafeGuardMessagesScreen(
                    hasSmsPermission = {
                        ContextCompat.checkSelfPermission(
                            this,
                            Manifest.permission.RECEIVE_SMS
                        ) == PackageManager.PERMISSION_GRANTED
                    },
                    requestSmsPermission = {
                        smsPermissionLauncher.launch(
                            Manifest.permission.RECEIVE_SMS
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun SafeGuardMessagesScreen(
    hasSmsPermission: () -> Boolean,
    requestSmsPermission: () -> Unit
) {
    val context = LocalContext.current

    val database = remember {
        TransferDatabase.getInstance(context)
    }

    val transfers by database.transferDao()
        .observeAll()
        .collectAsState(initial = emptyList())

    val latestTransfer = transfers.firstOrNull()

    var permissionGranted by remember {
        mutableStateOf(hasSmsPermission())
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = PageBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {

            // SafeGuard identity header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        SafeGuardNavy,
                        RoundedCornerShape(
                            bottomStart = 26.dp,
                            bottomEnd = 26.dp
                        )
                    )
                    .padding(top = 28.dp, bottom = 34.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(66.dp)
                        .clip(RoundedCornerShape(19.dp))
                        .background(Color.White.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "S",
                        color = Color.White,
                        fontSize = 38.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    "SafeGuard Messages",
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.height(5.dp))

                Text(
                    "إدارة واستقبال التحويلات",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 14.sp
                )
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .offset(y = (-20).dp),
                shape = RoundedCornerShape(23.dp),
                colors = CardDefaults.cardColors(
                    containerColor = CardBackground
                ),
                elevation = CardDefaults.cardElevation(3.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {

                    Box(
                        modifier = Modifier
                            .size(88.dp)
                            .clip(CircleShape)
                            .background(
                                SafeGuardGreen.copy(alpha = 0.12f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(65.dp)
                                .clip(CircleShape)
                                .background(SafeGuardGreen),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "✓",
                                color = Color.White,
                                fontSize = 40.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(Modifier.height(15.dp))

                    Text(
                        if (latestTransfer != null)
                            "تم استقبال تحويل"
                        else
                            "استقبال التحويلات",
                        color = TextDark,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(Modifier.height(7.dp))

                    Text(
                        if (latestTransfer != null)
                            "أحدث عملية محفوظة على الهاتف"
                        else
                            "ستظهر تفاصيل التحويل الوارد هنا فور التعرف عليه",
                        color = TextMuted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 21.sp
                    )

                    Spacer(Modifier.height(22.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(15.dp))
                            .background(PageBackground)
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {

                        DetailRow(
                            "المبلغ الوارد",
                            latestTransfer?.let {
                                "${it.amount} جنيه"
                            } ?: "لا توجد عمليات"
                        )

                        HorizontalDivider(color = BorderColor)

                        DetailRow(
                            "رقم العملية",
                            latestTransfer?.transactionId ?: "—"
                        )

                        HorizontalDivider(color = BorderColor)

                        DetailRow(
                            "نوع التحويل",
                            latestTransfer?.let {
                                when (it.provider) {
                                    "VODAFONE_CASH" -> "Vodafone Cash"
                                    "INSTAPAY" -> "InstaPay"
                                    else -> it.provider
                                }
                            } ?: "—"
                        )

                        HorizontalDivider(color = BorderColor)

                        DetailRow(
                            "اسم المرسل",
                            latestTransfer?.senderName
                                ?.takeIf { it.isNotBlank() } ?: "—"
                        )

                        HorizontalDivider(color = BorderColor)

                        DetailRow(
                            "تاريخ ووقت العملية",
                            latestTransfer?.let {
                                listOf(
                                    it.transactionDate,
                                    it.transactionTime
                                )
                                    .filter { value -> value.isNotBlank() }
                                    .joinToString(" - ")
                                    .ifBlank { "—" }
                            } ?: "—"
                        )

                        HorizontalDivider(color = BorderColor)

                        DetailRow(
                            "عدد العمليات المحفوظة",
                            transfers.size.toString()
                        )
                    }

                    Spacer(Modifier.height(20.dp))

                    Button(
                        onClick = {
                            permissionGranted = hasSmsPermission()
                            if (!permissionGranted) {
                                requestSmsPermission()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SafeGuardBlue
                        )
                    ) {
                        Text(
                            if (permissionGranted)
                                "تحديث حالة الاستقبال"
                            else
                                "تفعيل استقبال الرسائل",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    Text(
                        if (permissionGranted)
                            "صلاحية استقبال الرسائل مفعّلة"
                        else
                            "يجب تفعيل صلاحية استقبال الرسائل",
                        color = if (permissionGranted)
                            SafeGuardGreen else TextMuted,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = 18.dp,
                        end = 18.dp,
                        bottom = 24.dp
                    ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                HorizontalDivider(color = BorderColor)

                Spacer(Modifier.height(14.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(SafeGuardBlue)
                    )

                    Spacer(Modifier.width(8.dp))

                    Text(
                        "في انتظار ربط الكمبيوتر بنظام SafeGuard",
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    "SafeGuard Messages",
                    color = SafeGuardNavy,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = TextMuted,
            fontSize = 13.sp
        )

        Text(
            value,
            color = TextDark,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
