package com.finanstakip.app.auth

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The foreground and scheduled uploads share one refresh-token rotation per process. */
internal object OwnerSessions {
    private val lock = Mutex()
    private var verified: PersonalSession? = null

    suspend fun current(api: PersonalAuthApi, storage: PersonalAuthStorage): PersonalSession? = lock.withLock {
        verified?.takeIf { it.expiresAt > System.currentTimeMillis() / 1000 + 90 }?.let { return@withLock it }
        val refresh = storage.refreshToken() ?: return@withLock null
        try {
            storeVerified(api, storage, api.refresh(refresh))
        } catch (failure: AuthRejected) {
            verified = null
            storage.clearSession()
            throw failure
        }
    }

    suspend fun signedIn(api: PersonalAuthApi, storage: PersonalAuthStorage, session: PersonalSession) =
        lock.withLock { storeVerified(api, storage, session) }

    suspend fun clear(storage: PersonalAuthStorage) = lock.withLock {
        verified = null
        storage.clearSession()
    }

    private suspend fun storeVerified(api: PersonalAuthApi, storage: PersonalAuthStorage, value: PersonalSession): PersonalSession {
        verified = null
        // A successful refresh has rotated the credential even if the subsequent owner check is interrupted.
        storage.saveSession(value)
        api.verify(value.accessToken)
        verified = value
        return value
    }
}
