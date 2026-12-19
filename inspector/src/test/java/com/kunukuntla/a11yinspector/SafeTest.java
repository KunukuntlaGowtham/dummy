package com.kunukuntla.a11yinspector;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SafeTest {

    @Test
    public void aFaultyStepIsNotedNotThrown() {
        int[] after = {0};
        Safe.run("☑ Tick", () -> {
            throw new IllegalStateException("the box went away");
        });
        after[0]++; // still here
        assertEquals(1, after[0]);
        String notes = Safe.notes();
        assertTrue(notes, notes.contains("☑ Tick: java.lang.IllegalStateException: the box went away"));
        assertTrue("where it happened: " + notes, notes.contains("at SafeTest"));
    }

    @Test
    public void onlyTheLastTwelveAreKept() {
        for (int i = 0; i < 20; i++) {
            int k = i;
            Safe.run("step " + k, () -> {
                throw new RuntimeException("fault " + k);
            });
        }
        String notes = Safe.notes();
        assertTrue(notes.contains("fault 19"));
        assertTrue("the oldest let go", !notes.contains("fault 7\n") && !notes.contains("fault 7 "));
        assertEquals(12, notes.split("\n(?!    at)").length);
    }
}
