package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NodeTokenManager.ensureInitialized(applicationContext)
        GatewayConfigManager.ensureInitialized(applicationContext)
        WebWorkspaceManager.ensureInitialized(applicationContext)
        enableEdgeToEdge()

        setContent {
            MyApplicationTheme {
                var selectedTab by remember { mutableIntStateOf(0) }
                var showTermuxSetup by remember { mutableStateOf(false) }
                val isServiceRunning by VpsService.isRunning.collectAsStateWithLifecycle()
                val temp by VpsService.batteryTemp.collectAsStateWithLifecycle()
                val battery by VpsService.batteryLevel.collectAsStateWithLifecycle()
                val localIp by remember {
                    NetworkUtils.observeLocalIp(applicationContext)
                }.collectAsStateWithLifecycle(initialValue = NetworkUtils.getLocalIpAddress())

                var hasNotificationPermission by remember {
                    mutableStateOf(isNotificationPermissionGranted())
                }

                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    hasNotificationPermission = granted
                }

                fun startVpsService() {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    val intent = Intent(this@MainActivity, VpsService::class.java)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        startForegroundService(intent)
                    } else {
                        startService(intent)
                    }
                }

                fun restartGatewayServer() {
                    if (!isServiceRunning) return
                    val intent = Intent(this@MainActivity, VpsService::class.java).apply {
                        action = VpsService.ACTION_RESTART_SERVER
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        startForegroundService(intent)
                    } else {
                        startService(intent)
                    }
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    bottomBar = {
                        if (!showTermuxSetup) {
                            NavigationBar {
                                NavigationBarItem(
                                    selected = selectedTab == 0,
                                    onClick = { selectedTab = 0 },
                                    icon = { Icon(Icons.Default.Home, contentDescription = "Host") },
                                    label = { Text("Host") }
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 1,
                                    onClick = { selectedTab = 1 },
                                    icon = { Icon(Icons.Default.Folder, contentDescription = "Files & DB") },
                                    label = { Text("Files & DB") }
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 2,
                                    onClick = { selectedTab = 2 },
                                    icon = { Icon(Icons.Default.Terminal, contentDescription = "Console") },
                                    label = { Text("Console") }
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 3,
                                    onClick = { selectedTab = 3 },
                                    icon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "Panduan") },
                                    label = { Text("Panduan") }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Surface(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        if (showTermuxSetup) {
                            TermuxSetupScreen(
                                localIp = localIp,
                                onBack = { showTermuxSetup = false }
                            )
                        } else {
                            when (selectedTab) {
                                0 -> VpsDashboard(
                                    isServiceRunning = isServiceRunning,
                                    localIp = localIp,
                                    temp = temp,
                                    battery = battery,
                                    hasNotificationPermission = hasNotificationPermission,
                                    onRequestNotificationPermission = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    },
                                    onToggleService = { checked ->
                                        if (checked) {
                                            startVpsService()
                                        } else {
                                            stopService(Intent(this@MainActivity, VpsService::class.java))
                                        }
                                    },
                                    onRestartGatewayServer = { restartGatewayServer() },
                                    onOpenFilesTab = { selectedTab = 1 },
                                    onOpenGuideTab = { selectedTab = 3 },
                                    onOpenTermuxSetup = { showTermuxSetup = true }
                                )
                                1 -> ServerManagerScreen(
                                    isServiceRunning = isServiceRunning,
                                    localIp = localIp
                                )
                                2 -> VpsConsole(
                                    isServiceRunning = isServiceRunning
                                )
                                else -> GuideBookScreen(
                                    localIp = localIp,
                                    onOpenTermuxSetup = { showTermuxSetup = true }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun isNotificationPermissionGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
}
