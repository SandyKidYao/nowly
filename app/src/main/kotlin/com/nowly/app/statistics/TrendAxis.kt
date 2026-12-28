package com.nowly.app.statistics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.math.ceil

internal fun TrendUnit.noun() = when (this) { TrendUnit.DAY -> "天"; TrendUnit.WEEK -> "周"; TrendUnit.MONTH -> "月" }

internal fun TrendUnit.label(span: TrendSpan): String = when (this) {
    TrendUnit.DAY -> "${span.start.toString().substring(5)} ${StatisticsExport.weekday(span.start.toString())}"
    TrendUnit.WEEK -> "${span.start.toString().substring(5)}–${span.end.toString().substring(5)}"
    TrendUnit.MONTH -> "${span.start.year} 年 ${span.start.monthValue} 月"
}

/** "近 12 周" when the chart runs up to now, "共 12 周" for a period in the past. */
internal fun TrendUnit.extent(spans: List<TrendSpan>, today: LocalDate): String =
    (if (spans.last().end >= today) "近" else "共") + " ${spans.size} " + if (this == TrendUnit.MONTH) "个月" else noun()

/** First and last date for days; the month where each new month begins for weeks and months. */
@Composable
internal fun TrendAxis(unit: TrendUnit, first: LocalDate, last: LocalDate, spans: List<TrendSpan>, gutter: Dp) {
    val style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (unit == TrendUnit.DAY) Row(Modifier.fillMaxWidth().padding(start = gutter)) {
        Text(first.toString().substring(5), Modifier.weight(1f), style = style)
        Text(last.toString().substring(5), style = style)
    } else {
        val measurer = rememberTextMeasurer()
        val height = with(LocalDensity.current) { measurer.measure("12月", style).size.height.toDp() }
        Canvas(Modifier.fillMaxWidth().padding(start = gutter).height(height)) {
            val slot = size.width / spans.size
            val labels = spans.indices.filter { it == 0 || spans[it - 1].start.monthValue != spans[it].start.monthValue }
                .map { it to measurer.measure("${spans[it].start.monthValue}" + if (unit == TrendUnit.MONTH) "" else "月", style) }
            // Skip the same number of months throughout, so a crowded axis stays evenly labelled.
            val needed = labels.maxOf { it.second.size.width } + 4.dp.toPx()
            val step = ceil(needed / (size.width / labels.size)).toInt().coerceAtLeast(1)
            var lastEnd = Float.NEGATIVE_INFINITY
            labels.filterIndexed { position, _ -> position % step == 0 }.forEach { (index, text) ->
                val left = ((index + 0.5f) * slot - text.size.width / 2f).coerceAtMost(size.width - text.size.width)
                // The first month can hold a single week and sit right beside the next one.
                if (left < lastEnd + 2.dp.toPx()) return@forEach
                drawText(text, topLeft = Offset(left, 0f))
                lastEnd = left + text.size.width
            }
        }
    }
}
