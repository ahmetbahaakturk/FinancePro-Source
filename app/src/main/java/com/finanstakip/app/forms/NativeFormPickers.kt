package com.finanstakip.app.forms

import android.app.DatePickerDialog
import android.app.Dialog
import android.app.TimePickerDialog
import android.content.Context
import android.os.Bundle
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@Composable
internal fun rememberFormDatePicker(
    value: LocalDate?,
    earliest: LocalDate? = null,
    latest: LocalDate? = null,
    onChange: (LocalDate) -> Unit,
): () -> Unit {
    val select by rememberUpdatedState(onChange)
    return rememberNativePicker { context ->
        var initial = value ?: LocalDate.now()
        earliest?.let { initial = initial.coerceAtLeast(it) }
        latest?.let { initial = initial.coerceAtMost(it) }
        DatePickerDialog(
            context, { _, year, month, day -> select(LocalDate.of(year, month + 1, day)) },
            initial.year, initial.monthValue - 1, initial.dayOfMonth,
        ).apply {
            val zone = ZoneId.systemDefault()
            earliest?.let { datePicker.minDate = it.atStartOfDay(zone).toInstant().toEpochMilli() }
            latest?.let { datePicker.maxDate = it.atTime(23, 59).atZone(zone).toInstant().toEpochMilli() }
        }
    }
}

@Composable
internal fun rememberFormTimePicker(value: LocalTime, onChange: (LocalTime) -> Unit): () -> Unit {
    val select by rememberUpdatedState(onChange)
    return rememberNativePicker { context ->
        TimePickerDialog(
            context, { _, hour, minute -> select(LocalTime.of(hour, minute)) },
            value.hour, value.minute, DateFormat.is24HourFormat(context),
        )
    }
}

@Composable
private fun rememberNativePicker(create: (Context) -> Dialog): () -> Unit {
    val context = LocalContext.current
    val session = rememberSaveable(saver = NativePickerSession.Saver) { NativePickerSession() }
    if (session.isOpen) {
        DisposableEffect(context, session) {
            val dialog = create(context)
            session.attach(dialog)
            onDispose { session.detach(dialog) }
        }
    }
    return session::open
}

/** The form only receives confirmed input. The system picker owns its tentative selection and focus. */
private class NativePickerSession(isOpen: Boolean = false, private var pending: Bundle? = null) {
    var isOpen by mutableStateOf(isOpen)
        private set
    private var current: Dialog? = null

    fun open() {
        isOpen = true
    }

    fun attach(dialog: Dialog) {
        current = dialog
        dialog.setOnDismissListener {
            if (current === dialog) {
                isOpen = false
                pending = null
            }
        }
        pending?.let(dialog::onRestoreInstanceState)
        if (!dialog.isShowing) dialog.show()
    }

    fun detach(dialog: Dialog) {
        if (isOpen) pending = dialog.onSaveInstanceState()
        current = null
        // Disposal closes the old window during rotation without treating the closure as a user cancellation.
        dialog.setOnDismissListener(null)
        dialog.dismiss()
    }

    companion object {
        val Saver = Saver<NativePickerSession, Bundle>(
            save = { session ->
                if (!session.isOpen) null else Bundle().apply {
                    putBundle("dialog", session.current?.onSaveInstanceState() ?: session.pending)
                }
            },
            restore = { NativePickerSession(isOpen = true, pending = it.getBundle("dialog")) },
        )
    }
}
