package com.finanstakip.app.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.finanstakip.app.R
import kotlinx.coroutines.launch
import kotlin.math.atan2

@Composable
internal fun BudgetChartPager(
    cashFlow: @Composable () -> Unit,
    categoryBreakdown: @Composable () -> Unit,
    fixedBudget: @Composable () -> Unit,
) {
    val titles = listOf(R.string.cashflow_title, R.string.categories_title, R.string.dashboard_fixed)
    val pager = rememberPagerState(pageCount = { titles.size })
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column {
            ChartTabs(titles.map { stringResource(it) }, pager)
            HorizontalDivider(color = colors.outlineVariant)
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxWidth().height((322 * fontScale).dp),
            ) { page ->
                when (page) {
                    0 -> cashFlow()
                    1 -> categoryBreakdown()
                    else -> fixedBudget()
                }
            }
        }
    }
}

@Composable
private fun ChartTabs(titles: List<String>, pager: PagerState) {
    val style = MaterialTheme.typography.labelLarge
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 6.dp)) {
        val viewport = constraints.maxWidth
        val widths = remember(titles, style, measurer, viewport) {
            val minimumWidths = titles.map { title ->
                val textWidth = measurer.measure(title, style, maxLines = 1, softWrap = false).size.width
                with(density) { (textWidth + 12.dp.roundToPx()).coerceAtLeast(48.dp.roundToPx()) }
            }
            val equalWidth = viewport / titles.size
            val preferred = if (minimumWidths.all { it <= equalWidth }) List(titles.size) { equalWidth } else minimumWidths
            val extra = (viewport - preferred.sum()).coerceAtLeast(0)
            preferred.mapIndexed { i, width -> width + extra / titles.size + if (i < extra % titles.size) 1 else 0 }
        }
        val edges = remember(widths) { widths.runningFold(0, Int::plus) }
        LaunchedEffect(pager.currentPage, edges, viewport) {
            // Scroll values are measured from the logical start in either layout direction.
            val center = (edges[pager.currentPage] + edges[pager.currentPage + 1]) / 2
            scroll.animateScrollTo((center - viewport / 2).coerceIn(0, (edges.last() - viewport).coerceAtLeast(0)))
        }
        Row(
            Modifier.horizontalScroll(scroll).chartTabIndicator(pager, colors.primary, edges).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            titles.forEachIndexed { index, title ->
                val active = index == pager.currentPage
                Box(
                    Modifier.width(with(density) { widths[index].toDp() }).heightIn(min = 48.dp)
                        .selectable(active, role = Role.Tab) { scope.launch { pager.animateScrollToPage(index) } },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        title, Modifier.padding(vertical = 10.dp),
                        color = if (active) colors.primary else colors.onSurfaceVariant,
                        style = style, maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

private fun Modifier.chartTabIndicator(pager: PagerState, color: Color, edges: List<Int>): Modifier = drawBehind {
    // Interpolate both edges during drawing so variable-width tabs follow the finger without recomposition.
    val page = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, (pager.pageCount - 1).toFloat())
    val from = page.toInt()
    val to = (from + 1).coerceAtMost(pager.pageCount - 1)
    val left = lerp(edges[from].toFloat(), edges[to].toFloat(), page - from)
    val right = lerp(edges[from + 1].toFloat(), edges[to + 1].toFloat(), page - from)
    val logicalCenter = (left + right) / 2
    val center = if (layoutDirection == LayoutDirection.Ltr) logicalCenter else size.width - logicalCenter
    val width = (right - left) * .65f
    val height = 3.dp.toPx()
    drawRoundRect(
        color,
        topLeft = Offset(center - width / 2, size.height - height),
        size = Size(width, height),
        cornerRadius = CornerRadius(height / 2),
    )
}

@Composable
internal fun BudgetChartCard(
    scrollContent: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = if (scrollContent) Modifier.verticalScroll(rememberScrollState()) else Modifier
    Column(
        Modifier.fillMaxSize().then(scroll).padding(horizontal = 16.dp, vertical = 12.dp),
        content = content,
    )
}

internal data class DonutSlice(val fraction: Float, val color: Color, val selected: Boolean)

@Composable
internal fun InteractiveDonut(
    slices: List<DonutSlice>,
    centerLabel: String,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnSelect by rememberUpdatedState(onSelect)
    val track = MaterialTheme.colorScheme.outlineVariant
    if (slices.isEmpty()) return
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(slices) {
                detectTapGestures { position ->
                    val x = position.x - size.width / 2f
                    val y = position.y - size.height / 2f
                    val radius = minOf(size.width, size.height) / 2f
                    val distanceSquared = x * x + y * y
                    // Include a small margin on either edge of the painted ring for finger taps.
                    val slop = 8.dp.toPx()
                    val inner = (radius * .68f - slop).coerceAtLeast(radius * .4f)
                    val outer = radius + slop
                    if (distanceSquared in inner * inner..outer * outer) {
                        val angle = ((Math.toDegrees(atan2(y.toDouble(), x.toDouble())) + 90 + 360) % 360) / 360
                        var boundary = 0f
                        val index = slices.indexOfFirst { slice ->
                            boundary += slice.fraction
                            angle < boundary
                        }
                        if (index >= 0) currentOnSelect(index)
                    }
                }
            },
        ) {
            val width = size.minDimension * .16f
            val inset = width / 2
            val arcSize = Size(size.width - width, size.height - width)
            val origin = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(track, 0f, 360f, false, origin, arcSize, style = Stroke(width))
            var angle = -90f
            val hasSelection = slices.any { it.selected }
            slices.forEach { slice ->
                val sweep = slice.fraction * 360f
                val color = if (hasSelection && !slice.selected) slice.color.copy(alpha = .3f) else slice.color
                drawArc(color, angle, sweep, false, origin, arcSize, style = Stroke(width))
                angle += sweep
            }
        }
        Text(
            centerLabel,
            modifier = Modifier.fillMaxWidth(.65f),
            textAlign = TextAlign.Center,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            maxLines = 2,
        )
    }
}

@Composable
internal fun ChartEmpty(message: String) {
    Spacer(Modifier.height(8.dp))
    Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}
