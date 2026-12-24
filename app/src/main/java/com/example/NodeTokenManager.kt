package com.example

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Generates, persists, regenerates, and verifies a unique per-device Node Access Token
 * and Node ID for this Android VPS host. Stored exclusively in private app SharedPreferences
 * (excluded from Auto Backup and device-to-device transfer).
 */
object NodeTokenManager {
    private const val PREFS_NAME = "ider_vps_node_prefs"
    private const val KEY_TOKEN = "node_access_token"
    private const val KEY_NODE_ID = "node_unique_id"
    private const val TOKEN_BYTE_LENGTH = 18
    private const val NODE_ID_BYTE_LENGTH = 3
    private const val TOKEN_PREFIX = "ider-"
    private const val NODE_ID_PREFIX = "ider-vps-"

    private val secureRandom = SecureRandom()

    private val _token = MutableStateFlow("")
    val token: StateFlow<String> = _token.asStateFlow()

    private val _nodeName = MutableStateFlow("")
    val nodeName: StateFlow<String> = _nodeName.asStateFlow()

    @Synchronized
    fun ensureInitialized(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        var dirty = false

        var savedToken = prefs.getString(KEY_TOKEN, null)
        if (savedToken.isNullOrBlank()) {
            savedToken = generateRandomToken()
            editor.putString(KEY_TOKEN, savedToken)
            dirty = true
        }

        var savedNodeName = prefs.getString(KEY_NODE_ID, null)
        if (savedNodeName.isNullOrBlank()) {
            savedNodeName = generateRandomNodeName()
            editor.putString(KEY_NODE_ID, savedNodeName)
            dirty = true
        }

        if (dirty) {
            editor.apply()
        }

        _token.value = savedToken
        _nodeName.value = savedNodeName
    }

    @Synchronized
    fun getToken(context: Context): String {
        if (_token.value.isBlank()) {
            ensureInitialized(context)
        }
        return _token.value
    }

    @Synchronized
    fun getNodeName(context: Context): String {
        if (_nodeName.value.isBlank()) {
            ensureInitialized(context)
        }
        return _nodeName.value
    }

    @Synchronized
    fun regenerateToken(context: Context): String {
        ensureInitialized(context)
        val newToken = generateRandomToken()
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_TOKEN, newToken).apply()
        _token.value = newToken
        return newToken
    }

    fun verifyToken(context: Context, candidate: String?): Boolean {
        val provided = candidate?.trim().orEmpty()
        if (provided.isEmpty()) return false
        val expected = getToken(context)
        if (expected.isEmpty()) return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            provided.toByteArray(Charsets.UTF_8)
        )
    }

    private fun generateRandomToken(): String {
        val bytes = ByteArray(TOKEN_BYTE_LENGTH)
        secureRandom.nextBytes(bytes)
        val encoded = Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        return "$TOKEN_PREFIX$encoded"
    }

    private fun generateRandomNodeName(): String {
        val bytes = ByteArray(NODE_ID_BYTE_LENGTH)
        secureRandom.nextBytes(bytes)
        val hex = bytes.joinToString("") { "%02x".format(it) }
        return "$NODE_ID_PREFIX$hex"
    }
}
