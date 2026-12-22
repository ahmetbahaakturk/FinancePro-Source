package com.finanstakip.app.dashboard

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.core.Preferences
import com.finanstakip.app.core.Transaction
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private enum class SwipePosition { CLOSED, REVEALED, DISMISSED }

@Composable
internal fun SwipeTransactionRow(
    transaction: Transaction,
    preferences: Preferences,
    locale: Locale,
    onOpen: () -> Unit,
    onDelete: (String, () -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val delete = stringResource(R.string.transaction_delete_action)
    var deleting by remember(transaction.id) { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth().clipToBounds()) {
        val actionWidth = minOf(88.dp, maxWidth * 0.4f)
        val density = LocalDensity.current
        val width = with(density) { maxWidth.toPx() }
        val action = with(density) { actionWidth.toPx() }
        val drag = remember(transaction.id, width, action) {
            AnchoredDraggableState(SwipePosition.CLOSED, DraggableAnchors {
                SwipePosition.CLOSED at 0f
                SwipePosition.REVEALED at -action
                SwipePosition.DISMISSED at -width
            })
        }
        val settle = remember(drag) { TransactionSwipeFling(drag, width, action) }
        val isRevealing by remember(drag) { derivedStateOf { drag.offset < 0f } }
        fun remove() {
            if (deleting) return
            deleting = true
            onDelete(transaction.id) {
                scope.launch {
                    drag.animateTo(SwipePosition.CLOSED)
                    deleting = false
                }
            }
        }
        LaunchedEffect(drag.settledValue) {
            if (drag.settledValue == SwipePosition.DISMISSED) remove()
        }

        Box(Modifier.fillMaxWidth().anchoredDraggable(drag, reverseDirection = false,
            orientation = Orientation.Horizontal, enabled = !deleting, flingBehavior = settle)) {
            if (isRevealing) {
                val colors = MaterialTheme.colorScheme
                Box(Modifier.matchParentSize().background(colors.errorContainer), contentAlignment = AbsoluteAlignment.CenterRight) {
                    Surface(onClick = { remove() }, enabled = !deleting && drag.settledValue == SwipePosition.REVEALED,
                        modifier = Modifier.width(actionWidth).fillMaxHeight(), color = colors.errorContainer,
                        contentColor = colors.onErrorContainer) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            FinanceIcon("trash", modifier = Modifier.size(19.dp))
                            Text(delete, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            val foreground = Modifier.absoluteOffset { IntOffset(drag.requireOffset().roundToInt(), 0) }
                .background(MaterialTheme.colorScheme.surface)
                .semantics {
                    if (!deleting && drag.settledValue == SwipePosition.CLOSED) {
                        customActions = listOf(CustomAccessibilityAction(delete) { remove(); true })
                    }
                }
            TransactionRow(transaction, preferences, locale, modifier = foreground) {
                if (drag.offset < 0f) scope.launch { drag.animateTo(SwipePosition.CLOSED) } else onOpen()
            }
        }
    }
}

private class TransactionSwipeFling(
    private val drag: AnchoredDraggableState<SwipePosition>,
    private val width: Float,
    private val actionWidth: Float,
) : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        val start = drag.requireOffset()
        // Require displacement across most of the row. A fast short flick can only reveal Delete.
        val target = when {
            start <= -width * 0.66f -> -width
            start <= -actionWidth / 2 -> -actionWidth
            else -> 0f
        }
        if (start != target) animate(start, target, animationSpec = tween(160)) { value, _ ->
            scrollBy(value - drag.requireOffset())
        }
        return 0f
    }
}
