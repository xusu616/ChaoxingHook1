package com.fredoseep.chaoxinghook.function

import java.net.URI
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignFakerRouteRulesTest {
    private val path = "/newsign/gesture"

    @Test fun acceptsOriginalAndItsDeclaredRoute() {
        assertTrue(SignFakerRouteRules.acceptsResponse(URI("https://mobilelearn.chaoxing.com$path"), path, true))
        assertTrue(SignFakerRouteRules.acceptsResponse(URI("https://data-xxt.aichaoxing.com$path"), path, true))
    }

    @Test fun rejectsRouteWithoutAnInstalledAdapter() {
        assertFalse(SignFakerRouteRules.acceptsResponse(URI("https://data-xxt.aichaoxing.com$path"), path, false))
    }

    @Test fun rejectsUnexpectedDestinations() {
        for (url in listOf("http://mobilelearn.chaoxing.com$path", "https://mobilelearn.chaoxing.com.evil.test$path", "https://data-xxt.aichaoxing.com:444$path", "https://data-xxt.aichaoxing.com/login")) {
            assertFalse(SignFakerRouteRules.acceptsResponse(URI(url), path, true))
        }
    }
}
