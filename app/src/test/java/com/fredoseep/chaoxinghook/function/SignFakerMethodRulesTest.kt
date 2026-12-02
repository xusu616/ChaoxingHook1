package com.fredoseep.chaoxinghook.function

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignFakerMethodRulesTest {
    class RenamedList : ArrayList<Boolean>()

    class Entry {
        companion object {
            @JvmStatic fun compatible(a: RenamedList, b: Any, c: Any, d: Any, e: List<*>, f: RenamedList, g: Any, h: Map<*, *>, i: Any, j: Any) = Unit
            @JvmStatic fun wrongSessions(a: RenamedList, b: Any, c: Any, d: Any, e: List<*>, f: String, g: Any, h: Map<*, *>, i: Any, j: Any) = Unit
        }
    }

    @Test fun acceptsRenamedComposeListByItsListContract() {
        assertTrue(SignFakerMethodRules.matches(Entry::class.java.declaredMethods.single { it.name == "compatible" }))
    }

    @Test fun rejectsDifferentSelectionAndSessionContainerTypes() {
        assertFalse(SignFakerMethodRules.matches(Entry::class.java.declaredMethods.single { it.name == "wrongSessions" }))
    }
}
