package com.kunukuntla.a11yinspector;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class ReportTextTest {

    private static final String BODY = "⚡ All ticked - 12 of 12 in 2.4 s\nAlready ticked: 0 · ticked now: 12\n\n"
            + "STEPS\n 0.000 s  ⚡ Fast tick: every empty box, one after another\n 0.180 s  row 1: ticked ✓ by a click (180 ms)\n"
            + " 0.350 s  row 2: not ticked ✗\n ...\n 2.400 s  ⚡ All ticked ⚠ check\n";

    private static String text(int[] m) {
        return BODY.substring(m[0], m[1]);
    }

    @Test
    public void theFirstLineLeads() {
        List<int[]> m = ReportText.marks(BODY);
        assertEquals(ReportText.LEAD, m.get(0)[2]);
        assertEquals("⚡ All ticked - 12 of 12 in 2.4 s", text(m.get(0)));
        int leads = 0;
        for (int[] k : m) if (k[2] == ReportText.LEAD) leads++;
        assertEquals("only one", 1, leads);
    }

    @Test
    public void headingsTimesAndMarks() {
        List<int[]> m = ReportText.marks(BODY);
        StringBuilder headings = new StringBuilder(), times = new StringBuilder(), marks = new StringBuilder();
        for (int[] k : m) {
            if (k[2] == ReportText.HEADING) headings.append('[').append(text(k)).append(']');
            if (k[2] == ReportText.TIME) times.append('[').append(text(k)).append(']');
            if (k[2] == ReportText.GOOD || k[2] == ReportText.BAD || k[2] == ReportText.WARN) marks.append(text(k));
        }
        assertEquals("[STEPS]", headings.toString());
        assertEquals("[0.000 s][0.180 s][0.350 s][2.400 s]", times.toString());
        assertEquals("✓✗⚠", marks.toString());
    }

    @Test
    public void whatIsAHeading() {
        assertTrue(ReportText.heading("STEPS"));
        assertTrue(ReportText.heading("⚡ FAST TICK"));
        assertTrue(ReportText.heading("WINDOWS (3)"));
        assertTrue(ReportText.heading("ACTIONS ACCEPTED (how many elements accept each)"));
        assertFalse(ReportText.heading(" STEPS"));
        assertFalse(ReportText.heading("Already ticked: 0"));
        assertFalse(ReportText.heading("OK"));
        assertFalse(ReportText.heading("ROW 3: ticked"));
        assertFalse(ReportText.heading(""));
    }

    @Test
    public void whatIsAStepsTime() {
        assertEquals(8, ReportText.time(" 0.180 s  row 1"));
        assertEquals(6, ReportText.time("12.5 s"));
        assertEquals(0, ReportText.time("0.5 sec later"));
        assertEquals(0, ReportText.time("row 1: 0.5 s"));
        assertEquals(0, ReportText.time("3. Tick"));
        assertEquals(0, ReportText.time(""));
    }

    @Test
    public void nothingToMark() {
        assertTrue(ReportText.marks("").isEmpty());
        assertTrue(ReportText.marks(null).isEmpty());
        assertEquals(1, ReportText.marks("\n\nNo report yet.").size());
    }
}
