package com.smartattendance.mobile;

import static org.junit.Assert.assertEquals;

import java.io.File;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;
import org.junit.Test;

public class HomeBreakActionTest {
    // FR-004, BR-004: one home shortcut, distinct attendance actions on the next screen.
    @Test public void homeSharesOneShortcutForBreakAndTemporaryAbsence() throws Exception {
        var parser = DocumentBuilderFactory.newInstance().newDocumentBuilder();
        var home = parser.parse(new File("src/main/res/layout/activity_home.xml"));
        var detail = parser.parse(new File("src/main/res/layout/activity_break_temp_out.xml"));
        var path = XPathFactory.newInstance().newXPath();
        String actions = "//*[@*[.='@+id/btnMainAttendanceAction']]/../com.google.android.material.button.MaterialButton";
        assertEquals("2", path.evaluate("count(" + actions + ")", home));
        assertEquals("@string/break_temp_out_title",
                path.evaluate(actions + "[2]/@*[local-name()='text']", home));
        for (String id : new String[]{"btnBreakStart", "btnBreakEnd", "btnTempOut", "btnTempIn"}) {
            assertEquals(id, "1", path.evaluate("count(//*[@*[.='@+id/" + id + "']])", detail));
        }
    }
}
