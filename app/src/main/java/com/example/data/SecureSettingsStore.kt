package com.example.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SecureSettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _hasSavedKey = MutableStateFlow(readApiKey().isNotBlank())
    val hasSavedKey: StateFlow<Boolean> = _hasSavedKey.asStateFlow()

    private val _keepHistory = MutableStateFlow(prefs.getBoolean(KEY_KEEP_HISTORY, true))
    val keepHistory: StateFlow<Boolean> = _keepHistory.asStateFlow()

    private val _videoStyle = MutableStateFlow(
        VideoStyle.fromId(prefs.getString(KEY_VIDEO_STYLE, VideoStyle.DEFAULT.id))
    )
    val videoStyle: StateFlow<VideoStyle> = _videoStyle.asStateFlow()

    private val _youtubeConnected = MutableStateFlow(prefs.getBoolean(KEY_YOUTUBE_CONNECTED, false))
    val youtubeConnected: StateFlow<Boolean> = _youtubeConnected.asStateFlow()

    fun readApiKey(): String {
        val cipherTextBase64 = prefs.getString(KEY_API_KEY_ENC, null) ?: return ""
        val ivBase64 = prefs.getString(KEY_API_KEY_IV, null) ?: return ""
        return runCatching {
            val secretKey = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
            val encrypted = Base64.decode(cipherTextBase64, Base64.NO_WRAP)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        }.getOrElse {
            ""
        }
    }

    fun getMaskedKeyHint(): String {
        val key = readApiKey()
        if (key.isBlank()) return ""
        return if (key.length > 8) {
            "••••••••${key.takeLast(4)}"
        } else {
            "••••••••"
        }
    }

    fun saveApiKey(rawKey: String) {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            clearApiKey()
            return
        }
        runCatching {
            val secretKey = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val encrypted = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
            prefs.edit()
                .putString(KEY_API_KEY_ENC, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .putString(KEY_API_KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                .apply()
            _hasSavedKey.value = true
        }.onFailure {
            prefs.edit()
                .remove(KEY_API_KEY_ENC)
                .remove(KEY_API_KEY_IV)
                .apply()
            _hasSavedKey.value = false
        }
    }

    fun clearApiKey() {
        prefs.edit()
            .remove(KEY_API_KEY_ENC)
            .remove(KEY_API_KEY_IV)
            .apply()
        _hasSavedKey.value = false
    }

    fun setKeepHistory(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KEEP_HISTORY, enabled).apply()
        _keepHistory.value = enabled
    }

    fun setVideoStyle(style: VideoStyle) {
        prefs.edit().putString(KEY_VIDEO_STYLE, style.id).apply()
        _videoStyle.value = style
    }

    fun setYouTubeConnected(connected: Boolean) {
        prefs.edit().putBoolean(KEY_YOUTUBE_CONNECTED, connected).apply()
        _youtubeConnected.value = connected
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val PREFS_NAME = "lyriccut_settings"
        private const val KEY_API_KEY_ENC = "ai_key_enc"
        private const val KEY_API_KEY_IV = "ai_key_iv"
        private const val KEY_KEEP_HISTORY = "keep_history"
        private const val KEY_VIDEO_STYLE = "video_style"
        private const val KEY_YOUTUBE_CONNECTED = "youtube_connected"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "lyriccut_api_key_master"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
