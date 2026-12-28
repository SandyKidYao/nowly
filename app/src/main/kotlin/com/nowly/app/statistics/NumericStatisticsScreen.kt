package com.nowly.app.statistics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.nowly.app.projects.NumericValues
import com.nowly.app.projects.RecordProject
import com.nowly.app.ui.MvpViewModel
import com.nowly.app.ui.ScreenBar
import com.nowly.app.ui.timeLabel
import java.math.BigDecimal
import java.math.MathContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

@Composable
fun NumericStatisticsScreen(project: RecordProject, vm: MvpViewModel, onBack: () -> Unit,
    onRecord: () -> Unit, onEdit: (String) -> Unit, onExport: (() -> Unit)?, transferEnabled: Boolean,
    onEditProject: () -> Unit = {}) {
    val range = rememberStatisticsRange(project.id, 30)
    var wantedUnit by rememberSaveable(project.id) { mutableStateOf(TrendUnit.DAY) }
    val query by rangeRecords(project.id, range, vm)
    val loaded = query?.getOrNull()
    val summary = remember(loaded) { NumericSummary.from(loaded?.inRange.orEmpty()) }
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            ScreenBar("统计", onBack) {
                TextButton(onClick = onRecord, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 48.dp)) { Text("记录数字") }
                EditProjectAction(onEditProject)
            }
            LazyColumn(Modifier.fillMaxSize().testTag("statistics-list"), contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item { StatisticsHeader(project.name, range) }
                when {
                    query == null -> item { CircularProgressIndicator() }
                    loaded == null -> item { Text("暂时无法读取统计，请返回后重试。") }
                    else -> {
                        item {
                            NumericSection {
                                Text("范围内最近一次", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(summary.latest?.let { NumericValues.withUnit(NumericValues.format(it.value), project.unit) } ?: "—",
                                    style = MaterialTheme.typography.headlineLarge, modifier = Modifier.testTag("numeric-latest"))
                                summary.latest?.let { Text("${it.sample.localDate} ${timeLabel(it.sample.eventAt, it.sample.answeredZoneId ?: it.sample.zoneId)}",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                                val change = summary.change
                                Text(if (change == null) "再记录一次，就能比较变化。" else
                                    "较上次 ${NumericValues.withUnit(NumericValues.signed(change), project.unit)}",
                                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("numeric-change"))
                                if (summary.previous != null) {
                                    val days = Duration.ofMillis(summary.latest!!.sample.eventAt - summary.previous!!.sample.eventAt).toDays()
                                    Text(if (days == 0L) "两次测量间隔不足 1 天" else "两次测量间隔 $days 天", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        item {
                            // Single measurements stay readable at any length, so only weeks can become unavailable here.
                            fun available(unit: TrendUnit) = unit == TrendUnit.DAY || TrendWindow.available(unit, loaded.start, loaded.end)
                            val unit = if (available(wantedUnit)) wantedUnit else TrendUnit.MONTH
                            val spans = remember(loaded, unit) {
                                if (unit == TrendUnit.DAY) emptyList() else NumericSpan.from(NumericSummary.from(loaded.all).points, unit, loaded.start, loaded.end)
                            }
                            NumericSection {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("变化趋势", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                                    TrendUnitChoice(unit, "每次", ::available) { wantedUnit = it }
                                }
                                val current = spans.lastOrNull()?.takeIf { range.today in it.span && it.count > 0 }
                                Text(if (unit == TrendUnit.DAY) "连线连接实际测量点，未测日期不补值。"
                                    else "${unit.extent(spans.map { it.span }, range.today)}的每${unit.noun()}平均，竖条为最低到最高" +
                                        (if (current != null) "；空心点为本${unit.noun()}，还在进行。" else "。"),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                when {
                                    unit == TrendUnit.DAY -> if (summary.points.isEmpty()) Text("还没有测量记录。")
                                        else MeasurementTrend(summary, loaded.start, loaded.end, project.unit)
                                    spans.all { it.count == 0 } -> Text("还没有测量记录。")
                                    else -> SpanTrend(spans, unit, range.today, project.unit)
                                }
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("测量记录", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                                Text("${summary.points.size} 次", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (summary.points.isEmpty()) Text("点击「记录数字」开始。", Modifier.padding(top = 12.dp))
                        }
                        items(summary.points.asReversed(), key = { it.sample.id }) { point ->
                            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
                                Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "修改这次测量") { onEdit(point.sample.id) }
                                    .padding(16.dp).heightIn(min = 48.dp).testTag("numeric-row-${point.sample.id}"),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Column(Modifier.weight(1f)) {
                                        Text(NumericValues.withUnit(NumericValues.format(point.value), project.unit), style = MaterialTheme.typography.titleMedium)
                                        Text("${point.sample.localDate} ${timeLabel(point.sample.eventAt, point.sample.answeredZoneId ?: point.sample.zoneId)}",
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text("修改", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                        item { ExportSection(project, loaded.inRange, loaded.start.toString(), loaded.end.toString(), null, vm, onExport, transferEnabled) }
                    }
                }
            }
        }
    }
}

@Composable
private fun NumericSection(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

/** Every measurement at its own date and time. */
@Composable
private fun MeasurementTrend(summary: NumericSummary, start: LocalDate, end: LocalDate, unit: String) {
    val points = summary.points
    val duration = (end.toEpochDay() - start.toEpochDay() + 1).toDouble()
    val marks = remember(summary, start, end) {
        points.map { point ->
            val local = Instant.ofEpochMilli(point.sample.eventAt).atZone(ZoneId.of(point.sample.answeredZoneId ?: point.sample.zoneId))
            val day = LocalDate.parse(point.sample.localDate).toEpochDay() - start.toEpochDay() + local.toLocalTime().toSecondOfDay() / 86400.0
            NumericMark((day / duration).toFloat(), point.value, point.value, point.value)
        }
    }
    val low = points.minOf { it.value }; val high = points.maxOf { it.value }
    NumericChart(marks, TrendUnit.DAY, start, end, emptyList(), unit, "点按图表查看每次详情",
        "变化趋势，${points.size} 次测量，范围 ${NumericValues.format(low)} 至 ${NumericValues.withUnit(NumericValues.format(high), unit)}") { index ->
        val point = points[index]
        "${point.sample.localDate} ${timeLabel(point.sample.eventAt, point.sample.answeredZoneId ?: point.sample.zoneId)} · " +
            NumericValues.withUnit(NumericValues.format(point.value), unit) +
            (points.getOrNull(index - 1)?.let { "\n较上次 ${NumericValues.withUnit(NumericValues.signed(point.value.subtract(it.value)), unit)}" } ?: "")
    }
}

/** Averages of whole weeks or months, with the lowest-to-highest band behind each. */
@Composable
private fun SpanTrend(spans: List<NumericSpan>, unit: TrendUnit, today: LocalDate, valueUnit: String) {
    fun text(value: BigDecimal) = NumericValues.withUnit(NumericValues.format(value), valueUnit)
    val marks = remember(spans, today) {
        spans.mapIndexed { index, item ->
            NumericMark((index + 0.5f) / spans.size, item.mean, item.low, item.high, open = today in item.span)
        }
    }
    NumericChart(marks, unit, spans.first().span.start, spans.last().span.end, spans.map { it.span }, valueUnit, "点按图表查看每${unit.noun()}详情",
        "变化趋势：" + spans.filter { it.mean != null }.joinToString("；") { "${unit.label(it.span)} 平均 ${text(it.mean!!)}" }) { index ->
        val item = spans[index]
        val before = spans.getOrNull(index - 1)?.mean
        unit.label(item.span) + (if (today in item.span) "（进行中）" else "") + " · " +
            (item.mean?.let { "平均 ${text(it)} · ${item.count} 次" } ?: "没有测量") +
            (if (item.mean != null && before != null) "\n较上${unit.noun()} ${NumericValues.withUnit(NumericValues.signed(item.mean.subtract(before)), valueUnit)}" else "")
    }
    val settled = spans.filter { it.mean != null && today !in it.span }
    val best = settled.maxByOrNull { it.mean!! }; val worst = settled.minByOrNull { it.mean!! }
    if (best != null && worst != null && best != worst) Text(
        "最高 ${unit.label(best.span)}（${NumericValues.format(best.mean!!)}） · 最低 ${unit.label(worst.span)}（${NumericValues.format(worst.mean!!)}）",
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** [x] is the position across the plot, 0..1; a mark without a value is an empty week or month. */
private data class NumericMark(val x: Float, val value: BigDecimal?, val low: BigDecimal?, val high: BigDecimal?, val open: Boolean = false)

@Composable
private fun NumericChart(marks: List<NumericMark>, unit: TrendUnit, first: LocalDate, last: LocalDate, spans: List<TrendSpan>, valueUnit: String,
    hint: String, description: String, detail: (Int) -> String) {
    var selected by remember(marks) { mutableStateOf<Int?>(null) }
    // Weeks and months already sit in the middle of their slot, which keeps them above their axis label.
    val inset = if (spans.isEmpty()) 8.dp else 0.dp
    val minimum = marks.mapNotNull { it.low }.min()
    val maximum = marks.mapNotNull { it.high }.max()
    val range = maximum.subtract(minimum)
    fun ratio(value: BigDecimal) = if (range.signum() == 0) .5f else value.subtract(minimum).divide(range, MathContext.DECIMAL64).toFloat()
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    val surface = MaterialTheme.colorScheme.surface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelMedium.copy(color = muted)
    val labels = listOf(minimum, maximum).distinct().map { it to measurer.measure(NumericValues.format(it), labelStyle) }
    val widest = with(LocalDensity.current) { labels.maxOf { it.second.size.width }.toDp() }
    // Values may have up to 12 digits; those are written above the plot instead of squeezing it.
    val inGutter = widest <= 72.dp
    val gutter = if (inGutter) widest + 8.dp else 0.dp
    if (!inGutter) Text("${NumericValues.format(minimum)} — ${NumericValues.withUnit(NumericValues.format(maximum), valueUnit)}", style = labelStyle)
    Text(selected?.let(detail) ?: hint, Modifier.testTag("trend-detail"), minLines = 2, style = MaterialTheme.typography.bodySmall,
        color = if (selected == null) muted else MaterialTheme.colorScheme.onSurface)
    Canvas(Modifier.fillMaxWidth().height(180.dp).testTag("numeric-trend").semantics { contentDescription = description }
        .pointerInput(marks, gutter) {
            detectTapGestures { offset ->
                val left = (gutter + inset).toPx()
                val at = (offset.x - left) / (size.width - left - inset.toPx())
                selected = marks.indices.minBy { abs(marks[it].x - at) }.takeIf { it != selected }
            }
        }) {
        val left = gutter.toPx()
        val margin = 8.dp.toPx()
        val plot = size.width - left - inset.toPx() * 2
        fun x(mark: NumericMark) = left + inset.toPx() + mark.x * plot
        fun y(value: BigDecimal) = margin + (1 - ratio(value)) * (size.height - margin * 2)
        labels.forEach { (value, text) ->
            drawLine(outline, Offset(left, y(value)), Offset(size.width, y(value)), 1.dp.toPx())
            if (inGutter) drawText(text, topLeft = Offset(left - 8.dp.toPx() - text.size.width, y(value) - text.size.height / 2f))
        }
        selected?.let { marks.getOrNull(it) }?.let { drawLine(outline, Offset(x(it), 0f), Offset(x(it), size.height), 2.dp.toPx()) }
        val slot = if (spans.isEmpty()) Float.MAX_VALUE else plot / spans.size
        val band = (slot * 0.5f).coerceIn(2.dp.toPx(), 10.dp.toPx())
        marks.forEach { mark ->
            if (mark.low != null && mark.high != null && mark.low < mark.high)
                drawLine(primary.copy(alpha = 0.25f), Offset(x(mark), y(mark.low)), Offset(x(mark), y(mark.high)), band, StrokeCap.Round)
        }
        val present = marks.indices.filter { marks[it].value != null }
        present.zipWithNext().forEach { (a, b) ->
            // Skipped weeks and months are bridged, not filled in. Single measurements always connect.
            val gap = spans.isNotEmpty() && b - a > 1
            drawLine(if (gap) primary.copy(alpha = 0.45f) else primary, Offset(x(marks[a]), y(marks[a].value!!)), Offset(x(marks[b]), y(marks[b].value!!)),
                2.dp.toPx(), StrokeCap.Round, if (gap) PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())) else null)
        }
        present.forEach { index ->
            val mark = marks[index]
            val base = (slot * 0.4f).coerceIn(2.dp.toPx(), 3.5.dp.toPx())
            val radius = if (index == selected) base + 2.dp.toPx() else base
            val center = Offset(x(mark), y(mark.value!!))
            if (spans.isNotEmpty()) drawCircle(surface, radius + base / 2, center)
            if (mark.open) drawCircle(primary, radius, center, style = Stroke(2.dp.toPx())) else drawCircle(primary, radius, center)
        }
    }
    TrendAxis(unit, first, last, spans, gutter)
}
