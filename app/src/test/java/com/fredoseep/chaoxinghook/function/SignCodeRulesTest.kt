package com.fredoseep.chaoxinghook.function

import org.junit.Assert.*
import org.junit.Test

class SignCodeRulesTest {
    @Test fun gestureCanVisitAllNineNodes() {
        assertTrue(SignCodeRules.acceptsGesture("123698745"))
    }

    @Test fun shorterGestureRemainsSupported() {
        assertTrue(SignCodeRules.acceptsGesture("1236"))
    }

    @Test fun gestureRejectsNodesOutsideTheGrid() {
        assertFalse(SignCodeRules.acceptsGesture("0123"))
        assertFalse(SignCodeRules.acceptsGesture("1236987451"))
    }

    @Test fun numericCodeKeepsItsOwnLengthAndLeadingZero() {
        assertTrue(SignCodeRules.acceptsCode("0123"))
        assertTrue(SignCodeRules.acceptsCode("01234567"))
        assertFalse(SignCodeRules.acceptsCode("123456789"))
    }
}
