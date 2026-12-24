package com.example

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun VpsDashboard(
    isServiceRunning: Boolean,
    localIp: String?,
    temp: Float,
    battery: Int,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onToggleService: (Boolean) -> Unit,
    onRestartGatewayServer: () -> Unit,
    onOpenFilesTab: () -> Unit,
    onOpenGuideTab: () -> Unit,
    onOpenTermuxSetup: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val containers by NodeStateStore.containers.collectAsStateWithLifecycle()
    val activePort by GatewayConfigManager.activeBoundPort.collectAsStateWithLifecycle()
    val preferredPort by GatewayConfigManager.preferredPort.collectAsStateWithLifecycle()
    val effectivePort = activePort ?: preferredPort

    var showPausedInfoDialog by remember { mutableStateOf(false) }
    var selectedContainerForDialog by remember { mutableStateOf<VpsContainer?>(null) }

    var memory by remember { mutableStateOf(NodeStateStore.getMemoryUsage(context)) }
    LaunchedEffect(context) {
        while (true) {
            memory = NodeStateStore.getMemoryUsage(context)
            delay(5000L)
        }
    }

    var isIgnoringBatteryOpt by remember { mutableStateOf(checkIgnoringBatteryOpt(context)) }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isIgnoringBatteryOpt = checkIgnoringBatteryOpt(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            HeaderSection(
                isServiceRunning = isServiceRunning,
                onToggleService = onToggleService
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
            item {
                SetupActionBanner(
                    title = stringResource(R.string.banner_notif_title),
                    description = stringResource(R.string.banner_notif_desc),
                    actionLabel = stringResource(R.string.banner_notif_action),
                    bgColor = Color(0xFFFEF3C7),
                    accentColor = Color(0xFF92400E),
                    testTag = "enable_notifications_button",
                    onAction = onRequestNotificationPermission
                )
            }
        }

        if (!isIgnoringBatteryOpt) {
            item {
                SetupActionBanner(
                    title = stringResource(R.string.banner_battery_title),
                    description = stringResource(R.string.banner_battery_desc),
                    actionLabel = stringResource(R.string.banner_battery_action),
                    bgColor = Color(0xFFE0F2FE),
                    accentColor = Color(0xFF075985),
                    testTag = "battery_settings_button",
                    onAction = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        }
                    }
                )
            }
        }

        item {
            StatsGrid(temp = temp, memory = memory, battery = battery)
        }
        item {
            WebServerQuickCard(
                isServiceRunning = isServiceRunning,
                isWebActive = containers.find { it.id == NodeStateStore.SERVICE_ID_WEB }?.state == ContainerState.RUNNING,
                localIp = localIp,
                port = effectivePort,
                onOpenFilesTab = onOpenFilesTab
            )
        }
        item {
            AiAgentGatewayCard(
                localIp = localIp,
                isServiceRunning = isServiceRunning,
                onRestartServer = onRestartGatewayServer
            )
        }
        item {
            ServicesSection(
                services = containers,
                onInfoClick = { showPausedInfoDialog = true },
                onServiceClick = { selectedContainerForDialog = it },
                onToggleState = { NodeStateStore.toggleContainerState(it.id) }
            )
        }
        item {
            GuideCard(onOpenGuideTab = onOpenGuideTab)
        }
        item {
            TermuxShortcutCard(onOpenTermuxSetup = onOpenTermuxSetup)
        }
    }

    if (showPausedInfoDialog) {
        StatusExplanationDialog(onDismiss = { showPausedInfoDialog = false })
    }

    selectedContainerForDialog?.let { service ->
        val liveService = containers.find { it.id == service.id } ?: service
        ServiceActionDialog(
            service = liveService,
            onDismiss = { selectedContainerForDialog = null },
            onChangeState = { newState ->
                NodeStateStore.setContainerState(liveService.id, newState)
                selectedContainerForDialog = null
            }
        )
    }
}

private fun checkIgnoringBatteryOpt(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

@Composable
private fun SetupActionBanner(
    title: String,
    description: String,
    actionLabel: String,
    bgColor: Color,
    accentColor: Color,
    testTag: String,
    onAction: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = accentColor)
                Text(text = description, fontSize = 12.sp, lineHeight = 16.sp, color = accentColor.copy(alpha = 0.85f))
            }
            TextButton(onClick = onAction, modifier = Modifier.testTag(testTag)) {
                Text(text = actionLabel, fontWeight = FontWeight.Bold, color = accentColor)
            }
        }
    }
}

@Composable
private fun HeaderSection(
    isServiceRunning: Boolean,
    onToggleService: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = "IDER VPS",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp
            )
            Text(
                text = "Pocket Server",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (isServiceRunning) "Server aktif di jaringan lokal" else "Tekan AKTIF untuk menyalakan server",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        PushButton(
            isActive = isServiceRunning,
            activeText = "AKTIF",
            inactiveText = "OFF",
            modifier = Modifier.testTag("toggle_vps_service_button"),
            onClick = { onToggleService(!isServiceRunning) }
        )
    }
}

@Composable
fun PushButton(
    isActive: Boolean,
    activeText: String = "AKTIF",
    inactiveText: String = "OFF",
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = if (isActive) ButtonActiveGreen else ButtonInactiveSlate,
        animationSpec = tween(durationMillis = 250),
        label = "btnColor"
    )

    Surface(
        onClick = onClick,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .height(48.dp),
        color = bgColor,
        shadowElevation = if (isActive) 4.dp else 1.dp,
        shape = RoundedCornerShape(50)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (isActive) Color.White else Color.White.copy(alpha = 0.5f))
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(Icons.Default.PowerSettingsNew, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (isActive) activeText else inactiveText,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                letterSpacing = 1.sp
            )
        }
    }
}

@Composable
private fun StatsGrid(temp: Float, memory: MemoryUsageSnapshot, battery: Int) {
    val tempProgress = ((temp - 20f) / 30f).coerceIn(0.05f, 1f)
    val ramProgress = (memory.usedPercent / 100f).coerceIn(0.05f, 1f)
    val batteryProgress = (battery / 100f).coerceIn(0.05f, 1f)

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatCard(Modifier.weight(1f), Icons.Default.Thermostat, "Temp", "${String.format("%.1f", temp)}°C", tempProgress, TempColor)
        StatCard(Modifier.weight(1f), Icons.Default.Memory, "RAM", "${memory.usedPercent}%", ramProgress, CpuColor)
        StatCard(Modifier.weight(1f), Icons.Default.BatteryFull, "Battery", "$battery%", batteryProgress, BatteryColor)
    }
}

@Composable
private fun StatCard(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    value: String,
    progress: Float,
    color: Color
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(imageVector = icon, contentDescription = null, tint = color)
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.height(4.dp).fillMaxWidth().clip(RoundedCornerShape(2.dp)),
                color = color,
                trackColor = color.copy(alpha = 0.2f)
            )
        }
    }
}

@Composable
private fun WebServerQuickCard(
    isServiceRunning: Boolean,
    isWebActive: Boolean,
    localIp: String?,
    port: Int,
    onOpenFilesTab: () -> Unit
) {
    val context = LocalContext.current
    val webUrl = if (!localIp.isNullOrBlank()) "http://$localIp:$port/web/" else null
    val online = isServiceRunning && isWebActive && webUrl != null

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = SshCardBg),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = null,
                            tint = if (online) ButtonActiveGreen else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Web Server Lokal",
                            color = SshCardText,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Text(
                        text = when {
                            online -> "Siap dibuka dari Wi-Fi yang sama"
                            !isServiceRunning -> "Nyalakan tombol AKTIF di atas"
                            !isWebActive -> "Layanan Web Server sedang dijeda"
                            else -> "Hubungkan HP ke Wi-Fi / hotspot"
                        },
                        color = if (online) ButtonActiveGreen else SshCardText.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF001528))
                    .padding(start = 12.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = webUrl ?: "Menunggu IP lokal...",
                    color = Color(0xFF68D391),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (webUrl != null) {
                    CopyButton(
                        textToCopy = webUrl,
                        toastMessage = "Alamat web disalin!",
                        iconTint = Color.White,
                        testTag = "copy_web_url_button"
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (webUrl == null || !isServiceRunning) {
                            Toast.makeText(context, "Nyalakan server dan koneksi Wi-Fi dulu.", Toast.LENGTH_SHORT).show()
                        } else {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(webUrl))) }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ButtonActiveGreen),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("open_web_server_button")
                ) {
                    Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Buka Web", maxLines = 1, softWrap = false)
                }

                OutlinedButton(
                    onClick = onOpenFilesTab,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("open_files_manager_button")
                ) {
                    Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Files & DB", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun ServicesSection(
    services: List<VpsContainer>,
    onInfoClick: () -> Unit,
    onServiceClick: (VpsContainer) -> Unit,
    onToggleState: (VpsContainer) -> Unit
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Layanan Server", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                IconButton(onClick = onInfoClick, modifier = Modifier.testTag("service_info_button")) {
                    Icon(Icons.Outlined.HelpOutline, contentDescription = "Info Layanan", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                }
            }
            TextButton(onClick = onInfoClick) {
                Text("Arti PAUSED?", fontSize = 12.sp)
            }
        }

        services.forEach { service ->
            ServiceItem(
                service = service,
                onClick = { onServiceClick(service) },
                onToggleClick = { onToggleState(service) }
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ServiceItem(
    service: VpsContainer,
    onClick: () -> Unit,
    onToggleClick: () -> Unit
) {
    val canToggle = service.id != NodeStateStore.SERVICE_ID_API
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            when (service.state) {
                                ContainerState.RUNNING -> Color(0xFFE8F5E9)
                                ContainerState.PAUSED -> Color(0xFFFFF8E1)
                                ContainerState.STOPPED -> Color(0xFFFFEBEE)
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when (service.id) {
                            NodeStateStore.SERVICE_ID_WEB -> Icons.Default.Language
                            NodeStateStore.SERVICE_ID_DB -> Icons.Default.Storage
                            else -> Icons.Default.Api
                        },
                        contentDescription = null,
                        tint = when (service.state) {
                            ContainerState.RUNNING -> ButtonActiveGreenDark
                            ContainerState.PAUSED -> Color(0xFFB45309)
                            ContainerState.STOPPED -> Color(0xFFB91C1C)
                        },
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(text = service.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = "${service.serviceType} • ${service.routeHint}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusBadge(state = service.state, onClick = { if (canToggle) onToggleClick() else onClick() })
                if (canToggle) {
                    IconButton(
                        onClick = onToggleClick,
                        modifier = Modifier.testTag("toggle_service_${service.id}")
                    ) {
                        Icon(
                            imageVector = if (service.state == ContainerState.RUNNING) Icons.Default.PauseCircle else Icons.Default.PlayCircle,
                            contentDescription = if (service.state == ContainerState.RUNNING) "Pause" else "Resume",
                            tint = if (service.state == ContainerState.RUNNING) Color(0xFFD97706) else ButtonActiveGreen,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.width(8.dp))
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(state: ContainerState, onClick: () -> Unit) {
    val (bgColor, textColor) = when (state) {
        ContainerState.RUNNING -> BadgeRunning to BadgeRunningText
        ContainerState.PAUSED -> BadgePaused to BadgePausedText
        ContainerState.STOPPED -> BadgeStopped to BadgeStoppedText
    }
    Surface(onClick = onClick, shape = RoundedCornerShape(12.dp), color = bgColor) {
        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(textColor))
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = state.label, color = textColor, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun StatusExplanationDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Arti Status Layanan", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("RUNNING — Layanan nyata aktif dan menerima koneksi (misalnya /web/ atau /api/db).", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text("PAUSED — Layanan dijeda sementara (mengembalikan status 503) tanpa mematikan server utama.", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Color(0xFFB45309))
                Text("Gateway & Console API selalu aktif selama tombol utama di atas menyala.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { Button(onClick = onDismiss) { Text("Mengerti") } }
    )
}

@Composable
private fun ServiceActionDialog(
    service: VpsContainer,
    onDismiss: () -> Unit,
    onChangeState: (ContainerState) -> Unit
) {
    val canToggle = service.id != NodeStateStore.SERVICE_ID_API
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(service.name, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Endpoint: ${service.routeHint}", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                Text(service.state.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (canToggle) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (service.state != ContainerState.RUNNING) {
                            Button(
                                onClick = { onChangeState(ContainerState.RUNNING) },
                                colors = ButtonDefaults.buttonColors(containerColor = ButtonActiveGreen),
                                modifier = Modifier.weight(1f)
                            ) { Text("Jalankan") }
                        }
                        if (service.state != ContainerState.PAUSED) {
                            OutlinedButton(
                                onClick = { onChangeState(ContainerState.PAUSED) },
                                modifier = Modifier.weight(1f)
                            ) { Text("Jeda") }
                        }
                    }
                } else {
                    Text(
                        "Matikan lewat tombol OFF utama di header atas bila ingin menghentikan Gateway API.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tutup") } }
    )
}

@Composable
private fun GuideCard(onOpenGuideTab: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("open_guidebook_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        onClick = onOpenGuideTab
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text("Buku Panduan Lengkap", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Langkah mulai cepat, arti mode URL, daftar perintah, contoh API & solusi error.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(Icons.Default.ChevronRight, contentDescription = "Buka Panduan", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TermuxShortcutCard(onOpenTermuxSetup: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("open_termux_setup_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        onClick = onOpenTermuxSetup
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Default.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text("Setup Termux (Linux / Node / Python)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Butuh SSH, Python, Node.js, PHP, atau database MySQL/PostgreSQL? Gunakan generator skrip 1-klik.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(Icons.Default.ChevronRight, contentDescription = "Buka Setup Termux", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

