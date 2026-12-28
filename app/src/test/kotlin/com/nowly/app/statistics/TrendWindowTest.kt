package com.nowly.app.statistics

import com.nowly.app.data.local.SampleEntity
import com.nowly.app.data.local.SampleStatus
import com.nowly.app.projects.AnswerOption
import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class TrendWindowTest {
    private val monday = LocalDate.parse("2026-12-28")
    private val scale = LevelScale(listOf(AnswerOption("low", "低", 0), AnswerOption("mid", "中", 1), AnswerOption("high", "高", 2)))
    private fun answer(date: String, option: String) =
        SampleEntity("$date-$option", "p", 1, 2, SampleStatus.ANSWERED, option, 3, date, 10, "Asia/Shanghai", 3)
    private fun measured(date: String, value: String) = SampleEntity("$date-$value", "p", LocalDate.parse(date).toEpochDay() * 86_400_000,
        null, SampleStatus.ANSWERED, null, 1, date, 8, "Asia/Shanghai", LocalDate.parse(date).toEpochDay() * 86_400_000, "Asia/Shanghai", value)

    @Test fun shortRangesReachBackTwelveWholeWeeksOrMonthsAcrossTheYear() {
        val start = monday.minusDays(6)
        assertEquals(7, TrendWindow.spans(TrendUnit.DAY, start, monday).size)
        val weeks = TrendWindow.spans(TrendUnit.WEEK, start, monday)
        assertEquals(12, weeks.size)
        assertTrue(weeks.all { it.start.dayOfWeek == DayOfWeek.MONDAY && it.end == it.start.plusDays(6) })
        assertEquals(TrendSpan(monday, LocalDate.parse("2027-01-03")), weeks.last())
        val months = TrendWindow.spans(TrendUnit.MONTH, LocalDate.parse("2027-02-01"), LocalDate.parse("2027-02-03"))
        assertEquals(12, months.size)
        assertEquals(LocalDate.parse("2026-03-01"), months.first().start)
        assertEquals(TrendSpan(LocalDate.parse("2027-02-01"), LocalDate.parse("2027-02-28")), months.last())
    }

    @Test fun longerRangesAreShownInFullStartingWithTheWholeFirstPeriod() {
        val start = LocalDate.parse("2025-01-15")
        val months = TrendWindow.spans(TrendUnit.MONTH, start, monday)
        assertEquals(24, months.size)
        assertEquals(LocalDate.parse("2025-01-01"), months.first().start)
        assertTrue(TrendWindow.spans(TrendUnit.DAY, monday, monday.minusDays(1)).isEmpty())
    }

    @Test fun unitsTooFineForTheRangeFallBackToTheNextCoarserOne() {
        fun resolve(wanted: TrendUnit, days: Long) = TrendWindow.resolve(wanted, monday.minusDays(days - 1), monday)
        assertEquals(TrendUnit.DAY, resolve(TrendUnit.DAY, 62))
        assertEquals(TrendUnit.WEEK, resolve(TrendUnit.DAY, 63))
        assertEquals(TrendUnit.WEEK, resolve(TrendUnit.DAY, 365))
        assertEquals(TrendUnit.MONTH, resolve(TrendUnit.DAY, 600))
        assertEquals(TrendUnit.MONTH, resolve(TrendUnit.MONTH, 7))
    }

    @Test fun oneLoadCoversEveryUnitAndThePreviousPeriod() {
        for (days in listOf(7L, 30L, 90L, 365L)) {
            val start = monday.minusDays(days - 1)
            val load = TrendWindow.loadRange(start, monday)
            TrendUnit.entries.flatMap { TrendWindow.spans(it, start, monday) }.forEach { assertTrue(it.start in load && it.end in load) }
            assertTrue(start.minusDays(days) in load)
        }
        assertEquals(TrendSpan(monday.minusDays(14), monday.minusDays(8)), TrendWindow.previous(monday.minusDays(7), monday.minusDays(1)))
    }

    @Test fun monthAveragesUseEveryAnswerKeepGapsAndIgnoreWhereTheRangeStarts() {
        val records = listOf(answer("2026-09-02", "low"), answer("2026-11-01", "low"), answer("2026-11-30", "high"), answer("2026-11-29", "high"))
        val short = StatisticsData.trend(records, scale, TrendUnit.MONTH, monday.minusDays(6), monday)
        assertEquals(listOf(9, 10, 11, 12), short.map { it.start.monthValue })
        assertEquals(1.0, short[0].mean!!, 1e-9)
        assertNull(short[1].mean)
        assertEquals(7 / 3.0, short[2].mean!!, 1e-9)
        val long = StatisticsData.trend(records, scale, TrendUnit.MONTH, LocalDate.parse("2026-11-20"), monday)
        assertEquals(short, long)
    }

    @Test fun leadingSpansInsideTheChosenRangeStayEvenWhenEmpty() {
        val trend = StatisticsData.trend(listOf(answer("2026-12-20", "mid")), scale, TrendUnit.WEEK, LocalDate.parse("2026-12-01"), monday)
        assertEquals(LocalDate.parse("2026-11-30"), trend.first().start)
        assertEquals(5, trend.size)
        val empty = StatisticsData.trend(emptyList(), scale, TrendUnit.MONTH, monday, monday)
        assertEquals(1, empty.size)
        assertEquals(0, empty.single().total)
    }

    @Test fun numericSpansGiveAverageAndExtremesAtTheEnteredPrecision() {
        val points = NumericSummary.from(listOf(measured("2026-12-01", "72.4"), measured("2026-12-05", "72.5"), measured("2026-12-09", "73"),
            measured("2026-10-31", "-1"))).points
        val spans = NumericSpan.from(points, TrendUnit.MONTH, monday.minusDays(29), monday)
        assertEquals(listOf(1, 0, 3), spans.map { it.count })
        assertNull(spans[1].mean)
        assertEquals("72.6", spans[2].mean!!.toPlainString())
        assertEquals("72.4", spans[2].low!!.toPlainString())
        assertEquals("73", spans[2].high!!.toPlainString())
        val whole = NumericSummary.from(listOf(measured("2026-12-01", "1"), measured("2026-12-02", "2"))).points
        assertEquals("1.5", NumericSpan.from(whole, TrendUnit.MONTH, monday, monday).single().mean!!.toPlainString())
    }
}
