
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

private val RestProBlue = Color(0xFF263B70)
private val RestProAccent = Color(0xFF3975C6)
private val RestProGreen = Color(0xFF20A45A)
private val PageBackground = Color(0xFFF3F5F9)
private val TextDark = Color(0xFF202938)
private val TextMuted = Color(0xFF687386)
private val CardBackground = Color.White

class MainActivity : ComponentActivity() {

    private val smsPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = AndroidColor.rgb(38, 59, 112)
        window.navigationBarColor = AndroidColor.rgb(243, 245, 249)

        setContent {
            RestProMessagesScreen(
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

@Composable
private fun RestProMessagesScreen(
    hasSmsPermission: () -> Boolean,
    requestSmsPermission: () -> Unit
) {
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

            // RestPro header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        RestProBlue,
                        RoundedCornerShape(
                            bottomStart = 28.dp,
                            bottomEnd = 28.dp
                        )
                    )
                    .padding(top = 30.dp, bottom = 34.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "R",
                        color = Color.White,
                        fontSize = 38.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    "RestPro Messages",
                    color = Color.White,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.height(5.dp))

                Text(
                    "نظام استقبال التحويلات",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 15.sp
                )
            }

            // Main receipt-style card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .offset(y = (-20).dp),
                shape = RoundedCornerShape(24.dp),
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
                            .size(94.dp)
                            .clip(CircleShape)
                            .background(RestProGreen.copy(alpha = 0.10f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(RestProGreen),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "✓",
                                color = Color.White,
                                fontSize = 43.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Text(
                        "جاهز لاستقبال التحويلات",
                        color = TextDark,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(8.dp))

                    Text(
                        "ستظهر تفاصيل العملية هنا فور استقبالها والتعرف عليها",
                        color = TextMuted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 21.sp
                    )

                    Spacer(Modifier.height(22.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(PageBackground)
                            .padding(15.dp)
                    ) {
                        DetailRow("المبلغ الوارد", "—")
                        DetailRow("رقم العملية", "—")
                        DetailRow("نوع التحويل", "بانتظار عملية")
                        DetailRow("اسم المرسل", "—")
                        DetailRow("الوقت", "—")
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
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RestProAccent
                        )
                    ) {
                        Text(
                            if (permissionGranted)
                                "تحديث حالة الاستقبال"
                            else
                                "تفعيل استقبال الرسائل",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    Text(
                        if (permissionGranted)
                            "صلاحية استقبال الرسائل مفعّلة"
                        else
                            "استقبال التحويلات يحتاج إلى تفعيل الصلاحية",
                        color = if (permissionGranted)
                            RestProGreen else TextMuted,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Connection status
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Box(
                        Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(RestProAccent)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        "في انتظار ربط الكمبيوتر بنظام RestPro",
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    "RestPro • Messages",
                    color = RestProBlue,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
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
            .padding(vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = TextMuted,
            fontSize = 14.sp
        )
        Text(
            value,
            color = TextDark,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
