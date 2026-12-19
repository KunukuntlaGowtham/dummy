package com.kunukuntla.a11yinspector;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/**
 * The last touches on the round buttons over the page, as the phone passed them on: when each
 * came, how late it was taken, and what came of it (a tap, a drag, a long press, or called off by
 * the phone). Only button names and times - nothing of the page, no names. ⚙ Settings → 📱 Phone
 * setup → Copy, to find out why a press did nothing. Plain Java, so it can be tested.
 */
final class TouchLog {

    private TouchLog() {
    }

    static final int KEEP = 60;
    /** A pause this long between touches is shown as one ("… 45 s with no touch"). */
    static final long QUIET_MS = 20_000;

    private static final ArrayDeque<String> LINES = new ArrayDeque<>();
    private static long lastAt;

    /** {@code button} ("⚡ Fast"): {@code what} happened, now. */
    static void note(String button, String what) {
        note(System.currentTimeMillis(), button, what);
    }

    static void note(long now, String button, String what) {
        synchronized (LINES) {
            if (lastAt != 0 && now - lastAt >= QUIET_MS) add("… " + (now - lastAt) / 1000 + " s with no touch");
            lastAt = now;
            add(new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(new Date(now)) + "  " + button + ": " + what);
        }
    }

    private static void add(String line) {
        LINES.addLast(line);
        while (LINES.size() > KEEP) LINES.removeFirst();
    }

    /** All of it, oldest first ("" when no touch yet). */
    static String text() {
        synchronized (LINES) {
            return LINES.isEmpty() ? "" : String.join("\n", LINES) + "\n";
        }
    }

    /** Emptied (tests). */
    static void clear() {
        synchronized (LINES) {
            LINES.clear();
            lastAt = 0;
        }
    }
}
