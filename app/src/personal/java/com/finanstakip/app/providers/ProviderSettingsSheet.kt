package com.finanstakip.app.providers

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.SecureFlagPolicy
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceIcon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class ConnectionPage(val title: Int) {
    SAVED(R.string.ai_saved_title), MODELS(R.string.ai_change_model),
    PROVIDERS(R.string.ai_connect_provider), SETUP(R.string.ai_connect_title),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProviderSettingsSheet(
    load: suspend () -> ProviderOptions,
    activate: suspend (String, String, String, Long) -> Connection,
    remove: (suspend () -> Unit)? = null,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<ProviderOptions?>(null) }
    var page by remember { mutableStateOf(ConnectionPage.SAVED) }
    var chosenProvider by remember { mutableStateOf<Provider?>(null) }
    var testing by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Int?>(null) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(reload) {
        try {
            val loaded = load()
            data = loaded
            page = if (loaded.hasKey) ConnectionPage.SAVED else ConnectionPage.PROVIDERS
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { feedback = providerError(failure) }
    }

    fun open(next: ConnectionPage) {
        page = next
        feedback = null
    }

    fun test(provider: Provider, model: Choice, key: String) {
        val current = data ?: return
        if (testing || feedback == R.string.ai_connect_conflict) return
        testing = true
        feedback = null
        scope.launch {
            try {
                val saved = activate(provider.choice.id, model.id, key, current.active.revision)
                data = current.copy(active = saved, hasKey = true)
                chosenProvider = null
                page = ConnectionPage.SAVED
                feedback = R.string.ai_connect_success
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { feedback = providerError(failure) }
            finally { testing = false }
        }
    }

    val busy = rememberUpdatedState(testing)
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !busy.value })
    ModalBottomSheet(onDismissRequest = { if (!testing) onClose() }, sheetState = sheet,
        properties = ModalBottomSheetProperties(securePolicy = SecureFlagPolicy.SecureOn),
        containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.widthIn(max = 560.dp).align(Alignment.CenterHorizontally)
            .fillMaxWidth().imePadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val current = data
            val canGoBack = page == ConnectionPage.SETUP || current?.hasKey == true && page != ConnectionPage.SAVED
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (canGoBack) IconButton(enabled = !testing, onClick = {
                    open(if (page == ConnectionPage.SETUP) ConnectionPage.PROVIDERS else ConnectionPage.SAVED)
                }) { FinanceIcon("arrow-back", stringResource(R.string.form_back)) }
                Text(stringResource(page.title), Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge)
                IconButton(enabled = !testing, onClick = onClose) {
                    FinanceIcon("x", stringResource(R.string.dashboard_close))
                }
            }
            key(page) {
                val scroll = rememberScrollState()
                LaunchedEffect(feedback, testing) { if (testing || feedback != null) scroll.animateScrollTo(0) }
                Column(Modifier.weight(1f, fill = false).verticalScroll(scroll)
                    .padding(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (testing || current == null && feedback == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (testing) Text(stringResource(R.string.ai_connect_testing),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelMedium)
                    feedback?.let { message ->
                        Text(stringResource(message), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            color = if (message == R.string.ai_connect_success) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.error)
                        if (current == null || message == R.string.ai_connect_conflict) TextButton(onClick = {
                            data = null; feedback = null; chosenProvider = null; reload++
                        }) { Text(stringResource(R.string.ai_connect_retry)) }
                    }
                    if (current != null) {
                        val activeProvider = current.catalog.firstOrNull { it.choice.id == current.active.provider }
                            ?: Provider(Choice(current.active.provider, current.active.provider), emptyList())
                        val activeModel = activeProvider.models.firstOrNull { it.id == current.active.model }
                            ?: Choice(current.active.model, current.active.model)
                        val enabled = !testing && feedback != R.string.ai_connect_conflict
                        when (page) {
                            ConnectionPage.SAVED -> {
                                SavedConnection(activeProvider, activeModel) { open(ConnectionPage.MODELS) }
                                TextButton(onClick = { open(ConnectionPage.PROVIDERS) }) {
                                    Text(stringResource(R.string.ai_change_provider))
                                }
                                if (remove != null) TextButton(enabled = enabled, onClick = {
                                    testing = true
                                    scope.launch {
                                        try {
                                            remove()
                                            onClose()
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (_: Exception) {
                                            feedback = R.string.record_local_save_error
                                        } finally {
                                            testing = false
                                        }
                                    }
                                }) { Text(stringResource(R.string.ai_remove)) }
                            }
                            ConnectionPage.MODELS -> {
                                Text(activeProvider.choice.name, style = MaterialTheme.typography.labelLarge)
                                ModelCards(activeProvider, activeModel.id, enabled) { model ->
                                    if (model.id != activeModel.id) test(activeProvider, model, "")
                                }
                            }
                            ConnectionPage.PROVIDERS -> ProviderTiles(current.catalog) {
                                chosenProvider = it
                                open(ConnectionPage.SETUP)
                            }
                            ConnectionPage.SETUP -> chosenProvider?.let { provider ->
                                ConnectProvider(provider, enabled) { model, key -> test(provider, model, key) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectProvider(provider: Provider, enabled: Boolean, connect: (Choice, String) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    var model by remember(provider) { mutableStateOf(provider.models.first()) }
    // Keep the input only while this setup view is mounted. The saved view never receives the credential.
    var credential by remember(provider) { mutableStateOf("") }
    Text(provider.choice.name, style = MaterialTheme.typography.titleMedium)
    ModelCards(provider, model.id, enabled) { model = it }
    OutlinedTextField(value = credential, onValueChange = { credential = it },
        modifier = Modifier.fillMaxWidth(), enabled = enabled,
        label = { Text(stringResource(R.string.ai_connect_key)) },
        singleLine = true, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
    Text(stringResource(R.string.ai_connect_info), style = MaterialTheme.typography.bodySmall)
    Button(onClick = { keyboard?.hide(); connect(model, credential.trim()) },
        enabled = enabled && credential.isNotBlank(), modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small) { Text(stringResource(R.string.ai_connect_test)) }
}
