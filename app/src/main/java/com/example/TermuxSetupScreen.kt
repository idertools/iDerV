package com.example

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.*

private const val TERMUX_PACKAGE = "com.termux"
private const val TERMUX_FDROID_URL = "https://f-droid.org/packages/com.termux/"
private const val TERMUX_GITHUB_URL = "https://github.com/termux/termux-app/releases/latest"

/**
 * Dedicated beginner-friendly Termux Setup & Script Generator screen.
 * Lets users pick Linux runtimes (SSH, Python, Node.js, PHP, MariaDB, PostgreSQL,
 * PRoot Distro, Cloudflare Tunnel) and generates a clean 1-tap copy setup command.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TermuxSetupScreen(
    localIp: String?,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activePort by GatewayConfigManager.activeBoundPort.collectAsStateWithLifecycle()
    val preferredPort by GatewayConfigManager.preferredPort.collectAsStateWithLifecycle()
    val effectivePort = activePort ?: preferredPort
    val hostIp = localIp ?: "<IP-HP>"

    var isTermuxInstalled by remember { mutableStateOf(checkTermuxInstalled(context)) }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isTermuxInstalled = checkTermuxInstalled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var includeSsh by remember { mutableStateOf(true) }
    var includePython by remember { mutableStateOf(true) }
    var includeNode by remember { mutableStateOf(true) }
    var includePhp by remember { mutableStateOf(false) }
    var includeMariaDb by remember { mutableStateOf(false) }
    var includePostgres by remember { mutableStateOf(false) }
    var includeProot by remember { mutableStateOf(false) }
    var includeCloudflared by remember { mutableStateOf(true) }
    var includeWakeLock by remember { mutableStateOf(true) }

    val installCommand = remember(
        includeSsh,
        includePython,
        includeNode,
        includePhp,
        includeMariaDb,
        includePostgres,
        includeProot,
        includeCloudflared,
        includeWakeLock
    ) {
        val pkgs = buildList {
            if (includeSsh) add("openssh")
            if (includePython) add("python")
            if (includeNode) add("nodejs-lts")
            if (includePhp) add("php")
            if (includeMariaDb) add("mariadb")
            if (includePostgres) add("postgresql")
            if (includeProot) add("proot-distro")
            if (includeCloudflared) add("cloudflared")
        }
        val parts = mutableListOf<String>()
        parts.add("pkg update -y && pkg upgrade -y")
        if (pkgs.isNotEmpty()) {
            parts.add("pkg install -y ${pkgs.joinToString(" ")}")
        }
        if (includeWakeLock) {
            parts.add("termux-wake-lock")
        }
        if (includeSsh) {
            parts.add("passwd")
            parts.add("sshd")
            parts.add("whoami")
        }
        parts.joinToString(" && ")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Top Header with Back button (48dp touch target)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("termux_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Setup Termux (Linux VPS)",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Pilih paket lalu tempel 1 baris perintah ke Termux",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Termux Detection & Launcher Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isTermuxInstalled) Color(0xFFECFDF5) else Color(0xFFFFFBEB)
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(if (isTermuxInstalled) ButtonActiveGreen else Color(0xFFD97706))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isTermuxInstalled) "Termux Terdeteksi di HP Ini" else "Termux Belum Terpasang",
                                fontWeight = FontWeight.Bold,
                                color = if (isTermuxInstalled) ButtonActiveGreenDark else Color(0xFF92400E)
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (isTermuxInstalled) {
                                "Salin skrip instalasi di bawah, tekan 'Buka Termux', lalu tekan tahan layar → Paste → Enter."
                            } else {
                                "Pasang Termux versi resmi dari F-Droid atau GitHub (jangan pakai versi Play Store lama karena sudah tidak diperbarui)."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isTermuxInstalled) {
                                Button(
                                    onClick = { launchTermux(context) },
                                    colors = ButtonDefaults.buttonColors(containerColor = ButtonActiveGreen),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("open_termux_button")
                                ) {
                                    Icon(Icons.Default.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Buka Termux")
                                }
                            } else {
                                Button(
                                    onClick = { openUrl(context, TERMUX_FDROID_URL) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("download_termux_fdroid_button")
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("F-Droid", maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = { openUrl(context, TERMUX_GITHUB_URL) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("download_termux_github_button")
                                ) {
                                    Text("GitHub", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            }

            // 2. Package Selector Chips
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = CardWhite)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("1. Pilih Paket Server Linux", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Centang kebutuhan tools Anda; perintah instalasi di bawah akan menyesuaikan otomatis.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FilterChip(selected = includeSsh, onClick = { includeSsh = !includeSsh }, label = { Text("SSH (8022)") })
                            FilterChip(selected = includePython, onClick = { includePython = !includePython }, label = { Text("Python 3") })
                            FilterChip(selected = includeNode, onClick = { includeNode = !includeNode }, label = { Text("Node.js LTS") })
                            FilterChip(selected = includePhp, onClick = { includePhp = !includePhp }, label = { Text("PHP") })
                            FilterChip(selected = includeMariaDb, onClick = { includeMariaDb = !includeMariaDb }, label = { Text("MariaDB/MySQL") })
                            FilterChip(selected = includePostgres, onClick = { includePostgres = !includePostgres }, label = { Text("PostgreSQL") })
                            FilterChip(selected = includeProot, onClick = { includeProot = !includeProot }, label = { Text("Ubuntu/Linux (PRoot)") })
                            FilterChip(selected = includeCloudflared, onClick = { includeCloudflared = !includeCloudflared }, label = { Text("Cloudflare Tunnel") })
                            FilterChip(selected = includeWakeLock, onClick = { includeWakeLock = !includeWakeLock }, label = { Text("WakeLock 24 Jam") })
                        }
                    }
                }
            }

            // 3. Generated 1-Tap Copy Script
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = CardWhite)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("2. Salin Perintah Instalasi Otomatis", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            if (includeSsh) {
                                "Saat diminta 'New password', buat kata sandi SSH Anda sendiri (tidak memakai password bawaan). Teks terakhir adalah username Termux Anda."
                            } else {
                                "Tempel perintah di bawah ke Termux lalu tekan Enter dan tunggu hingga selesai."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        CommandCopyBox(
                            command = installCommand,
                            toastMessage = "Skrip Termux disalin!",
                            testTag = "copy_termux_install_button"
                        )
                    }
                }
            }

            // 4. Daily Operations Commands (Tailored to device IP & port)
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = CardWhite)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("3. Perintah Siap Pakai Sehari-hari", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

                        CommandItem(
                            title = "Akses HTTPS dari Luar Rumah (Tunnel ke ider VPS)",
                            description = "Jalankan di Termux, lalu salin link https://....trycloudflare.com yang muncul ke tab Host → AI Agent Gateway → Mode Manual.",
                            command = "cloudflared tunnel --url http://127.0.0.1:$effectivePort",
                            testTag = "copy_termux_tunnel_button"
                        )

                        if (includeSsh) {
                            CommandItem(
                                title = "Nyalakan SSH Server (Port 8022)",
                                description = "Jalankan setiap kali Termux dibuka ulang setelah HP restart.",
                                command = "termux-wake-lock && sshd",
                                testTag = "copy_termux_sshd_button"
                            )
                            CommandItem(
                                title = "Login SSH dari Laptop/PC (Wi-Fi yang sama)",
                                description = "Ganti <USERNAME> dengan hasil perintah 'whoami' di Termux.",
                                command = "ssh <USERNAME>@$hostIp -p 8022",
                                testTag = "copy_termux_ssh_login_button"
                            )
                        }

                        if (includeProot) {
                            CommandItem(
                                title = "Install & Masuk ke Ubuntu Linux",
                                description = "Menjalankan sistem Ubuntu penuh di dalam Termux tanpa root.",
                                command = "proot-distro install ubuntu && proot-distro login ubuntu",
                                testTag = "copy_termux_proot_button"
                            )
                        }

                        if (includePostgres) {
                            CommandItem(
                                title = "Inisialisasi & Jalankan PostgreSQL",
                                description = "Jalankan sekali untuk membuat folder data, lalu start server.",
                                command = "initdb ~/pgdata && pg_ctl -D ~/pgdata start",
                                testTag = "copy_termux_postgres_button"
                            )
                        }

                        if (includeMariaDb) {
                            CommandItem(
                                title = "Inisialisasi & Jalankan MariaDB (MySQL)",
                                description = "Menyiapkan database MySQL lokal di Termux.",
                                command = "mariadb-install-db && mysqld_safe -u root &",
                                testTag = "copy_termux_mariadb_button"
                            )
                        }
                    }
                }
            }

            // 5. Honest Note about Docker & Android Limits
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF1F5F9))
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text("Catatan tentang Docker & Root", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "HP Android tanpa root umumnya tidak mendukung Docker daemon asli karena keterbatasan kernel sistem. Sebagai pengganti praktis, jalankan Python, Node.js, PHP, atau database langsung di Termux (atau lewat Ubuntu PRoot). Untuk Docker penuh, gunakan mini PC/STB atau VPS cloud.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommandItem(
    title: String,
    description: String,
    command: String,
    testTag: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
        Text(text = description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        CommandCopyBox(command = command, toastMessage = "Perintah disalin!", testTag = testTag)
    }
}

@Composable
private fun CommandCopyBox(
    command: String,
    toastMessage: String,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0F172A))
            .padding(start = 12.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = command,
            color = Color(0xFF4ADE80),
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.weight(1f)
        )
        CopyButton(
            textToCopy = command,
            toastMessage = toastMessage,
            iconTint = Color.White,
            testTag = testTag
        )
    }
}

private fun checkTermuxInstalled(context: Context): Boolean {
    return runCatching {
        context.packageManager.getPackageInfo(TERMUX_PACKAGE, PackageManager.GET_ACTIVITIES)
        true
    }.getOrDefault(false)
}

private fun launchTermux(context: Context) {
    val launchIntent = context.packageManager.getLaunchIntentForPackage(TERMUX_PACKAGE)
    if (launchIntent != null) {
        runCatching { context.startActivity(launchIntent) }
            .onFailure { Toast.makeText(context, "Gagal membuka Termux.", Toast.LENGTH_SHORT).show() }
    } else {
        openUrl(context, TERMUX_FDROID_URL)
    }
}

private fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }.onFailure {
        Toast.makeText(context, "Gagal membuka browser.", Toast.LENGTH_SHORT).show()
    }
}
