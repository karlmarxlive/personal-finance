package com.nsfr.mybalance.drive

import com.nsfr.mybalance.io.CsvFilter
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Период выгрузки: календарные даты включительно (с [start] по [end]). */
data class ExportPeriod(val start: LocalDate, val end: LocalDate) {
    init {
        require(!start.isAfter(end)) { "Начало периода позже конца" }
    }

    /** Имя файла в папке Drive, например `my-balance-2026-12-01_2026-12-15.csv`. */
    val fileName: String get() = "my-balance-${start}_${end}.csv"

    /** Фильтр CSV: операции от 00:00 первого дня до конца последнего дня включительно. */
    fun toCsvFilter(zone: ZoneId): CsvFilter = CsvFilter(
        fromInclusive = start.atStartOfDay(zone).toInstant().toEpochMilli(),
        toExclusive = end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
    )
}

/**
 * Правило периодов: два периода в месяц.
 * - с 1 по 15 число (включительно) — первая половина, выгружается 16-го;
 * - с 16 по последний день месяца — вторая половина, выгружается 1-го следующего месяца.
 */
object ExportPeriods {
    /** Сколько дней назад смотреть при догонке пропущенных выгрузок. */
    const val LOOKBACK_DAYS = 60L

    /** Последний период, который уже полностью закончился к дате [today] (сам [today] не входит). */
    fun lastCompleted(today: LocalDate): ExportPeriod =
        if (today.dayOfMonth >= 16) {
            firstHalf(YearMonth.from(today))
        } else {
            secondHalf(YearMonth.from(today).minusMonths(1))
        }

    /** Период, непосредственно предшествующий [period]. */
    fun previous(period: ExportPeriod): ExportPeriod =
        if (period.start.dayOfMonth == 16) {
            firstHalf(YearMonth.from(period.start))
        } else {
            secondHalf(YearMonth.from(period.start).minusMonths(1))
        }

    /**
     * Периоды, которые нужно выгрузить на дату [today]: уже закончившиеся, не старше [LOOKBACK_DAYS]
     * и закончившиеся позже [lastExportedEnd]. [lastExportedEnd] = null означает, что ничего не выгружалось.
     * Результат отсортирован по возрастанию дат.
     */
    fun pending(today: LocalDate, lastExportedEnd: LocalDate?): List<ExportPeriod> {
        val cutoff = today.minusDays(LOOKBACK_DAYS)
        val result = ArrayList<ExportPeriod>()
        var period = lastCompleted(today)
        while (period.end >= cutoff && (lastExportedEnd == null || period.end > lastExportedEnd)) {
            result.add(period)
            period = previous(period)
        }
        return result.asReversed()
    }

    private fun firstHalf(month: YearMonth) = ExportPeriod(month.atDay(1), month.atDay(15))

    private fun secondHalf(month: YearMonth) = ExportPeriod(month.atDay(16), month.atEndOfMonth())
}
