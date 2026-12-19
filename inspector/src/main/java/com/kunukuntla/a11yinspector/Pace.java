package com.kunukuntla.a11yinspector;

/**
 * How long ⚡ waits, on this phone. A slower phone shows a box's ☑ later: ⚡ then waits longer
 * before it clicks the box's label (a second click on a box still ticking would untick it, and the
 * row would go to the delete list), waits longer for ⚡⚡'s boxes, and after a run looks at the
 * page less often (each look reads the whole page). On a quick phone nothing changes.
 * Plain Java, so it can be tested.
 */
final class Pace {

    private Pace() {
    }

    /** A clicked box is waited for at least this long to read ☑ before its label is clicked (as always). */
    static final long WAIT_MS = 500;
    /** ... and at most this long, however slow the phone. */
    static final long MAX_WAIT_MS = 3000;

    /**
     * How long a clicked box is waited for to read ☑ before its label is clicked: 0.5 s on a quick
     * phone; on a slower one twice what the page took to read, or 3 times the slowest box click
     * that ticked so far in this run (whichever is longer) - at most 3 s. A box that reads ☑ sooner
     * ends the wait at once, so only a box that won't tick waits all of it.
     */
    static long tickWait(long pageReadMs, long slowestTickMs) {
        long w = Math.max(WAIT_MS, Math.max(2 * pageReadMs, 3 * slowestTickMs));
        return Math.min(w, MAX_WAIT_MS);
    }

    /** ⚡⚡ All at once: its boxes are waited for while more keep reading ☑ - until none has for this long. */
    static long burstQuiet(long tickWaitMs) {
        return Math.max(2000, tickWaitMs);
    }

    /** ... and never longer than this in all. */
    static final long BURST_MAX_MS = 15000;

    /** After a run, the next look at page 3: in 0.5 s, or after 3 times as long as this look took. */
    static long lookEvery(long lookMs) {
        return Math.max(500, 3 * lookMs);
    }
}
