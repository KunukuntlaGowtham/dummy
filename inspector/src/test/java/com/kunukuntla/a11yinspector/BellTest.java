package com.kunukuntla.a11yinspector;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BellTest {

    private static double rms(short[] s, int from, int to) {
        double sum = 0;
        for (int i = from; i < to; i++) sum += (double) s[i] * s[i];
        return Math.sqrt(sum / (to - from));
    }

    @Test
    public void aBellStrikeThatDiesAway() {
        int rate = 8000;
        short[] s = Bell.synth(rate, 2.0, 523.25);
        assertEquals(16000, s.length);
        int peak = 0;
        for (short v : s) peak = Math.max(peak, Math.abs(v));
        assertTrue("loud enough: " + peak, peak > 25000);          // scaled to 85 %
        assertTrue("never clipped: " + peak, peak <= 0.86 * 32767);
        assertTrue("no click at the start", Math.abs(s[0]) < 200);
        assertEquals("silent at the very end", 0, s[s.length - 1]);
        double first = rms(s, 0, rate / 5), late = rms(s, rate, rate + rate / 5);
        assertTrue("it rings away: " + first + " then " + late, late < first * 0.5);
    }
}
