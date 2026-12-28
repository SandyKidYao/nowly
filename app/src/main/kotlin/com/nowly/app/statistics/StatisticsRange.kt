package com.nowly.app.statistics

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.nowly.app.data.local.SampleEntity
import com.nowly.app.ui.MvpViewModel
import com.nowly.app.ui.queryState
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.map

private val presetDays = listOf(7, 30, 90, 365)

/** The page's date range: a preset that always ends today, or two dates the user picked. */
internal class StatisticsRange(private val saved: MutableState<String>, val today: LocalDate) {
    private val custom get() = saved.value.split("/").takeIf { it.size == 2 }?.map(LocalDate::parse)
    val preset: Int? get() = saved.value.toIntOrNull()
    val start: LocalDate get() = custom?.first() ?: today.minusDays(preset!! - 1L)
    val end: LocalDate get() = custom?.last() ?: today
    fun choose(days: Int) { saved.value = days.toString() }
    fun choose(first: LocalDate, last: LocalDate) {
        val days = ChronoUnit.DAYS.between(first, last).toInt() + 1
        saved.value = if (last == today && days in presetDays) days.toString() else "$first/$last"
    }
}

@Composable
internal fun rememberStatisticsRange(id: String, defaultDays: Int): StatisticsRange {
    val saved = rememberSaveable(id) { mutableStateOf(defaultDays.toString()) }
    var today by remember { mutableStateOf(LocalDate.now()) }
    // A page left open overnight must not keep calling yesterday's window "the last 7 days".
    LifecycleResumeEffect(Unit) { today = LocalDate.now(); onPauseOrDispose { } }
    return remember(saved, today) { StatisticsRange(saved, today) }
}

/** Loaded records with the range they were loaded for, so numbers and dates on screen always belong together. */
internal class RangeRecords(val start: LocalDate, val end: LocalDate, val all: List<SampleEntity>) {
    val days: Long = ChronoUnit.DAYS.between(start, end) + 1
    val inRange: List<SampleEntity> = between(start, end)
    val previous: List<SampleEntity> = TrendWindow.previous(start, end).let { between(it.start, it.end) }
    // Saved dates are ISO text, which sorts the same way as the dates.
    private fun between(first: LocalDate, last: LocalDate) = (first.toString()..last.toString()).let { dates -> all.filter { it.localDate in dates } }
}

/** The previous range stays on screen until the next one has loaded, so switching ranges does not flash or lose the scroll position. */
@Composable
internal fun rangeRecords(id: String, range: StatisticsRange, vm: MvpViewModel): State<Result<RangeRecords>?> {
    val start = range.start; val end = range.end
    val flow = remember(id, start, end) {
        val load = TrendWindow.loadRange(start, end)
        vm.range(id, load.start.toString(), load.end.toString()).map { RangeRecords(start, end, it) }
    }
    return queryState(flow, retainPrevious = true)
}

/** Project name, the dates in effect, and one-tap ranges. */
@Composable
internal fun StatisticsHeader(name: String, range: StatisticsRange) {
    var picking by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${range.start} — ${range.end}", Modifier.testTag("date-range"), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SegmentedChoice(presetDays.map { Segment("$it 天", "range-$it") } + Segment("自定义", "range-custom"),
            presetDays.indexOf(range.preset).takeIf { it >= 0 } ?: presetDays.size, Modifier.fillMaxWidth(), equalWidths = true) { index ->
            presetDays.getOrNull(index)?.let { range.choose(it) } ?: run { picking = true }
        }
    }
    if (picking) DateRangeDialog(range.start, range.end, { picking = false }) { first, last -> range.choose(first, last); picking = false }
}

@Composable
internal fun TrendUnitChoice(selected: TrendUnit, dayLabel: String, enabled: (TrendUnit) -> Boolean, onSelect: (TrendUnit) -> Unit) {
    SegmentedChoice(TrendUnit.entries.map { unit ->
        Segment(when (unit) { TrendUnit.DAY -> dayLabel; TrendUnit.WEEK -> "周"; TrendUnit.MONTH -> "月" }, "trend-${unit.name.lowercase()}", enabled(unit))
    }, selected.ordinal) { onSelect(TrendUnit.entries[it]) }
}

internal data class Segment(val label: String, val tag: String, val enabled: Boolean = true)

/** A single-choice strip; the visible track is slimmer than its 48dp touch target. */
@Composable
internal fun SegmentedChoice(segments: List<Segment>, selected: Int, modifier: Modifier = Modifier, equalWidths: Boolean = false, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(modifier) {
        Box(Modifier.matchParentSize().padding(vertical = 5.dp).background(colors.primaryContainer, MaterialTheme.shapes.small))
        Row(Modifier.selectableGroup().padding(horizontal = 3.dp)) {
            segments.forEachIndexed { index, segment ->
                val active = index == selected
                val interactions = remember { MutableInteractionSource() }
                Box((if (equalWidths) Modifier.weight(1f) else Modifier.widthIn(min = 44.dp)).heightIn(min = 48.dp)
                    .selectable(active, interactions, indication = null, enabled = segment.enabled, role = Role.RadioButton) { onSelect(index) }
                    .testTag(segment.tag), contentAlignment = Alignment.Center) {
                    // The highlight and the press feedback stay inside the track.
                    Box(Modifier.matchParentSize().padding(vertical = 8.dp).clip(MaterialTheme.shapes.small)
                        .background(if (active) colors.surface else Color.Transparent).indication(interactions, ripple()))
                    Text(segment.label, Modifier.padding(horizontal = 6.dp, vertical = 10.dp), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge, fontWeight = if (active) FontWeight.SemiBold else null,
                        color = when { !segment.enabled -> colors.onSurfaceVariant.copy(alpha = 0.45f); active -> colors.onSurface; else -> colors.onSurfaceVariant })
                }
            }
        }
    }
}

@Composable
private fun DateRangeDialog(start: LocalDate, end: LocalDate, onDismiss: () -> Unit, onApply: (LocalDate, LocalDate) -> Unit) {
    var first by rememberSaveable { mutableStateOf(start) }
    var last by rememberSaveable { mutableStateOf(end) }
    val context = LocalContext.current
    fun choose(date: LocalDate, update: (LocalDate) -> Unit) =
        DatePickerDialog(context, { _, year, month, day -> update(LocalDate.of(year, month + 1, day)) }, date.year, date.monthValue - 1, date.dayOfMonth).show()
    AlertDialog(onDismissRequest = onDismiss, title = { Text("自定义日期范围") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(shape = MaterialTheme.shapes.small, onClick = { choose(first) { first = it } }, modifier = Modifier.fillMaxWidth()) { Text("开始：$first") }
            OutlinedButton(shape = MaterialTheme.shapes.small, onClick = { choose(last) { last = it } }, modifier = Modifier.fillMaxWidth()) { Text("结束：$last") }
            if (first > last) Text("开始日期不能晚于结束日期", color = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = { TextButton(shape = MaterialTheme.shapes.small, onClick = { onApply(first, last) }, enabled = first <= last) { Text("应用") } },
        dismissButton = { TextButton(shape = MaterialTheme.shapes.small, onClick = onDismiss) { Text("取消") } })
}
