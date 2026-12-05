package com.iiui.expiryguard.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ValidatorsTest {

    private val today = LocalDate.of(2026, 11, 20)

    @Test
    fun itemNameRejectsBlankAndAcceptsTrimmedText() {
        assertFalse(Validators.validateItemName("   ").isValid)
        assertEquals(Validators.ItemNameError.BLANK, Validators.validateItemName("").error)
        assertTrue(Validators.validateItemName("Milk 1L").isValid)
    }

    @Test
    fun quantityRequiresPositiveInteger() {
        assertFalse(Validators.validateQuantity("0").isValid)
        assertFalse(Validators.validateQuantity("-2").isValid)
        assertFalse(Validators.validateQuantity("abc").isValid)
        val valid = Validators.validateQuantity(" 3 ")
        assertTrue(valid.isValid)
        assertEquals(3, valid.value)
    }

    @Test
    fun expiryWarnsOnPastDateWithoutBlocking() {
        assertFalse(Validators.validateExpiryDate(null, today).isValid)

        val past = Validators.validateExpiryDate(today.minusDays(1), today)
        assertTrue(past.isValid)
        assertTrue(past.isPastWarning)

        val current = Validators.validateExpiryDate(today, today)
        assertTrue(current.isValid)
        assertFalse(current.isPastWarning)
    }

    @Test
    fun authValidatorsCheckEmailPasswordAndConfirm() {
        assertFalse(Validators.validateEmail("").isValid)
        assertFalse(Validators.validateEmail("not-an-email").isValid)
        assertTrue(Validators.validateEmail("alishba@iiui.edu.pk").isValid)

        assertFalse(Validators.validatePassword("12345").isValid)
        assertTrue(Validators.validatePassword("123456").isValid)

        assertFalse(Validators.validateConfirmPassword("123456", "123457").isValid)
        assertTrue(Validators.validateConfirmPassword("123456", "123456").isValid)
    }
}
