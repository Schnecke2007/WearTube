package com.wateruse.weartube.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import android.util.Log
import com.wateruse.weartube.BuildConfig
import okhttp3.FormBody
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

/**
 * Google OAuth 2.0 device authorization for Wear OS.
 *
 * The user enters the short code in a browser at the verification URL. The
 * watch never collects a Google password. Tokens are used for read-only
 * YouTube Data API access; public catalogue playback remains independent.
 *
 * Configure an OAuth client of type "TVs and Limited Input devices" through
 * YT_OAUTH_CLIENT_ID and YT_OAUTH_CLIENT_SECRET at build time.
 */
object TvAuth {
    private const val DEVICE_CODE_URL = "https://oauth2.googleapis.com/device/code"
    private const val TOKEN_URL = "https://oauth2.googleapis.com/token"
    private const val SCOPE = "https://www.googleapis.com/auth/youtube.readonly"
    private const val DEVICE_GRANT = "urn:ietf:params:oauth:grant-type:device_code"
    private const val KEY_ALIAS = "schnecke.music.google.refresh.v1"

    private val clientId: String get() = BuildConfig.GOOGLE_OAUTH_CLIENT_ID.trim()
    private val clientSecret: String get() = BuildConfig.GOOGLE_OAUTH_CLIENT_SECRET.trim()

    private lateinit var prefs: SharedPreferences

    @Volatile
    var accessToken: String? = null
        private set

    @Volatile
    var pollIntervalSec: Int = 5
        private set

    private var expiresAtMs: Long = 0

    val configurationMessage: String
        get() = "This build has no Google TV OAuth client. Configure YT_OAUTH_CLIENT_ID and YT_OAUTH_CLIENT_SECRET, then rebuild the APK."

    val credentialsConfigured: Boolean
        get() = clientId.isNotBlank() && clientSecret.isNotBlank()

    fun init(context: Context) {
        prefs = context.getSharedPreferences("schnecke_music_tv_auth", Context.MODE_PRIVATE)
        // Keep short-lived access tokens in memory only. The refresh token is
        // encrypted with an Android Keystore AES-GCM key before it is persisted.
        accessToken = null
        expiresAtMs = 0
    }

    private fun ensureInitialized() {
        check(::prefs.isInitialized) { "Google account storage has not been initialized." }
    }

    private fun encryptionKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore")
        keyStore.load(null)
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encryptRefreshToken(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey())
        val encrypted = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
        val combined = cipher.iv + encrypted
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decryptRefreshToken(value: String): String? {
        return try {
            val combined = Base64.decode(value, Base64.NO_WRAP)
            if (combined.size <= 12) return null
            val iv = combined.copyOfRange(0, 12)
            val encrypted = combined.copyOfRange(12, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, encryptionKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), StandardCharsets.UTF_8)
        } catch (error: Exception) {
            Log.w("SchneckeAuth", "Could not decrypt saved Google token: " + error.message)
            null
        }
    }

    val refreshToken: String?
        get() {
            ensureInitialized()
            val encrypted = prefs.getString("refresh_enc", null) ?: return null
            return decryptRefreshToken(encrypted)
        }

    val isSignedIn: Boolean
        get() = refreshToken != null

    data class DeviceCode(
        val deviceCode: String,
        val userCode: String,
        val url: String,
        val intervalSec: Int,
        val expiresInSec: Int,
    )

    private fun postForm(url: String, form: FormBody.Builder): JSONObject {
        val request = Request.Builder()
            .url(url)
            .post(form.build())
            .header("Accept", "application/json")
            .build()

        Net.client.newCall(request).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (responseText.isBlank()) {
                throw IOException("Google OAuth returned an empty response (HTTP " + response.code + ").")
            }
            val json = try {
                JSONObject(responseText)
            } catch (_: Exception) {
                throw IOException("Google OAuth returned an unreadable response (HTTP " + response.code + ").")
            }
            if (!response.isSuccessful && json.optString("error").isBlank()) {
                throw IOException("Google OAuth HTTP " + response.code)
            }
            return json
        }
    }

    /** Request a short-lived user code from Google's documented device endpoint. */
    fun requestDeviceCode(): DeviceCode {
        ensureInitialized()
        if (!credentialsConfigured) throw IOException(configurationMessage)

        val response = postForm(
            DEVICE_CODE_URL,
            FormBody.Builder()
                .add("client_id", clientId)
                .add("scope", SCOPE),
        )
        val deviceCode = response.optString("device_code")
        if (deviceCode.isBlank()) {
            val detail = response.optString("error_description").ifBlank { response.optString("error") }
            throw IOException("Could not request a Google sign-in code: " + detail)
        }

        pollIntervalSec = response.optInt("interval", 5).coerceAtLeast(5)
        return DeviceCode(
            deviceCode = deviceCode,
            userCode = response.optString("user_code"),
            url = response.optString("verification_url").ifBlank { "https://www.google.com/device" },
            intervalSec = pollIntervalSec,
            expiresInSec = response.optInt("expires_in", 1800).coerceAtLeast(60),
        )
    }

    /** Poll once; false means approval is still pending. */
    fun pollOnce(deviceCode: String): Boolean {
        ensureInitialized()
        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("device_code", deviceCode)
            .add("grant_type", DEVICE_GRANT)

        if (clientSecret.isNotBlank()) form.add("client_secret", clientSecret)

        val response = postForm(TOKEN_URL, form)
        val access = response.optString("access_token")
        if (access.isNotBlank()) {
            store(
                access = access,
                refresh = response.optString("refresh_token").takeIf { it.isNotBlank() },
                expiresInSec = response.optInt("expires_in", 3600),
            )
            return true
        }

        when (val error = response.optString("error")) {
            "authorization_pending", "" -> return false
            "slow_down" -> {
                pollIntervalSec = (pollIntervalSec + 5).coerceAtMost(60)
                return false
            }
            else -> {
                val detail = response.optString("error_description").ifBlank { error }
                throw IOException(detail.ifBlank { "Google sign-in failed." })
            }
        }
    }

    private fun store(access: String, refresh: String?, expiresInSec: Int) {
        accessToken = access
        expiresAtMs = System.currentTimeMillis() +
            (expiresInSec.coerceAtLeast(120) - 60) * 1000L
        val editor = prefs.edit()
        if (!refresh.isNullOrBlank()) {
            editor.putString("refresh_enc", encryptRefreshToken(refresh))
        }
        // Access tokens are deliberately not persisted.
        editor.remove("access").remove("expires_at").apply()
    }

    /** Refresh the account token when needed. Call from an IO dispatcher. */
    fun refreshIfNeeded(): String? {
        ensureInitialized()
        if (accessToken != null && expiresAtMs > System.currentTimeMillis()) return accessToken
        val refresh = refreshToken ?: return null
        if (!credentialsConfigured) return null

        return try {
            val form = FormBody.Builder()
                .add("client_id", clientId)
                .add("refresh_token", refresh)
                .add("grant_type", "refresh_token")
            if (clientSecret.isNotBlank()) form.add("client_secret", clientSecret)

            val response = postForm(TOKEN_URL, form)
            val access = response.optString("access_token")
            if (access.isBlank()) {
                Log.w("SchneckeAuth", "Google token refresh failed: " + response.optString("error"))
                null
            } else {
                store(access, null, response.optInt("expires_in", 3600))
                access
            }
        } catch (error: Exception) {
            Log.w("SchneckeAuth", "Google token refresh error: " + error.message)
            null
        }
    }

    /** Force the next API request to refresh the short-lived access token. */
    fun invalidateAccessToken() {
        accessToken = null
        expiresAtMs = 0
    }

    fun signOut() {
        ensureInitialized()
        accessToken = null
        expiresAtMs = 0
        prefs.edit().clear().apply()
    }
}
