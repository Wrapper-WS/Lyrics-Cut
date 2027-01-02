package com.example.youtube

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

sealed interface YouTubeAuthOutcome {
    data class Authorized(val accessToken: String) : YouTubeAuthOutcome
    data class NeedsResolution(val pendingIntent: PendingIntent) : YouTubeAuthOutcome
    data class NotConfigured(val message: String) : YouTubeAuthOutcome
    data class Cancelled(val message: String) : YouTubeAuthOutcome
    data class Error(val message: String) : YouTubeAuthOutcome
}

/**
 * Handles Google Identity Services AuthorizationClient for YouTube Data API v3.
 * Requests ONLY the youtube.upload scope directly from the phone — no client secret in the app.
 */
object YouTubeAuthManager {
    const val YOUTUBE_UPLOAD_SCOPE = "https://www.googleapis.com/auth/youtube.upload"
    const val APP_PACKAGE_NAME_FALLBACK = "com.aistudio.lyriccut.kvnrqx"

    private const val TOKEN_CACHE_TTL_MS = 45L * 60L * 1_000L

    @Volatile
    private var cachedToken: String? = null

    @Volatile
    private var cachedTokenAtMs: Long = 0L

    private fun buildRequest(): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(YOUTUBE_UPLOAD_SCOPE)))
            .build()

    fun getCachedTokenIfFresh(nowMs: Long = System.currentTimeMillis()): String? {
        val token = cachedToken ?: return null
        return if (nowMs - cachedTokenAtMs < TOKEN_CACHE_TTL_MS) token else null
    }

    fun cacheToken(token: String) {
        if (token.isNotBlank()) {
            cachedToken = token
            cachedTokenAtMs = System.currentTimeMillis()
        }
    }

    fun clearInMemoryToken() {
        cachedToken = null
        cachedTokenAtMs = 0L
    }

    /**
     * Starts or refreshes authorization using Google Identity Services AuthorizationClient.
     * Can be called with an Activity (for Connect YouTube) or applicationContext (for background refresh).
     */
    suspend fun authorize(context: Context): YouTubeAuthOutcome = withContext(Dispatchers.IO) {
        val client = runCatching { Identity.getAuthorizationClient(context) }.getOrElse {
            return@withContext YouTubeAuthOutcome.NotConfigured(notConfiguredMessage(context))
        }
        try {
            val result: AuthorizationResult = Tasks.await(
                client.authorize(buildRequest()),
                30,
                TimeUnit.SECONDS
            )
            val pending = result.pendingIntent
            if (result.hasResolution() && pending != null) {
                return@withContext YouTubeAuthOutcome.NeedsResolution(pending)
            }
            val token = result.accessToken
            if (!token.isNullOrBlank()) {
                cacheToken(token)
                return@withContext YouTubeAuthOutcome.Authorized(token)
            }
            return@withContext YouTubeAuthOutcome.Error(
                "Google did not return permission to upload to YouTube. Please try connecting again."
            )
        } catch (e: Exception) {
            val cause = e.cause ?: e
            mapAuthException(context, cause)
        }
    }

    /**
     * Parses the Activity result returned after launching [YouTubeAuthOutcome.NeedsResolution.pendingIntent].
     */
    fun parseAuthorizationIntent(
        context: Context,
        resultCode: Int,
        data: Intent?
    ): YouTubeAuthOutcome {
        if (resultCode != Activity.RESULT_OK || data == null) {
            return YouTubeAuthOutcome.Cancelled("YouTube connection was cancelled.")
        }
        return try {
            val result = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            if (!token.isNullOrBlank()) {
                cacheToken(token)
                YouTubeAuthOutcome.Authorized(token)
            } else {
                YouTubeAuthOutcome.Error(
                    "Could not get permission to upload to YouTube. Please try again."
                )
            }
        } catch (e: Exception) {
            mapAuthException(context, e)
        }
    }

    /**
     * Clears an expired/rejected access token from Google Play services cache.
     */
    suspend fun clearToken(context: Context, token: String?) = withContext(Dispatchers.IO) {
        clearInMemoryToken()
        if (token.isNullOrBlank()) return@withContext
        runCatching {
            val request = ClearTokenRequest.builder()
                .setToken(token)
                .build()
            Tasks.await(Identity.getAuthorizationClient(context).clearToken(request), 15, TimeUnit.SECONDS)
        }
    }

    /**
     * Disconnects YouTube by revoking the youtube.upload scope grant and clearing cached tokens.
     */
    suspend fun disconnect(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        val oldToken = cachedToken
        clearInMemoryToken()
        runCatching {
            val client = Identity.getAuthorizationClient(context)
            if (!oldToken.isNullOrBlank()) {
                runCatching {
                    val clearReq = ClearTokenRequest.builder().setToken(oldToken).build()
                    Tasks.await(client.clearToken(clearReq), 15, TimeUnit.SECONDS)
                }
            }
            val revokeReq = RevokeAccessRequest.builder()
                .setScopes(listOf(Scope(YOUTUBE_UPLOAD_SCOPE)))
                .build()
            Tasks.await(client.revokeAccess(revokeReq), 20, TimeUnit.SECONDS)
            Unit
        }
    }

    private fun mapAuthException(context: Context, error: Throwable): YouTubeAuthOutcome {
        val apiEx = error as? ApiException
        val code = apiEx?.statusCode
        val msg = error.message.orEmpty()
        return when {
            code == CommonStatusCodes.CANCELED ->
                YouTubeAuthOutcome.Cancelled("YouTube connection was cancelled.")
            code == CommonStatusCodes.DEVELOPER_ERROR ||
                code == 12500 || // SIGN_IN_FAILED
                code == 28433 || // CANNOT_USE_GOOGLE_ID_CREDENTIAL / unconfigured client
                msg.contains("10:", ignoreCase = true) ||
                msg.contains("DEVELOPER_ERROR", ignoreCase = true) ||
                msg.contains("OAuth", ignoreCase = true) ||
                msg.contains("unregistered", ignoreCase = true) ->
                YouTubeAuthOutcome.NotConfigured(notConfiguredMessage(context))
            code == CommonStatusCodes.NETWORK_ERROR ->
                YouTubeAuthOutcome.Error("No internet connection. Check your connection and try again.")
            code == CommonStatusCodes.API_NOT_CONNECTED ||
                code == CommonStatusCodes.INTERNAL_ERROR ->
                YouTubeAuthOutcome.NotConfigured(notConfiguredMessage(context))
            else -> YouTubeAuthOutcome.Error(
                "Could not connect to YouTube right now. Make sure Google sign-in is set up for this app and try again."
            )
        }
    }

    fun notConfiguredMessage(context: Context): String {
        val pkg = context.packageName.ifBlank { APP_PACKAGE_NAME_FALLBACK }
        return "YouTube sign-in isn't set up for this copy of the app yet. " +
            "Everything else in LyricCut still works. To turn it on, add Android OAuth " +
            "for package $pkg with this build's SHA-1 in Google Cloud Console and enable YouTube Data API v3."
    }
}
