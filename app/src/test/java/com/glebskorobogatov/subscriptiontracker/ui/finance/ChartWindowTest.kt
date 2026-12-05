package com.glebskorobogatov.subscriptiontracker.ui.finance

import org.junit.Assert.assertEquals
import org.junit.Test

class ChartWindowTest {
    @Test fun selectedMonthUsesTheMinimumShiftInBothDirections() {
        assertEquals(2, chartStartWithSelection(2, visible = 4, total = 12, selected = 4))
        assertEquals(1, chartStartWithSelection(2, visible = 4, total = 12, selected = 1))
        assertEquals(3, chartStartWithSelection(2, visible = 4, total = 12, selected = 6))
    }

    @Test fun boundsClampAfterPeriodOrWindowChanges() {
        assertEquals(0, chartStartWithSelection(9, visible = 3, total = 3, selected = 0))
        assertEquals(8, chartStartWithSelection(11, visible = 4, total = 12, selected = 11))
        assertEquals(0, chartStartWithSelection(-1, visible = 2, total = 6, selected = 0))
    }

    @Test fun missingSelectionDoesNotResetWindow() {
        assertEquals(7, chartStartWithSelection(7, visible = 3, total = 12, selected = -1))
        assertEquals(1, chartStartWithSelection(7, visible = 5, total = 6, selected = 11))
    }
}
