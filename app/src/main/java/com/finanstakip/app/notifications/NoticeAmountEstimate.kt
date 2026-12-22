package com.finanstakip.app.notifications

internal data class NoticeAmountEstimate(
    val amount: Long? = null,
    val currency: String? = null,
    val ambiguous: Boolean = false,
)
