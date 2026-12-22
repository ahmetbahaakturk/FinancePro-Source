package com.finanstakip.app.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.finanstakip.app.rehearsal.Installation
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val KEY_ALIAS = "financepro_personal_auth"
private const val REFRESH_KEY = "refresh"
private const val VERIFIER_KEY = "pkce"
private const val INSTALLATION_KEY = "payment_installation"
private val installationLock = Mutex()

internal class PersonalAuthStorage(context: Context) {
    private val storage = context.getSharedPreferences("personal_auth", Context.MODE_PRIVATE)

    suspend fun refreshToken(): String? = read(REFRESH_KEY)

    suspend fun saveSession(session: PersonalSession) = save(REFRESH_KEY, session.refreshToken)

    suspend fun clearSession() = remove(REFRESH_KEY)

    suspend fun startSignIn(verifier: String) = save(
        VERIFIER_KEY,
        JSONObject()
            .put("verifier", verifier)
            .put("expires_at", System.currentTimeMillis() + LOGIN_WINDOW_MILLIS)
            .toString(),
    )

    suspend fun verifier(): String? {
        val pending = read(VERIFIER_KEY)?.let(::JSONObject) ?: return null
        if (pending.optLong("expires_at") <= System.currentTimeMillis()) {
            finishSignIn()
            return null
        }
        return pending.getString("verifier")
    }

    suspend fun finishSignIn() = remove(VERIFIER_KEY)

    suspend fun paymentInstallation(): Installation = installationLock.withLock {
        val saved = read(INSTALLATION_KEY)
        if (saved != null) {
            val data = JSONObject(saved)
            Installation(data.getString("id"), data.getString("secret"))
        } else {
            val created = Installation(UUID.randomUUID().toString(), newVerifier())
            save(INSTALLATION_KEY, JSONObject().put("id", created.id).put("secret", created.secret).toString())
            created
        }
    }

    /** Restore changes the registered ID but keeps the fresh device secret that the server just verified. */
    suspend fun adoptRecoveredInstallation(previous: Installation, canonicalId: String) = installationLock.withLock {
        val saved = JSONObject(checkNotNull(read(INSTALLATION_KEY)))
        check(saved.getString("secret") == previous.secret && saved.getString("id") in setOf(previous.id, canonicalId))
        save(INSTALLATION_KEY, JSONObject().put("id", canonicalId).put("secret", previous.secret).toString())
    }

    private suspend fun save(field: String, value: String) = withContext(Dispatchers.IO) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(field.toByteArray())
        val secret = cipher.doFinal(value.toByteArray())
        val envelope = listOf(cipher.iv, secret).joinToString(".") { Base64.encodeToString(it, Base64.NO_WRAP) }
        if (!storage.edit().putString(field, envelope).commit()) throw IOException("Authentication storage failed")
    }

    private suspend fun read(field: String): String? = withContext(Dispatchers.IO) {
        val envelope = storage.getString(field, null) ?: return@withContext null
        try {
            val parts = envelope.split('.', limit = 2)
            if (parts.size != 2) throw GeneralSecurityException("Invalid authentication storage")
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val payload = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            cipher.updateAAD(field.toByteArray())
            cipher.doFinal(payload).toString(Charsets.UTF_8)
        } catch (_: GeneralSecurityException) {
            remove(field)
            null
        } catch (_: IllegalArgumentException) {
            remove(field)
            null
        }
    }

    private suspend fun remove(field: String) = withContext(Dispatchers.IO) {
        if (!storage.edit().remove(field).commit()) throw IOException("Authentication storage failed")
    }

    @Synchronized
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return (store.getKey(KEY_ALIAS, null) as? SecretKey) ?: KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply {
                init(
                    KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build(),
                )
            }
            .generateKey()
    }
}
