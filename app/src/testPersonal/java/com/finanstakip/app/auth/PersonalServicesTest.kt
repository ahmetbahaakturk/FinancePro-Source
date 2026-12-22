package com.finanstakip.app.auth

import com.finanstakip.app.backup.BackupApi
import com.finanstakip.app.rehearsal.Installation
import com.finanstakip.app.rehearsal.SampleApi
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalServicesTest {
    private val auth = "https://auth.example.invalid/v1"
    private val payments = "https://payments.example.invalid:8443/api/v1"
    private val digest = MessageDigest.getInstance("SHA-256").digest("owner@example.invalid".toByteArray())
        .joinToString("") { "%02x".format(it) }
    private val installation = Installation("fixture", "fictional")

    @Test fun missingOrUnsafeSettingsDisableAllServices() {
        for (invalid in listOf(
            "", "  ", "/relative", "https://", "http://example.invalid", "https://bad host",
            "https://user:pass@example.invalid", "$auth?token=fake", "$auth#fragment",
            "https://example.invalid:0", "https://example.invalid:65536",
        )) {
            assertNull(PersonalServices.create(invalid, payments, digest))
            assertNull(PersonalServices.create(auth, invalid, digest))
            assertThrows(IllegalArgumentException::class.java) {
                BackupApi(invalid, { error("read token") }, installation)
            }
            assertThrows(IllegalArgumentException::class.java) {
                SampleApi(invalid, { error("read token") }, installation)
            }
        }
        assertNull(PersonalServices.create(auth, payments, ""))
        assertNull(PersonalServices.create(auth, payments, "owner@example.invalid"))
    }

    @Test fun onlyTheConfiguredOwnerMatches() {
        val services = requireNotNull(PersonalServices.create(" $auth/ ", "$payments/", digest))
        assertEquals(auth, services.authUrl)
        assertEquals(payments, services.paymentsUrl)
        assertTrue(services.isOwner("OWNER@example.invalid"))
        assertFalse(services.isOwner("other@example.invalid"))
        assertFalse(services.isOwner(""))
    }

    @Test fun backupModelAndMessageRoutesUseOnlyTheConfiguredPaymentBase() {
        val services = requireNotNull(PersonalServices.create(auth, payments, digest))
        val requested = mutableListOf<String>()
        val intercept: (URL) -> HttpsURLConnection = { url ->
            requested.add(url.toString())
            throw IOException("Intercepted before opening a connection")
        }
        val backup = BackupApi(services.paymentsUrl, { "fixture" }, installation, intercept)
        val api = SampleApi(services.paymentsUrl, { "fixture" }, installation, intercept)
        assertThrows(IOException::class.java) { runBlocking { backup.head() } }
        assertThrows(IOException::class.java) { runBlocking { api.providerOptions() } }
        assertThrows(IOException::class.java) { runBlocking { api.nextMessageResult(0) } }
        assertEquals(
            listOf("$payments/backup/head", "$payments/model-connection", "$payments/live/results/0"),
            requested,
        )
    }
}
