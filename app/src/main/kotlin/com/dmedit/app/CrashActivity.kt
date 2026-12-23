package com.dmedit.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.dmedit.app.ui.theme.DmeditTheme
import com.dmedit.core.shell.AppLocaleHolder
import com.dmedit.core.shell.bi

class CrashActivity : ComponentActivity() {
    @OptIn(ExperimentalLayoutApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val logText = intent.getStringExtra(EXTRA_CRASH_LOG).orEmpty()
        val logPath = intent.getStringExtra(EXTRA_LOG_PATH).orEmpty()

        setContent {
            val lang = AppLocaleHolder.current
            DmeditTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .safeDrawingPadding()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            bi("npdmVNEditor gặp sự cố ngoài ý muốn!", "npdmVNEditor encountered an unexpected error!", lang),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            bi("Đường dẫn nhật ký: $logPath", "Log file path: $logPath", lang),
                            style = MaterialTheme.typography.bodySmall
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Button(onClick = {
                                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("npdmVNEditor_crash_log", logText))
                            }) { Text(bi("Sao chép Log", "Copy Log", lang)) }
                            OutlinedButton(onClick = {
                                startActivity(Intent(this@CrashActivity, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                })
                                finish()
                            }) { Text(bi("Khởi động lại", "Restart App", lang)) }
                        }
                        Surface(
                            tonalElevation = 2.dp,
                            modifier = Modifier.fillMaxWidth().weight(1f)
                        ) {
                            Text(
                                text = logText,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.padding(10.dp).verticalScroll(rememberScrollState())
                            )
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_CRASH_LOG = "extra_crash_log"
        const val EXTRA_LOG_PATH = "extra_log_path"
    }
}
