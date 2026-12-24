package com.finanstakip.app.capture

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal object MessageInbox {
    private val pending = MutableStateFlow(0L)
    val counts = pending.asStateFlow()

    fun localCount(count: Long) { pending.value = count }
}
