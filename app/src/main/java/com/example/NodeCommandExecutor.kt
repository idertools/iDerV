package com.example

import android.content.Context

data class CommandResult(
    val outputLines: List<String>,
    val clearConsole: Boolean = false
)

/**
 * Safe in-process command engine replacing Termux/shell basics for non-technical users.
 * Powers both the in-app Console tab and authenticated remote POST /api/console requests
 * without ever invoking OS shell execution.
 */
object NodeCommandExecutor {

    fun execute(context: Context, rawCommand: String): CommandResult {
        val appContext = context.applicationContext
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) return CommandResult(emptyList())

        val kvRepo = KvRepository.getInstance(appContext)
        val firstSpace = trimmed.indexOf(' ')
        val cmd = (if (firstSpace == -1) trimmed else trimmed.substring(0, firstSpace)).lowercase()
        val argsRaw = if (firstSpace == -1) "" else trimmed.substring(firstSpace + 1).trim()

        return when (cmd) {
            "help" -> CommandResult(
                listOf(
                    "Perintah server nyata (tanpa Termux):",
                    "  status                - Info node, IP, baterai, suhu, RAM, uptime",
                    "  services / ps         - Status layanan (web, db, api)",
                    "  start <web|db>        - Jalankan Web Server atau Database API",
                    "  pause <web|db>        - Jeda sementara Web Server atau Database API",
                    "  ls [folder]           - Lihat file di server web (www/)",
                    "  cat <file>            - Baca isi file teks di www/",
                    "  write <file> <teks>   - Buat/timpa file di www/",
                    "  mkdir <folder>        - Buat folder di www/",
                    "  rm <file/folder>      - Hapus file/folder di www/",
                    "  db list               - Lihat semua data SQLite",
                    "  db get <key>          - Ambil data SQLite berdasarkan key",
                    "  db set <key> <value>  - Simpan data SQLite baru",
                    "  db del <key>          - Hapus data SQLite",
                    "  ip                    - Cek IP lokal perangkat",
                    "  uptime                - Durasi aktif layanan server",
                    "  clear                 - Bersihkan layar konsol"
                )
            )
            "clear" -> CommandResult(listOf("Konsol dibersihkan."), clearConsole = true)
            "status" -> {
                val ram = NodeStateStore.getMemoryUsage(appContext)
                val nodeName = NodeTokenManager.getNodeName(appContext)
                val ip = NetworkUtils.getLocalIpAddress() ?: "Offline"
                val port = GatewayConfigManager.resolveEffectivePort()
                val running = VpsService.isRunning.value
                val fileCount = WebWorkspaceManager.countFiles(appContext)
                val dbCount = runCatching { kvRepo.countBlocking() }.getOrDefault(0)
                CommandResult(
                    listOf(
                        "[SYS] Node ID    : $nodeName",
                        "[SYS] Status     : ${if (running) "ONLINE (port $port)" else "OFFLINE"}",
                        "[NET] Local IP   : $ip",
                        "[WEB] URL Web    : ${if (ip != "Offline") "http://$ip:$port/web/" else "-"}",
                        "[WEB] File Web   : $fileCount file di www/",
                        "[DB ] SQLite     : $dbCount record",
                        "[PWR] Baterai    : ${VpsService.batteryLevel.value}% | Suhu: ${String.format("%.1f", VpsService.batteryTemp.value)}°C",
                        "[RAM] Terpakai   : ${ram.usedMb}MB / ${ram.totalMb}MB (${ram.usedPercent}%)",
                        "[SYS] Uptime     : ${if (running) NodeStateStore.formatUptime() else "0m"}"
                    )
                )
            }
            "services", "ps" -> formatServices()
            "docker" -> {
                if (argsRaw.equals("ps", ignoreCase = true)) formatServices()
                else CommandResult(listOf("error: gunakan 'services' atau 'docker ps' untuk melihat layanan."))
            }
            "start" -> toggleServiceCommand(argsRaw, ContainerState.RUNNING)
            "pause" -> toggleServiceCommand(argsRaw, ContainerState.PAUSED)
            "ls" -> {
                val entries = WebWorkspaceManager.listEntries(appContext, argsRaw)
                if (entries.isEmpty()) {
                    CommandResult(listOf("(folder kosong)"))
                } else {
                    CommandResult(entries.map { entry ->
                        if (entry.isDirectory) "[DIR ] ${entry.relativePath}/"
                        else "[FILE] ${entry.relativePath} (${formatSize(entry.sizeBytes)})"
                    })
                }
            }
            "cat" -> {
                if (argsRaw.isEmpty()) return CommandResult(listOf("error: contoh penggunaan -> cat index.html"))
                WebWorkspaceManager.readTextFile(appContext, argsRaw).fold(
                    onSuccess = { text -> CommandResult(text.lines().take(120)) },
                    onFailure = { CommandResult(listOf("error: ${it.message}")) }
                )
            }
            "write" -> {
                val sp = argsRaw.indexOf(' ')
                if (sp == -1) return CommandResult(listOf("error: contoh -> write halo.html <h1>Halo Dunia</h1>"))
                val path = argsRaw.substring(0, sp).trim()
                val body = argsRaw.substring(sp + 1)
                WebWorkspaceManager.writeTextFile(appContext, path, body).fold(
                    onSuccess = { entry ->
                        val port = GatewayConfigManager.resolveEffectivePort()
                        val ip = NetworkUtils.getLocalIpAddress() ?: "<ip-hp>"
                        CommandResult(
                            listOf(
                                "[OK] Tersimpan: ${entry.relativePath} (${formatSize(entry.sizeBytes)})",
                                "[WEB] Akses: http://$ip:$port/web/${entry.relativePath}"
                            )
                        )
                    },
                    onFailure = { CommandResult(listOf("error: ${it.message}")) }
                )
            }
            "mkdir" -> {
                if (argsRaw.isEmpty()) return CommandResult(listOf("error: contoh -> mkdir assets"))
                WebWorkspaceManager.makeDirectory(appContext, argsRaw).fold(
                    onSuccess = { CommandResult(listOf("[OK] Folder '$argsRaw' siap digunakan.")) },
                    onFailure = { CommandResult(listOf("error: ${it.message}")) }
                )
            }
            "rm" -> {
                if (argsRaw.isEmpty()) return CommandResult(listOf("error: contoh -> rm halo.html"))
                WebWorkspaceManager.deleteEntry(appContext, argsRaw).fold(
                    onSuccess = { CommandResult(listOf("[OK] Dihapus: $argsRaw")) },
                    onFailure = { CommandResult(listOf("error: ${it.message}")) }
                )
            }
            "db" -> handleDbCommand(kvRepo, argsRaw)
            "ip" -> {
                val ip = NetworkUtils.getLocalIpAddress()
                if (ip != null) {
                    CommandResult(listOf("1: lo    127.0.0.1/8", "2: lan0  $ip"))
                } else {
                    CommandResult(listOf("1: lo    127.0.0.1/8", "2: lan0  (offline / tidak ada IP IPv4)"))
                }
            }
            "uptime" -> {
                val running = VpsService.isRunning.value
                CommandResult(listOf("[${if (running) "ONLINE" else "OFFLINE"}] uptime: ${if (running) NodeStateStore.formatUptime() else "0m"}"))
            }
            else -> CommandResult(listOf("error: perintah '$cmd' tidak dikenal. Ketik 'help' untuk daftar perintah."))
        }
    }

    private fun formatServices(): CommandResult {
        val lines = mutableListOf("[LAYANAN AKTIF]")
        NodeStateStore.containers.value.forEach { s ->
            lines.add("  ${s.id.padEnd(4)} ${s.name.padEnd(24)} ${s.state.label.padEnd(8)} ${s.routeHint}")
        }
        return CommandResult(lines)
    }

    private fun toggleServiceCommand(target: String, state: ContainerState): CommandResult {
        if (target.isEmpty()) {
            return CommandResult(listOf("error: pilih layanan 'web' atau 'db'."))
        }
        val updated = NodeStateStore.setContainerState(target, state)
        return if (updated != null) {
            CommandResult(listOf("[OK] ${updated.name} -> ${updated.state.label}"))
        } else {
            CommandResult(listOf("error: layanan '$target' tidak bisa diubah (gunakan 'web' atau 'db')."))
        }
    }

    private fun handleDbCommand(kvRepo: KvRepository, argsRaw: String): CommandResult {
        val parts = argsRaw.split(Regex("\\s+"), limit = 3)
        val sub = parts.getOrNull(0)?.lowercase().orEmpty()
        return when (sub) {
            "list", "" -> {
                val records = runCatching { kvRepo.getAllBlocking() }.getOrDefault(emptyList())
                if (records.isEmpty()) {
                    CommandResult(listOf("(database kosong — contoh: db set sapaan halo)"))
                } else {
                    CommandResult(records.map { "${it.recordKey} = ${it.recordValue}" })
                }
            }
            "get" -> {
                val key = parts.getOrNull(1).orEmpty()
                if (key.isEmpty()) return CommandResult(listOf("error: contoh -> db get sapaan"))
                val rec = runCatching { kvRepo.getByKeyBlocking(key) }.getOrNull()
                if (rec == null) CommandResult(listOf("error: key '$key' tidak ditemukan."))
                else CommandResult(listOf("${rec.recordKey} = ${rec.recordValue}"))
            }
            "set" -> {
                val key = parts.getOrNull(1).orEmpty()
                val value = parts.getOrNull(2).orEmpty()
                if (key.isEmpty() || parts.size < 3) {
                    return CommandResult(listOf("error: contoh -> db set sapaan halo dunia"))
                }
                kvRepo.putBlocking(key, value).fold(
                    onSuccess = { CommandResult(listOf("[OK] Disimpan: ${it.recordKey} = ${it.recordValue}")) },
                    onFailure = { CommandResult(listOf("error: ${it.message}")) }
                )
            }
            "del", "rm", "delete" -> {
                val key = parts.getOrNull(1).orEmpty()
                if (key.isEmpty()) return CommandResult(listOf("error: contoh -> db del sapaan"))
                val deleted = runCatching { kvRepo.deleteBlocking(key) }.getOrDefault(false)
                if (deleted) CommandResult(listOf("[OK] Dihapus: $key"))
                else CommandResult(listOf("error: key '$key' tidak ditemukan."))
            }
            else -> CommandResult(listOf("error: subperintah db tidak dikenal. Gunakan: list, get, set, del."))
        }
    }

    private fun formatSize(bytes: Long): String {
        return when {
            bytes >= 1024L * 1024L -> String.format("%.1fMB", bytes / (1024f * 1024f))
            bytes >= 1024L -> String.format("%.1fKB", bytes / 1024f)
            else -> "${bytes}B"
        }
    }
}
