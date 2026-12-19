package com.kunukuntla.a11yinspector;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Toast;

import java.util.ArrayDeque;

/**
 * Keeps one unexpected fault from taking the whole app down. The round buttons, Tick, Delete,
 * Book, ⚡, the clock and the page readers run their steps on handlers made here, and the page's
 * events and the buttons' taps go through {@link #run}: an error in a step is noted (⚡ Full
 * report lists the last ones), a short message says so, and the accessibility service keeps
 * running - before, the app ended, and Android could switch the service off until it was turned
 * on again by hand.
 */
final class Safe {

    private Safe() {
    }

    private static final int KEEP = 12;
    private static final ArrayDeque<String> NOTES = new ArrayDeque<>();
    private static volatile Context app;
    private static long toastAt;

    /** Where the short "a step failed" messages are shown from. */
    static void init(Context c) {
        app = c.getApplicationContext();
    }

    /** A handler on the main thread whose steps can't end the app. */
    static Handler main(String who) {
        return on(Looper.getMainLooper(), who);
    }

    /** A handler on {@code looper} whose steps can't end the app. */
    static Handler on(Looper looper, String who) {
        return new Handler(looper) {
            @Override
            public void dispatchMessage(Message msg) {
                try {
                    super.dispatchMessage(msg);
                } catch (RuntimeException e) {
                    note(who, e);
                }
            }
        };
    }

    /** Runs {@code r}; an error in it is noted, not thrown. */
    static void run(String who, Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            note(who, e);
        }
    }

    /** An error caught: kept for ⚡ Full report, logged, and said in a short message (one at most every 5 s). */
    static void note(String who, Throwable e) {
        StringBuilder line = new StringBuilder();
        line.append(new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(new java.util.Date(NetTime.now())))
                .append("  ").append(who).append(": ").append(e);
        int shown = 0;
        for (StackTraceElement f : e.getStackTrace()) {
            if (!f.getClassName().startsWith("com.kunukuntla")) continue;
            line.append(shown == 0 ? "\n    at " : " < ").append(f.getClassName().replaceAll(".*\\.", ""))
                    .append('.').append(f.getMethodName()).append(':').append(f.getLineNumber());
            if (++shown == 3) break;
        }
        synchronized (NOTES) {
            NOTES.addLast(line.toString());
            while (NOTES.size() > KEEP) NOTES.removeFirst();
        }
        try {
            Log.e("Gowtham", who, e);
        } catch (Throwable ignored) {
            // no log here (a test on a computer): the note is kept all the same
        }
        Context c = app;
        if (c == null) return;
        new Handler(Looper.getMainLooper()).post(() -> {
            long now = SystemClock.uptimeMillis();
            if (toastAt != 0 && now - toastAt < 5000) return;
            toastAt = now;
            try {
                Toast.makeText(c, "⚠ Gowtham: a step went wrong (" + who + ") - it is in ⚡ Full report", Toast.LENGTH_LONG).show();
            } catch (RuntimeException ignored) {
            }
        });
    }

    /** The errors caught, oldest first ("" when none). */
    static String notes() {
        synchronized (NOTES) {
            return NOTES.isEmpty() ? "" : String.join("\n", NOTES) + "\n";
        }
    }
}
