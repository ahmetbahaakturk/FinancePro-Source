package com.finanstakip.app.auth

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import java.security.GeneralSecurityException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONException

internal enum class PersonalAccess { CHECKING, SIGNED_OUT, AUTHORIZED, DENIED, UNAVAILABLE, UNCONFIGURED }

private const val REFRESH_LEAD_SECONDS = 60L
private const val SECONDS = 1_000L

internal class PersonalAccessModel(application: Application) : AndroidViewModel(application) {
    private val api = PersonalServices.configured?.auth
    private val storage = PersonalAuthStorage(application)
    private var operation: Job? = null
    private var renewal: Job? = null
    private var session: PersonalSession? = null
    var access by mutableStateOf(PersonalAccess.CHECKING)
        private set

    init {
        restore()
    }

    fun restore() {
        if (operation?.isActive == true || session != null) return
        runAccess { auth ->
            val current = OwnerSessions.current(auth, storage)
            if (current == null) access = PersonalAccess.SIGNED_OUT
            else activate(auth, current)
        }
    }

    fun beginGoogle(openBrowser: (Uri) -> Boolean) {
        if (operation?.isActive == true || session != null) return
        runAccess { auth ->
            val verifier = newVerifier()
            storage.startSignIn(verifier)
            if (openBrowser(auth.googleSignInUri(verifier))) {
                access = PersonalAccess.SIGNED_OUT
            } else {
                storage.finishSignIn()
                access = PersonalAccess.UNAVAILABLE
            }
        }
    }

    fun finishGoogle(uri: Uri) {
        if (!googleCallback(uri) || session != null) return
        val code = if (uri.fragment == null) uri.getQueryParameters("code").singleOrNull().orEmpty() else ""
        val reportedError = uri.getQueryParameter("error") != null || uri.fragment?.startsWith("error=") == true
        if (code.isEmpty() && !reportedError) return
        operation?.cancel()
        runAccess { auth ->
            val verifier = storage.verifier() ?: throw AuthRejected()
            if (reportedError || code.length > 2_048) {
                storage.finishSignIn()
                throw AuthRejected()
            }
            val signedIn = auth.exchange(code, verifier)
            storage.finishSignIn()
            activate(auth, OwnerSessions.signedIn(auth, storage, signedIn))
        }
    }

    fun signOut() {
        val previous = session ?: return
        renewal?.cancel()
        session = null
        runAccess { auth ->
            com.finanstakip.app.capture.LiveIntake.signOut(getApplication())
            OwnerSessions.clear(storage)
            storage.finishSignIn()
            access = PersonalAccess.SIGNED_OUT
            // A failed remote revocation does not restore a locally removed session.
            viewModelScope.launch { revoke(auth, previous) }
        }
    }

    /** Read on the main thread immediately before a request uses the current owner session. */
    fun accessToken(): String {
        val current = session ?: throw AuthRejected()
        if (access != PersonalAccess.AUTHORIZED || current.expiresAt <= System.currentTimeMillis() / SECONDS) {
            throw AuthRejected()
        }
        return current.accessToken
    }

    private fun runAccess(action: suspend (PersonalAuthApi) -> Unit) {
        val auth = api
        if (auth == null) {
            access = PersonalAccess.UNCONFIGURED
            return
        }
        access = PersonalAccess.CHECKING
        operation = viewModelScope.launch { withAuthErrors { action(auth) } }
    }

    private fun activate(auth: PersonalAuthApi, current: PersonalSession) {
        session = current
        access = PersonalAccess.AUTHORIZED
        renewal?.cancel()
        renewal = viewModelScope.launch { awaitRefresh(auth, current) }
    }

    private suspend fun revoke(auth: PersonalAuthApi, previous: PersonalSession) {
        try {
            auth.logout(previous.accessToken)
        } catch (_: IOException) {
        } catch (_: JSONException) {
        }
    }

    private suspend fun awaitRefresh(auth: PersonalAuthApi, current: PersonalSession) {
        val remaining = current.expiresAt * SECONDS - System.currentTimeMillis()
        val lead = minOf(REFRESH_LEAD_SECONDS * SECONDS, remaining / 2)
        delay((remaining - lead).coerceAtLeast(SECONDS))
        withAuthErrors {
            try {
                activate(auth, OwnerSessions.current(auth, storage) ?: throw AuthRejected())
            } catch (rejected: AuthRejected) {
                throw rejected
            } catch (unavailable: IOException) {
                val untilExpiry = current.expiresAt * SECONDS - System.currentTimeMillis()
                delay(untilExpiry.coerceAtLeast(0L))
                throw unavailable
            }
        }
    }

    private suspend fun withAuthErrors(action: suspend () -> Unit) {
        try {
            action()
        } catch (_: AuthRejected) {
            session = null
            access = PersonalAccess.DENIED
            try {
                OwnerSessions.clear(storage)
            } catch (_: IOException) {
                access = PersonalAccess.UNAVAILABLE
            }
        } catch (_: IOException) {
            session = null
            access = PersonalAccess.UNAVAILABLE
        } catch (_: JSONException) {
            session = null
            access = PersonalAccess.UNAVAILABLE
        } catch (_: GeneralSecurityException) {
            session = null
            access = PersonalAccess.UNAVAILABLE
        }
    }
}
