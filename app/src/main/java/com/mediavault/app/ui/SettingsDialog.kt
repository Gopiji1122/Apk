package com.mediavault.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mediavault.app.browser.CookieHelper
import com.mediavault.app.ui.theme.CrimsonRed
import com.mediavault.app.ui.theme.EmeraldGreen
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsDialog(
    darkTheme: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isUpdating by remember { mutableStateOf(false) }
    var updateStatus by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        title = { Text("MediaVault Settings", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("AMOLED Dark Theme", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(
                            "Pure black minimal UI",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = darkTheme, onCheckedChange = onToggleDarkTheme)
                }

                HorizontalDivider()

                Text("Extractor Engine (yt-dlp)", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    "Keep yt-dlp updated so YouTube, Instagram, and Facebook downloads always work.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = {
                        if (isUpdating) return@Button
                        isUpdating = true
                        updateStatus = "Checking for latest yt-dlp..."
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching {
                                    YoutubeDL.getInstance().updateYoutubeDL(
                                        context,
                                        YoutubeDL.UpdateChannel.NIGHTLY
                                    )
                                }
                            }
                            isUpdating = false
                            updateStatus = result.fold(
                                onSuccess = { status ->
                                    when (status) {
                                        YoutubeDL.UpdateStatus.DONE -> "Updated to latest yt-dlp!"
                                        YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "Already up to date."
                                        else -> "Update check finished."
                                    }
                                },
                                onFailure = { "Update failed: ${it.localizedMessage}" }
                            )
                        }
                    },
                    enabled = !isUpdating,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldGreen),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isUpdating) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Text("Update yt-dlp Engine", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }

                if (!updateStatus.isNullOrBlank()) {
                    Text(
                        text = updateStatus.orEmpty(),
                        fontSize = 12.sp,
                        color = EmeraldGreen
                    )
                }

                HorizontalDivider()

                OutlinedButton(
                    onClick = {
                        CookieHelper.clearAllCookies()
                        Toast.makeText(context, "Browser cookies & logins cleared", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Clear Browser Cookies & Logins", color = CrimsonRed)
                }

                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Downloads save to: /Download/MediaVault",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", fontWeight = FontWeight.Bold)
            }
        }
    )
}
