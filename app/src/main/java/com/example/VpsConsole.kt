package com.example

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun VpsConsole(
    isServiceRunning: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current
    val nodeName by NodeTokenManager.nodeName.collectAsStateWithLifecycle()

    var command by remember { mutableStateOf("") }
    val logs = remember {
        mutableStateListOf(
            "ider VPS Local Console (Tanpa Termux)",
            "Node ID: ${nodeName.ifBlank { "ider-vps" }}",
            "Ketik 'help' untuk melihat perintah nyata (web, file, SQLite)."
        )
    }
    val listState = rememberLazyListState()

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.size - 1)
        }
    }

    fun executeCommand(cmd: String) {
        val trimmed = cmd.trim()
        if (trimmed.isEmpty()) return
        command = ""
        logs.add("${nodeName.ifBlank { "ider-vps" }}:~# $trimmed")

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                NodeCommandExecutor.execute(context, trimmed)
            }
            if (result.clearConsole) {
                logs.clear()
            }
            logs.addAll(result.outputLines)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121417))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1E2229))
                .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(
                            if (isServiceRunning) Color(0xFF10B981) else Color(0xFF94A3B8),
                            shape = RoundedCornerShape(4.dp)
                        )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isServiceRunning) "Console [ONLINE]" else "Console [OFFLINE]",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            Row {
                IconButton(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(logs.joinToString("\n")))
                        Toast.makeText(context, "Log terminal disalin!", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.testTag("copy_console_log_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "Salin Log",
                        tint = Color(0xFFA0AEC0),
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = {
                        logs.clear()
                        logs.add("Konsol dibersihkan.")
                    },
                    modifier = Modifier.testTag("clear_console_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = "Bersihkan Konsol",
                        tint = Color(0xFFA0AEC0),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(16.dp),
            state = listState
        ) {
            items(logs) { log ->
                val textColor = when {
                    log.contains(":~#") -> Color(0xFF38BDF8)
                    log.startsWith("error:") -> Color(0xFFF87171)
                    log.startsWith("[OK]") -> Color(0xFF4ADE80)
                    log.startsWith("[") -> Color(0xFFFBBF24)
                    else -> Color(0xFFCBD5E1)
                }
                Text(
                    text = log,
                    color = textColor,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
                Spacer(modifier = Modifier.height(3.dp))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF181B20))
        ) {
            Text(
                text = "Pintasan perintah (ketuk untuk menjalankan langsung):",
                color = Color(0xFF94A3B8),
                fontSize = 11.sp,
                modifier = Modifier.padding(start = 12.dp, top = 6.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("help", "status", "services", "ls", "db list", "ip", "uptime").forEach { cmd ->
                    Surface(
                        onClick = { executeCommand(cmd) },
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF282F3B)
                    ) {
                        Text(
                            text = cmd,
                            color = Color(0xFFCBD5E1),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1E2229))
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "node:~#",
                color = Color(0xFF38BDF8),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                modifier = Modifier.padding(end = 6.dp)
            )
            TextField(
                value = command,
                onValueChange = { command = it },
                modifier = Modifier
                    .weight(1f)
                    .testTag("console_command_input"),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = Color(0xFF4ADE80)
                ),
                textStyle = LocalTextStyle.current.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp
                ),
                singleLine = true,
                placeholder = { Text("Ketik perintah...", color = Color.Gray, fontSize = 13.sp) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { executeCommand(command) })
            )
            IconButton(
                onClick = { executeCommand(command) },
                modifier = Modifier.testTag("console_send_button")
            ) {
                Icon(
                    Icons.Default.Send,
                    contentDescription = "Kirim",
                    tint = Color(0xFF4ADE80),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
