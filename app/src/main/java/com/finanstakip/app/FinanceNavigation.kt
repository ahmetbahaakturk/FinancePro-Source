package com.finanstakip.app

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.finanstakip.app.core.FinanceIcon
import kotlinx.coroutines.launch

private enum class Destination(val route: Route, val icon: String, @param:StringRes val label: Int) {
    HOME(Route.HOME, "home", R.string.home_back),
    HISTORY(Route.HISTORY, "list-details", R.string.nav_transactions),
    ADD(Route.ADD, "plus", R.string.transaction_add),
    NOTIFICATIONS(Route.NOTIFICATIONS, "bell", R.string.nav_notifications),
    MORE(Route.MORE, "menu-2", R.string.nav_more),
}

@Composable
internal fun FinanceDrawer(
    route: Route,
    noticeCount: Int,
    onSelect: (Route) -> Unit,
    content: @Composable (openMenu: () -> Unit) -> Unit,
) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    BoxWithConstraints {
        val width = (maxWidth - 48.dp).coerceIn(1.dp, 320.dp)
        ModalNavigationDrawer(
            drawerState = drawer,
            // The closed menu leaves horizontal gestures to the dashboard charts.
            gesturesEnabled = drawer.isOpen,
            drawerContent = {
                ModalDrawerSheet(modifier = Modifier.width(width), drawerShape = RectangleShape) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.app_name), Modifier.padding(16.dp),
                            style = MaterialTheme.typography.titleLarge)
                        Destination.entries.forEach { item ->
                            val pending = if (item.route == Route.NOTIFICATIONS) noticeCount else 0
                            val description = if (pending > 0) stringResource(R.string.nav_pending_count, pending) else null
                            NavigationDrawerItem(
                                label = { Text(stringResource(item.label)) },
                                icon = { FinanceIcon(item.icon, modifier = Modifier.size(24.dp)) },
                                badge = if (pending > 0) ({
                                    Badge(Modifier.clearAndSetSemantics { }) { Text(if (pending > 99) "99+" else pending.toString()) }
                                }) else null,
                                selected = route == item.route,
                                shape = RectangleShape,
                                onClick = {
                                    scope.launch { drawer.close() }
                                    onSelect(item.route)
                                },
                                modifier = Modifier.testTag("finance-tab-${item.route.name}").semantics {
                                    if (description != null) stateDescription = description
                                },
                            )
                        }
                    }
                }
            },
        ) {
            content {
                focus.clearFocus()
                scope.launch { drawer.open() }
            }
            BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
        }
    }
}
