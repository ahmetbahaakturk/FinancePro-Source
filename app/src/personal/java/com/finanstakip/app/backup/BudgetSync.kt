package com.finanstakip.app.backup

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.finanstakip.app.core.FinanceRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/** The initial connectivity value also checks the remote head whenever the owner returns to the app. */
internal fun availableNetwork(context: Context): Flow<Boolean> = callbackFlow {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    fun publish() {
        val caps = manager.getNetworkCapabilities(manager.activeNetwork)
        trySend(caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true)
    }
    val listener = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = publish()
        override fun onLost(network: Network) = publish()
    }
    manager.registerDefaultNetworkCallback(listener)
    publish()
    awaitClose { manager.unregisterNetworkCallback(listener) }
}.distinctUntilChanged()

/** Coalesce edits during a transfer, but let the transfer finish before checking the latest state. */
internal suspend fun observeBudgetChanges(changes: Flow<Long>, network: Flow<Boolean>, reconcile: suspend () -> Unit) {
    combine(changes, network) { _, online -> online }
        .conflate()
        .filter { it }
        .collect { reconcile() }
}

internal suspend fun syncWhileOpen(context: Context, repo: FinanceRepository) {
    observeBudgetChanges(repo.backupChanges, availableNetwork(context)) {
        if (BackupManager.sync(context) == BackupPhase.PENDING) BackupJobs.schedule(context)
    }
}
