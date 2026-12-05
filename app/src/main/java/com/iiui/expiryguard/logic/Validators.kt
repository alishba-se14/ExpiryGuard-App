package com.iiui.expiryguard.logic

import java.time.LocalDate

/**
 * Pure-Kotlin input validators for item forms and local auth forms.
 * UI layers map the typed error codes to strings.xml messages on TextInputLayout.
 */
object Validators {

    enum class ItemNameError { BLANK }
    enum class QuantityError { NOT_POSITIVE_INT }
    enum class ExpiryError { MISSING }
    enum class EmailError { BLANK, INVALID_FORMAT }
    enum class PasswordError { TOO_SHORT }
    enum class ConfirmPasswordError { MISMATCH }

    data class ItemNameResult(val isValid: Boolean, val error: ItemNameError? = null)
    data class QuantityResult(val isValid: Boolean, val value: Int = 0, val error: QuantityError? = null)
    data class ExpiryResult(
        val isValid: Boolean,
        val isPastWarning: Boolean = false,
        val error: ExpiryError? = null
    )
    data class EmailResult(val isValid: Boolean, val error: EmailError? = null)
    data class PasswordResult(val isValid: Boolean, val error: PasswordError? = null)
    data class ConfirmPasswordResult(val isValid: Boolean, val error: ConfirmPasswordError? = null)

    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    const val MIN_PASSWORD_LENGTH = 6

    fun validateItemName(name: String): ItemNameResult {
        return if (name.trim().isEmpty()) {
            ItemNameResult(isValid = false, error = ItemNameError.BLANK)
        } else {
            ItemNameResult(isValid = true)
        }
    }

    fun validateQuantity(raw: String): QuantityResult {
        val qty = raw.trim().toIntOrNull()
        return if (qty == null || qty <= 0) {
            QuantityResult(isValid = false, error = QuantityError.NOT_POSITIVE_INT)
        } else {
            QuantityResult(isValid = true, value = qty)
        }
    }

    /**
     * Past dates trigger a non-blocking warning (isPastWarning = true) while keeping isValid = true.
     */
    fun validateExpiryDate(date: LocalDate?, today: LocalDate = LocalDate.now()): ExpiryResult {
        if (date == null) {
            return ExpiryResult(isValid = false, error = ExpiryError.MISSING)
        }
        return ExpiryResult(
            isValid = true,
            isPastWarning = date.isBefore(today)
        )
    }

    fun validateEmail(email: String): EmailResult {
        val trimmed = email.trim()
        return when {
            trimmed.isEmpty() -> EmailResult(isValid = false, error = EmailError.BLANK)
            !EMAIL_REGEX.matches(trimmed) -> EmailResult(isValid = false, error = EmailError.INVALID_FORMAT)
            else -> EmailResult(isValid = true)
        }
    }

    fun validatePassword(password: String): PasswordResult {
        return if (password.length < MIN_PASSWORD_LENGTH) {
            PasswordResult(isValid = false, error = PasswordError.TOO_SHORT)
        } else {
            PasswordResult(isValid = true)
        }
    }

    fun validateConfirmPassword(password: String, confirm: String): ConfirmPasswordResult {
        return if (password != confirm) {
            ConfirmPasswordResult(isValid = false, error = ConfirmPasswordError.MISMATCH)
        } else {
            ConfirmPasswordResult(isValid = true)
        }
    }
}
