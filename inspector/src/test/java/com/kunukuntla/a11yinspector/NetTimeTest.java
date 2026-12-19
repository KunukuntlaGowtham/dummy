package com.kunukuntla.a11yinspector;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import org.junit.Test;

public class NetTimeTest {

    /** 3 December 2026, 10:00:00 IST, in ms since 1970. */
    private static final long TRUE = 1_796_706_000_000L;

    private static byte[] question(long phoneWall) {
        byte[] q = new byte[48];
        q[0] = 0x1B;
        NetTime.writeTime(q, 40, phoneWall);
        return q;
    }

    /** A real server's answer to {@code q}: received at {@code recv}, sent at {@code send} (true ms). */
    private static byte[] answer(byte[] q, long recv, long send) {
        byte[] r = new byte[48];
        r[0] = 0x1C; // no leap warning, version 3, server
        r[1] = 1;    // stratum 1
        System.arraycopy(q, 40, r, 24, 8); // our send time back
        NetTime.writeTime(r, 32, recv);
        NetTime.writeTime(r, 40, send);
        return r;
    }

    @Test
    public void ntpTimesReadBackExactly() {
        byte[] b = new byte[48];
        NetTime.writeTime(b, 40, TRUE + 123);
        assertEquals(TRUE + 123, NetTime.readTime(b, 40));
    }

    @Test
    public void aGoodAnswerGivesTheTrueTime() {
        // The phone's clock is 5 s behind; 40 ms each way; the server holds it 2 ms.
        byte[] q = question(TRUE - 5000);
        byte[] r = answer(q, TRUE + 40, TRUE + 42);
        long[] s = NetTime.sample(r, 48, q, 1_000, 1_082);
        assertNotNull(s);
        assertEquals(80, s[2]);                 // the round trip
        assertEquals(TRUE + 42 + 40, s[0]);     // the true time at the answer
        assertEquals(1_082, s[1]);
    }

    @Test
    public void answersThatCantBeTrustedAreDropped() {
        byte[] q = question(TRUE);
        byte[] good = answer(q, TRUE + 40, TRUE + 42);
        assertNotNull(NetTime.sample(good, 48, q, 0, 82));

        byte[] kod = good.clone();
        kod[1] = 0; // kiss-o'-death ("slow down" / refused)
        assertNull(NetTime.sample(kod, 48, q, 0, 82));

        byte[] unsynced = good.clone();
        unsynced[0] = (byte) 0xDC; // leap 3: the server isn't synchronised
        assertNull(NetTime.sample(unsynced, 48, q, 0, 82));

        byte[] notServer = good.clone();
        notServer[0] = 0x1B; // a client's packet, not an answer
        assertNull(NetTime.sample(notServer, 48, q, 0, 82));

        byte[] other = answer(question(TRUE - 777), TRUE + 40, TRUE + 42); // the answer to another question
        assertNull(NetTime.sample(other, 48, q, 0, 82));

        byte[] empty = good.clone();
        Arrays.fill(empty, 32, 48, (byte) 0); // no times in it
        assertNull(NetTime.sample(empty, 48, q, 0, 82));

        byte[] old = answer(q, NetTime.MIN_PLAUSIBLE - 86_400_000L, NetTime.MIN_PLAUSIBLE - 86_400_000L + 2);
        assertNull(NetTime.sample(old, 48, q, 0, 82)); // a time before 2024

        assertNull(NetTime.sample(good, 40, q, 0, 82)); // cut short
        assertNull(NetTime.sample(good, 48, q, 0, 5000)); // a round trip of 5 s
    }

    @Test
    public void aWrongServerIsOutvoted() {
        List<long[]> s = new ArrayList<>();
        s.add(new long[] {TRUE + 3_600_000, 1_000, 10});  // an hour out, but the quickest
        s.add(new long[] {TRUE + 1_050, 2_000, 60});
        s.add(new long[] {TRUE + 2_040, 3_000, 40});
        s.add(new long[] {TRUE + 3_070, 4_000, 70});
        long[] best = NetTime.pick(s);
        assertArrayEquals(new long[] {TRUE + 2_040, 3_000, 40}, best); // agrees with the others, then the quickest
        assertNull(NetTime.pick(new ArrayList<>()));
    }

    @Test
    public void webDateLinesPlaceTheTimeToATenth() {
        Random rnd = new Random(7);
        for (int run = 0; run < 200; run++) {
            long base = TRUE - 5_000_000 + rnd.nextInt(1000); // the true time minus the running time
            List<long[]> asks = new ArrayList<>();
            long t = 5_000_000 + rnd.nextInt(1000);
            for (int i = 0; i < 20; i++) {
                long out = 20 + rnd.nextInt(60), back = 20 + rnd.nextInt(60);
                long served = t + out;
                long date = (base + served) / 1000 * 1000; // whole seconds, as the Date line has it
                asks.add(new long[] {t, served + back, date});
                t = served + back + 137;
            }
            long[] w = NetTime.webFix(asks);
            assertNotNull(w);
            assertTrue("off by " + (w[0] - base) + " (±" + w[1] + ")", Math.abs(w[0] - base) <= w[1]);
            assertTrue("±" + w[1], w[1] <= 200); // a fifth of a second at worst, with 40-160 ms round trips
        }
    }

    @Test
    public void webAnswersThatDisagreeOrAreTooFewAreDropped() {
        List<long[]> few = new ArrayList<>();
        few.add(new long[] {0, 50, TRUE});
        assertNull(NetTime.webFix(few));
        List<long[]> clash = new ArrayList<>();
        clash.add(new long[] {0, 50, TRUE});
        clash.add(new long[] {200, 250, TRUE + 5000}); // 5 s on in 0.2 s: two different clocks
        clash.add(new long[] {400, 450, TRUE});
        clash.add(new long[] {600, 650, TRUE});
        assertNull(NetTime.webFix(clash));
    }
}
