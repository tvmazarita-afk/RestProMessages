package com.restpro.messages

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private val smsPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var granted by remember {
                    mutableStateOf(
                        ContextCompat.checkSelfPermission(
                            this, Manifest.permission.RECEIVE_SMS
                        ) == PackageManager.PERMISSION_GRANTED
                    )
                }
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text("RestPro Messages", style = MaterialTheme.typography.headlineMedium)
                        Text("تطبيق مستقل لاستقبال وتحليل تحويلات Vodafone Cash وInstaPay.")
                        Text(if (granted) "صلاحية استقبال الرسائل مفعّلة" else "صلاحية استقبال الرسائل غير مفعّلة")
                        Button(onClick = {
                            smsPermissionLauncher.launch(Manifest.permission.RECEIVE_SMS)
                        }) {
                            Text("تفعيل استقبال الرسائل")
                        }
                        Button(onClick = {
                            granted = ContextCompat.checkSelfPermission(
                                this@MainActivity, Manifest.permission.RECEIVE_SMS
                            ) == PackageManager.PERMISSION_GRANTED
                        }) {
                            Text("تحديث حالة الصلاحية")
                        }
                        Text("هذه نسخة تأسيسية: حفظ الرسائل والتحليل قيد الإعداد، ولا ترسل أي بيانات إلى الكمبيوتر حاليًا.")
                    }
                }
            }
        }
    }
}
