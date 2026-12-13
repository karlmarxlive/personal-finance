package com.nsfr.mybalance.drive

import com.nsfr.mybalance.data.AccountEntity
import com.nsfr.mybalance.data.AccountType
import com.nsfr.mybalance.data.TransactionEntity
import com.nsfr.mybalance.data.TransactionType
import com.nsfr.mybalance.io.CsvExporter
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportPeriodsTest {
    private val moscow = ZoneId.of("Europe/Moscow")

    @Test
    fun `on the first of a month the last completed period is the second half of the previous month`() {
        assertEquals(period("2026-12-16", "2026-12-31"), ExportPeriods.lastCompleted(LocalDate.of(2027, 1, 1)))
    }

    @Test
    fun `on the sixteenth the first half of the current month is complete`() {
        assertEquals(period("2027-01-01", "2027-01-15"), ExportPeriods.lastCompleted(LocalDate.of(2027, 1, 16)))
    }

    @Test
    fun `on the fifteenth the first half of the month is not complete yet`() {
        assertEquals(period("2026-02-16", "2026-02-28"), ExportPeriods.lastCompleted(LocalDate.of(2026, 3, 15)))
    }

    @Test
    fun `new year first day exports the december second half`() {
        assertEquals(period("2025-12-16", "2025-12-31"), ExportPeriods.lastCompleted(LocalDate.of(2026, 1, 1)))
    }

    @Test
    fun `february with 28 days ends on the twenty eighth`() {
        assertEquals(period("2026-02-16", "2026-02-28"), ExportPeriods.lastCompleted(LocalDate.of(2026, 3, 1)))
    }

    @Test
    fun `leap february 2028 ends on the twenty ninth`() {
        assertEquals(period("2028-02-16", "2028-02-29"), ExportPeriods.lastCompleted(LocalDate.of(2028, 3, 1)))
    }

    @Test
    fun `thirty day month second half ends on the thirtieth`() {
        assertEquals(period("2026-04-16", "2026-04-30"), ExportPeriods.lastCompleted(LocalDate.of(2026, 5, 1)))
    }

    @Test
    fun `thirty one day month second half ends on the thirty first`() {
        assertEquals(period("2026-07-16", "2026-07-31"), ExportPeriods.lastCompleted(LocalDate.of(2026, 8, 1)))
    }

    @Test
    fun `sixteenth exports the first half of the current month`() {
        assertEquals(period("2026-12-01", "2026-12-15"), ExportPeriods.lastCompleted(LocalDate.of(2026, 12, 16)))
    }

    @Test
    fun `previous period walks back through the half months and years`() {
        assertEquals(period("2026-12-01", "2026-12-15"), ExportPeriods.previous(period("2026-12-16", "2026-12-31")))
        assertEquals(period("2026-11-16", "2026-11-30"), ExportPeriods.previous(period("2026-12-01", "2026-12-15")))
        assertEquals(period("2026-01-01", "2026-01-15"), ExportPeriods.previous(period("2026-01-16", "2026-01-31")))
        assertEquals(period("2025-12-16", "2025-12-31"), ExportPeriods.previous(period("2026-01-01", "2026-01-15")))
    }

    @Test
    fun `file name contains the period`() {
        assertEquals(
            "my-balance-2026-12-01_2026-12-15.csv",
            period("2026-12-01", "2026-12-15").fileName,
        )
    }

    @Test
    fun `first run without history exports the periods of the last sixty days in order`() {
        val pending = ExportPeriods.pending(LocalDate.of(2027, 1, 2), lastExportedEnd = null)

        assertEquals(
            listOf(
                "my-balance-2026-11-01_2026-11-15.csv",
                "my-balance-2026-11-16_2026-11-30.csv",
                "my-balance-2026-12-01_2026-12-15.csv",
                "my-balance-2026-12-16_2026-12-31.csv",
            ),
            pending.map { it.fileName },
        )
    }

    @Test
    fun `catch up after a missed period exports every missing period`() {
        val pending = ExportPeriods.pending(LocalDate.of(2026, 12, 17), lastExportedEnd = LocalDate.of(2026, 10, 31))

        assertEquals(
            listOf(period("2026-11-01", "2026-11-15"), period("2026-11-16", "2026-11-30"), period("2026-12-01", "2026-12-15")),
            pending,
        )
    }

    @Test
    fun `lookback limits catch up to sixty days even when the last export is older`() {
        val pending = ExportPeriods.pending(LocalDate.of(2026, 12, 13), lastExportedEnd = LocalDate.of(2026, 8, 15))

        assertEquals(
            listOf(
                period("2026-10-01", "2026-10-15"),
                period("2026-10-16", "2026-10-31"),
                period("2026-11-01", "2026-11-15"),
                period("2026-11-16", "2026-11-30"),
            ),
            pending,
        )
    }

    @Test
    fun `repeated run after marking the period as exported does not duplicate it`() {
        val today = LocalDate.of(2026, 12, 16)
        val first = ExportPeriods.pending(today, lastExportedEnd = null)
        assertEquals(
            listOf(
                period("2026-10-16", "2026-10-31"),
                period("2026-11-01", "2026-11-15"),
                period("2026-11-16", "2026-11-30"),
                period("2026-12-01", "2026-12-15"),
            ),
            first,
        )

        val marker = first.last().end
        assertTrue(ExportPeriods.pending(today, lastExportedEnd = marker).isEmpty())
        assertTrue(ExportPeriods.pending(today, lastExportedEnd = marker).isEmpty())
    }

    @Test
    fun `marker in the future yields nothing to export`() {
        assertTrue(ExportPeriods.pending(LocalDate.of(2026, 12, 13), LocalDate.of(2026, 12, 31)).isEmpty())
    }

    @Test
    fun `sixty day window can hold five periods when february is short`() {
        val pending = ExportPeriods.pending(LocalDate.of(2026, 4, 16), lastExportedEnd = null)

        assertEquals(
            listOf(
                "my-balance-2026-02-01_2026-02-15.csv",
                "my-balance-2026-02-16_2026-02-28.csv",
                "my-balance-2026-03-01_2026-03-15.csv",
                "my-balance-2026-03-16_2026-03-31.csv",
                "my-balance-2026-04-01_2026-04-15.csv",
            ),
            pending.map { it.fileName },
        )
    }

    @Test
    fun `missed leap february second half is caught up after the first of march`() {
        val pending = ExportPeriods.pending(LocalDate.of(2028, 3, 2), lastExportedEnd = LocalDate.of(2028, 2, 15))

        assertEquals(listOf(period("2028-02-16", "2028-02-29")), pending)
    }

    @Test
    fun `previous period of the first half in leap march is leap february second half`() {
        assertEquals(period("2028-02-16", "2028-02-29"), ExportPeriods.previous(period("2028-03-01", "2028-03-15")))
    }

    @Test
    fun `every day from 2024 to 2028 gives contiguous periods without gaps or overlaps`() {
        var day = LocalDate.of(2024, 1, 1)
        val end = LocalDate.of(2028, 12, 31)
        while (!day.isAfter(end)) {
            val pending = ExportPeriods.pending(day, lastExportedEnd = null)
            assertTrue("on $day: ${pending.size} periods", pending.size in 3..5)
            assertTrue("on $day: last period must be completed", pending.last().end.isBefore(day))
            assertTrue("on $day: first period is inside the lookback", !pending.first().end.isBefore(day.minusDays(60)))
            pending.zipWithNext().forEach { (a, b) ->
                assertEquals("on $day: gap or overlap after ${a.fileName}", a.end.plusDays(1), b.start)
            }
            pending.forEach { p ->
                assertTrue("on $day: ${p.fileName} is not a half month", p.start.dayOfMonth == 1 || p.start.dayOfMonth == 16)
            }
            day = day.plusDays(1)
        }
    }

    @Test
    fun `period cannot end before it starts`() {
        assertThrows(IllegalArgumentException::class.java) { period("2026-12-15", "2026-12-01") }
    }

    @Test
    fun `csv filter includes both ends of the period in the device time zone`() {
        val first = TransactionEntity(1, TransactionType.EXPENSE, 100, 1, categoryId = 2, occurredAt = at("2026-12-01T00:00:00"))
        val last = TransactionEntity(2, TransactionType.EXPENSE, 200, 1, categoryId = 2, occurredAt = at("2026-12-15T23:59:59"))
        val before = TransactionEntity(3, TransactionType.EXPENSE, 300, 1, categoryId = 2, occurredAt = at("2026-11-30T23:59:59"))
        val next = TransactionEntity(4, TransactionType.EXPENSE, 400, 1, categoryId = 2, occurredAt = at("2026-12-16T00:00:00"))

        val text = String(
            CsvExporter.export(
                transactions = listOf(first, last, before, next),
                accounts = listOf(AccountEntity(1, "Карта", AccountType.CARD, "card", 0)),
                categories = emptyList(),
                filter = period("2026-12-01", "2026-12-15").toCsvFilter(moscow),
            ),
            StandardCharsets.UTF_8,
        )

        assertTrue(text.contains("\"1\",\"expense\""))
        assertTrue(text.contains("\"2\",\"expense\""))
        assertFalse(text.contains("\"3\",\"expense\""))
        assertFalse(text.contains("\"4\",\"expense\""))
    }

    private fun at(localDateTime: String): Long =
        LocalDateTime.parse(localDateTime).atZone(moscow).toInstant().toEpochMilli()

    private fun period(start: String, end: String) = ExportPeriod(LocalDate.parse(start), LocalDate.parse(end))
}
