package com.fredoseep.chaoxinghook.function

import org.junit.Assert.assertEquals
import org.junit.Test

class SignFakerBatchSelectionTest {
    @Test fun keepsSelfDeselectedAndIncludesOtherRowsInOrder() {
        val original = listOf(false, true, false)
        assertEquals(listOf(false, true, true), SignFakerBatchSelection.expanded(original, 2, 3))
        assertEquals(listOf(false, true, false), original)
    }

    @Test fun keepsSelfSelected() {
        assertEquals(listOf(true, true), SignFakerBatchSelection.expanded(listOf(true, false), 1, 2))
    }

    @Test fun emptyOtherAccountListDoesNotSelectSelf() {
        assertEquals(listOf(false), SignFakerBatchSelection.expanded(listOf(false), 0, 1))
    }

    @Test(expected = IllegalArgumentException::class) fun rejectsMissingStatusRows() {
        SignFakerBatchSelection.expanded(listOf(true, false), 1, 1)
    }

    @Test(expected = IllegalArgumentException::class) fun rejectsMismatchedSessionIndices() {
        SignFakerBatchSelection.expanded(listOf(true, false), 2, 2)
    }
}
