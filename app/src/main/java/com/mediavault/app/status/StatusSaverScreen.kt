package com.mediavault.app.status

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.mediavault.app.ui.theme.EmeraldGreen
import kotlinx.coroutines.launch

@Composable
fun StatusSaverScreen(
    onPlayStatusUri: (uri: Uri, title: String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isBusiness by remember { mutableStateOf(false) }
    var mediaTab by remember { mutableIntStateOf(0) } // 0 = Images, 1 = Videos
    var treeUri by remember(isBusiness) {
        mutableStateOf(WhatsAppStatusRepository.getSavedTreeUri(context, isBusiness))
    }
    var statuses by remember { mutableStateOf<List<StatusItem>>(emptyList()) }
    var refreshTrigger by remember { mutableIntStateOf(0) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data
            if (uri != null) {
                WhatsAppStatusRepository.saveTreeUri(context, uri, isBusiness)
                treeUri = uri
                refreshTrigger++
            }
        }
    }

    LaunchedEffect(treeUri, refreshTrigger) {
        val currentTree = treeUri
        statuses = if (currentTree != null) {
            WhatsAppStatusRepository.loadStatuses(context, currentTree)
        } else {
            emptyList()
        }
    }

    val filtered = remember(statuses, mediaTab) {
        statuses.filter { if (mediaTab == 0) !it.isVideo else it.isVideo }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Status Saver",
                style = MaterialTheme.typography.headlineSmall
            )
            if (treeUri != null) {
                IconButton(onClick = { refreshTrigger++ }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Statuses")
                }
            }
        }

        // WhatsApp vs WhatsApp Business toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilterChip(
                selected = !isBusiness,
                onClick = { isBusiness = false },
                label = { Text("WhatsApp") }
            )
            FilterChip(
                selected = isBusiness,
                onClick = { isBusiness = true },
                label = { Text("WA Business") }
            )
        }

        if (treeUri == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(28.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(EmeraldGreen.copy(alpha = 0.16f))
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = EmeraldGreen,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Grant .Statuses Folder Access",
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Tap below and press \"Use this folder\" to view and save ${if (isBusiness) "WhatsApp Business" else "WhatsApp"} photo & video statuses.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(
                        onClick = {
                            folderPickerLauncher.launch(
                                WhatsAppStatusRepository.buildOpenDocumentTreeIntent(isBusiness)
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldGreen),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Grant Status Access", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        } else {
            TabRow(
                selectedTabIndex = mediaTab,
                containerColor = MaterialTheme.colorScheme.background,
                contentColor = EmeraldGreen
            ) {
                Tab(
                    selected = mediaTab == 0,
                    onClick = { mediaTab = 0 },
                    text = { Text("Photos (${statuses.count { !it.isVideo }})", fontWeight = FontWeight.SemiBold) }
                )
                Tab(
                    selected = mediaTab == 1,
                    onClick = { mediaTab = 1 },
                    text = { Text("Videos (${statuses.count { it.isVideo }})", fontWeight = FontWeight.SemiBold) }
                )
            }

            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No statuses found. View a status in WhatsApp first, then tap Refresh.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(28.dp)
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filtered, key = { it.uri.toString() }) { item ->
                        StatusCard(
                            item = item,
                            onClick = {
                                if (item.isVideo) {
                                    onPlayStatusUri(item.uri, item.name)
                                }
                            },
                            onSave = {
                                scope.launch {
                                    val res = WhatsAppStatusRepository.saveStatusToGallery(context, item)
                                    val msg = res.getOrElse { "Save failed: ${it.localizedMessage}" }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            onShare = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = if (item.isVideo) "video/*" else "image/*"
                                    putExtra(Intent.EXTRA_STREAM, item.uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share status"))
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusCard(
    item: StatusItem,
    onClick: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.85f)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                AsyncImage(
                    model = item.uri,
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
                if (item.isVideo) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.6f))
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Play",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                IconButton(onClick = onSave, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "Save to Gallery",
                        tint = EmeraldGreen
                    )
                }
                IconButton(onClick = onShare, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "Share"
                    )
                }
            }
        }
    }
}
