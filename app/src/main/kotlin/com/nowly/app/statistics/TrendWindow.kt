package com.nowly.app.statistics

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** How much time one trend point covers. Weeks start on Monday, months on the 1st. */
enum class TrendUnit {
    DAY, WEEK, MONTH;

    fun first(date: LocalDate): LocalDate = when (this) {
        DAY -> date
        WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        MONTH -> date.withDayOfMonth(1)
    }

    fun plus(first: LocalDate, count: Long): LocalDate = when (this) {
        DAY -> first.plusDays(count)
        WEEK -> first.plusWeeks(count)
        MONTH -> first.plusMonths(count)
    }
}

data class TrendSpan(val start: LocalDate, val end: LocalDate) {
    operator fun contains(date: LocalDate) = date in start..end
}

/**
 * Which spans the trend draws for a page date range. Days follow the range exactly. Weeks and months are always whole,
 * so an average never depends on where the range cuts, and reach back far enough to show a trend from a short range.
 */
object TrendWindow {
    const val MIN_SPANS = 12L
    const val MAX_SPANS = 62L

    fun spans(unit: TrendUnit, start: LocalDate, end: LocalDate): List<TrendSpan> {
        if (end < start) return emptyList()
        val from = if (unit == TrendUnit.DAY) start else minOf(unit.first(start), unit.plus(unit.first(end), 1 - MIN_SPANS))
        return generateSequence(from) { unit.plus(it, 1) }.takeWhile { it <= end }
            .map { TrendSpan(it, unit.plus(it, 1).minusDays(1)) }.toList()
    }

    /** Beyond [MAX_SPANS] points a chart on a phone is no longer readable; months are always offered. */
    fun available(unit: TrendUnit, start: LocalDate, end: LocalDate): Boolean = when (unit) {
        TrendUnit.DAY -> ChronoUnit.DAYS.between(start, end) < MAX_SPANS
        TrendUnit.WEEK -> ChronoUnit.WEEKS.between(unit.first(start), unit.first(end)) < MAX_SPANS
        TrendUnit.MONTH -> true
    }

    /** The wanted unit, or the next coarser one the range allows. */
    fun resolve(wanted: TrendUnit, start: LocalDate, end: LocalDate): TrendUnit =
        TrendUnit.entries.first { it >= wanted && available(it, start, end) }

    /** Everything the page needs for this range: every trend unit and the equally long period before it. */
    fun loadRange(start: LocalDate, end: LocalDate): TrendSpan {
        val spans = TrendUnit.entries.flatMap { listOf(spans(it, start, end).first().start, spans(it, start, end).last().end) }
        return TrendSpan((spans + previous(start, end).start).min(), spans.max())
    }

    fun previous(start: LocalDate, end: LocalDate): TrendSpan =
        TrendSpan(start.minusDays(ChronoUnit.DAYS.between(start, end) + 1), start.minusDays(1))

    /** Items per span. Empty spans stay, except those before both the first item and the page range. */
    fun <T> group(unit: TrendUnit, start: LocalDate, end: LocalDate, items: List<T>, date: (T) -> String): List<Pair<TrendSpan, List<T>>> {
        val bySpan = items.groupBy(date).entries.groupBy({ unit.first(LocalDate.parse(it.key)) }, { it.value })
        return spans(unit, start, end).map { it to bySpan[it.start].orEmpty().flatten() }
            .dropWhile { (span, found) -> found.isEmpty() && span.end < start }
    }
}

/** One week or month of measurements; the average is rounded to the precision the measurements were entered with. */
data class NumericSpan(val span: TrendSpan, val count: Int, val mean: BigDecimal?, val low: BigDecimal?, val high: BigDecimal?) {
    companion object {
        fun from(points: List<NumericPoint>, unit: TrendUnit, start: LocalDate, end: LocalDate): List<NumericSpan> {
            val groups = TrendWindow.group(unit, start, end, points) { it.sample.localDate }
            val scale = maxOf(1, groups.flatMap { it.second }.maxOfOrNull { it.value.scale() } ?: 1)
            return groups.map { (span, items) ->
                val values = items.map { it.value }
                NumericSpan(span, values.size, values.takeIf { it.isNotEmpty() }?.reduce(BigDecimal::add)
                    ?.divide(BigDecimal(values.size), scale, RoundingMode.HALF_UP), values.minOrNull(), values.maxOrNull())
            }
        }
    }
}
