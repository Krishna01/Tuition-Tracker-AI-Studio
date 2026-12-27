package com.example.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class DesignSystemTest {

    @Test
    fun appSpacing_matchesStrictScale() {
        assertEquals(4.dp, AppSpacing.xs)
        assertEquals(8.dp, AppSpacing.sm)
        assertEquals(12.dp, AppSpacing.md)
        assertEquals(16.dp, AppSpacing.lg)
        assertEquals(24.dp, AppSpacing.xl)
        assertEquals(48.dp, AppSpacing.touchTarget)
    }

    @Test
    fun appRadius_usesOneRadiusPerComponentType() {
        assertEquals(12.dp, AppRadius.button)
        assertEquals(12.dp, AppRadius.field)
        assertEquals(16.dp, AppRadius.card)
        assertEquals(20.dp, AppRadius.dialog)
        assertEquals(8.dp, AppRadius.chip)
    }

    @Test
    fun sanitizeAmountInput_keepsIntegers() {
        assertEquals("1500", sanitizeAmountInput("1500"))
        assertEquals("0", sanitizeAmountInput("0"))
    }

    @Test
    fun sanitizeAmountInput_allowsUpToTwoDecimals() {
        assertEquals("125.5", sanitizeAmountInput("125.5"))
        assertEquals("125.50", sanitizeAmountInput("125.50"))
        assertEquals("125.50", sanitizeAmountInput("125.509"))
        assertEquals("12.", sanitizeAmountInput("12."))
    }

    @Test
    fun sanitizeAmountInput_ignoresExtraDotsAndNonDigits() {
        assertEquals("12.34", sanitizeAmountInput("12.3.4"))
        assertEquals("1250.75", sanitizeAmountInput("₹1,250.75abc"))
        assertEquals("500", sanitizeAmountInput("-500"))
        assertEquals("", sanitizeAmountInput(""))
        assertEquals("", sanitizeAmountInput("abc"))
    }
}
