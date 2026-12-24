package com.example

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URI

enum class GatewayUrlMode {
    AUTO,
    MANUAL
}

/**
 * Manages automatic vs manual Gateway URL configuration, preferred server port,
 * and live bound port / bind error state. Stored in the private preferences file
 * excluded from Auto Backup and device transfer.
 */
object GatewayConfigManager {
    private const val PREFS_NAME = "ider_vps_node_prefs"
    private const val KEY_URL_MODE = "gateway_url_mode"
    private const val KEY_MANUAL_URL = "gateway_manual_url"
    private const val KEY_PREFERRED_PORT = "gateway_preferred_port"

    const val DEFAULT_PORT = 8080
    const val MIN_PORT = 1024
    const val MAX_PORT = 65535

    private val _urlMode = MutableStateFlow(GatewayUrlMode.AUTO)
    val urlMode: StateFlow<GatewayUrlMode> = _urlMode.asStateFlow()

    private val _manualUrl = MutableStateFlow("")
    val manualUrl: StateFlow<String> = _manualUrl.asStateFlow()

    private val _preferredPort = MutableStateFlow(DEFAULT_PORT)
    val preferredPort: StateFlow<Int> = _preferredPort.asStateFlow()

    private val _activeBoundPort = MutableStateFlow<Int?>(null)
    val activeBoundPort: StateFlow<Int?> = _activeBoundPort.asStateFlow()

    private val _serverError = MutableStateFlow<String?>(null)
    val serverError: StateFlow<String?> = _serverError.asStateFlow()

    @Synchronized
    fun ensureInitialized(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedMode = prefs.getString(KEY_URL_MODE, GatewayUrlMode.AUTO.name)
        _urlMode.value = runCatching { GatewayUrlMode.valueOf(savedMode ?: GatewayUrlMode.AUTO.name) }
            .getOrDefault(GatewayUrlMode.AUTO)
        _manualUrl.value = prefs.getString(KEY_MANUAL_URL, "").orEmpty()
        val savedPort = prefs.getInt(KEY_PREFERRED_PORT, DEFAULT_PORT)
        _preferredPort.value = if (savedPort in MIN_PORT..MAX_PORT) savedPort else DEFAULT_PORT
    }

    @Synchronized
    fun setUrlMode(context: Context, mode: GatewayUrlMode) {
        ensureInitialized(context)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_URL_MODE, mode.name).apply()
        _urlMode.value = mode
    }

    /**
     * Validates and saves a custom Gateway URL (e.g., HTTPS tunnel URL or custom LAN URL).
     * Returns null on success or a user-facing Indonesian error message on invalid input.
     */
    @Synchronized
    fun saveManualUrl(context: Context, rawInput: String): String? {
        val cleaned = rawInput.trim().trimEnd('/')
        if (cleaned.isEmpty()) {
            return "URL tidak boleh kosong."
        }
        if (cleaned.contains('\r') || cleaned.contains('\n') || cleaned.contains(' ')) {
            return "URL tidak boleh mengandung spasi atau baris baru."
        }
        val uri = try {
            URI(cleaned)
        } catch (_: Exception) {
            return "Format URL tidak valid."
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return "URL harus dimulai dengan http:// atau https://"
        }
        if (uri.host.isNullOrBlank()) {
            return "Nama host atau IP tidak valid."
        }
        if (!uri.userInfo.isNullOrBlank()) {
            return "Jangan masukkan username/password di dalam URL."
        }
        if (uri.port != -1 && uri.port !in 1..MAX_PORT) {
            return "Port pada URL harus di antara 1 sampai $MAX_PORT."
        }

        ensureInitialized(context)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_MANUAL_URL, cleaned)
            .putString(KEY_URL_MODE, GatewayUrlMode.MANUAL.name)
            .apply()
        _manualUrl.value = cleaned
        _urlMode.value = GatewayUrlMode.MANUAL
        return null
    }

    @Synchronized
    fun savePreferredPort(context: Context, port: Int): String? {
        if (port !in MIN_PORT..MAX_PORT) {
            return "Port harus di antara $MIN_PORT sampai $MAX_PORT."
        }
        ensureInitialized(context)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_PREFERRED_PORT, port).apply()
        _preferredPort.value = port
        return null
    }

    fun getPreferredPort(context: Context): Int {
        ensureInitialized(context)
        return _preferredPort.value
    }

    fun setBoundPort(port: Int?) {
        _activeBoundPort.value = port
    }

    fun setServerError(message: String?) {
        _serverError.value = message
    }

    fun resolveEffectivePort(): Int = _activeBoundPort.value ?: _preferredPort.value

    fun resolveAutoGatewayUrl(localIp: String?): String? {
        if (localIp.isNullOrBlank()) return null
        return "http://$localIp:${resolveEffectivePort()}/api"
    }

    fun resolveDisplayGatewayUrl(localIp: String?): String? {
        return when (_urlMode.value) {
            GatewayUrlMode.AUTO -> resolveAutoGatewayUrl(localIp)
            GatewayUrlMode.MANUAL -> _manualUrl.value.ifBlank { null }
        }
    }

    fun resolveLocalHealthUrl(localIp: String?): String? {
        if (localIp.isNullOrBlank()) return null
        return "http://$localIp:${resolveEffectivePort()}/health"
    }
}
