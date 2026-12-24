package com.finanstakip.app.providers

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.finanstakip.app.settings.MoreLink
import com.finanstakip.app.R

internal data class Choice(val id: String, val name: String)
internal data class Provider(val choice: Choice, val models: List<Choice>)
internal data class Connection(val provider: String, val model: String, val revision: Long)
internal data class ProviderOptions(val catalog: List<Provider>, val active: Connection, val hasKey: Boolean)

internal fun providerError(failure: Exception): Int = when {
    failure is ServiceFailure -> when (failure.status) {
        401, 403 -> R.string.ai_connect_access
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
        load = { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { DeviceKey.options(context) } },
        activate = { provider, model, key, revision ->
            DeviceKey.activate(context, provider, model, key, revision)
        },
        remove = { DeviceKey.remove(context) },
        onClose = { opened = false },
    )
}
