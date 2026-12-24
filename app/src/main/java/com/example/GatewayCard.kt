package com.example

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * AI Agent Gateway Card with:
 * - Unique per-device Node ID & Node Access Token
 * - Auto vs Manual Gateway URL mode (supports local Wi-Fi auto IP or custom HTTPS tunnel URL)
 * - Configurable local server port with automatic fallback notice
 * - 1-click Copy & Regenerate buttons (with confirmation dialog)
 * - Safe /health browser test & troubleshooting guide
 */
@Composable
fun AiAgentGatewayCard(
    localIp: String?,
    isServiceRunning: Boolean,
    onRestartServer: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(context) {
        NodeTokenManager.ensureInitialized(context)
        GatewayConfigManager.ensureInitialized(context)
    }

    val token by NodeTokenManager.token.collectAsStateWithLifecycle()
    val nodeName by NodeTokenManager.nodeName.collectAsStateWithLifecycle()
    val urlMode by GatewayConfigManager.urlMode.collectAsStateWithLifecycle()
    val manualUrl by GatewayConfigManager.manualUrl.collectAsStateWithLifecycle()
    val preferredPort by GatewayConfigManager.preferredPort.collectAsStateWithLifecycle()
    val activeBoundPort by GatewayConfigManager.activeBoundPort.collectAsStateWithLifecycle()
    val serverError by GatewayConfigManager.serverError.collectAsStateWithLifecycle()

    val effectivePort = activeBoundPort ?: preferredPort
    val autoUrl = if (!localIp.isNullOrBlank()) "http://$localIp:$effectivePort/api" else null
    val displayUrl = when (urlMode) {
        GatewayUrlMode.AUTO -> autoUrl
        GatewayUrlMode.MANUAL -> manualUrl.ifBlank { null }
    }
    val healthUrl = if (!localIp.isNullOrBlank()) "http://$localIp:$effectivePort/health" else null

    var showHelp by remember { mutableStateOf(false) }
    var showRegenerateDialog by remember { mutableStateOf(false) }
    var showManualUrlDialog by remember { mutableStateOf(false) }
    var showPortDialog by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            // Header row: Title + unique Node ID + compact status badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Link,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.gateway_title),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (nodeName.isNotBlank()) {
                            Text(
                                text = stringResource(R.string.gateway_node_id_label, nodeName),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isServiceRunning && serverError == null) Color(0xFFD1FAE5) else Color(0xFFFEE2E2)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isServiceRunning && serverError == null) ButtonActiveGreen
                                    else Color(0xFFDC2626)
                                )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isServiceRunning && serverError == null) {
                                stringResource(R.string.gateway_status_active, effectivePort)
                            } else {
                                stringResource(R.string.gateway_status_offline)
                            },
                            color = if (isServiceRunning && serverError == null) {
                                ButtonActiveGreenDark
                            } else {
                                Color(0xFF991B1B)
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // Server bind error notice
            if (!serverError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                NoticeBanner(
                    bgColor = Color(0xFFFEE2E2),
                    textColor = Color(0xFF991B1B),
                    text = serverError ?: ""
                )
            } else if (isServiceRunning && activeBoundPort != null && activeBoundPort != preferredPort) {
                Spacer(modifier = Modifier.height(10.dp))
                NoticeBanner(
                    bgColor = Color(0xFFFEF3C7),
                    textColor = Color(0xFF92400E),
                    text = stringResource(R.string.gateway_port_fallback_notice, preferredPort, activeBoundPort ?: preferredPort)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Mode selector: Otomatis vs Manual + Port chip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = urlMode == GatewayUrlMode.AUTO,
                    onClick = { GatewayConfigManager.setUrlMode(context, GatewayUrlMode.AUTO) },
                    label = { Text(stringResource(R.string.gateway_mode_auto), maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("gateway_mode_auto_chip")
                )
                FilterChip(
                    selected = urlMode == GatewayUrlMode.MANUAL,
                    onClick = {
                        if (manualUrl.isBlank()) {
                            showManualUrlDialog = true
                        } else {
                            GatewayConfigManager.setUrlMode(context, GatewayUrlMode.MANUAL)
                        }
                    },
                    label = { Text(stringResource(R.string.gateway_mode_manual), maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("gateway_mode_manual_chip")
                )
                Spacer(modifier = Modifier.weight(1f))
                AssistChip(
                    onClick = { showPortDialog = true },
                    label = { Text(stringResource(R.string.gateway_edit_port, preferredPort), maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("gateway_port_chip")
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = if (urlMode == GatewayUrlMode.AUTO) {
                    "Mode Otomatis mengikuti IP Wi-Fi lokal HP ini. Ubah Port jika bentrok dengan aplikasi lain."
                } else {
                    "Mode Manual untuk URL HTTPS tunnel (mis. Cloudflare/Ngrok) atau alamat kustom. Ketuk ikon pensil untuk mengedit."
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Gateway URL Row (Auto or Manual)
            val offlineFallback = stringResource(R.string.gateway_url_auto_offline)
            val manualEmptyFallback = stringResource(R.string.gateway_url_manual_empty)
            CopyableDataRow(
                label = stringResource(R.string.gateway_url_label),
                value = displayUrl ?: if (urlMode == GatewayUrlMode.AUTO) offlineFallback else manualEmptyFallback,
                copyEnabled = !displayUrl.isNullOrBlank(),
                toastMessage = stringResource(R.string.gateway_url_copied),
                copyButtonTestTag = "copy_gateway_url_button",
                extraAction = if (urlMode == GatewayUrlMode.MANUAL) {
                    {
                        IconButton(
                            onClick = { showManualUrlDialog = true },
                            modifier = Modifier.testTag("edit_manual_url_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = stringResource(R.string.gateway_edit_url),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else null
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Unique Per-Device Node Access Token Row with Regenerate & Copy
            CopyableDataRow(
                label = stringResource(R.string.gateway_token_label),
                value = token.ifBlank { "..." },
                copyEnabled = token.isNotBlank(),
                toastMessage = stringResource(R.string.gateway_token_copied),
                copyButtonTestTag = "copy_token_button",
                helperText = stringResource(R.string.gateway_token_helper),
                extraAction = {
                    IconButton(
                        onClick = { showRegenerateDialog = true },
                        modifier = Modifier.testTag("regenerate_token_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.cd_regenerate_token),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Direct Test (/health) & Troubleshooting Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        val target = healthUrl
                        if (target.isNullOrBlank()) {
                            Toast.makeText(context, offlineFallback, Toast.LENGTH_SHORT).show()
                        } else {
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
                            } catch (_: Exception) {
                                Toast.makeText(context, "Gagal membuka browser", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("test_browser_button"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_test_browser),
                        fontSize = 12.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                TextButton(
                    onClick = { showHelp = !showHelp },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("troubleshooting_button"),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (showHelp) {
                            stringResource(R.string.action_close_help)
                        } else {
                            stringResource(R.string.action_connection_help)
                        },
                        fontSize = 12.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            AnimatedVisibility(visible = showHelp) {
                Column(
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFFEF3C7))
                        .padding(12.dp)
                ) {
                    Text(
                        text = "Mengapa Koneksi Gagal / 401?",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = Color(0xFF92400E)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "1. Pastikan layanan VPS di atas berstatus 'AKTIF' (hijau).\n" +
                            "2. Kirim Node Access Token unik HP ini di header Authorization: Bearer <token> atau X-Node-Token.\n" +
                            "3. Mode Otomatis memakai IP Wi-Fi lokal (hanya satu jaringan). Untuk akses lewat internet/HTTPS tanpa setting Chrome, gunakan Cloudflare Tunnel/Ngrok lalu masukkan URL-nya di mode Manual.\n" +
                            "4. Jika memakai HTTP lokal dari HTTPS iderg.my.id, izinkan 'Konten tidak aman' (Insecure content) di Setelan Situs Chrome.",
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = Color(0xFF78350F)
                    )
                }
            }
        }
    }

    if (showRegenerateDialog) {
        val regeneratedToast = stringResource(R.string.gateway_token_regenerated)
        AlertDialog(
            onDismissRequest = { showRegenerateDialog = false },
            icon = { Icon(Icons.Default.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text(stringResource(R.string.dialog_regenerate_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.dialog_regenerate_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        NodeTokenManager.regenerateToken(context)
                        showRegenerateDialog = false
                        Toast.makeText(context, regeneratedToast, Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.testTag("confirm_regenerate_token_button")
                ) { Text(stringResource(R.string.action_regenerate)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showRegenerateDialog = false },
                    modifier = Modifier.testTag("cancel_regenerate_token_button")
                ) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showManualUrlDialog) {
        ManualUrlDialog(
            initialUrl = manualUrl.ifBlank { autoUrl.orEmpty() },
            onDismiss = { showManualUrlDialog = false },
            onSave = { raw ->
                val error = GatewayConfigManager.saveManualUrl(context, raw)
                if (error == null) {
                    showManualUrlDialog = false
                    Toast.makeText(context, "Gateway URL manual disimpan.", Toast.LENGTH_SHORT).show()
                }
                error
            }
        )
    }

    if (showPortDialog) {
        PortConfigDialog(
            initialPort = preferredPort,
            onDismiss = { showPortDialog = false },
            onSave = { port ->
                val error = GatewayConfigManager.savePreferredPort(context, port)
                if (error == null) {
                    showPortDialog = false
                    if (isServiceRunning) {
                        onRestartServer()
                        Toast.makeText(context, "Port diubah ke $port, server dimulai ulang.", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Port pilihan disimpan: $port.", Toast.LENGTH_SHORT).show()
                    }
                }
                error
            }
        )
    }
}

@Composable
private fun ManualUrlDialog(
    initialUrl: String,
    onDismiss: () -> Unit,
    onSave: (String) -> String?
) {
    var text by remember { mutableStateOf(initialUrl) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_manual_url_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        errorMessage = null
                    },
                    label = { Text(stringResource(R.string.gateway_url_label)) },
                    placeholder = { Text(stringResource(R.string.dialog_manual_url_hint), fontSize = 12.sp) },
                    isError = errorMessage != null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_url_input")
                )
                if (errorMessage != null) {
                    Text(
                        text = errorMessage ?: "",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { errorMessage = onSave(text) },
                modifier = Modifier.testTag("save_manual_url_button")
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
private fun PortConfigDialog(
    initialPort: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> String?
) {
    var text by remember { mutableStateOf(initialPort.toString()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_port_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it.filter { ch -> ch.isDigit() }.take(5)
                        errorMessage = null
                    },
                    label = { Text(stringResource(R.string.dialog_port_hint)) },
                    isError = errorMessage != null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("server_port_input")
                )
                if (errorMessage != null) {
                    Text(
                        text = errorMessage ?: "",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = text.toIntOrNull()
                    if (parsed == null) {
                        errorMessage = "Masukkan angka port yang valid."
                    } else {
                        errorMessage = onSave(parsed)
                    }
                },
                modifier = Modifier.testTag("save_port_button")
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
private fun NoticeBanner(
    bgColor: Color,
    textColor: Color,
    text: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Info, contentDescription = null, tint = textColor, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = text, color = textColor, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

@Composable
fun CopyableDataRow(
    label: String,
    value: String,
    toastMessage: String,
    copyEnabled: Boolean = true,
    copyButtonTestTag: String = "copy_button",
    helperText: String? = null,
    extraAction: (@Composable () -> Unit)? = null
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFFF1F5F9))
                .padding(start = 12.dp, top = 2.dp, bottom = 2.dp, end = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                color = if (copyEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (extraAction != null) {
                    extraAction()
                }
                if (copyEnabled) {
                    CopyButton(
                        textToCopy = value,
                        toastMessage = toastMessage,
                        iconTint = MaterialTheme.colorScheme.primary,
                        testTag = copyButtonTestTag
                    )
                }
            }
        }
        if (!helperText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = helperText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun CopyButton(
    textToCopy: String,
    toastMessage: String,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    testTag: String = "copy_button"
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    var isCopied by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    IconButton(
        onClick = {
            clipboardManager.setText(AnnotatedString(textToCopy))
            Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
            isCopied = true
            coroutineScope.launch {
                delay(1800)
                isCopied = false
            }
        },
        modifier = Modifier.testTag(testTag)
    ) {
        if (isCopied) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = stringResource(R.string.cd_copied),
                tint = ButtonActiveGreen,
                modifier = Modifier.size(20.dp)
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.ContentCopy,
                contentDescription = stringResource(R.string.cd_copy_clipboard),
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
