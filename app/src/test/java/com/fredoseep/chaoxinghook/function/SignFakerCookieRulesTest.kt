package com.fredoseep.chaoxinghook.function

import org.junit.Assert.assertEquals
import org.junit.Test

class SignFakerCookieRulesTest {
    private data class Cookie(val name: String, val value: String)

    @Test fun keepsLoginAndNewPageSessionTogether() {
        val login = Cookie("login", "test-login")
        val page = Cookie("page", "test-page")
        assertEquals(listOf(login, page), SignFakerCookieRules.merge(listOf(login), listOf(page), Cookie::name))
    }

    @Test fun usesTheLatestServerValueForTheSameName() {
        val before = listOf(Cookie("page", "test-old"), Cookie("login", "test-login"))
        val after = Cookie("page", "test-new")
        assertEquals(listOf(after, before[1]), SignFakerCookieRules.merge(before, listOf(after), Cookie::name))
    }

    @Test fun responseWithoutNewCookiesDoesNotEraseThePageSession() {
        val before = listOf(Cookie("page", "test-page"))
        assertEquals(before, SignFakerCookieRules.merge(before, emptyList(), Cookie::name))
    }
}
