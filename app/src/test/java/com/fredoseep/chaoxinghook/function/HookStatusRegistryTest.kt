package com.fredoseep.chaoxinghook.function

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HookStatusRegistryTest {
    @Test
    fun `finding a method does not prove it was installed or invoked`() {
        val registry = HookStatusRegistry()
        registry.update("签到", "a#sign()", "FOUND")
        assertFalse(registry.invoked("签到", "a#sign()"))
        assertEquals("FOUND", registry.snapshot().single().stage)
    }

    @Test
    fun `rescan preserves installed and invoked evidence`() {
        val registry = HookStatusRegistry()
        registry.update("签到", "a#sign()", "INSTALLED")
        registry.update("签到", "a#sign()", "FOUND")
        assertEquals("INSTALLED", registry.snapshot().single().stage)
        assertTrue(registry.invoked("签到", "a#sign()"))
        registry.update("签到", "a#sign()", "FOUND")
        assertEquals("OBSERVED", registry.snapshot().single().stage)
        assertFalse(registry.invoked("签到", "a#sign()"))
        assertEquals(2L, registry.snapshot().single().calls)
    }

    @Test
    fun `failed installation cannot be reported as invoked`() {
        val registry = HookStatusRegistry()
        registry.update("签到", "a#sign()", "FAILED", "NoSuchMethodException")
        assertFalse(registry.invoked("签到", "a#sign()"))
        assertEquals("FAILED", registry.snapshot().single().stage)
        registry.update("签到", "a#sign()", "INSTALLED")
        assertTrue(registry.invoked("签到", "a#sign()"))
    }
}
