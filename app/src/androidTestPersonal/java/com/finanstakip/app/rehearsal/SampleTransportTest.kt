package com.finanstakip.app.rehearsal

import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.auth.newVerifier
import java.net.URI
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.util.UUID
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SampleTransportTest {
    /** The optional integration harness supplies a loopback TLS endpoint and a synthetic owner token. */
    @Test fun goRoundTrip() {
        val args = InstrumentationRegistry.getArguments()
        val url = args.getString("sampleBaseUrl").orEmpty()
        assumeTrue("Requires a local sample service", url.isNotEmpty())
        val host = URI(url).host
        require(host in setOf("localhost", "127.0.0.1", "10.0.2.2"))
        val token = requireNotNull(args.getString("sampleToken"))
        val ca = requireNotNull(args.getString("sampleCa"))
        val loseAck = args.getString("sampleLoseAckOnce")?.toBooleanStrict() ?: false
        val manualRace = args.getString("sampleManualRace")?.toBooleanStrict() ?: false
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = "loopback-test-${UUID.randomUUID()}.db"
        val queueName = "$database.queue"
        val capture = SampleCapture(context, queueName)
        val ssl = localTls(ca)
        val api = SampleApi(url, { token }, Installation(UUID.randomUUID().toString(), newVerifier())) { target ->
            (target.openConnection() as HttpsURLConnection).apply { sslSocketFactory = ssl.socketFactory }
        }
        try {
            runBlocking {
                val original = SampleLedger(context, database).use { ledger ->
                    val manualId = if (manualRace) {
                        val initial = ledger.startOrResume()
                        assertEquals(0L, initial.version)
                        assertNull(initial.existingId)
                        ledger.addManual()
                        requireNotNull(ledger.snapshot().entry).id
                    } else null
                    val sync = SampleSync(ledger, api, capture)
                    if (loseAck) {
                        val failure = runCatching { sync.run() }.exceptionOrNull()
                        assertEquals("Expected the injected lost acknowledgment", 503, (failure as? ServiceFailure)?.status)
                    } else {
                        sync.run()
                    }
                    val recorded = assertSample(ledger, acknowledged = !loseAck, manual = manualRace)
                    if (manualId != null) assertEquals(manualId, recorded)
                    recorded
                }
                SampleLedger(context, database).use { reopened ->
                    assertEquals(original, assertSample(reopened, acknowledged = !loseAck, manual = manualRace))
                    SampleSync(reopened, api, SampleCapture(context, queueName)).run()
                    assertEquals(original, assertSample(reopened, acknowledged = true, manual = manualRace))
                    assertNull(SampleCapture(context, queueName).claim())
                    assertEquals(ModelEvaluation.Waiting, api.evaluation())
                }
            }
        } finally {
            context.deleteDatabase(database)
            context.deleteDatabase(queueName)
        }
    }

    private fun assertSample(ledger: SampleLedger, acknowledged: Boolean, manual: Boolean): String {
        val state = ledger.snapshot()
        val entry = requireNotNull(state.entry)
        assertEquals(acknowledged, state.acknowledged)
        assertEquals(2, state.evidenceCount)
        assertEquals(SAMPLE_AMOUNT, entry.amountMinor)
        assertEquals("TRY", entry.currency)
        assertEquals(manual, entry.manual)
        return entry.id
    }
}

internal fun localTls(certificate: String): SSLContext {
    val der = Base64.decode(certificate, Base64.DEFAULT)
    val cert = CertificateFactory.getInstance("X.509").generateCertificate(der.inputStream())
    val keys = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
        load(null)
        setCertificateEntry("test-local", cert)
    }
    val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(keys) }
    return SSLContext.getInstance("TLS").apply { init(null, trust.trustManagers, null) }
}
