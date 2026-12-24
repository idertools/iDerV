package com.example

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.*

private data class GuideChapter(
    val id: String,
    val icon: ImageVector,
    val title: String,
    val summary: String,
    val body: String,
    val codeSnippet: String? = null,
    val codeLabel: String? = null
)

/**
 * Full interactive in-app User Guide (Buku Panduan) with search filter,
 * expandable chapters, and 1-click copyable example snippets tailored to the device's IP & port.
 */
@Composable
fun GuideBookScreen(
    localIp: String?,
    onOpenTermuxSetup: () -> Unit
) {
    val activePort by GatewayConfigManager.activeBoundPort.collectAsStateWithLifecycle()
    val preferredPort by GatewayConfigManager.preferredPort.collectAsStateWithLifecycle()
    val nodeName by NodeTokenManager.nodeName.collectAsStateWithLifecycle()
    val effectivePort = activePort ?: preferredPort
    val hostIp = localIp ?: "<IP-HP>"
    val displayNode = nodeName.ifBlank { "ider-vps" }

    var searchQuery by remember { mutableStateOf("") }
    var expandedId by remember { mutableStateOf<String?>("quickstart") }

    val chapters = remember(hostIp, effectivePort, displayNode) {
        listOf(
            GuideChapter(
                id = "quickstart",
                icon = Icons.Default.RocketLaunch,
                title = "1. Mulai Cepat (4 Langkah)",
                summary = "Cara menyalakan server HP dari nol tanpa Termux.",
                body = "Langkah 1 — Sambungkan HP ke Wi-Fi (atau nyalakan hotspot).\n\n" +
                    "Langkah 2 — Di tab Host, tekan tombol AKTIF (berubah hijau) di pojok kanan atas untuk menyalakan server HTTP & WakeLock.\n\n" +
                    "Langkah 3 — Jika muncul banner Izin Notifikasi atau Optimasi Baterai, aktifkan agar server tidak dimatikan sistem saat layar terkunci.\n\n" +
                    "Langkah 4 — Tekan tombol 'Buka Web' untuk melihat halaman pertama Anda, atau salin Gateway URL & Node Access Token untuk dihubungkan ke web iderg.my.id.",
                codeLabel = "Alamat web lokal Anda:",
                codeSnippet = "http://$hostIp:$effectivePort/web/"
            ),
            GuideChapter(
                id = "gateway_url",
                icon = Icons.Default.Link,
                title = "2. Gateway URL: Otomatis vs Manual & Port",
                summary = "Beda mode Otomatis (LAN), Manual (HTTPS tunnel), dan ganti port.",
                body = "• Mode Otomatis: Aplikasi otomatis membaca IP Wi-Fi perangkat Anda secara real-time. Cocok untuk akses di jaringan Wi-Fi yang sama.\n\n" +
                    "• Mode Manual: Gunakan bila Anda memakai tunnel HTTPS (misalnya Cloudflare Tunnel atau Ngrok) atau domain sendiri agar HP bisa diakses dari luar jaringan Wi-Fi. Ketuk ikon pensil (Edit) untuk mengganti URL.\n\n" +
                    "• Pengaturan Port: Default-nya port 8080. Jika aplikasi lain sudah memakai port 8080, server otomatis berpindah ke port cadangan (8081–8090), atau Anda bisa menekan chip 'Port' untuk memilih angka lain (1024–65535).\n\n" +
                    "• Tes Server: Membuka endpoint /health di browser untuk memastikan server aktif tanpa membocorkan token ke URL.",
                codeLabel = "Cek status server (tanpa token):",
                codeSnippet = "http://$hostIp:$effectivePort/health"
            ),
            GuideChapter(
                id = "token_security",
                icon = Icons.Default.Security,
                title = "3. Token Akses & Keamanan Perangkat",
                summary = "Mengapa tiap HP punya token berbeda dan cara buat ulang.",
                body = "• Setiap HP otomatis memiliki ID Node ($displayNode) dan Node Access Token acak yang berbeda, tersimpan khusus di perangkat ini (tidak ikut ter-backup ke HP lain).\n\n" +
                    "• Kapan perlu Buat Ulang Token? Tekan ikon refresh di samping tombol salin jika Anda merasa token tersebar atau ingin memutus akses klien lama. Setelah dibuat ulang, token lama langsung ditolak (error 401).\n\n" +
                    "• Semua permintaan ke /api/* wajib mengirim token lewat header Authorization: Bearer <token> (atau X-Node-Token).",
                codeLabel = "Contoh tes API status node:",
                codeSnippet = "curl -H \"Authorization: Bearer <TOKEN_ANDA>\" http://$hostIp:$effectivePort/api/status"
            ),
            GuideChapter(
                id = "web_files",
                icon = Icons.Default.Folder,
                title = "4. Web Server & Kelola File",
                summary = "Buat, edit, impor, dan publikasikan halaman web dari HP.",
                body = "• Di tab Files & DB → Web Files, semua file di dalam folder server otomatis tampil di alamat /web/<nama-file>.\n\n" +
                    "• Buat File: Menulis file HTML, CSS, JS, JSON, atau teks baru langsung di aplikasi.\n\n" +
                    "• Edit File: Ketuk ikon pensil (atau ketuk baris file) untuk mengubah isi file teks (batas editor 256 KB).\n\n" +
                    "• Import: Mengambil file dari penyimpanan HP (termasuk gambar PNG/JPG/SVG hingga 5 MB) tanpa izin penyimpanan luas.\n\n" +
                    "• Buka di Browser: Ikon browser muncul saat server AKTIF dan terhubung ke Wi-Fi.\n\n" +
                    "• Jeda Web Server: Tekan ikon Pause pada layanan 'Web Server' di tab Host untuk menahan pengunjung sementara (menampilkan status 503).",
                codeLabel = "Upload file teks via REST API:",
                codeSnippet = "curl -X POST http://$hostIp:$effectivePort/api/files -H \"Authorization: Bearer <TOKEN_ANDA>\" -H \"Content-Type: application/json\" -d '{\"path\":\"halo.html\",\"content\":\"<h1>Halo!</h1>\"}'"
            ),
            GuideChapter(
                id = "database",
                icon = Icons.Default.Storage,
                title = "5. Database SQLite & REST API",
                summary = "Simpan data key-value permanen di HP untuk web atau bot.",
                body = "• Database memakai SQLite lokal (Room) yang tetap tersimpan meski aplikasi ditutup atau HP di-restart.\n\n" +
                    "• Tambah & Edit Visual: Di tab Files & DB → Database SQLite, tekan 'Tambah Data SQLite'. Untuk mengubah nilai data yang sudah ada, ketuk ikon pensil di baris data tersebut.\n\n" +
                    "• Aturan Key: Gunakan huruf, angka, titik (.), garis bawah (_), strip (-), atau titik dua (:), maksimal 128 karakter. Value maksimal 64 KB.\n\n" +
                    "• Akses dari Web / Bot / IoT: Gunakan GET /api/db, GET /api/db/<key>, POST /api/db, dan DELETE /api/db/<key> dengan header token.",
                codeLabel = "Contoh simpan data SQLite via API:",
                codeSnippet = "curl -X POST http://$hostIp:$effectivePort/api/db -H \"Authorization: Bearer <TOKEN_ANDA>\" -H \"Content-Type: application/json\" -d '{\"key\":\"pesan\",\"value\":\"Halo dari web\"}'"
            ),
            GuideChapter(
                id = "console",
                icon = Icons.Default.Terminal,
                title = "6. Daftar Perintah Console",
                summary = "Referensi lengkap perintah pengganti Termux yang aman.",
                body = "Semua perintah berjalan langsung di dalam aplikasi tanpa akses root:\n\n" +
                    "• help — tampilkan semua perintah.\n" +
                    "• status — info Node ID, IP, baterai, suhu, RAM, uptime, jumlah file & data.\n" +
                    "• services — tampilkan status layanan web, db, dan api.\n" +
                    "• start web / pause web — aktifkan atau jeda Web Server.\n" +
                    "• start db / pause db — aktifkan atau jeda Database API.\n" +
                    "• ls [folder] — daftar file di server web.\n" +
                    "• cat <file> — baca isi file teks.\n" +
                    "• write <file> <teks> — buat atau timpa file web.\n" +
                    "• mkdir <folder> — buat folder baru.\n" +
                    "• rm <path> — hapus file atau folder.\n" +
                    "• db list / db get <key> / db set <key> <value> / db del <key> — kelola SQLite.\n" +
                    "• ip / uptime / clear — info jaringan, durasi aktif, bersihkan layar.",
                codeLabel = "Contoh perintah remote via API:",
                codeSnippet = "curl -X POST http://$hostIp:$effectivePort/api/console -H \"Authorization: Bearer <TOKEN_ANDA>\" -H \"Content-Type: application/json\" -d '{\"command\":\"status\"}'"
            ),
            GuideChapter(
                id = "troubleshooting",
                icon = Icons.Default.Build,
                title = "7. Mengatasi Masalah (Troubleshooting)",
                summary = "Solusi Failed to fetch, 401, port bentrok, dan server mati.",
                body = "• Muncul 'Failed to fetch' di Chrome (iderg.my.id): Web memakai HTTPS sedangkan IP lokal memakai HTTP. Di Chrome, ketuk ikon gembok/setelan di kiri alamat web → Setelan Situs → Konten tidak aman (Insecure content) → Izinkan → Refresh halaman. Atau gunakan tunnel HTTPS di mode Manual.\n\n" +
                    "• Muncul error 401 Unauthorized: Token di klien belum cocok dengan token terbaru di tab Host, atau token belum dikirim lewat header Authorization: Bearer <token>.\n\n" +
                    "• Muncul 'Tidak ada IP lokal aktif': Pastikan Wi-Fi atau hotspot menyala (data seluler biasa tidak menyediakan IP LAN untuk perangkat lain).\n\n" +
                    "• Server mati saat layar dikunci: Buka tombol 'Buka Setelan' pada banner Optimasi Baterai dan pilih 'Tidak dibatasi' (Unrestricted) untuk ider VPS.\n\n" +
                    "• Gagal update APK di HP: Pastikan rilis APK di GitHub sudah memakai release keystore tetap agar tidak terjadi bentrok tanda tangan."
            ),
            GuideChapter(
                id = "old_phone_tips",
                icon = Icons.Default.BatteryChargingFull,
                title = "8. Tips HP Lama 24 Jam & Batasan",
                summary = "Menjaga HP tetap aman saat dijadikan server rumahan.",
                body = "• Jaga suhu di bawah 40°C (letakkan di tempat sejuk dan jangan ditutup bantal/kain). Aplikasi otomatis memberi peringatan jika suhu > 40°C.\n\n" +
                    "• Lepas casing tebal jika dipakai terus-menerus sambil mengisi daya, dan hindari baterai menggembung.\n\n" +
                    "• Bisa dipakai mandiri tanpa iderg.my.id menggunakan browser, curl, Postman, atau aplikasi buatan Anda sendiri.\n\n" +
                    "• Batasan teknis: Server bawaan ini berfokus pada Web Statis, SQLite REST API, dan Console aman. Untuk menjalankan Linux penuh (apt install python/node/docker) tetap dibutuhkan runtime native terpisah seperti Termux."
            )
        )
    }

    val filtered = remember(chapters, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) chapters
        else chapters.filter {
            it.title.lowercase().contains(q) ||
                it.summary.lowercase().contains(q) ||
                it.body.lowercase().contains(q)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Buku Panduan",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text = "Panduan lengkap penggunaan ider VPS untuk pemula & lanjutan",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Cari topik (mis. token, edit, 401, port...)") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "Hapus pencarian")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("guide_search_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("guide_open_termux_setup_button"),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
            onClick = onOpenTermuxSetup
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Terminal,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Setup Termux (Linux VPS)",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "Buat skrip 1-klik untuk SSH, Python, Node.js, PHP & DB",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                }
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = "Buka Setup Termux",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (filtered.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = CardWhite)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Default.SearchOff, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Topik tidak ditemukan", fontWeight = FontWeight.Bold)
                    Text(
                        "Coba kata kunci lain seperti 'web', 'token', atau 'port'.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { chapter ->
                    val isExpanded = expandedId == chapter.id || searchQuery.isNotBlank()
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                expandedId = if (expandedId == chapter.id) null else chapter.id
                            }
                            .testTag("guide_chapter_${chapter.id}"),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = CardWhite),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = chapter.icon,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = chapter.title,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = chapter.summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (isExpanded) "Tutup bab" else "Buka bab",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            AnimatedVisibility(visible = isExpanded) {
                                Column(modifier = Modifier.padding(top = 12.dp)) {
                                    HorizontalDivider()
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = chapter.body,
                                        style = MaterialTheme.typography.bodyMedium,
                                        lineHeight = 20.sp
                                    )
                                    if (!chapter.codeSnippet.isNullOrBlank()) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        if (!chapter.codeLabel.isNullOrBlank()) {
                                            Text(
                                                text = chapter.codeLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color(0xFF0F172A))
                                                .padding(start = 12.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = chapter.codeSnippet,
                                                color = Color(0xFF38BDF8),
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                lineHeight = 16.sp,
                                                modifier = Modifier.weight(1f)
                                            )
                                            CopyButton(
                                                textToCopy = chapter.codeSnippet,
                                                toastMessage = "Contoh disalin!",
                                                iconTint = Color.White,
                                                testTag = "copy_guide_${chapter.id}"
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
