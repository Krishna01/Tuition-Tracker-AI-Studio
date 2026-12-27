package com.example

import com.example.auth.EmailAuthValidationError
import com.example.auth.isValidEmail
import com.example.auth.validateEmailRegister
import com.example.auth.validateEmailSignIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailAuthValidationTest {

    @Test
    fun isValidEmail_acceptsStandardAndRejectsMalformed() {
        assertTrue(isValidEmail("parent@example.com"))
        assertTrue(isValidEmail("  user.name+tag@sub.domain.co.in  "))
        assertFalse(isValidEmail(""))
        assertFalse(isValidEmail("plainaddress"))
        assertFalse(isValidEmail("missing@domain"))
        assertFalse(isValidEmail("two..dots@example.com"))
        assertFalse(isValidEmail("bad@example.c"))
        assertFalse(isValidEmail("@example.com"))
    }

    @Test
    fun validateEmailSignIn_checksEmailAndNonEmptyPassword() {
        assertNull(validateEmailSignIn("parent@example.com", "secret"))
        assertEquals(EmailAuthValidationError.INVALID_EMAIL, validateEmailSignIn("bad", "secret"))
        assertEquals(EmailAuthValidationError.EMPTY_PASSWORD, validateEmailSignIn("parent@example.com", ""))
    }

    @Test
    fun validateEmailRegister_checksEmailLengthAndConfirmation() {
        assertNull(validateEmailRegister("parent@example.com", "123456", "123456"))
        assertEquals(
            EmailAuthValidationError.INVALID_EMAIL,
            validateEmailRegister("nope", "123456", "123456")
        )
        assertEquals(
            EmailAuthValidationError.WEAK_PASSWORD,
            validateEmailRegister("parent@example.com", "12345", "12345")
        )
        assertEquals(
            EmailAuthValidationError.PASSWORD_MISMATCH,
            validateEmailRegister("parent@example.com", "123456", "654321")
        )
    }
}
