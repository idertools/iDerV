package com.example

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ServerManagerScreen(
    isServiceRunning: Boolean,
    localIp: String?
) {
    val context = LocalContext.current
    var sectionIndex by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = "Files & Database",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Kelola file web dan data SQLite server HP tanpa Termux",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = sectionIndex == 0,
                onClick = { sectionIndex = 0 },
                label = { Text("Web Files") },
                leadingIcon = { Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("manager_tab_files")
            )
            FilterChip(
                selected = sectionIndex == 1,
                onClick = { sectionIndex = 1 },
                label = { Text("Database SQLite") },
                leadingIcon = { Icon(Icons.Outlined.Storage, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("manager_tab_db")
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (sectionIndex == 0) {
            WebFilesSection(
                isServiceRunning = isServiceRunning,
                localIp = localIp,
                context = context
            )
        } else {
            DatabaseSection(context = context)
        }
    }
}

@Composable
private fun WebFilesSection(
    isServiceRunning: Boolean,
    localIp: String?,
    context: android.content.Context
) {
    val scope = rememberCoroutineScope()
    val revision by WebWorkspaceManager.filesRevision.collectAsStateWithLifecycle()
    val activePort by GatewayConfigManager.activeBoundPort.collectAsStateWithLifecycle()
    val preferredPort by GatewayConfigManager.preferredPort.collectAsStateWithLifecycle()
    val effectivePort = activePort ?: preferredPort

    var files by remember { mutableStateOf<List<WorkspaceEntry>>(emptyList()) }
    var editingPath by remember { mutableStateOf<String?>(null) }
    var editingContent by remember { mutableStateOf("") }
    var showCreateDialog by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<WorkspaceEntry?>(null) }

    LaunchedEffect(revision) {
        files = withContext(Dispatchers.IO) {
            WebWorkspaceManager.listAllFilesRecursive(context)
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    WebWorkspaceManager.importFromUri(context, uri)
                }
                res.fold(
                    onSuccess = { entry ->
                        Toast.makeText(context, "Diimpor: ${entry.relativePath}", Toast.LENGTH_SHORT).show()
                    },
                    onFailure = { err ->
                        Toast.makeText(context, err.message ?: "Gagal impor file", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { showCreateDialog = true },
                modifier = Modifier
                    .weight(1f)
                    .testTag("create_web_file_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Buat File", maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("import_web_file_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Import", maxLines = 1, softWrap = false)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Ketuk ikon pensil untuk edit file teks, ikon browser untuk membuka halaman di Wi-Fi, atau ikon tempat sampah untuk menghapus.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(10.dp))

        if (files.isEmpty()) {
            EmptyStateBox(
                icon = Icons.Outlined.Folder,
                title = "Folder web kosong",
                subtitle = "Ketuk 'Buat File' atau 'Import' untuk menambahkan halaman HTML/CSS/JS."
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(files, key = { it.relativePath }) { entry ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !entry.isDirectory) {
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        WebWorkspaceManager.readTextFile(context, entry.relativePath)
                                    }
                                    res.fold(
                                        onSuccess = { text ->
                                            editingPath = entry.relativePath
                                            editingContent = text
                                        },
                                        onFailure = { err ->
                                            Toast.makeText(context, err.message ?: "Tidak bisa dibuka sebagai teks", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
                            },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = CardWhite)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (entry.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.relativePath,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (entry.isDirectory) "Folder" else "${formatFileSize(entry.sizeBytes)} • /web/${entry.relativePath}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!entry.isDirectory) {
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            val res = withContext(Dispatchers.IO) {
                                                WebWorkspaceManager.readTextFile(context, entry.relativePath)
                                            }
                                            res.fold(
                                                onSuccess = { text ->
                                                    editingPath = entry.relativePath
                                                    editingContent = text
                                                },
                                                onFailure = { err ->
                                                    Toast.makeText(context, err.message ?: "Tidak bisa dibuka sebagai teks", Toast.LENGTH_SHORT).show()
                                                }
                                            )
                                        }
                                    },
                                    modifier = Modifier.testTag("edit_file_${entry.name}")
                                ) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = "Edit File",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            if (!entry.isDirectory && isServiceRunning && !localIp.isNullOrBlank()) {
                                IconButton(
                                    onClick = {
                                        val url = "http://$localIp:$effectivePort/web/${entry.relativePath}"
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                        }
                                    },
                                    modifier = Modifier.testTag("open_file_${entry.name}")
                                ) {
                                    Icon(
                                        Icons.Default.OpenInBrowser,
                                        contentDescription = "Buka di Browser",
                                        tint = ButtonActiveGreenDark,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = { deleteTarget = entry },
                                modifier = Modifier.testTag("delete_file_${entry.name}")
                            ) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = "Hapus",
                                    tint = Color(0xFFB91C1C),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        FileEditorDialog(
            title = "Buat File Web Baru",
            initialName = "halo.html",
            initialContent = "<!DOCTYPE html>\n<html><body><h1>Halo dari Server HP!</h1></body></html>",
            nameEditable = true,
            onDismiss = { showCreateDialog = false },
            onSave = { name, content ->
                scope.launch {
                    val res = withContext(Dispatchers.IO) {
                        WebWorkspaceManager.writeTextFile(context, name, content)
                    }
                    res.fold(
                        onSuccess = {
                            showCreateDialog = false
                            Toast.makeText(context, "Tersimpan: ${it.relativePath}", Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { Toast.makeText(context, it.message ?: "Gagal menyimpan", Toast.LENGTH_SHORT).show() }
                    )
                }
            }
        )
    }

    editingPath?.let { path ->
        FileEditorDialog(
            title = "Edit: $path",
            initialName = path,
            initialContent = editingContent,
            nameEditable = false,
            onDismiss = { editingPath = null },
            onSave = { _, content ->
                scope.launch {
                    val res = withContext(Dispatchers.IO) {
                        WebWorkspaceManager.writeTextFile(context, path, content)
                    }
                    res.fold(
                        onSuccess = {
                            editingPath = null
                            Toast.makeText(context, "File diperbarui!", Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { Toast.makeText(context, it.message ?: "Gagal menyimpan", Toast.LENGTH_SHORT).show() }
                    )
                }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Hapus ${target.name}?", fontWeight = FontWeight.Bold) },
            text = { Text("File '${target.relativePath}' akan dihapus dari server web HP.") },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                WebWorkspaceManager.deleteEntry(context, target.relativePath)
                            }
                            deleteTarget = null
                            Toast.makeText(context, "Dihapus.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                ) { Text("Hapus") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Batal") } }
        )
    }
}

@Composable
private fun DatabaseSection(context: android.content.Context) {
    val scope = rememberCoroutineScope()
    val repo = remember(context) { KvRepository.getInstance(context) }
    val records by repo.records.collectAsStateWithLifecycle(initialValue = emptyList())

    var showAddDialog by remember { mutableStateOf(false) }
    var editingRecord by remember { mutableStateOf<KvRecord?>(null) }
    var deleteRecord by remember { mutableStateOf<KvRecord?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Button(
            onClick = { showAddDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("add_db_record_button"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Tambah Data SQLite")
        }

        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFFEFF6FF))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                text = "REST API: GET/POST /api/db  |  DELETE /api/db/<key>\n(Gunakan header Authorization: Bearer <token>)",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = Color(0xFF1E3A8A)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "Ketuk ikon pensil untuk mengubah isi data, salin untuk menyalin nilai, atau tempat sampah untuk menghapus.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(10.dp))

        if (records.isEmpty()) {
            EmptyStateBox(
                icon = Icons.Outlined.Storage,
                title = "Database masih kosong",
                subtitle = "Tambahkan data key-value di sini, lewat Console ('db set'), atau kirim POST /api/db dari web/bot."
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(records, key = { it.recordKey }) { rec ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { editingRecord = rec },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = CardWhite)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = rec.recordKey,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = rec.recordValue,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { editingRecord = rec },
                                modifier = Modifier.testTag("edit_db_${rec.recordKey}")
                            ) {
                                Icon(
                                    Icons.Default.Edit,
                                    contentDescription = "Edit data",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            CopyButton(
                                textToCopy = rec.recordValue,
                                toastMessage = "Nilai disalin!",
                                testTag = "copy_db_${rec.recordKey}"
                            )
                            IconButton(
                                onClick = { deleteRecord = rec },
                                modifier = Modifier.testTag("delete_db_${rec.recordKey}")
                            ) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = "Hapus data",
                                    tint = Color(0xFFB91C1C),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        KvEditorDialog(
            title = "Tambah Data Baru",
            initialKey = "",
            initialValue = "",
            keyEditable = true,
            onDismiss = { showAddDialog = false },
            onSave = { k, v ->
                scope.launch {
                    val res = repo.put(k, v)
                    res.fold(
                        onSuccess = {
                            showAddDialog = false
                            Toast.makeText(context, "Data disimpan!", Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { Toast.makeText(context, it.message ?: "Gagal menyimpan", Toast.LENGTH_SHORT).show() }
                    )
                }
            }
        )
    }

    editingRecord?.let { rec ->
        KvEditorDialog(
            title = "Edit Data",
            initialKey = rec.recordKey,
            initialValue = rec.recordValue,
            keyEditable = false,
            onDismiss = { editingRecord = null },
            onSave = { k, v ->
                scope.launch {
                    val res = repo.put(k, v)
                    res.fold(
                        onSuccess = {
                            editingRecord = null
                            Toast.makeText(context, "Data diperbarui!", Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { Toast.makeText(context, it.message ?: "Gagal menyimpan", Toast.LENGTH_SHORT).show() }
                    )
                }
            }
        )
    }

    deleteRecord?.let { rec ->
        AlertDialog(
            onDismissRequest = { deleteRecord = null },
            title = { Text("Hapus '${rec.recordKey}'?", fontWeight = FontWeight.Bold) },
            text = { Text("Data ini akan dihapus permanen dari SQLite perangkat.") },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            repo.delete(rec.recordKey)
                            deleteRecord = null
                            Toast.makeText(context, "Data dihapus.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                ) { Text("Hapus") }
            },
            dismissButton = { TextButton(onClick = { deleteRecord = null }) { Text("Batal") } }
        )
    }
}

@Composable
private fun FileEditorDialog(
    title: String,
    initialName: String,
    initialContent: String,
    nameEditable: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var content by remember { mutableStateOf(initialContent) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (nameEditable) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nama file (mis. halo.html)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Isi File") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 260.dp),
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                )
            }
        },
        confirmButton = { Button(onClick = { onSave(name, content) }) { Text("Simpan") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun KvEditorDialog(
    title: String,
    initialKey: String,
    initialValue: String,
    keyEditable: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var key by remember { mutableStateOf(initialKey) }
    var value by remember { mutableStateOf(initialValue) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("Key (mis. suhu_ruang)") },
                    enabled = keyEditable,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text("Value (teks / JSON)") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 100.dp, max = 200.dp)
                )
            }
        },
        confirmButton = { Button(onClick = { onSave(key, value) }) { Text("Simpan") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun EmptyStateBox(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(CardWhite)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
        Spacer(modifier = Modifier.height(8.dp))
        Text(title, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun formatFileSize(bytes: Long): String {
    return when {
        bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024f * 1024f))
        bytes >= 1024L -> String.format("%.1f KB", bytes / 1024f)
        else -> "$bytes B"
    }
}
