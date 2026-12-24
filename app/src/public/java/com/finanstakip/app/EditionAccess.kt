package com.finanstakip.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState

@Composable
internal fun EditionAccess(activity: ComponentActivity, content: @Composable () -> Unit) = content()

internal val capturePermissionsLabel: Int? = null

@Composable
internal fun EditionCapturePermissions(bankCount: Int, onBanks: () -> Unit, onBack: () -> Unit) = Unit

@Composable
internal fun EditionConnectionSetting() = Unit

@Composable
internal fun EditionAccountActions() = Unit

@Composable
internal fun EditionPossibleNamesShortcut(state: FinanceState, onOpen: () -> Unit) = Unit

@Composable
internal fun EditionPossibleNames(state: FinanceState, repository: FinanceRepository, onBack: () -> Unit) = Unit

internal suspend fun withRestoreGuard(context: android.content.Context, restore: suspend () -> Unit) = restore()
