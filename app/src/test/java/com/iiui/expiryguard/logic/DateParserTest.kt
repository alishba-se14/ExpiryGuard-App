package com.iiui.expiryguard.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class DateParserTest {

    @Test
    fun parsesSlashDdMmYyyy() {
        assertEquals(LocalDate.of(2026, 11, 18), DateParser.parseExpiryDate("18/11/2026"))
    }

    @Test
    fun parsesMonthYearSlashToLastDayOfMonth() {
        assertEquals(LocalDate.of(2027, 12, 31), DateParser.parseExpiryDate("12/2027"))
    }

    @Test
    fun parsesHyphenDdMmYy() {
        assertEquals(LocalDate.of(2026, 11, 18), DateParser.parseExpiryDate("18-11-26"))
    }

    @Test
    fun parsesExpSpaceMonthYear() {
        assertEquals(LocalDate.of(2027, 12, 31), DateParser.parseExpiryDate("EXP 12 2027"))
    }

    @Test
    fun parsesCompactDayMonthNameYear() {
        assertEquals(LocalDate.of(2027, 12, 12), DateParser.parseExpiryDate("12DEC2027"))
    }

    @Test
    fun parsesBestBeforeShortMonthSlashYear() {
        assertEquals(LocalDate.of(2027, 12, 31), DateParser.parseExpiryDate("BB: 12/27"))
    }

    @Test
    fun parsesLeapYearFebruaryEndOfMonth() {
        assertEquals(LocalDate.of(2028, 2, 29), DateParser.parseExpiryDate("BEST BEFORE FEB 2028"))
    }

    @Test
    fun parsesUseByWithDayAndMonthName() {
        assertEquals(LocalDate.of(2027, 11, 5), DateParser.parseExpiryDate("USE BY 05 NOV 2027"))
    }

    @Test
    fun prefersExpiryOverManufacturingDateAcrossLines() {
        val ocr = "MFG: 01/2025\nBATCH 4421\nEXP: 06/2027"
        assertEquals(LocalDate.of(2027, 6, 30), DateParser.parseExpiryDate(ocr))
    }

    @Test
    fun prefersBestBeforeOverProdOnSameLine() {
        val ocr = "PROD 10.01.2025  BB 10.01.2027"
        assertEquals(LocalDate.of(2027, 1, 10), DateParser.parseExpiryDate(ocr))
    }

    @Test
    fun parsesIsoDateAndMonthFirstText() {
        assertEquals(LocalDate.of(2027, 8, 15), DateParser.parseExpiryDate("EXP 2027-08-15"))
        assertEquals(LocalDate.of(2026, 11, 18), DateParser.parseExpiryDate("NOV 18, 2026"))
    }

    @Test
    fun rejectsInvalidCalendarDateAndNoiseText() {
        assertNull(DateParser.parseExpiryDate("EXP 31/02/2027"))
        assertNull(DateParser.parseExpiryDate("LOT 987654 NET WT 500G"))
    }
}
