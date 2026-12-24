package com.example

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.BindException
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URLDecoder

/**
 * Embedded HTTP Server & REST API running directly on the Android device:
 * - GET  /web/ & /web/<path>     : Public static web hosting (HTML/CSS/JS/images) from app-private www/
 * - GET  /health                 : Public minimal liveness check (no token or sensitive telemetry)
 * - GET  /api, /api/status       : Authenticated node telemetry & live service summary
 * - GET  /api/containers         : Authenticated live service states
 * - POST /api/containers/<id>/state : Authenticated toggle for web/db services
 * - GET/POST/PUT/DELETE /api/db  : Authenticated real Room SQLite key-value REST API
 * - GET/POST/DELETE /api/files   : Authenticated sandboxed workspace file management
 * - POST /api/console            : Authenticated safe command execution (NodeCommandExecutor)
 */
class VpsGatewayServer(
    context: Context,
    private val preferredPort: Int = GatewayConfigManager.DEFAULT_PORT,
    private val onBoundPortChanged: ((Int, Boolean) -> Unit)? = null
) {
    private val appContext = context.applicationContext
    private val kvRepo = KvRepository.getInstance(appContext)
    private var serverSocket: ServerSocket? = null
    private var job: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO)

    @Volatile
    var isServerRunning = false
        private set

    @Volatile
    var boundPort: Int? = null
        private set

    fun start() {
        if (isServerRunning) return
        NodeTokenManager.ensureInitialized(appContext)
        GatewayConfigManager.ensureInitialized(appContext)
        WebWorkspaceManager.ensureInitialized(appContext)
        GatewayConfigManager.setServerError(null)

        job = scope.launch {
            val socket = bindWithFallback()
            if (socket == null) {
                val maxPort = (preferredPort + MAX_FALLBACK_OFFSET).coerceAtMost(GatewayConfigManager.MAX_PORT)
                val msg = "Port $preferredPort sampai $maxPort sedang dipakai aplikasi lain."
                GatewayConfigManager.setBoundPort(null)
                GatewayConfigManager.setServerError(msg)
                Log.e(TAG, msg)
                isServerRunning = false
                return@launch
            }

            try {
                serverSocket = socket
                val actualPort = socket.localPort
                boundPort = actualPort
                isServerRunning = true
                GatewayConfigManager.setBoundPort(actualPort)
                GatewayConfigManager.setServerError(null)
                onBoundPortChanged?.invoke(actualPort, actualPort != preferredPort)
                Log.i(TAG, "Server listening on 0.0.0.0:$actualPort")

                while (isActive && serverSocket != null && !serverSocket!!.isClosed) {
                    try {
                        val client = serverSocket!!.accept()
                        launch { handleClient(client) }
                    } catch (_: Exception) {
                        if (!isActive) break
                    }
                }
            } catch (e: Exception) {
                GatewayConfigManager.setServerError("Server berhenti: ${e.message ?: "kesalahan jaringan"}")
                Log.e(TAG, "Server loop error: ${e.message}")
            } finally {
                isServerRunning = false
                boundPort = null
                GatewayConfigManager.setBoundPort(null)
            }
        }
    }

    private fun bindWithFallback(): ServerSocket? {
        val maxPort = (preferredPort + MAX_FALLBACK_OFFSET).coerceAtMost(GatewayConfigManager.MAX_PORT)
        for (candidate in preferredPort..maxPort) {
            try {
                return ServerSocket(candidate).apply { reuseAddress = true }
            } catch (_: BindException) {
                Log.w(TAG, "Port $candidate occupied, trying next")
            } catch (e: Exception) {
                Log.e(TAG, "Cannot bind port $candidate: ${e.message}")
                break
            }
        }
        return null
    }

    fun stop() {
        isServerRunning = false
        boundPort = null
        GatewayConfigManager.setBoundPort(null)
        try {
            job?.cancel()
            serverSocket?.close()
            serverSocket = null
        } catch (_: Exception) {}
    }

    private fun handleClient(client: Socket) {
        try {
            client.soTimeout = 5000
            val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.UTF_8))
            val output: OutputStream = client.getOutputStream()

            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            val method = parts.getOrNull(0)?.uppercase() ?: "GET"
            val rawTarget = parts.getOrNull(1) ?: "/"
            val rawPath = rawTarget.substringBefore("?")
            val queryString = rawTarget.substringAfter("?", "")
            val path = rawPath.trimEnd('/').ifEmpty { "/" }

            val headers = mutableMapOf<String, String>()
            var headerLine = reader.readLine()
            var headerCount = 0
            while (!headerLine.isNullOrEmpty() && headerCount < MAX_HEADERS) {
                val sep = headerLine.indexOf(':')
                if (sep > 0) {
                    headers[headerLine.substring(0, sep).trim().lowercase()] =
                        headerLine.substring(sep + 1).trim()
                }
                headerCount++
                headerLine = reader.readLine()
            }

            val allowedOrigin = resolveAllowedOrigin(headers["origin"])
            val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
            if (contentLength < 0 || contentLength > MAX_BODY_BYTES) {
                sendJson(output, 413, "Payload Too Large", allowedOrigin,
                    JSONObject().put("success", false).put("error", "payload_too_large"))
                return
            }

            val requestBody = if (contentLength > 0) {
                val chars = CharArray(contentLength)
                var readSoFar = 0
                while (readSoFar < contentLength) {
                    val read = reader.read(chars, readSoFar, contentLength - readSoFar)
                    if (read == -1) break
                    readSoFar += read
                }
                String(chars, 0, readSoFar)
            } else {
                ""
            }

            if (method == "OPTIONS") {
                val corsHeaders = buildCorsHeaders(allowedOrigin, isPreflight = true)
                val response = "HTTP/1.1 204 No Content\r\n" +
                    corsHeaders +
                    "Content-Length: 0\r\n" +
                    "Connection: close\r\n\r\n"
                output.write(response.toByteArray(Charsets.UTF_8))
                output.flush()
                return
            }

            val uniqueNodeName = NodeTokenManager.getNodeName(appContext)
            val activePort = boundPort ?: preferredPort

            // 1. Public Static Web Hosting (/web and /web/*)
            if (path == "/web" || rawPath.startsWith("/web/")) {
                handleStaticWebRequest(output, method, rawPath, uniqueNodeName)
                return
            }

            // 2. Minimal public liveness endpoint
            if (path == "/health" || path == "/api/health" || path == "/") {
                val json = JSONObject().apply {
                    put("success", true)
                    put("status", "online")
                    put("node_name", uniqueNodeName)
                    put("port", activePort)
                    put("web_url_path", "/web/")
                    put("web_active", NodeStateStore.isServiceActive(NodeStateStore.SERVICE_ID_WEB))
                    put("db_active", NodeStateStore.isServiceActive(NodeStateStore.SERVICE_ID_DB))
                    put("auth_required", true)
                    put("message", "Server aktif. Buka /web/ untuk website lokal, atau kirim Node Access Token untuk mengakses /api.")
                }
                sendJson(output, 200, "OK", allowedOrigin, json)
                return
            }

            // 3. Enforce unique per-device Node Access Token on all /api routes
            val providedToken = extractTokenFromHeaders(headers)
            if (!NodeTokenManager.verifyToken(appContext, providedToken)) {
                sendJson(
                    output, 401, "Unauthorized", allowedOrigin,
                    JSONObject().apply {
                        put("success", false)
                        put("error", "unauthorized")
                        put("node_name", uniqueNodeName)
                        put("message", "Token node tidak valid atau tidak ditemukan.")
                    }
                )
                return
            }

            // 4. Authenticated Routes
            when {
                method == "POST" && path.startsWith("/api/containers/") && path.endsWith("/state") -> {
                    val serviceId = path.removePrefix("/api/containers/").removeSuffix("/state").trim('/')
                    handleUpdateServiceState(output, allowedOrigin, serviceId, requestBody)
                }
                path == "/api/containers" -> {
                    sendJson(output, 200, "OK", allowedOrigin, JSONObject().apply {
                        put("success", true)
                        put("node_name", uniqueNodeName)
                        put("containers", buildServicesJson())
                    })
                }
                path == "/api/db" || path.startsWith("/api/db/") -> {
                    handleDbApi(output, allowedOrigin, method, path, requestBody)
                }
                path == "/api/files" -> {
                    handleFilesApi(output, allowedOrigin, method, queryString, requestBody)
                }
                method == "POST" && path == "/api/console" -> {
                    handleConsoleApi(output, allowedOrigin, requestBody)
                }
                else -> {
                    val memory = NodeStateStore.getMemoryUsage(appContext)
                    val localIp = NetworkUtils.getLocalIpAddress()
                    val json = JSONObject().apply {
                        put("success", true)
                        put("status", "connected")
                        put("node", "ider-vps")
                        put("version", "2.0")
                        put("node_name", uniqueNodeName)
                        put("battery", VpsService.batteryLevel.value)
                        put("temperature", VpsService.batteryTemp.value)
                        put("ram_used_mb", memory.usedMb)
                        put("ram_total_mb", memory.totalMb)
                        put("ram_percent", memory.usedPercent)
                        put("uptime_seconds", NodeStateStore.getUptimeSeconds())
                        put("uptime_text", NodeStateStore.formatUptime())
                        put("gateway_port", activePort)
                        put("url_mode", GatewayConfigManager.urlMode.value.name)
                        put("local_ip", localIp ?: JSONObject.NULL)
                        put("web_url", if (localIp != null) "http://$localIp:$activePort/web/" else JSONObject.NULL)
                        put("db_records", runCatching { kvRepo.countBlocking() }.getOrDefault(0))
                        put("web_files", WebWorkspaceManager.countFiles(appContext))
                        put("containers", buildServicesJson())
                        put("message", "Node $uniqueNodeName aktif (Web Server, Database SQLite, & Console API siap).")
                    }
                    sendJson(output, 200, "OK", allowedOrigin, json)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error handling client: ${e.message}")
        } finally {
            try { client.close() } catch (_: Exception) {}
        }
    }

    private fun handleStaticWebRequest(
        output: OutputStream,
        method: String,
        rawPath: String,
        nodeName: String
    ) {
        if (!NodeStateStore.isServiceActive(NodeStateStore.SERVICE_ID_WEB)) {
            val html = buildSimpleHtmlPage("Web Server Dijeda", "Layanan Web Server di <strong>${WebWorkspaceManager.escapeHtml(nodeName)}</strong> sedang berstatus PAUSED.")
            sendBytes(output, 503, "Service Unavailable", "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8), method == "HEAD")
            return
        }
        val subPath = rawPath.removePrefix("/web").trimStart('/')
        val file = WebWorkspaceManager.resolveWebRequestFile(appContext, subPath)
        if (file == null) {
            val html = buildSimpleHtmlPage("404 — Tidak Ditemukan", "File <code>${WebWorkspaceManager.escapeHtml(subPath.ifEmpty { "index.html" })}</code> tidak ada di folder web server.")
            sendBytes(output, 404, "Not Found", "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8), method == "HEAD")
            return
        }
        val mime = WebWorkspaceManager.getMimeType(file.name)
        val bytes = file.readBytes()
        sendBytes(output, 200, "OK", mime, bytes, method == "HEAD")
    }

    private fun handleDbApi(
        output: OutputStream,
        allowedOrigin: String?,
        method: String,
        path: String,
        body: String
    ) {
        if (!NodeStateStore.isServiceActive(NodeStateStore.SERVICE_ID_DB)) {
            sendJson(output, 503, "Service Unavailable", allowedOrigin,
                JSONObject().put("success", false).put("error", "database_paused").put("message", "Database API sedang dijeda (PAUSED)."))
            return
        }
        val pathKey = if (path.startsWith("/api/db/")) {
            runCatching { URLDecoder.decode(path.removePrefix("/api/db/"), "UTF-8") }.getOrDefault("")
        } else ""

        when (method) {
            "GET" -> {
                if (pathKey.isEmpty()) {
                    val items = JSONArray()
                    kvRepo.getAllBlocking().forEach { rec ->
                        items.put(JSONObject().apply {
                            put("key", rec.recordKey)
                            put("value", rec.recordValue)
                            put("updated_at", rec.updatedAt)
                        })
                    }
                    sendJson(output, 200, "OK", allowedOrigin,
                        JSONObject().put("success", true).put("records", items).put("count", items.length()))
                } else {
                    val rec = kvRepo.getByKeyBlocking(pathKey)
                    if (rec == null) {
                        sendJson(output, 404, "Not Found", allowedOrigin,
                            JSONObject().put("success", false).put("error", "not_found"))
                    } else {
                        sendJson(output, 200, "OK", allowedOrigin, JSONObject().apply {
                            put("success", true)
                            put("key", rec.recordKey)
                            put("value", rec.recordValue)
                            put("updated_at", rec.updatedAt)
                        })
                    }
                }
            }
            "POST", "PUT" -> {
                val json = runCatching { JSONObject(body) }.getOrNull()
                if (json == null) {
                    sendJson(output, 400, "Bad Request", allowedOrigin,
                        JSONObject().put("success", false).put("error", "invalid_json"))
                    return
                }
                val key = pathKey.ifEmpty { json.optString("key", "") }
                val value = json.optString("value", "")
                kvRepo.putBlocking(key, value).fold(
                    onSuccess = { rec ->
                        sendJson(output, 200, "OK", allowedOrigin, JSONObject().apply {
                            put("success", true)
                            put("key", rec.recordKey)
                            put("value", rec.recordValue)
                            put("updated_at", rec.updatedAt)
                        })
                    },
                    onFailure = { err ->
                        sendJson(output, 400, "Bad Request", allowedOrigin,
                            JSONObject().put("success", false).put("error", err.message))
                    }
                )
            }
            "DELETE" -> {
                if (pathKey.isEmpty()) {
                    sendJson(output, 400, "Bad Request", allowedOrigin,
                        JSONObject().put("success", false).put("error", "missing_key"))
                    return
                }
                val deleted = kvRepo.deleteBlocking(pathKey)
                sendJson(
                    output, if (deleted) 200 else 404, if (deleted) "OK" else "Not Found", allowedOrigin,
                    JSONObject().put("success", deleted).put("key", pathKey)
                )
            }
            else -> sendJson(output, 405, "Method Not Allowed", allowedOrigin,
                JSONObject().put("success", false).put("error", "method_not_allowed"))
        }
    }

    private fun handleFilesApi(
        output: OutputStream,
        allowedOrigin: String?,
        method: String,
        queryString: String,
        body: String
    ) {
        when (method) {
            "GET" -> {
                val files = JSONArray()
                WebWorkspaceManager.listAllFilesRecursive(appContext).forEach { entry ->
                    files.put(JSONObject().apply {
                        put("path", entry.relativePath)
                        put("name", entry.name)
                        put("is_directory", entry.isDirectory)
                        put("size_bytes", entry.sizeBytes)
                    })
                }
                sendJson(output, 200, "OK", allowedOrigin,
                    JSONObject().put("success", true).put("files", files))
            }
            "POST" -> {
                val json = runCatching { JSONObject(body) }.getOrNull()
                    ?: return sendJson(output, 400, "Bad Request", allowedOrigin,
                        JSONObject().put("success", false).put("error", "invalid_json"))
                val filePath = json.optString("path", "")
                val content = json.optString("content", "")
                WebWorkspaceManager.writeTextFile(appContext, filePath, content).fold(
                    onSuccess = { entry ->
                        sendJson(output, 200, "OK", allowedOrigin, JSONObject().apply {
                            put("success", true)
                            put("path", entry.relativePath)
                            put("web_path", "/web/${entry.relativePath}")
                            put("size_bytes", entry.sizeBytes)
                        })
                    },
                    onFailure = { err ->
                        sendJson(output, 400, "Bad Request", allowedOrigin,
                            JSONObject().put("success", false).put("error", err.message))
                    }
                )
            }
            "DELETE" -> {
                val queryPath = parseQueryParam(queryString, "path")
                val bodyPath = runCatching { JSONObject(body).optString("path", "") }.getOrDefault("")
                val targetPath = queryPath.ifEmpty { bodyPath }
                WebWorkspaceManager.deleteEntry(appContext, targetPath).fold(
                    onSuccess = { sendJson(output, 200, "OK", allowedOrigin, JSONObject().put("success", true)) },
                    onFailure = { err ->
                        sendJson(output, 400, "Bad Request", allowedOrigin,
                            JSONObject().put("success", false).put("error", err.message))
                    }
                )
            }
            else -> sendJson(output, 405, "Method Not Allowed", allowedOrigin,
                JSONObject().put("success", false).put("error", "method_not_allowed"))
        }
    }

    private fun handleConsoleApi(
        output: OutputStream,
        allowedOrigin: String?,
        body: String
    ) {
        val cmd = runCatching { JSONObject(body).optString("command", "") }.getOrDefault("")
        if (cmd.isBlank()) {
            sendJson(output, 400, "Bad Request", allowedOrigin,
                JSONObject().put("success", false).put("error", "missing_command"))
            return
        }
        val result = NodeCommandExecutor.execute(appContext, cmd)
        sendJson(output, 200, "OK", allowedOrigin, JSONObject().apply {
            put("success", true)
            put("command", cmd)
            put("output", result.outputLines.joinToString("\n"))
        })
    }

    private fun handleUpdateServiceState(
        output: OutputStream,
        allowedOrigin: String?,
        serviceId: String,
        body: String
    ) {
        if (serviceId.isBlank() || serviceId.contains('/')) {
            sendJson(output, 400, "Bad Request", allowedOrigin,
                JSONObject().put("success", false).put("error", "invalid_service_id"))
            return
        }
        val stateRaw = runCatching { JSONObject(body).optString("state", "").trim().uppercase() }.getOrDefault("")
        val targetState = runCatching { ContainerState.valueOf(stateRaw) }.getOrNull()
            ?: return sendJson(output, 400, "Bad Request", allowedOrigin,
                JSONObject().put("success", false).put("error", "invalid_state"))
        val updated = NodeStateStore.setContainerState(serviceId, targetState)
            ?: return sendJson(output, 404, "Not Found", allowedOrigin,
                JSONObject().put("success", false).put("error", "service_not_editable"))
        sendJson(output, 200, "OK", allowedOrigin, JSONObject().apply {
            put("success", true)
            put("id", updated.id)
            put("name", updated.name)
            put("status", updated.state.label)
        })
    }

    private fun buildServicesJson(): JSONArray {
        return JSONArray().apply {
            NodeStateStore.containers.value.forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("status", s.state.label)
                    put("service", s.serviceType)
                    put("route", s.routeHint)
                })
            }
        }
    }

    private fun buildSimpleHtmlPage(title: String, bodyHtml: String): String {
        val safeTitle = WebWorkspaceManager.escapeHtml(title)
        return """
            <!DOCTYPE html><html lang="id"><head><meta charset="utf-8"/>
            <meta name="viewport" content="width=device-width,initial-scale=1"/>
            <title>$safeTitle</title>
            <style>body{font-family:system-ui,sans-serif;background:#0f172a;color:#f8fafc;display:grid;place-items:center;min-height:100vh;margin:0;padding:24px}.box{background:#1e293b;padding:24px;border-radius:16px;max-width:460px;width:100%}code{color:#38bdf8}</style>
            </head><body><div class="box"><h2>$safeTitle</h2><p>$bodyHtml</p></div></body></html>
        """.trimIndent()
    }

    private fun parseQueryParam(queryString: String, name: String): String {
        if (queryString.isBlank()) return ""
        return queryString.split('&')
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) null else pair.substring(0, idx) to pair.substring(idx + 1)
            }
            .firstOrNull { it.first == name }
            ?.second
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
            .orEmpty()
    }

    private fun extractTokenFromHeaders(headers: Map<String, String>): String? {
        val authHeader = headers["authorization"]
        if (!authHeader.isNullOrBlank()) {
            val parts = authHeader.trim().split(Regex("\\s+"), limit = 2)
            if (parts.size == 2 && parts[0].equals("Bearer", ignoreCase = true)) {
                return parts[1].trim()
            }
        }
        return headers["x-node-token"]
            ?: headers["x-access-token"]
            ?: headers["x-api-key"]
    }

    private fun resolveAllowedOrigin(origin: String?): String? {
        if (origin.isNullOrBlank()) return null
        return try {
            val uri = URI(origin)
            val scheme = uri.scheme?.lowercase() ?: return null
            val host = uri.host?.lowercase() ?: return null
            val isAllowed = (scheme == "https" && (
                host == "iderg.my.id" ||
                    host == "www.iderg.my.id" ||
                    host.endsWith(".iderg.my.id") ||
                    host.endsWith(".run.app")
                )) ||
                ((scheme == "http" || scheme == "https") && (host == "localhost" || host == "127.0.0.1"))
            if (isAllowed) origin else null
        } catch (_: Exception) {
            null
        }
    }

    private fun buildCorsHeaders(allowedOrigin: String?, isPreflight: Boolean): String {
        if (allowedOrigin == null) return ""
        val sb = StringBuilder()
        sb.append("Access-Control-Allow-Origin: ").append(allowedOrigin).append("\r\n")
        sb.append("Vary: Origin\r\n")
        sb.append("Access-Control-Allow-Private-Network: true\r\n")
        if (isPreflight) {
            sb.append("Access-Control-Allow-Methods: GET, POST, PUT, DELETE, OPTIONS, HEAD\r\n")
            sb.append("Access-Control-Allow-Headers: Authorization, Content-Type, X-Node-Token, X-Access-Token, X-API-Key\r\n")
            sb.append("Access-Control-Max-Age: 86400\r\n")
        }
        return sb.toString()
    }

    private fun sendJson(
        output: OutputStream,
        statusCode: Int,
        statusText: String,
        allowedOrigin: String?,
        json: JSONObject
    ) {
        val bodyBytes = json.toString().toByteArray(Charsets.UTF_8)
        val corsHeaders = buildCorsHeaders(allowedOrigin, isPreflight = false)
        val response = "HTTP/1.1 $statusCode $statusText\r\n" +
            "Content-Type: application/json; charset=utf-8\r\n" +
            "X-Content-Type-Options: nosniff\r\n" +
            "Cache-Control: no-store\r\n" +
            "Content-Length: ${bodyBytes.size}\r\n" +
            corsHeaders +
            "Connection: close\r\n\r\n"
        output.write(response.toByteArray(Charsets.UTF_8))
        output.write(bodyBytes)
        output.flush()
    }

    private fun sendBytes(
        output: OutputStream,
        statusCode: Int,
        statusText: String,
        contentType: String,
        bytes: ByteArray,
        headOnly: Boolean
    ) {
        val response = "HTTP/1.1 $statusCode $statusText\r\n" +
            "Content-Type: $contentType\r\n" +
            "X-Content-Type-Options: nosniff\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Connection: close\r\n\r\n"
        output.write(response.toByteArray(Charsets.UTF_8))
        if (!headOnly) {
            output.write(bytes)
        }
        output.flush()
    }

    companion object {
        private const val TAG = "VpsGatewayServer"
        private const val MAX_HEADERS = 64
        private const val MAX_BODY_BYTES = 262_144
        private const val MAX_FALLBACK_OFFSET = 10
    }
}
