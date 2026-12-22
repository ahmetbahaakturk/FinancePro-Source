package com.finanstakip.app

import android.content.Context
import com.finanstakip.app.backup.BackupManager

internal fun onBudgetChanged(context: Context) = BackupManager.changed(context.applicationContext)
