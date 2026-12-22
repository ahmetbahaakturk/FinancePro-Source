package com.finanstakip.app.capture

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.ByteBuffer
import java.security.KeyStore
import java.util.UUID
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/** Linking is limited to the installation. Even a short sender, reference or code cannot be guessed from an unkeyed hash. */
internal object SignalIdentity {
    private const val ALIAS = "financepro_signal_identity_v1"
    private val digits = "0123456789abcdef".toCharArray()

    private val key: SecretKey by lazy {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        store.getKey(ALIAS, null) as? SecretKey
            ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore").run {
                init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN).build())
                generateKey()
            }
    }

    fun digest(domain: String, value: String): String {
        val bytes = authenticate(domain, listOf(value.toByteArray()))
        return buildString(bytes.size * 2) {
            bytes.forEach { byte ->
                val n = byte.toInt() and 255
                append(digits[n ushr 4])
                append(digits[n and 15])
            }
        }
    }

    fun event(domain: String, parts: List<ByteArray>): String =
        UUID.nameUUIDFromBytes(authenticate(domain, parts)).toString()

    private fun authenticate(domain: String, parts: List<ByteArray>): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(key)
        update(domain.toByteArray())
        update(0.toByte())
        parts.forEach { bytes ->
            update(ByteBuffer.allocate(4).putInt(bytes.size).array())
            update(bytes)
        }
        doFinal()
    }
}
