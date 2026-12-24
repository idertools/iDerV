package com.example

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ContainerState(val label: String, val description: String) {
    RUNNING("RUNNING", "Layanan aktif dan menerima request."),
    PAUSED("PAUSED", "Layanan dijeda sementara. Permintaan masuk akan ditahan dengan status 503 sampai dilanjutkan."),
    STOPPED("STOPPED", "Layanan dimatikan.")
}

data class VpsContainer(
    val id: String,
    val name: String,
    val serviceType: String,
    val state: ContainerState,
    val routeHint: String
)

data class MemoryUsageSnapshot(
    val usedMb: Long,
    val totalMb: Long,
    val usedPercent: Int
)

/**
 * Shared live state store synchronizing Dashboard UI, embedded HTTP Server,
 * REST Database API, and the interactive Console.
 */
object NodeStateStore {
    const val SERVICE_ID_API = "api"
    const val SERVICE_ID_WEB = "web"
    const val SERVICE_ID_DB = "db"

    private val _containers = MutableStateFlow(
        listOf(
            VpsContainer(SERVICE_ID_WEB, "Web Server (HTML/JS)", "Static File Host", ContainerState.RUNNING, "/web/"),
            VpsContainer(SERVICE_ID_DB, "Database API (SQLite)", "Room Key-Value REST", ContainerState.RUNNING, "/api/db"),
            VpsContainer(SERVICE_ID_API, "Gateway & Console API", "Remote Auth Control", ContainerState.RUNNING, "/api")
        )
    )
    val containers: StateFlow<List<VpsContainer>> = _containers.asStateFlow()

    private val _serviceStartElapsedMs = MutableStateFlow<Long?>(null)
    val serviceStartElapsedMs: StateFlow<Long?> = _serviceStartElapsedMs.asStateFlow()

    fun isServiceActive(serviceId: String): Boolean {
        return _containers.value.find { it.id == serviceId }?.state == ContainerState.RUNNING
    }

    fun toggleContainerState(id: String) {
        if (id == SERVICE_ID_API) return // Keep core Gateway API active while main service is on
        _containers.update { list ->
            list.map { item ->
                if (item.id == id) {
                    val nextState = when (item.state) {
                        ContainerState.RUNNING -> ContainerState.PAUSED
                        ContainerState.PAUSED, ContainerState.STOPPED -> ContainerState.RUNNING
                    }
                    item.copy(state = nextState)
                } else {
                    item
                }
            }
        }
    }

    fun setContainerState(idOrName: String, state: ContainerState): VpsContainer? {
        val target = normalizeServiceId(idOrName)
        if (target == SERVICE_ID_API && state != ContainerState.RUNNING) {
            return null
        }
        var updated: VpsContainer? = null
        _containers.update { list ->
            list.map { item ->
                if (item.id == target || item.name.lowercase() == idOrName.trim().lowercase()) {
                    val next = item.copy(state = state)
                    updated = next
                    next
                } else {
                    item
                }
            }
        }
        return updated
    }

    private fun normalizeServiceId(raw: String): String {
        return when (raw.trim().lowercase()) {
            "web", "nginx", "www", "http", "c2" -> SERVICE_ID_WEB
            "db", "sql", "sqlite", "database", "c3" -> SERVICE_ID_DB
            "api", "gateway", "c1" -> SERVICE_ID_API
            else -> raw.trim().lowercase()
        }
    }

    fun markServiceStarted() {
        _serviceStartElapsedMs.value = SystemClock.elapsedRealtime()
    }

    fun markServiceStopped() {
        _serviceStartElapsedMs.value = null
    }

    fun getUptimeSeconds(): Long {
        val start = _serviceStartElapsedMs.value ?: return 0L
        return ((SystemClock.elapsedRealtime() - start) / 1000L).coerceAtLeast(0L)
    }

    fun formatUptime(): String {
        val totalSeconds = getUptimeSeconds()
        if (totalSeconds <= 0L) return "0m"
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            hours > 0L -> "${hours}j ${minutes}m"
            minutes > 0L -> "${minutes}m ${seconds}d"
            else -> "${seconds}d"
        }
    }

    fun getMemoryUsage(context: Context): MemoryUsageSnapshot {
        return try {
            val am = context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            val totalMb = (info.totalMem / (1024L * 1024L)).coerceAtLeast(1L)
            val availMb = (info.availMem / (1024L * 1024L)).coerceIn(0L, totalMb)
            val usedMb = (totalMb - availMb).coerceAtLeast(0L)
            val pct = ((usedMb * 100L) / totalMb).toInt().coerceIn(0, 100)
            MemoryUsageSnapshot(usedMb = usedMb, totalMb = totalMb, usedPercent = pct)
        } catch (_: Exception) {
            MemoryUsageSnapshot(usedMb = 0L, totalMb = 0L, usedPercent = 0)
        }
    }
}
