package com.finanstakip.app.capture

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Receives new platform deliveries after opt-in. There is no inbox/history query. */
class BankSmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) != PackageManager.PERMISSION_GRANTED) return
        val result = goAsync()
        val arrival = System.currentTimeMillis()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                receive(context.applicationContext, intent, arrival)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Malformed modem data or inaccessible local storage must never expose a message in logs.
            } finally {
                result.finish()
            }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun receive(context: Context, intent: Intent, arrival: Long) {
        if (!LiveIntake.enabled(context, "sms", "sms")) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty() || messages.size > 64) return
        val sender = messages.firstOrNull()?.originatingAddress?.takeIf(String::isNotBlank) ?: return
        val body = StringBuilder()
        val parts = mutableListOf<ByteArray>()
        // Android gathers multipart SMS before delivering the broadcast; keep its segment order.
        for (part in messages) {
            if (part == null || part.originatingAddress != sender) return
            val fragment = part.messageBody ?: return
            if (body.length + fragment.length > MAX_SIGNAL_TEXT) return
            body.append(fragment)
            parts += part.pdu ?: return
        }
        val signals = paymentMessage(body.toString()) { SignalIdentity.digest("masked-number", it) } ?: return
        val source = SignalIdentity.digest("sms-sender", sender)
        // Digest the serialized delivery (including the SMSC timestamp), distinguishing two equal purchases.
        // A repeated broadcast of the very same multipart delivery gets the identical event ID.
        val id = SignalIdentity.event("sms", parts)
        LiveIntake.offer(context, id, "sms", source, arrival, signals)
    }
}
