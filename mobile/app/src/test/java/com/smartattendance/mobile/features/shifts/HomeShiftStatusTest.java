package com.smartattendance.mobile.features.shifts;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class HomeShiftStatusTest {
    @Test public void outsideSignalIsVisibleToEmployee() {
        assertEquals("• Ngoài phạm vi", HomeActivity.activeShiftLabel("OUT_OF_BOUNDS"));
    }

    @Test public void breakAndReturn() {
        assertEquals("• Đang giải lao", HomeActivity.activeShiftLabel("ON_BREAK"));
        assertEquals("• Đang trong ca", HomeActivity.activeShiftLabel("PRESENT"));
    }

    @Test public void temporaryAbsenceAndReturn() {
        assertEquals("• Đang ra ngoài tạm", HomeActivity.activeShiftLabel("TEMPORARILY_AWAY"));
        assertEquals("• Đang trong ca", HomeActivity.activeShiftLabel("PRESENT"));
    }

    @Test public void missingOrUnknownStatusKeepsActiveSessionLabel() {
        assertEquals("• Đang trong ca", HomeActivity.activeShiftLabel(null));
        assertEquals("• Đang trong ca", HomeActivity.activeShiftLabel("UNKNOWN"));
    }
}
