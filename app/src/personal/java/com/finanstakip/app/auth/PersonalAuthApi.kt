package com.finanstakip.app.auth

import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val CALLBACK = "com.financepro.budget.personal://auth/callback"
private const val MAX_RESPONSE_BYTES = 64 * 1024
private const val TIMEOUT_MILLIS = 12_000
internal const val LOGIN_WINDOW_MILLIS = 10 * 60_000L

internal data class PersonalSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
)

internal class AuthRejected : IOException()

internal class PersonalAuthApi(private val services: PersonalServices) {
    private val base = services.authUrl

    fun googleSignInUri(verifier: String): Uri {
        val challenge = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Uri.parse("$base/authorize").buildUpon()
            .appendQueryParameter("provider", "google")
            .appendQueryParameter("redirect_to", CALLBACK)
            .appendQueryParameter("code_challenge", base64Url(challenge))
            .appendQueryParameter("code_challenge_method", "s256")
            .appendQueryParameter("prompt", "select_account")
            .build()
    }

    suspend fun exchange(code: String, verifier: String): PersonalSession = token(
        grant = "pkce",
        body = JSONObject().put("auth_code", code).put("code_verifier", verifier),
    )

    suspend fun refresh(refreshToken: String): PersonalSession = token(
        grant = "refresh_token",
        body = JSONObject().put("refresh_token", refreshToken),
    )

    suspend fun verify(accessToken: String) {
        requireOwner(request("/user", accessToken))
    }

    suspend fun logout(accessToken: String) {
        request("/logout?scope=local", bearer = accessToken, body = JSONObject())
    }

    private suspend fun token(grant: String, body: JSONObject): PersonalSession {
        val result = request("/token?grant_type=$grant", body = body)
        requireOwner(result.getJSONObject("user"))
        val session = PersonalSession(
            accessToken = result.getString("access_token"),
            refreshToken = result.getString("refresh_token"),
            expiresAt = result.optLong("expires_at").takeIf { it > 0 }
                ?: System.currentTimeMillis() / 1_000 + result.getLong("expires_in"),
        )
        if (session.accessToken.isBlank() || session.refreshToken.isBlank() ||
            session.expiresAt <= System.currentTimeMillis() / 1_000
        ) throw AuthRejected()
        return session
    }

    private suspend fun request(
        route: String,
        bearer: String? = null,
        body: JSONObject? = null,
    ): JSONObject = withContext(Dispatchers.IO) {
        val connection = URI(base + route).toURL().openConnection() as HttpURLConnection
        try {
            // An unexpected redirect must never forward an account token to a different origin.
            connection.instanceFollowRedirects = false
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            if (bearer != null) connection.setRequestProperty("Authorization", "Bearer $bearer")
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                val bytes = body.toString().toByteArray()
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            if (status in setOf(400, 401, 403, 422) ||
                (status == 404 && route == "/token?grant_type=pkce" && connection.isExpiredFlow())
            ) throw AuthRejected()
            if (status !in 200..299) throw IOException("Authentication endpoint unavailable")
            if (status == 204) JSONObject() else connection.inputStream.use(::readJson)
        } finally {
            connection.disconnect()
        }
    }

    private fun requireOwner(profile: JSONObject) {
        val isOwner = services.isOwner(profile.optString("email"))
        val provider = profile.optJSONObject("app_metadata")?.optString("provider")
        val emailVerified = profile.optString("email_confirmed_at").let { it.isNotBlank() && it != "null" }
        if (!isOwner || provider != "google" || !emailVerified) throw AuthRejected()
    }
}

internal fun newVerifier(): String = base64Url(ByteArray(32).also(SecureRandom()::nextBytes))

internal fun googleCallback(uri: Uri?): Boolean =
    uri?.scheme == "com.financepro.budget.personal" && uri.authority == "auth" && uri.path == "/callback"

private fun HttpURLConnection.isExpiredFlow(): Boolean = runCatching {
    errorStream?.use(::readJson)?.optString("error_code") == "flow_state_not_found"
}.getOrDefault(false)

private fun readJson(input: InputStream): JSONObject {
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(4_096)
    while (true) {
        val count = input.read(buffer)
        if (count == -1) break
        if (bytes.size() + count > MAX_RESPONSE_BYTES) throw IOException("Authentication response is too large")
        bytes.write(buffer, 0, count)
    }
    val body = bytes.toString(Charsets.UTF_8.name())
    return if (body.isBlank()) JSONObject() else JSONObject(body)
}

private fun base64Url(bytes: ByteArray): String =
    Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
