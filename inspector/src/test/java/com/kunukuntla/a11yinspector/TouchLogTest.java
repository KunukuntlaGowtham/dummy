package com.kunukuntla.a11yinspector;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TouchLogTest {

    @Test
    public void notesInOrderWithQuietGaps() {
        TouchLog.clear();
        assertEquals("", TouchLog.text());
        long t = 1_700_000_000_000L;
        TouchLog.note(t, "⚡ Fast", "down");
        TouchLog.note(t + 90, "⚡ Fast", "up after 90 ms - tap");
        TouchLog.note(t + 90 + 45_000, "☑ Tick", "down");
        String[] lines = TouchLog.text().split("\n");
        assertEquals(4, lines.length);
        assertTrue(lines[0], lines[0].endsWith("⚡ Fast: down"));
        assertTrue(lines[1], lines[1].endsWith("⚡ Fast: up after 90 ms - tap"));
        assertEquals("… 45 s with no touch", lines[2]);
        assertTrue(lines[3], lines[3].endsWith("☑ Tick: down"));
        assertTrue("a time first: " + lines[0], lines[0].matches("\\d\\d:\\d\\d:\\d\\d\\.\\d\\d\\d  .*"));
    }

    @Test
    public void keepsOnlyTheLast() {
        TouchLog.clear();
        for (int i = 0; i < TouchLog.KEEP + 15; i++) TouchLog.note(1_000L + i, "b", "n" + i);
        String[] lines = TouchLog.text().split("\n");
        assertEquals(TouchLog.KEEP, lines.length);
        assertTrue(lines[lines.length - 1], lines[lines.length - 1].endsWith("b: n" + (TouchLog.KEEP + 14)));
        TouchLog.clear();
    }
}
