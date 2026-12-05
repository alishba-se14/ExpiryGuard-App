package com.iiui.expiryguard.logic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordHasherTest {

    @Test
    fun hashVerifiesCorrectPasswordAndRejectsWrongPassword() {
        val salt = PasswordHasher.generateSalt()
        val hash = PasswordHasher.hashPassword("secret123", salt)

        assertTrue(PasswordHasher.verifyPassword("secret123", salt, hash))
        assertFalse(PasswordHasher.verifyPassword("wrongpass", salt, hash))
    }

    @Test
    fun differentSaltsProduceDifferentHashes() {
        val salt1 = PasswordHasher.generateSalt()
        val salt2 = PasswordHasher.generateSalt()

        assertNotEquals(salt1, salt2)
        assertNotEquals(
            PasswordHasher.hashPassword("secret123", salt1),
            PasswordHasher.hashPassword("secret123", salt2)
        )
    }
}
