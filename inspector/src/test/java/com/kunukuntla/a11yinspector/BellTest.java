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

    @Test
    public void theIntrosSoundInStepWithIt() {
        int rate = 8000;
        short[] s = Bell.track(rate, 250, 1700, 2900, 4400, 5280);
        assertEquals("until the last bell has rung", Math.round(rate * 6.78), s.length);
        int peak = 0;
        for (short v : s) peak = Math.max(peak, Math.abs(v));
        assertTrue("never clipped: " + peak, peak <= 0.86 * 32767);
        assertEquals("silent at the very start", 0, s[0]);
        assertEquals("silent at the very end", 0, s[s.length - 1]);
        int ms = rate / 1000;
        assertTrue("nothing before the conch", rms(s, 0, 240 * ms) < 1);
        double conch = rms(s, 800 * ms, 1200 * ms), bell = rms(s, 1720 * ms, 1900 * ms),
                aarti = rms(s, 3000 * ms, 4300 * ms), between = rms(s, 4800 * ms, 5200 * ms), last = rms(s, 5300 * ms, 5500 * ms);
        assertTrue("the conch sounds: " + conch, conch > 1000);
        assertTrue("the bell rings out louder: " + bell + " over " + conch, bell > conch);
        assertTrue("the aarti bell rings: " + aarti, aarti > 600);
        assertTrue("a hush before the last bell: " + between + " then " + last, between < last / 4);
    }
}
