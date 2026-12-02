package com.fredoseep.chaoxinghook.function

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SignFakerGestureRulesTest {
    @Test fun readsNineNodePatternWithEitherAttributeOrder() {
        assertEquals("123698745", SignFakerGestureRules.parse("<input type='hidden' id='code' value='123698745'>"))
        assertEquals("123698745", SignFakerGestureRules.parse("<INPUT value=\"123698745\" ID=\"code\">"))
    }

    @Test fun neverGuessesFromScriptsOrUnrelatedInput() {
        assertNull(SignFakerGestureRules.parse("<script>var code='123456789';</script><input id='activeId' value='123456789'>"))
        assertNull(SignFakerGestureRules.parse("<h1>请登录</h1>"))
        assertNull(SignFakerGestureRules.parse("<!-- <input id='code' value='1234'> -->"))
        assertNull(SignFakerGestureRules.parse("<script>const template=\"<input id='code' value='1234'>\";</script>"))
    }

    @Test fun rejectsAmbiguousAndInvalidPatterns() {
        assertNull(SignFakerGestureRules.parse("<input id='code' value='1234'><input id='code' value='4567'>"))
        assertNull(SignFakerGestureRules.parse("<input id='code' value='1230'>"))
        assertNull(SignFakerGestureRules.parse("<input id='code' value='1231'>"))
        assertNull(SignFakerGestureRules.parse("<input id='code' value='1234567891'>"))
    }
}
