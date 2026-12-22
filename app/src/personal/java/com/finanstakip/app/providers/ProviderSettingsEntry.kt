package com.finanstakip.app.providers

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.finanstakip.app.settings.MoreLink
import com.finanstakip.app.R
import com.finanstakip.app.auth.AuthRejected
import com.finanstakip.app.auth.OwnerSessions
import com.finanstakip.app.auth.PersonalAuthStorage
import com.finanstakip.app.auth.PersonalServices
import com.finanstakip.app.rehearsal.SampleApi
import com.finanstakip.app.rehearsal.ServiceFailure
import org.json.JSONArray
import org.json.JSONObject

internal data class Choice(val id: String, val name: String)
internal data class Provider(val choice: Choice, val models: List<Choice>)
internal data class Connection(val provider: String, val model: String, val revision: Long)
internal data class ProviderOptions(val catalog: List<Provider>, val active: Connection, val hasKey: Boolean)

private fun JSONObject.connection() = Connection(getString("provider"), getString("model"), getLong("revision"))
private fun JSONObject.choice() = Choice(getString("id"), getString("name"))
private fun <T> JSONArray.items(transform: (JSONObject) -> T) = (0 until length()).map { transform(getJSONObject(it)) }

private suspend fun ownerApi(context: Context): SampleApi {
    val services = PersonalServices.configured ?: throw AuthRejected()
    val storage = PersonalAuthStorage(context)
    val session = OwnerSessions.current(services.auth, storage) ?: throw AuthRejected()
    return SampleApi(services.paymentsUrl, { session.accessToken }, storage.paymentInstallation())
}

internal fun providerError(failure: Exception): Int = when {
    failure is AuthRejected -> R.string.ai_connect_session
    failure is ServiceFailure -> when (failure.status) {
        401, 403 -> R.string.ai_connect_session
        400, 424 -> R.string.ai_connect_access
        429 -> R.string.ai_connect_limit
        422 -> R.string.ai_connect_format
        409 -> R.string.ai_connect_conflict
        else -> R.string.ai_connect_unavailable
    }
    else -> R.string.ai_connect_unavailable
}

@Composable
internal fun ProviderSettingsEntry() {
    val context = LocalContext.current.applicationContext
    var opened by rememberSaveable { mutableStateOf(false) }
    MoreLink(R.string.ai_connect_title, "sparkles") { opened = true }
    if (opened) ProviderSettingsSheet(
        load = {
            val api = ownerApi(context)
            api.register()
            val json = api.providerOptions()
            ProviderOptions(json.getJSONArray("catalog").items { p ->
                Provider(p.choice(), p.getJSONArray("models").items { it.choice() })
            }, json.getJSONObject("active").connection(), json.getBoolean("has_key"))
        },
        activate = { provider, model, key, revision ->
            ownerApi(context).activateProvider(provider, model, key, revision).connection()
        },
        onClose = { opened = false },
    )
}
