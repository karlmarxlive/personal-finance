package com.nsfr.mybalance.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ExportRangeTest {
    @Test fun sameDayIsValid() {
        val day = LocalDate.of(2026, 9, 12)
        assertNull(exportRangeError(day, day))
    }

    @Test fun fromBeforeToIsValid() {
        assertNull(exportRangeError(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30)))
    }

    @Test fun fromAfterToIsRejectedWithMessage() {
        assertEquals(
            "Дата «С» не может быть позже даты «По»",
            exportRangeError(LocalDate.of(2026, 9, 13), LocalDate.of(2026, 9, 12)),
        )
    }

    @Test fun oneDayApartAroundMonthBoundaryIsChecked() {
        assertNull(exportRangeError(LocalDate.of(2026, 9, 30), LocalDate.of(2026, 10, 1)))
        assertEquals(
            "Дата «С» не может быть позже даты «По»",
            exportRangeError(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 9, 30)),
        )
    }
}
