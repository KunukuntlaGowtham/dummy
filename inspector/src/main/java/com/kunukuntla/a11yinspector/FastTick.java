package com.kunukuntla.a11yinspector;

import android.accessibilityservice.AccessibilityService;
import android.annotation.SuppressLint;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * ⚡ Fast tick: ticks every empty checkbox one after another WITHOUT clearing pop-ups - you
 * clear them yourself. Each box is clicked through accessibility (works behind a pop-up and
 * off screen), then read until it shows ☑ (0.5 s - longer on a slower phone, {@link Pace}); if
 * it doesn't, its label is clicked once. A box that never showed ☑ is tried again in up to 2
 * more passes. A box that showed ☑ once is never
 * clicked again (a second click would untick it, and a row the page refuses unticks itself).
 * Nothing else is done: no pop-up clearing, no Continue, no delete list.
 *
 * <p>Two round buttons start it: ⚡ Fast (tap: box by box; long-press: every box at once) and
 * ⚡⚡ All at once (tap: every box at once - what a long-press on ⚡ does). Either way the same
 * finish follows (see {@link InspectorService#fastFinish}).
 */
final class FastTick {

    interface Listener {
        void done(String summary, String log);

        /** Boxes ticked so far this run, of the boxes it set out to tick. */
        default void progress(int ticked, int total) {
        }
    }

    private static final long LOOK_MS = 15;    // how often a clicked box is read meanwhile (only the box: cheap)
    private static final int PASSES = 3;       // first pass + 2 more for boxes that didn't tick

    private final AccessibilityService service;
    private final Listener listener;
    private final Handler handler = Safe.main("⚡ Fast");
    private final StringBuilder log = new StringBuilder();
    private boolean running;
    private int gen;
    private long start;

    /** Places (0 = first checkbox on the page) seen ☑ in this run: never clicked again. */
    private final java.util.Set<Integer> done = new java.util.TreeSet<>();
    /** Places this pass still has to try, in page order. */
    private final List<Integer> todo = new ArrayList<>();
    /** Places that never read ☑ in this pass: tried again in the next one. */
    private final List<Integer> missed = new ArrayList<>();
    private int pass, boxesAtStart, alreadyTicked, toTick, tickedCount;
    /** ⚙ Settings "⚡ speed": a pause before each next box (0 = fastest). */
    private long gapMs;
    /**
     * How long a clicked box is waited for to read ☑ before its label is clicked: 0.5 s - longer
     * on a slower phone ({@link Pace#tickWait}), from how long the page took to read at the start
     * and the slowest box click that ticked so far.
     */
    private long tickWait = Pace.WAIT_MS, pageReadMs, slowestTick;

    /** The speeds to choose from in ⚙ Settings: their pause before each next box, and their names. */
    static final long[] GAPS = {0, 100, 250, 500};
    static final String[] GAP_NAMES = {"Fastest", "Fast", "Medium", "Slow"};

    FastTick(AccessibilityService service, Listener listener) {
        this.service = service;
        this.listener = listener;
    }

    // ---- its own buttons: ⚡ Fast and ⚡⚡ All at once (nothing else in the app is changed for them) --

    private static FastTick shown;
    private static TextView button, allButton;
    /** The button that started the run going now (or the last one): its count shows on it. */
    private static TextView active;
    /** The buttons' taps and long-presses, and the moment before a run starts: one handler, so a second tap can cancel it. */
    private static Handler ui;
    private static String lastReport = "";
    /** The app's last reports (Tick, Delete, the trip ...), oldest first, at most 5. */
    private static final List<String> REPORTS = new ArrayList<>();

    static void keepReport(String text) {
        if (text == null) return;
        synchronized (REPORTS) {
            REPORTS.add(text.length() > 30000 ? text.substring(0, 30000) + "\n…(cut)" : text);
            while (REPORTS.size() > 5) REPORTS.remove(0);
        }
    }
    /** "ticked/total" of the last run, shown on the button that ran it. */
    private static String lastCount = "";

    private static Handler ui() {
        if (ui == null) ui = Safe.main("⚡ Fast");
        return ui;
    }

    /** A button's label when nothing runs: "⚡ Fast" / "⚡⚡ All" - or, on the one that ran last, its count. */
    private static String idle(TextView b) {
        boolean all = b == allButton;
        String head = all ? "⚡⚡\n" : "⚡\n";
        return head + (b == active && !lastCount.isEmpty() ? lastCount : all ? "All" : "Fast");
    }

    /**
     * Puts the two buttons on the screen, left of the other buttons at the bottom right: ⚡ Fast
     * (tap: start / stop, box by box; long-press: every box at once) and ⚡⚡ All at once just above
     * it (tap: start / stop, every box at once). Each finishes the same way. Drag: move it.
     */
    static void showButton(AccessibilityService service) {
        // The service started again (Accessibility turned off and on): the old buttons go first.
        if (shown != null) {
            shown.stop("⚡ Stopped");
            shown.stopWatch();
        }
        if (starting != null) {
            ui().removeCallbacks(starting);
            starting = null;
        }
        for (TextView old : new TextView[] {button, allButton}) {
            if (old == null) continue;
            try {
                old.getContext().getSystemService(WindowManager.class).removeView(old);
            } catch (RuntimeException ignored) {
            }
        }
        button = allButton = active = null;
        WindowManager wm = service.getSystemService(WindowManager.class);
        float d = service.getResources().getDisplayMetrics().density;
        android.util.DisplayMetrics dm = service.getResources().getDisplayMetrics();
        shown = new FastTick(service, new Listener() {
            @Override
            public void done(String summary, String log) {
                lastReport = log;
                // The count stays on the button that ran it until the next run: ⚡ and how many ticked.
                if (active != null) active.setText(idle(active));
                String[] lines = summary.split("\n");
                Toast.makeText(service, lines[0] + (lines.length > 1 ? " · " + lines[1] : "")
                        + " - full report: app → 📋 Report → ⚡ Full report", Toast.LENGTH_LONG).show();
            }

            @Override
            public void progress(int ticked, int total) {
                // Live, on the button that started it: ticked so far / to tick (■ = tap to stop).
                lastCount = ticked + "/" + total;
                if (active != null) active.setText("■\n" + lastCount);
            }
        });
        int x = dm.widthPixels - (int) ((56 + 14 + 70) * d), y = dm.heightPixels - (int) ((56 + 128) * d);
        // ⚡ Fast: tap - box by box; long-press - every box at once. Then the same finish.
        button = add(service, wm, "⚡\nFast", "Fast tick", x, y,
                b -> tapped(service, b, false), b -> tapped(service, b, true));
        // ⚡⚡ All at once, one step above it: tap - every box at once, then the same finish.
        allButton = add(service, wm, "⚡⚡\nAll", "Fast tick, all at once", x, y - (int) (76 * d),
                b -> tapped(service, b, true), null);
        applyAdmin(service);
    }

    /**
     * One round button floating over the page: {@code onTap} when tapped, {@code onLongPress}
     * when held (none: holding is a tap); dragged, it moves. Null if it couldn't be put up.
     */
    @SuppressLint("ClickableViewAccessibility")
    private static TextView add(AccessibilityService service, WindowManager wm, String label, String says, int x, int y,
                                java.util.function.Consumer<TextView> onTap, java.util.function.Consumer<TextView> onLongPress) {
        float d = service.getResources().getDisplayMetrics().density;
        TextView b = new Glass.RoundText(service);
        b.setText(label);
        b.setTextColor(Glass.INK);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setLineSpacing(0, 0.9f);
        b.setGravity(Gravity.CENTER);
        b.setContentDescription(says);
        b.setBackground(Glass.button(0xEEEF6C00, d));
        b.setElevation(8 * d);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams((int) (56 * d), (int) (56 * d),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = x;
        lp.y = y;
        RoundTouch.Mover mover = new RoundTouch.Mover() {
            @Override
            public void moveTo(int nx, int ny) {
                lp.x = nx;
                lp.y = ny;
                try {
                    wm.updateViewLayout(b, lp);
                } catch (RuntimeException ignored) {
                }
            }

            @Override
            public int x() {
                return lp.x;
            }

            @Override
            public int y() {
                return lp.y;
            }
        };
        String name = label.replace('\n', ' ');
        b.setOnTouchListener(new RoundTouch(name, ui(), ViewConfiguration.get(service).getScaledTouchSlop(), mover,
                () -> Safe.run("⚡ Fast", () -> onTap.accept(b)),
                onLongPress == null ? null : () -> Safe.run("⚡ Fast", () -> onLongPress.accept(b)),
                true, null));
        try {
            wm.addView(b, lp);
            return b;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** A button was tapped and the run starts in a moment (what it stopped lets go of the page first). */
    private static Runnable starting;

    /** ⚡ or ⚡⚡ tapped ({@code burst}: every box at once): stop a run going, or start one from {@code b}. */
    private static void tapped(AccessibilityService service, TextView b, boolean burst) {
        Handler h = ui();
        if (starting != null) {
            // Tapped again in the moment before it starts (the button already says ■): that's Stop.
            h.removeCallbacks(starting);
            starting = null;
            if (active != null) active.setText(idle(active));
            Toast.makeText(service, "⚡ Not started", Toast.LENGTH_SHORT).show();
            if (autoSaid.contains("waiting for its rows")) autoSay("not started: ⚡ tapped while it waited for the rows");
            return;
        }
        if (shown.isRunning()) {
            shown.stop("⚡ Stopped");
            return;
        }
        // The same lock as the other buttons: signed in with a licence.
        if (!Auth.signedIn(service)) {
            Toast.makeText(service, "🔒 Sign in first - open the app", Toast.LENGTH_LONG).show();
            return;
        }
        // The admin stopped this phone, or turned ⚡ off.
        if (License.stopped(service)) {
            Toast.makeText(service, License.adminMessage(service), Toast.LENGTH_LONG).show();
            return;
        }
        if (License.buttonOff(service, "fast")) {
            Toast.makeText(service, "⚡ turned off by the admin", Toast.LENGTH_LONG).show();
            return;
        }
        // Only on page 3: on page 1, 2 or 4 nothing is stopped, ticked or cleared (page 2's
        // declaration box is never ticked, 🗑's saved list is never wiped). A page that can't be
        // told (still drawing, a pop-up) is let through: it may be page 3.
        PageKind.Kind k;
        try {
            k = PageKind.decide(PageKind.read(service));
        } catch (RuntimeException e) {
            k = PageKind.Kind.OTHER;
        }
        if (k == PageKind.Kind.CALENDAR || k == PageKind.Kind.SEVAK_LIST || k == PageKind.Kind.CONFIRM) {
            Toast.makeText(service, "⚡ This is " + k.title() + " - ⚡ ticks on page 3 only", Toast.LENGTH_SHORT).show();
            return;
        }
        begin(service, b, burst, null, 0);
    }

    /**
     * Page 3 reached with 🤖 Auto on and ⚙ Settings → Auto flow → "Start ⚡ Fast by itself on page
     * 3" checked: ⚡ starts by itself - box by box, or ⚡⚡ all at once for {@code burst} - just as
     * a tap on that button starts it (everything else stopped, 🤖 Auto resting until page 1 or 2,
     * its count on the button: a tap on it stops it), with the same finish - once page 3's rows
     * are all drawn ({@link #rowsDrawn}). The caller has made sure this is page 3 and nothing else
     * runs; {@code wanted} says whether it is still wanted when the rows are in (🤖 Auto still on,
     * nothing else started). False when ⚡ can't start (signed out, the admin turned it off, its
     * buttons not up yet): then ☑ Tick starts, as before.
     */
    static boolean autoStart(AccessibilityService service, boolean burst, java.util.function.BooleanSupplier wanted) {
        if (shown == null || shown.service != service) {
            autoSay("not started: ⚡'s buttons not up yet - Tick instead");
            return false;
        }
        if (busy()) return true; // ticking already (or about to)
        if (!Auth.signedIn(service) || License.stopped(service) || License.buttonOff(service, "fast")) {
            autoSay("not started: signed out, the phone stopped or ⚡ turned off by the admin - Tick instead");
            return false;
        }
        TextView b = burst && allButton != null ? allButton : button;
        if (b == null) {
            autoSay("not started: no ⚡ button - Tick instead");
            return false;
        }
        autoSay("page 3: waiting for its rows to be all drawn");
        autoFrom = SystemClock.uptimeMillis();
        TextView was = active;
        active = b;
        lastCount = "";
        if (was != null && was != b) was.setText(idle(was));
        b.setText("■\nStop"); // a tap now: not started
        rowsDrawn(service, b, burst, -1, SystemClock.uptimeMillis() + ROWS_WAIT_MS, wanted);
        return true;
    }

    /** The last time ⚡ was to start by itself on page 3, and what came of it (⚡ Full report). */
    private static volatile String autoSaid = "";
    /** When that try began. */
    private static long autoFrom;

    static void autoSay(String what) {
        autoSaid = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(new java.util.Date()) + "  " + what;
    }

    /** Up to this long for page 3 and its rows to be all drawn before ⚡ starts by itself; read again this often. */
    private static final long ROWS_WAIT_MS = 5000, ROWS_LOOK_MS = 250;

    /**
     * ⚡ by itself starts once page 3's rows are all drawn. The page draws them one after another,
     * and ⚡ reads its boxes once as it starts: a row not there yet would never be ticked - and
     * would then be deleted as not added. So the boxes are read until their number (and how many
     * of them can be ticked) holds from one read to the next, 0.25 s later (5 s at most); the last
     * read is the one ⚡ starts from (not read a third time). A tap on ⚡ or ⚡⚡ meanwhile: not
     * started. Never on page 1, 2 or 4 (looked at again while it may still turn into page 3);
     * 🤖 Auto turned off, something you started, the admin's stop: not started either.
     */
    private static void rowsDrawn(AccessibilityService service, TextView b, boolean burst, int before, long until,
                                  java.util.function.BooleanSupplier wanted) {
        starting = null;
        if (!InspectorService.alive || shown == null || shown.service != service || !wanted.getAsBoolean()
                || !Auth.signedIn(service) || License.stopped(service) || License.buttonOff(service, "fast")) {
            b.setText(idle(b));
            autoSay("not started: 🤖 Auto / ▶ Go off, something else started, the switch off, or the admin's stop - meanwhile");
            return;
        }
        long t0 = SystemClock.uptimeMillis();
        List<AccessibilityNodeInfo> boxes = new ArrayList<>();
        int on = 0;
        PageKind.Kind k;
        try {
            List<AccessibilityNodeInfo> all = Page.nodes(service);
            for (AccessibilityNodeInfo n : all) {
                if (!Page.isCheckbox(n)) continue;
                boxes.add(n);
                if (n.isEnabled()) on++;
            }
            k = PageKind.decide(PageKind.read(all));
        } catch (RuntimeException e) {
            boxes.clear();
            on = 0;
            k = PageKind.Kind.OTHER;
        }
        long readMs = SystemClock.uptimeMillis() - t0;
        boolean late = SystemClock.uptimeMillis() >= until;
        if (k == PageKind.Kind.CALENDAR || k == PageKind.Kind.SEVAK_LIST || k == PageKind.Kind.CONFIRM) {
            // Never started on page 1, 2 or 4. Page 2 still there (page 3 slow to come after ▶ Go's
            // Continue): looked at again, until page 3 is in - or, 5 s on, nothing started.
            if (late) {
                b.setText(idle(b));
                Toast.makeText(service, "⚡ Not started by itself - this is " + k.title(), Toast.LENGTH_SHORT).show();
                autoSay("not started: still " + k.title() + " after 5 s");
                return;
            }
            starting = () -> rowsDrawn(service, b, burst, -1, until, wanted);
            ui().postDelayed(starting, ROWS_LOOK_MS);
            return;
        }
        // The rows, and how many of their boxes can be ticked yet (a box the page switches on a
        // moment later would be left alone): the same in two reads running - all drawn.
        int seen = boxes.size() * 1000 + on;
        if (late && boxes.isEmpty()) {
            b.setText(idle(b)); // no rows came: nothing started (nothing else stopped either)
            Toast.makeText(service, "⚡ Not started by itself - no rows on page 3", Toast.LENGTH_SHORT).show();
            autoSay("not started: no rows on page 3 after 5 s");
            return;
        }
        if (!boxes.isEmpty() && seen == before || late) {
            autoSay("started by itself: " + boxes.size() + " row(s), all drawn after "
                    + (SystemClock.uptimeMillis() - autoFrom) + " ms");
            begin(service, b, burst, boxes, readMs);
            return;
        }
        starting = () -> rowsDrawn(service, b, burst, seen, until, wanted);
        ui().postDelayed(starting, ROWS_LOOK_MS);
    }

    /**
     * ⚡ ({@code burst}: ⚡⚡) starts from {@code b}: tapped ({@code readBoxes} null), or by itself on
     * page 3 from the boxes just read ({@code readBoxes}, read in {@code readMs}).
     */
    private static void begin(AccessibilityService service, TextView b, boolean burst,
                              List<AccessibilityNodeInfo> readBoxes, long readMs) {
        boolean byItself = readBoxes != null;
        // This run's count goes on the button tapped; the other one shows its own name again.
        TextView was = active;
        active = b;
        lastCount = "";
        if (was != null && was != b) was.setText(idle(was));
        b.setText("■\nStop");
        // Everything else stops first (Tick, Go, Delete, retry; Auto off for now) - then Fast.
        InspectorService s = service instanceof InspectorService ? (InspectorService) service : null;
        boolean autoWasOwed = s != null && s.fastOwesAuto();
        boolean stopped = s != null && s.stopAllForFast();
        if (byItself) {
            // Nothing was running (the caller looked): at once, no pause for the page to be let go of.
            boolean autoOff = s != null && s.fastOwesAuto() && !autoWasOwed;
            Toast.makeText(service, "🤖 Page 3: " + (burst ? "⚡⚡ all at once" : "⚡ Fast") + " started by itself"
                    + (autoOff ? " - 🤖 Auto rests until page 1 or 2" : ""), Toast.LENGTH_SHORT).show();
            shown.start(burst, readBoxes, readMs);
        } else if (stopped) {
            boolean autoOff = s.fastOwesAuto() && !autoWasOwed;
            Toast.makeText(service, "⚡ Everything else stopped" + (autoOff ? " - 🤖 Auto off until page 1 or 2" : "")
                    + (burst ? " - all at once starting" : " - Fast tick starting"), Toast.LENGTH_SHORT).show();
            starting = () -> {
                starting = null;
                if (!shown.isRunning()) shown.start(burst, null, 0);
            };
            ui().postDelayed(starting, 300);
        } else {
            shown.start(burst, null, 0);
        }
    }

    /**
     * Everything to find a fault: what Auto / Delete hold now, the last reports (Tick, the trip,
     * Delete ... newest first), ⚡'s own last run and what came after it. Null before ⚡ is up.
     * (The app's 📋 Report tab copies it: "⚡ Full report".)
     */
    static String fullReport() {
        if (shown == null) return null;
        AccessibilityService service = shown.service;
        StringBuilder all = new StringBuilder("GOWTHAM - FULL REPORT\n=====================\n");
        if (service instanceof InspectorService) {
            try {
                all.append(((InspectorService) service).fastState());
            } catch (RuntimeException e) {
                all.append("state not readable: ").append(e).append('\n');
            }
        }
        synchronized (REPORTS) {
            for (int i = REPORTS.size() - 1; i >= 0; i--) {
                all.append("\n\n----- REPORT ").append(REPORTS.size() - i).append(" (newest first) -----\n")
                        .append(REPORTS.get(i));
            }
        }
        if (!autoSaid.isEmpty()) all.append("\n⚡ by itself on page 3, last: ").append(autoSaid).append('\n');
        if (!lastReport.isEmpty()) all.append("\n\n----- ⚡ LAST RUN -----\n").append(lastReport);
        if (FINISH.length() > 0) all.append("\n----- ⚡ AFTER THE TICKING -----\n").append(FINISH);
        String touches = TouchLog.text();
        if (!touches.isEmpty()) all.append("\n----- 👆 TOUCHES ON THE ROUND BUTTONS (oldest first) -----\n").append(touches);
        String errors = Safe.notes();
        if (!errors.isEmpty()) all.append("\n----- ⚠ STEPS THAT WENT WRONG (caught, the app kept going) -----\n").append(errors);
        return all.toString();
    }

    /** The calendar's screenshot is taken (▶ Go, 📅 Book): ⚡ and ⚡⚡ hidden meanwhile, then as they were. */
    private static int visibleBeforeShot = View.VISIBLE, allVisibleBeforeShot = View.VISIBLE;

    static void hideForShot(boolean hide) {
        if (button != null) {
            if (hide) {
                visibleBeforeShot = button.getVisibility();
                button.setVisibility(View.INVISIBLE);
            } else {
                button.setVisibility(visibleBeforeShot);
            }
        }
        if (allButton != null) {
            if (hide) {
                allVisibleBeforeShot = allButton.getVisibility();
                allButton.setVisibility(View.INVISIBLE);
            } else {
                allButton.setVisibility(allVisibleBeforeShot);
            }
        }
    }

    boolean isRunning() {
        return running;
    }

    /** ⚙ Settings → Round buttons: ⚡⚡ All at once shown (on until you hide it). */
    static final String SHOW_ALL = "show_all_at_once";

    /**
     * ⚡ and ⚡⚡ shown or hidden: hidden (taps go through to the page) when the admin stopped the
     * phone or turned ⚡ off (both go), or when you hid one (⚙ Settings → Round buttons).
     */
    static void applyAdmin(AccessibilityService service) {
        android.content.SharedPreferences sp = service.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE);
        boolean adminOff = License.stopped(service) || License.buttonOff(service, "fast");
        showOrHide(button, !adminOff && sp.getBoolean("show_fast", true));
        showOrHide(allButton, !adminOff && sp.getBoolean(SHOW_ALL, true));
    }

    private static void showOrHide(TextView b, boolean on) {
        if (b == null) return;
        int want = on ? View.VISIBLE : View.GONE;
        if (b.getVisibility() == want) return;
        b.setVisibility(want);
        try {
            WindowManager.LayoutParams lp = (WindowManager.LayoutParams) b.getLayoutParams();
            if (on) lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            else lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            b.getContext().getSystemService(WindowManager.class).updateViewLayout(b, lp);
        } catch (RuntimeException ignored) {
        }
    }

    /** The admin stopped this phone: end a ⚡ run that is going. */
    static void stopIfRunning() {
        if (shown != null && shown.isRunning()) shown.stop("⚡ Stopped");
    }

    /** What happened after the ticking (clear, decide, Continue), with times - in the long-press report. */
    private static final StringBuilder FINISH = new StringBuilder();
    private static long finishAt;

    static void finishStart() {
        FINISH.setLength(0);
        finishAt = SystemClock.uptimeMillis();
        note("ticking done");
    }

    static void note(String step) {
        if (FINISH.length() > 4000) return;
        FINISH.append(String.format(java.util.Locale.ROOT, "%6d ms  ", SystemClock.uptimeMillis() - finishAt))
                .append(step).append('\n');
    }

    /** ⚡'s look at page 3 after its run ends now (the trip back takes the rows). */
    static void stopWatchNow() {
        if (shown == null) return;
        shown.stopWatch();
        shown.startAutoBack(); // 🤖 Auto still turned back on at page 1 or 2
    }

    /** ⚡ is ticking now (or about to start). */
    static boolean busy() {
        return starting != null || shown != null && shown.running;
    }

    /** All at once (⚡⚡, or a long press on ⚡): the first pass clicks every box straight after the other, no wait for its ☑. */
    private boolean burst;
    /** The boxes the burst clicked, checked together once it is done. */
    private final List<Integer> burstClicked = new ArrayList<>();
    /** Of those, the ones that have read ☑ (not read again; never clicked again). */
    private final java.util.Set<Integer> burstOn = new java.util.HashSet<>();

    /**
     * {@code readBoxes}: started by itself on page 3 (🤖 Auto) from the page's boxes just
     * read (in {@code readMs}) - not read again; null: tapped, the page is read now.
     */
    void start(boolean burst, List<AccessibilityNodeInfo> readBoxes, long readMs) {
        if (running) return;
        boolean byItself = readBoxes != null;
        this.burst = burst;
        stopWatch();
        autoBackGen++; // looked for again when this run (and its look at page 3) ends
        // A new booking's ticking, as ☑ Tick does: the red box and the saved delete list start empty.
        if (service instanceof InspectorService) ((InspectorService) service).fastStarted();
        running = true;
        gen++;
        start = SystemClock.uptimeMillis();
        log.setLength(0);
        done.clear();
        tickedCount = 0;
        todo.clear();
        missed.clear();
        pass = 1;
        log(burst ? "⚡ Fast tick ALL AT ONCE (⚡⚡ All, or a long press on ⚡): every empty box clicked straight after the other, then all checked"
                : "⚡ Fast tick: every empty box, one after another - pop-ups are left for you to clear");
        if (byItself) log("started by itself on page 3 (🤖 Auto, ⚙ Settings: ⚡ Fast by itself), its rows all drawn");
        burstClicked.clear();
        burstOn.clear();
        List<AccessibilityNodeInfo> boxes;
        if (readBoxes != null) {
            boxes = readBoxes;
            pageReadMs = readMs;
        } else {
            long readAt = SystemClock.uptimeMillis();
            boxes = boxes();
            pageReadMs = SystemClock.uptimeMillis() - readAt;
        }
        cached = boxes;
        slowestTick = 0;
        tickWait = Pace.tickWait(pageReadMs, 0);
        gapMs = service.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE).getLong("fast_gap_ms", 0);
        if (gapMs > 0) log("⚙ speed: " + gapMs + " ms pause before each next box");
        boxesAtStart = boxes.size();
        alreadyTicked = 0;
        for (int i = 0; i < boxes.size(); i++) {
            AccessibilityNodeInfo n = boxes.get(i);
            if (n.isChecked()) {
                alreadyTicked++;
                continue;
            }
            if (!n.isEnabled()) {
                log("row " + (i + 1) + ": switched off by the page - left alone");
                continue;
            }
            todo.add(i);
        }
        log("page read: " + boxesAtStart + " checkbox(es), " + todo.size() + " to tick"
                + (alreadyTicked > 0 ? ", " + alreadyTicked + " already ☑" : "") + " (read in " + pageReadMs + " ms)");
        if (tickWait > Pace.WAIT_MS) {
            log("a slower phone: a box is waited for up to " + tickWait + " ms to read ☑ before its label is clicked");
        }
        toTick = todo.size();
        listener.progress(0, toTick);
        if (boxesAtStart == 0) {
            stop("⚡ No checkboxes found here");
            return;
        }
        later(burst ? this::burstNext : this::nextBox, 0);
    }

    void stop(String why) {
        if (!running) return;
        running = false;
        gen++;
        handler.removeCallbacksAndMessages(null);
        StringBuilder s = new StringBuilder(why);
        if (!why.startsWith("⚡ No")) {
            s.append("\n").append(done.size()).append(" ticked");
            if (!missed.isEmpty() || !todo.isEmpty()) {
                List<Integer> left = new ArrayList<>(missed);
                left.addAll(todo);
                s.append(", didn't tick: row ").append(rows(left));
            }
            s.append(" · ").append(SystemClock.uptimeMillis() - start).append(" ms");
        }
        log("— " + s.toString().replace('\n', ' '));
        String report = "⚡ FAST TICK\n" + s + "\n\nSTEPS\n" + log;
        listener.done(s.toString(), report);
        // Not when you stopped it, nor with no boxes: then nothing is noted for 🗑 Delete.
        if (!why.startsWith("⚡ Stopped") && !why.startsWith("⚡ No")) {
            startWatch();
            // The pop-ups cleared, then Continue and Confirm when every box is ticked.
            if (service instanceof InspectorService) ((InspectorService) service).fastFinish();
        } else {
            startAutoBack();
        }
    }

    // ---- after the run: the rows not ticked go to the red box and 🗑 Delete's list ------

    /*
     * A row the page refuses unticks itself - often only when you clear its pop-up. So after the
     * run the page is looked at every 0.5 s: every row not ☑ (never ticked, or unticked by the
     * page) goes to the red box and the saved delete list, the same way ☑ Tick and 👁 Watch
     * note them - 🗑 Delete then deletes them as before. The look ends when page 3 is left
     * (no checkboxes any more), after 5 minutes, when 🗑 Delete / ☑ Tick runs, or at the next ⚡.
     * On a slower phone the looks are further apart (each reads the whole page: {@link Pace#lookEvery}).
     */
    private static final long WATCH_FOR_MS = 5 * 60 * 1000;
    private int watchGen;
    private long watchUntil;
    private int noBoxLooks;
    /** The look at page 3 after a run is on. */
    private boolean lookOn;

    /** ⚡'s look at page 3 after its run is on: it fills the red box (👁 Watch stands aside meanwhile). */
    static boolean looking() {
        return shown != null && shown.lookOn;
    }

    private void startWatch() {
        watchGen++;
        watchUntil = SystemClock.uptimeMillis() + WATCH_FOR_MS;
        noBoxLooks = 0;
        lookOn = true;
        watchLook(watchGen);
    }

    private void stopWatch() {
        watchGen++;
        lookOn = false;
    }

    private void watchLook(int g) {
        if (g != watchGen || running) return;
        if (!(service instanceof InspectorService) || !watchOnce(g)) {
            lookOn = false;
            startAutoBack(); // the look at page 3 ended
        }
    }

    /** One look; false when the look at page 3 ends. */
    private boolean watchOnce(int g) {
        long t0 = SystemClock.uptimeMillis();
        List<String> rows = new ArrayList<>();
        int i = 0;
        for (AccessibilityNodeInfo n : Page.nodes(service)) {
            if (!Page.isCheckbox(n)) continue;
            i++;
            if (!n.isChecked()) rows.add(String.valueOf(i));
        }
        if (i == 0) {
            // Page 3 left (Continue, Back ...): the list noted last is kept, the look ends.
            if (++noBoxLooks >= 2) return false;
        } else {
            noBoxLooks = 0;
            if (!((InspectorService) service).fastRows(rows)) return false; // Delete / Tick took over, or not page 3
        }
        long now = SystemClock.uptimeMillis();
        if (now >= watchUntil) return false;
        handler.postDelayed(() -> watchLook(g), Pace.lookEvery(now - t0));
        return true;
    }

    // ---- 🤖 Auto back on, if ⚡ turned it off --------------------------------------------

    /*
     * ⚡ turns 🤖 Auto off so it can't start the normal Tick meanwhile. It is turned back on when
     * page 1 or page 2 is reached afterwards (the next booking, or 🗑's trip back) - pages where
     * Auto presses nothing by itself. Looked at once a second, for up to 30 minutes.
     */
    private static final long AUTO_BACK_EVERY_MS = 1000;
    private static final long AUTO_BACK_FOR_MS = 30 * 60 * 1000;
    private int autoBackGen;

    private void startAutoBack() {
        if (!(service instanceof InspectorService) || !((InspectorService) service).fastOwesAuto()) return;
        int g = ++autoBackGen;
        long until = SystemClock.uptimeMillis() + AUTO_BACK_FOR_MS;
        handler.postDelayed(() -> autoBackLook(g, until), AUTO_BACK_EVERY_MS);
    }

    private void autoBackLook(int g, long until) {
        if (g != autoBackGen || running) return;
        InspectorService s = (InspectorService) service;
        if (!s.fastOwesAuto()) return;
        PageKind.Kind k;
        try {
            k = PageKind.decide(PageKind.read(service));
        } catch (RuntimeException e) {
            k = PageKind.Kind.OTHER;
        }
        if (k == PageKind.Kind.CALENDAR || k == PageKind.Kind.SEVAK_LIST) {
            s.fastAutoBack();
            return;
        }
        if (SystemClock.uptimeMillis() >= until) return;
        handler.postDelayed(() -> autoBackLook(g, until), AUTO_BACK_EVERY_MS);
    }

    // ---- one box after another ------------------------------------------------------------

    private void nextBox() {
        if (todo.isEmpty()) {
            endOfPass();
            return;
        }
        int idx = todo.remove(0);
        String row = String.valueOf(idx + 1);
        AccessibilityNodeInfo n = boxAt(idx);
        if (n == null) {
            log("row " + row + ": not on the page now - skipped");
            missed.add(idx);
            later(this::nextBox, 0);
            return;
        }
        if (n.isChecked()) {
            log("row " + row + ": already ☑");
            done.add(idx);
            later(this::nextBox, 0);
            return;
        }
        long t0 = SystemClock.uptimeMillis();
        boolean sent = n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        log("row " + row + ": box clicked" + (sent ? "" : " (the page didn't take the click)")
                + (n.isVisibleToUser() ? "" : " (off screen)"));
        // Waited for longer on a slower phone: there a ☑ can come after 0.5 s, and a label click
        // on a box still ticking would untick it (the row would end up on the delete list).
        waitTicked(idx, t0 + tickWait, on -> {
            if (on) {
                ticked(idx, t0, "box click");
                return;
            }
            // Read once more: a late tick must not get a second click (it would untick it).
            AccessibilityNodeInfo now = boxAt(idx);
            if (now != null && now.isChecked()) {
                ticked(idx, t0, "box click, late");
                return;
            }
            AccessibilityNodeInfo label = now == null ? null : clickableParent(now);
            if (label == null) {
                log("row " + row + ": didn't tick - " + (now == null ? "the box went from the page" : "no label to click"));
                missed.add(idx);
                later(this::nextBox, 0);
                return;
            }
            label.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            log("row " + row + ": the box click didn't tick it - its label clicked once");
            waitTicked(idx, SystemClock.uptimeMillis() + tickWait, byLabel -> {
                if (byLabel) {
                    ticked(idx, t0, "label click");
                } else {
                    log("row " + row + ": still ☐ - tried again later");
                    missed.add(idx);
                    later(this::nextBox, 0);
                }
            });
        });
    }

    private void ticked(int idx, long t0, String how) {
        done.add(idx);
        tickedCount++; // only boxes this run ticked (not ones found ☑ already)
        listener.progress(Math.min(tickedCount, toTick), toTick);
        long took = SystemClock.uptimeMillis() - t0;
        log("row " + (idx + 1) + ": ticked ✓ by a " + how + " (" + took + " ms)");
        if (how.startsWith("box click")) slower(took);
        later(this::nextBox, gapMs);
    }

    /** A box click took {@code took} ms to read ☑: on a slower phone the wait before a label click grows to match. */
    private void slower(long took) {
        if (took <= slowestTick) return;
        slowestTick = took;
        long w = Pace.tickWait(pageReadMs, slowestTick);
        if (w <= tickWait) return;
        tickWait = w;
        log("the page is slow to show a tick (" + took + " ms): a box is now waited for up to " + w
                + " ms before its label is clicked");
    }

    /** The burst: each empty box clicked, the next one straight after (⚙ speed's pause only). */
    private void burstNext() {
        if (todo.isEmpty()) {
            log("all " + burstClicked.size() + " clicked - waiting for them to read ☑");
            long now = SystemClock.uptimeMillis();
            burstCheck(now, now);
            return;
        }
        int idx = todo.remove(0);
        String row = String.valueOf(idx + 1);
        AccessibilityNodeInfo n = boxAt(idx);
        if (n == null) {
            log("row " + row + ": not on the page now - tried again after");
            missed.add(idx);
        } else if (n.isChecked()) {
            done.add(idx);
        } else {
            boolean sent = n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            burstClicked.add(idx);
            log("row " + row + ": clicked" + (sent ? "" : " (the page didn't take the click)"));
        }
        later(this::burstNext, gapMs);
    }

    /**
     * The clicked boxes read until all are ☑ - waited for while more keep reading ☑ (the page takes
     * them one by one: slowly on a slower phone, and a box still ticking must not be clicked again -
     * that would untick it), until none has for 2 s ({@link Pace#burstQuiet}), 15 s at most. A box
     * that read ☑ is not read again and never clicked again; those that never did go to the careful pass.
     */
    private void burstCheck(long since, long lastGain) {
        long now = SystemClock.uptimeMillis();
        for (int idx : burstClicked) {
            if (burstOn.contains(idx)) continue;
            AccessibilityNodeInfo n = boxAt(idx);
            if (n != null && n.isChecked()) {
                burstOn.add(idx);
                lastGain = now;
            }
        }
        int on = burstOn.size();
        listener.progress(Math.min(on, toTick), toTick);
        if (on < burstClicked.size() && now - lastGain < Pace.burstQuiet(tickWait) && now - since < Pace.BURST_MAX_MS) {
            long gain = lastGain;
            later(() -> burstCheck(since, gain), 60);
            return;
        }
        for (int idx : burstClicked) {
            if (burstOn.contains(idx)) {
                done.add(idx);
                tickedCount++;
            } else {
                missed.add(idx);
            }
        }
        log("checked after " + (now - since) + " ms: " + on + " of " + burstClicked.size()
                + " read ☑" + (missed.isEmpty() ? "" : " - row " + rows(missed) + " clicked again one by one"));
        burstClicked.clear();
        burstOn.clear();
        endOfPass(); // the rest: one by one, each waited for (as a tap on ⚡ does)
    }

    private void endOfPass() {
        if (missed.isEmpty()) {
            stop("⚡ All ticked - clearing the pop-ups, then Continue (or back to delete)");
            return;
        }
        if (pass >= PASSES) {
            stop("⚡ Done - " + missed.size() + " box(es) wouldn't tick");
            return;
        }
        pass++;
        // Only boxes that never read ☑: a box that read ☑ and is ☐ now was unticked by the page
        // (refused) and is not clicked again.
        for (int idx : missed) if (!done.contains(idx)) todo.add(idx);
        missed.clear();
        log("pass " + pass + ": trying again row " + rows(todo));
        later(this::nextBox, 150);
    }

    // ---- reading the page --------------------------------------------------------------

    private List<AccessibilityNodeInfo> boxes() {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        for (AccessibilityNodeInfo n : Page.nodes(service)) if (Page.isCheckbox(n)) out.add(n);
        return out;
    }

    /** The page's checkboxes as last read (in page order): each box is read on its own from it. */
    private List<AccessibilityNodeInfo> cached;

    /**
     * The checkbox at place {@code idx} now. Faster: only that box is read again (refresh), not the
     * whole page; when the page has redrawn its list (the box is gone from it) the whole page is
     * read once more and the new list kept.
     */
    private AccessibilityNodeInfo boxAt(int idx) {
        if (cached != null && idx < cached.size()) {
            AccessibilityNodeInfo n = cached.get(idx);
            try {
                if (n.refresh()) return n;
            } catch (RuntimeException ignored) {
            }
        }
        cached = boxes();
        return idx < cached.size() ? cached.get(idx) : null;
    }

    private void waitTicked(int idx, long until, java.util.function.Consumer<Boolean> then) {
        later(() -> {
            AccessibilityNodeInfo n = boxAt(idx);
            boolean on = n != null && n.isChecked();
            if (on || SystemClock.uptimeMillis() >= until) then.accept(on);
            else waitTicked(idx, until, then);
        }, LOOK_MS);
    }

    private static AccessibilityNodeInfo clickableParent(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo p = n.getParent();
        for (int i = 0; p != null && i < 3; i++, p = p.getParent()) {
            if (p.isClickable()) return p;
        }
        return null;
    }

    private static String rows(List<Integer> places) {
        StringBuilder s = new StringBuilder();
        for (int i : places) {
            if (s.length() > 0) s.append(", ");
            s.append(i + 1);
        }
        return s.toString();
    }

    private void later(Runnable r, long ms) {
        int g = gen;
        handler.postDelayed(() -> {
            if (!running || g != gen) return;
            try {
                r.run();
            } catch (RuntimeException e) {
                stop("⚡ Error: " + e);
            }
        }, ms);
    }

    private void log(String line) {
        log.append(SystemClock.uptimeMillis() - start).append(" ms  ").append(line).append('\n');
    }
}
