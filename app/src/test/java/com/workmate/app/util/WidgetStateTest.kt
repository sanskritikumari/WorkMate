package com.workmate.app.util

import com.workmate.app.core.model.SyncState
import com.workmate.app.core.model.WorkMode
import com.workmate.app.widget.WidgetState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetStateTest {
    private val now = TestData.at(TestData.TODAY, 18, 0)

    @Test fun `widget shows the right state for the day`() {
        assertEquals(WidgetState.SignedOut, WidgetState.of(false, null, now))
        assertEquals(WidgetState.NotCheckedIn, WidgetState.of(true, null, now))
        val working = WidgetState.of(true, TestData.record(TestData.TODAY, 9, 30).copy(syncState = SyncState.PENDING), now) as WidgetState.Working
        assertEquals(WorkMode.OFFICE, working.mode)
        assertTrue(working.pendingSync)
        assertEquals(WidgetState.Done("8h 30m"), WidgetState.of(true, TestData.record(TestData.TODAY, 9, 30, 18, 0), now))
    }
}
