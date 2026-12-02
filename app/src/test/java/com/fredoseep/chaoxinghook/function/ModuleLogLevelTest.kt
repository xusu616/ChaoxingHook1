package com.fredoseep.chaoxinghook.function

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleLogLevelTest {
    @Test fun `silent suppresses every Android log priority`() {
        for (priority in 2..7) assertFalse(ModuleLogLevel.Silent.allows(priority))
    }
    @Test fun `threshold admits only selected severity and higher`() {
        assertFalse(ModuleLogLevel.Warn.allows(4))
        assertTrue(ModuleLogLevel.Warn.allows(5))
        assertTrue(ModuleLogLevel.Warn.allows(6))
        assertTrue(ModuleLogLevel.Verbose.allows(2))
    }
}
