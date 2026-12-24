package com.finanstakip.app.providers

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.finanstakip.app.capture.LiveIntake
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// Deliberately avoid a data class with a generated toString that exposes the credential.
internal class Account(val connection: Connection, val key: String)

internal val catalog = listOf(
    Provider(Choice("openai", "OpenAI"), listOf(Choice("gpt-6-luna", "GPT-6 Luna"), Choice("gpt-6.2-sol", "GPT-6.2 Sol"))),
    Provider(Choice("anthropic", "Anthropic"), listOf(Choice("claude-haiku-5-5", "Claude Haiku 5.5"),
        Choice("claude-sonnet-5-5", "Claude Sonnet 5.5"))),
    Provider(Choice("openrouter", "OpenRouter"), listOf(Choice("openai/gpt-6-luna", "GPT-6 Luna"),
        Choice("anthropic/claude-sonnet-5.5", "Claude Sonnet 5.5"))),
)

internal object DeviceKey {
    private const val ALIAS = "direct-provider-v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private fun prefs(context: Context) = context.getSharedPreferences(ALIAS, Context.MODE_PRIVATE)
    fun configured(context: Context) = prefs(context).contains("cipher")
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun secret() = store().getKey(ALIAS, null) as SecretKey?
    private fun generate() = KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
        init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
    }.generateKey()

    fun options(context: Context): ProviderOptions {
        val saved = prefs(context)
        val active = Connection(saved.getString("provider", "").orEmpty(), saved.getString("model", "").orEmpty(),
            saved.getLong("revision", 0))
        return ProviderOptions(catalog, active, configured(context))
    }

    private fun Connection.binding() = "$provider/$model/$revision".toByteArray()

    fun current(context: Context): Account {
        val saved = prefs(context)
        val active = options(context).active
        val bytes = Base64.decode(checkNotNull(saved.getString("cipher", null)), Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, checkNotNull(secret()), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(active.binding())
        return Account(active, cipher.doFinal(bytes, 12, bytes.size - 12).toString(Charsets.UTF_8))
    }

    suspend fun activate(
        context: Context, provider: String, model: String, input: String, revision: Long,
        test: (Account) -> Unit = DirectProvider(context)::test,
    ): Connection = withContext(Dispatchers.IO) {
        require(catalog.any { it.choice.id == provider && it.models.any { choice -> choice.id == model } })
        val key = input.ifEmpty {
            LiveIntake.access.withLock {
                val saved = current(context)
                require(saved.connection.provider == provider && saved.connection.revision == revision)
                saved.key
            }
        }
        require(key.length in 1..4096 && key.all { it.code in 33..126 })
        val next = Connection(provider, model, revision + 1)
        test(Account(next, key))
        LiveIntake.access.withLock {
            if (options(context).active.revision != revision) throw ServiceFailure(409)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secret() ?: generate())
            cipher.updateAAD(next.binding())
            val encoded = Base64.encodeToString(cipher.iv + cipher.doFinal(key.toByteArray()), Base64.NO_WRAP)
            if (input.isNotEmpty()) LiveIntake.resetLocked(context)
            check(prefs(context).edit().putString("provider", provider).putString("model", model)
                .putLong("revision", next.revision).putString("cipher", encoded).commit())
        }
        next
    }

    suspend fun remove(context: Context) = withContext(Dispatchers.IO) {
        LiveIntake.access.withLock {
            val revision = options(context).active.revision
            LiveIntake.resetLocked(context)
            check(prefs(context).edit().clear().putLong("revision", revision + 1).commit())
            store().deleteEntry(ALIAS)
        }
    }
}
