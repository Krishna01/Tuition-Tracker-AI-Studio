package com.example

import org.junit.Assert.assertEquals
import org.junit.Test

class AuthNavStackTest {

    @Test
    fun pushAndPop_navigatesBetweenStartSignInAndRegisterWithoutLoops() {
        var stack = listOf(AuthStep.START)

        stack = pushAuthStep(stack, AuthStep.SIGN_IN)
        assertEquals(listOf(AuthStep.START, AuthStep.SIGN_IN), stack)

        stack = pushAuthStep(stack, AuthStep.REGISTER)
        assertEquals(listOf(AuthStep.START, AuthStep.SIGN_IN, AuthStep.REGISTER), stack)

        // Switching back to Sign in pops rather than duplicating the step.
        stack = pushAuthStep(stack, AuthStep.SIGN_IN)
        assertEquals(listOf(AuthStep.START, AuthStep.SIGN_IN), stack)

        // System back returns to Start and stays anchored there.
        stack = popAuthStep(stack)
        assertEquals(listOf(AuthStep.START), stack)

        stack = popAuthStep(stack)
        assertEquals(listOf(AuthStep.START), stack)
    }

    @Test
    fun pushSameTopStep_isNoOp() {
        val stack = listOf(AuthStep.START, AuthStep.SIGN_IN)
        assertEquals(stack, pushAuthStep(stack, AuthStep.SIGN_IN))
    }
}
