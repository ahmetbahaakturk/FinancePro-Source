package com.finanstakip.app.auth

import com.finanstakip.app.BuildConfig
import java.net.URI
import java.security.MessageDigest

/** Every entry point, including persisted jobs, requires the entire single-owner configuration. */
internal class PersonalServices private constructor(
    val authUrl: String,
    val paymentsUrl: String,
    private val ownerDigest: String,
) {
    val auth get() = PersonalAuthApi(this)

    fun isOwner(email: String): Boolean {
        val digest = MessageDigest.getInstance("SHA-256").digest(email.lowercase().toByteArray())
        return digest.joinToString("") { "%02x".format(it) } == ownerDigest
    }

    companion object {
        val configured = create(
            BuildConfig.PERSONAL_AUTH_URL,
            BuildConfig.PERSONAL_PAYMENTS_URL,
            BuildConfig.PERSONAL_OWNER_DIGEST,
        )

        fun create(auth: String, payments: String, ownerDigest: String): PersonalServices? {
            if (!ownerDigest.matches(Regex("[a-f0-9]{64}"))) return null
            return PersonalServices(httpsBase(auth) ?: return null, httpsBase(payments) ?: return null, ownerDigest)
        }

        fun httpsBase(value: String): String? {
            val base = value.trim().trimEnd('/')
            val uri = runCatching { URI(base) }.getOrNull() ?: return null
            if (uri.scheme != "https" || uri.host == null || uri.userInfo != null ||
                uri.query != null || uri.fragment != null || uri.port !in -1..65535 || uri.port == 0
            ) return null
            return base
        }
    }
}
