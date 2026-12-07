package com.kunukuntla.a11yinspector;

import android.accessibilityservice.AccessibilityService;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Floating buttons over any app, all working through accessibility (no screenshots):
 * <ul>
 *   <li>🔍 Scan - tap: scan the screen now; long press: deep scan (wake the web views first,
 *       then every property of every element and the app's own details too);</li>
 *   <li>☑ Tick - ticks every empty checkbox, clearing the pop-up after each;</li>
 *   <li>✖ Clear - clears the pop-ups up now (presses their OK / Close);</li>
 *   <li>📅 Book - picks the dropdown option, the date in the calendar, the checkbox, the radio
 *       button, then Continue.</li>
 * </ul>
 * Results show in a card over the page and are kept for the app's own screen (Share / Copy / Save).
 */
public class InspectorService extends AccessibilityService {

    static final String REPORT_FILE = "last_scan.txt";

    private final Handler handler = Safe.main("Gowtham");
    private WindowManager windowManager;
    private TextView button;
    private WindowManager.LayoutParams buttonParams;
    private View card;
    private boolean scanning;
    private boolean destroyed;
    private String popupWatchReport = "";

    /** Connected now (the app screen's ✅ Ready check reads it - the same process). */
    static volatile boolean alive;

    @Override
    protected void onServiceConnected() {
        Safe.init(this);
        alive = true;
        windowManager = getSystemService(WindowManager.class);
        Auth.check(this, ok -> { });
        handler.postDelayed(accountCheck, Auth.CHECK_EVERY_MS);
        showButton();
        handler.postDelayed(orderPoll, 3000); // the admin's orders (stop / buttons off), checked fast
        applyAdmin(); // the orders kept from last time apply at once (before the first poll answers)
    }

    // ---- the admin's orders: a stopped phone, buttons turned off -------------------------

    /** The admin's orders, polled every ~30 s while the service is on. */
    private final Runnable orderPoll = new Runnable() {
        @Override
        public void run() {
            if (destroyed) return;
            License.poll(InspectorService.this, InspectorService.this::applyAdmin);
            handler.postDelayed(this, 30000);
        }
    };

    /** What the screen shows now (so a change is acted on once, from the poll or the 15-min check). */
    private boolean appliedStopped;
    private String appliedOff = null;

    /**
     * The orders onto the screen: buttons off / on, ⚡ hidden when off, the red notice when the
     * phone is stopped - and everything running stopped the moment it is.
     */
    private void applyAdmin() {
        if (destroyed) return;
        boolean stopped = License.stopped(this);
        String off = License.offKeys(this);
        boolean changed = stopped != appliedStopped || !off.equals(appliedOff);
        if (stopped && !appliedStopped) {
            adminStopRuns();
            Toast.makeText(this, License.adminMessage(this), Toast.LENGTH_LONG).show();
        } else if (!stopped && appliedStopped) {
            Toast.makeText(this, "✅ The admin allowed this phone again", Toast.LENGTH_SHORT).show();
        }
        appliedStopped = stopped;
        appliedOff = off;
        if (changed) applyShown();
        FastTick.applyAdmin(this);
        showAdminBanner(stopped);
    }

    /** Everything running stops (Tick, ⚡, Delete, the trip, Go / Book, Clear, Auto's steps). */
    private void adminStopRuns() {
        AutoFlow.goActive = false;
        cancelLinkedTick();
        fastFinishGen++; // ⚡'s finish (clear, Continue, the trip) gives up
        if (booker != null && booker.isRunning()) booker.stop("Stopped");
        if (ticker != null && ticker.isRunning()) ticker.stop("Stopped");
        if (clearer != null && clearer.isRunning()) clearer.stop("Stopped");
        if (deleter != null && deleter.isRunning()) deleter.stop("Stopped");
        if (flow != null) flow.cancel();
        fastTripConfirm = false;
        if (retrying) {
            retrying = false;
            testTripEnded();
            saveRetryLog("↻ Retry stopped: the admin stopped this phone");
        }
        endGo();
        FastTick.stopIfRunning();
    }

    /** The admin stopped this phone, or turned this button off: its automatic steps don't run either. */
    private boolean adminBlocks(String key) {
        return License.stopped(this) || (key != null && License.buttonOff(this, key));
    }

    /** The admin stopped this phone: say so, and block the tap. */
    private boolean adminStopped() {
        if (!License.stopped(this)) return false;
        Toast.makeText(this, License.adminMessage(this), Toast.LENGTH_LONG).show();
        return true;
    }

    /** The red notice at the top while the phone is stopped (taps go through it to the page). */
    private TextView adminBanner;

    private void showAdminBanner(boolean show) {
        if (windowManager == null) return;
        if (!show) {
            if (adminBanner != null) adminBanner.setVisibility(View.GONE);
            return;
        }
        if (adminBanner == null) {
            adminBanner = new TextView(this);
            adminBanner.setTextColor(Color.WHITE);
            adminBanner.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            adminBanner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            adminBanner.setPadding(dp(14), dp(7), dp(14), dp(7));
            adminBanner.setMaxWidth(getResources().getDisplayMetrics().widthPixels - dp(48));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(16));
            bg.setColor(0xEEC62828);
            adminBanner.setBackground(bg);
            adminBanner.setElevation(dp(6));
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.y = dp(108); // under the 📍 badge and the 🕒 clock
            try {
                windowManager.addView(adminBanner, lp);
            } catch (RuntimeException e) {
                adminBanner = null;
                return;
            }
        }
        adminBanner.setText(License.adminMessage(this));
        adminBanner.setVisibility(View.VISIBLE);
    }

    /** Every 15 minutes in the background: the account (and its licence) checked with Supabase. */
    private final Runnable accountCheck = new Runnable() {
        @Override
        public void run() {
            if (destroyed) return;
            Auth.refreshIfNeeded(InspectorService.this);
            handler.postDelayed(this, Auth.CHECK_EVERY_MS);
        }
    };

    /**
     * Signed out, no valid licence, or not checked online for 24 h: the round buttons don't work
     * (only Stop of a run already going). Signed in: the session is renewed when it's due.
     */
    private boolean locked() {
        if (Auth.signedIn(this)) {
            Auth.refreshIfNeeded(this);
            return false;
        }
        boolean running = scanning || deleting() || pendingTick != null || retrying || AutoFlow.goActive
                || (ticker != null && ticker.isRunning()) || (clearer != null && clearer.isRunning())
                || (booker != null && booker.isRunning());
        if (running) return false;
        if (Auth.offlineTooLong(this)) {
            Toast.makeText(this, "🔒 Not checked online - checking now (needs internet)…", Toast.LENGTH_SHORT).show();
            Auth.check(this, ok -> Toast.makeText(this, ok ? "✓ Account checked - tap again"
                    : Auth.hasSession(this) ? "🔒 Still locked - " + (License.lastError(this).isEmpty()
                            ? "connect to the internet and tap again" : License.lastError(this))
                    : "🔒 Signed out - open the app", Toast.LENGTH_LONG).show());
            return true;
        }
        Toast.makeText(this, Auth.configured() ? "🔒 Sign in first - open the app"
                : "🔒 Sign-in isn't set up in this build", Toast.LENGTH_LONG).show();
        return true;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        Safe.run("page event", () -> pageEvent(event));
    }

    private void pageEvent(AccessibilityEvent event) {
        CharSequence evPkg = event.getPackageName();
        // Tick's waiting look runs the moment the page changes, not at its next timer.
        if (ticker != null) ticker.onPageEvent(event);
        if (deleter != null) deleter.onPageEvent(event);
        // The status bar's own changes (its clock, its icons) are not the page's: the page isn't
        // read for them (its windows are never part of the page read anyway).
        boolean page = evPkg != null && !getPackageName().contentEquals(evPkg) && !"com.android.systemui".contentEquals(evPkg);
        if (autoClear && page) {
            int t = event.getEventType();
            if (t == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED || t == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    || t == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
                autoCheckSoon();
            }
        }
        if (evPkg != null && !getPackageName().contentEquals(evPkg)) {
            int t = event.getEventType();
            if (t == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED || t == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    || t == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
                if (page) pageCheckSoon();
                if (watching && page) watchSoon(); // 👁 Watch: the red box follows a hand tick at once
                // Right after page 3's Continue: page 4's Confirm pressed the moment it comes.
                if (flow != null && !License.stopped(this)) flow.onEvent(evPkg.toString());
            }
            // Which screen of which app is open (for the app details), and the event recorder.
            if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && event.getClassName() != null
                    && !"com.android.systemui".contentEquals(evPkg)) {
                openScreen.put(evPkg.toString(), event.getClassName().toString());
            }
            if (recorder.on && evPkg.toString().equals(recordPkg)) recorder.add(event);
        }
        // Short messages (toasts) the page shows while Book runs: its errors.
        if (event.getEventType() == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED
                && booker != null && booker.isRunning()
                && !getPackageName().contentEquals(event.getPackageName() == null ? "" : event.getPackageName())) {
            StringBuilder sb = new StringBuilder();
            for (CharSequence t : event.getText()) sb.append(t).append(' ');
            booker.toast(sb.toString());
        }
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        alive = false;
        destroyed = true;
        closeCard();
        closeAsk();
        if (ticker != null) ticker.stop("Stopped");
        if (deleter != null) deleter.stop("Stopped");
        if (missedBox != null) missedBox.hide();
        LiveClock.hide();
        if (adminBanner != null) {
            try {
                windowManager.removeView(adminBanner);
            } catch (RuntimeException ignored) {
            }
            adminBanner = null;
        }
        if (clearer != null) clearer.stop("Stopped");
        if (booker != null) booker.stop("Stopped");
        cancelLinkedTick();
        getSharedPreferences("settings", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(shownListener);
        for (View v : new View[] {button, tickButton, clearButton, bookButton, goButton, reportButton, autoButton, deleteButton, watchButton, pageBadge}) {
            if (v == null) continue;
            try {
                windowManager.removeView(v);
            } catch (RuntimeException ignored) {
            }
        }
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // ---- the floating button ------------------------------------------------------

    @SuppressLint("ClickableViewAccessibility")
    private void showButton() {
        button = new Glass.RoundText(this);
        button.setText("🔍\nScan");
        button.setTextColor(Glass.INK);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        button.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        button.setLineSpacing(0, 0.9f);
        button.setGravity(Gravity.CENTER);
        button.setBackground(Glass.button(0x2E7D32, getResources().getDisplayMetrics().density));
        button.setElevation(dp(8));

        buttonParams = new WindowManager.LayoutParams(dp(56), dp(56),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        buttonParams.gravity = Gravity.TOP | Gravity.START;
        buttonParams.x = dp(12);
        buttonParams.y = dp(160);

        button.setOnTouchListener(new RoundTouch("🔍 Scan", handler, ViewConfiguration.get(this).getScaledTouchSlop(),
                mover(button, buttonParams),
                () -> {
                    if (!locked()) Safe.run("🔍 Scan", () -> scan(false));
                },
                () -> {
                    if (!locked()) scan(true);
                }, true, null));
        windowManager.addView(button, buttonParams);
        showTickButton();
        showPageBadge();
    }

    // ---- 📍 which page of the booking is on screen ---------------------------------------

    /** Top of the screen: "📍 Page 3 · Ticking sevaks" - hidden on other pages. Takes no touches. */
    private TextView pageBadge;
    private boolean pageCheckQueued;
    /** The page as last read (OTHER until read, or with the badge off). */
    private PageKind.Kind pageKind = PageKind.Kind.OTHER;

    private void showPageBadge() {
        pageBadge = new TextView(this);
        pageBadge.setTextColor(Color.WHITE);
        pageBadge.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        pageBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        pageBadge.setPadding(dp(12), dp(5), dp(12), dp(5));
        pageBadge.setElevation(dp(4));
        pageBadge.setVisibility(View.GONE);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(30);
        try {
            windowManager.addView(pageBadge, lp);
        } catch (RuntimeException e) {
            pageBadge = null;
            return;
        }
        flow = new AutoFlow(this, handler, new AutoFlow.Host() {
            @Override
            public void recheck() {
                checkPage();
            }

            @Override
            public void page1(PageKind.Facts f) {
                rememberPage1(f);
                lastFacts = f;
                lastKind = PageKind.Kind.SEVAK_LIST;
                PageOrder order = orders.get(f.pkg);
                if (order == null) orders.put(f.pkg, order = new PageOrder());
                order.set(1);
            }

            @Override
            public void say(String message) {
                Toast.makeText(InspectorService.this, message, Toast.LENGTH_SHORT).show();
                rlog(message);
            }

            @Override
            public boolean mayGoBack() {
                // With 🤖 Auto ON, ▶ Go running, or the Settings chip: rows not added go back to page 1
                // and are deleted. Otherwise Tick only notes the rows.
                return (retryOn() || AutoFlow.goActive) && !retryUsed;
            }

            @Override
            public void missedAtPage1() {
                startRetry();
            }

            @Override
            public void backFailed() {
                fastTripConfirm = false; // the trip is over: never carried into a later one
                testTripEnded(); // a test trip that stopped early still turns test mode off
                tripNumbers = null; // the list for this trip is dropped: no later trip may take it up
                tripNames = null;
                saveRetryLog("↩ Back didn't reach page 1 - stopped"); // the steps are in 📋 Report
            }

            @Override
            public boolean testTripAfterTick() {
                return InspectorService.this.testTripAfterTick();
            }

            @Override
            public boolean isPage1(PageKind.Facts f) {
                return onPage1(f);
            }

            @Override
            public boolean page1Locked() {
                return InspectorService.this.page1Locked(lastPkg());
            }
        });
        pageCheckSoon();
    }

    /** The page changed: look which page it is shortly (changes come in bursts). */
    private long lastPageCheck;

    private void pageCheckSoon() {
        if (pageCheckQueued || pageBadge == null) return;
        pageCheckQueued = true;
        // 120 ms after a change, but at most one read every 300 ms while the page keeps changing.
        long since = android.os.SystemClock.uptimeMillis() - lastPageCheck;
        handler.postDelayed(() -> {
            pageCheckQueued = false;
            lastPageCheck = android.os.SystemClock.uptimeMillis();
            checkPage();
        }, Math.max(120, 300 - since));
    }

    // Auto: page 3's Continue (or Back to pages 2 and 1), page 4's Confirm.
    private AutoFlow flow;
    /** The last reading (for page 1: the page read just before page 2 came). */
    private PageKind.Facts lastFacts;
    private PageKind.Kind lastKind = PageKind.Kind.OTHER;
    /** Each app's place in the pages' order. */
    private final java.util.Map<String, PageOrder> orders = new java.util.HashMap<>();

    private void checkPage() {
        if (destroyed || pageBadge == null) return;
        if (!Auth.signedIn(this)) {
            pageBadge.setVisibility(View.GONE); // locked: nothing is read or started by itself
            return;
        }
        android.content.SharedPreferences sp = getSharedPreferences("settings", MODE_PRIVATE);
        boolean show = sp.getBoolean("show_page", true), auto = AutoFlow.enabled(this);
        if (!show) pageBadge.setVisibility(View.GONE);
        if (!show && !auto && !watching && !(fastOwesAuto && fastByItself(sp))) {
            pageKind = PageKind.Kind.OTHER;
            return;
        }
        // While a run goes the page isn't read again: Tick's speed comes first - and ⚡'s (a read
        // after each of its ticks held it up: 2 s a box on a slower phone). The badge keeps the
        // page the run started on.
        if (scanning || deleting() || ticker.isRunning() || clearer.isRunning() || booker.isRunning()
                || FastTick.busy()) return;
        PageKind.Facts f;
        try {
            f = PageKind.read(this);
        } catch (RuntimeException e) {
            return;
        }
        PageKind.Kind read = kindOf(f);
        // The pages keep their order, 1 → 2 → 3 → 4: a reading that jumps (a page still
        // drawing) isn't taken until it holds - the badge stays, and the page is read again.
        PageOrder order = orders.get(f.pkg);
        if (order == null) orders.put(f.pkg, order = new PageOrder());
        int prevPage = order.pos();
        PageKind.Kind kind = PageKind.Kind.of(order.next(read.number));
        // Page 4's Confirm only right after page 3 (or still on 4) - never a Confirm met elsewhere.
        boolean confirmInOrder = kind == PageKind.Kind.CONFIRM && (prevPage == 3 || prevPage == 4);
        if (read != PageKind.Kind.OTHER && kind == PageKind.Kind.OTHER) {
            pageCheckSoon();
            return;
        }
        // Page 1 is the page before page 2, whatever it is: kept when page 2 comes after it.
        if (kind == PageKind.Kind.CALENDAR && lastFacts != null && lastFacts.pkg.equals(f.pkg)
                && (lastKind == PageKind.Kind.OTHER || lastKind == PageKind.Kind.SEVAK_LIST)
                && PageKind.decide(lastFacts) == PageKind.Kind.OTHER) {
            rememberPage1(lastFacts);
        }
        if (kind == PageKind.Kind.CALENDAR || kind == PageKind.Kind.TICKING) {
            if (!f.pkg.equals(sp.getString("booking_pkg", ""))) sp.edit().putString("booking_pkg", f.pkg).apply();
        }
        lastFacts = f;
        lastKind = kind;
        pageKind = kind;
        // ⚡ by itself (⚙ Settings) rested 🤖 Auto: back on at page 1 or 2 - the next booking, however
        // long after (⚡'s own look for it ends 30 minutes after a run). Posted: not inside this read.
        if (fastOwesAuto && fastByItself(sp) && (kind == PageKind.Kind.SEVAK_LIST || kind == PageKind.Kind.CALENDAR)) {
            handler.post(this::fastAutoBack);
        }
        // 🤖 Auto on: page 3 ticks by itself, as a long-pressed Tick does (rows not added: back,
        // delete, forward; Continue; Confirm) - once for each arrival at page 3.
        boolean tripPages = kind == PageKind.Kind.SEVAK_LIST || kind == PageKind.Kind.CALENDAR || kind == PageKind.Kind.CONFIRM;
        if (tripPages && !retrying && (flow == null || !flow.busy())) autoTickDone = false;
        // (⚙ Settings: "Auto starts Tick when page 3 opens" - off: Auto only carries on after a Tick you start.)
        if (auto && (sp.getBoolean("auto_start_page3", true) || fastByItself(sp)) && kind == PageKind.Kind.TICKING && !autoTickDone
                && !retrying && !goRunning() && flow != null && !flow.busy()) {
            autoTickDone = true;
            handler.postDelayed(this::autoTickStart, 700); // the rows are still being drawn
        }
        if (watching && kind == PageKind.Kind.TICKING) watchSoon(); // page 3 came: its red box at once
        // During the retry its own steps press Continue: Auto's would press it twice.
        if (auto && flow != null && !retrying && !adminBlocks("auto")) flow.onPage(kind, f, sp.getString("booking_pkg", ""), confirmInOrder);
        if (!show) return;
        if (kind == PageKind.Kind.OTHER) {
            pageBadge.setVisibility(View.GONE);
            return;
        }
        int colour = kind == PageKind.Kind.SEVAK_LIST ? 0xEE1565C0
                : kind == PageKind.Kind.CALENDAR ? 0xEE00897B
                : kind == PageKind.Kind.CONFIRM ? 0xEEE65100
                : 0xEE2E7D32; // not purple: Tick's screenshots look for the purple OK
        pageBadge.setBackground(Glass.pill(colour, getResources().getDisplayMetrics().density));
        // Page 1 fixed by you (long-press 🤖): said on the pill - on page 1 itself, and as 🔒 elsewhere.
        boolean fixed = page1Locked(f.pkg);
        String title = fixed && kind == PageKind.Kind.SEVAK_LIST ? "🔒 Page 1 · fixed" : kind.title();
        pageBadge.setText((testMode() ? "🧪 TEST · " : kind == PageKind.Kind.SEVAK_LIST && fixed ? "" : "📍 ") + title
                + (fixed && kind != PageKind.Kind.SEVAK_LIST ? " · 🔒1" : "") + (auto ? " · auto" : "")
                + (watching && kind == PageKind.Kind.TICKING ? " · 👁" : ""));
        pageBadge.setContentDescription(kind.title() + ": " + f.describe());
        pageBadge.setVisibility(View.VISIBLE);
    }

    /** Pages 2-4 by what they have; page 1 by its words (the page kept as the one before page 2). */
    private PageKind.Kind kindOf(PageKind.Facts f) {
        PageKind.Kind kind = PageKind.decide(f);
        if (kind != PageKind.Kind.OTHER) return kind;
        String kept = getSharedPreferences("settings", MODE_PRIVATE).getString("page1_" + f.pkg, "");
        if (kept.isEmpty()) return kind;
        java.util.Set<String> words = new java.util.HashSet<>(java.util.Arrays.asList(kept.split("\u0001")));
        return PageKind.samePage(words, f.texts) ? PageKind.Kind.SEVAK_LIST : kind;
    }

    private void rememberPage1(PageKind.Facts f) {
        if (page1Locked(f.pkg)) return; // you marked page 1 yourself: never replaced by a guess
        keepPage1(f);
    }

    private void keepPage1(PageKind.Facts f) {
        if (f.texts.size() < 3 || f.pkg.isEmpty()) return;
        getSharedPreferences("settings", MODE_PRIVATE).edit()
                .putString("page1_" + f.pkg, String.join("\u0001", f.texts)).apply();
    }

    /** One line for reports: which page, and what on it says so. */
    private String pageLine() {
        try {
            PageKind.Facts f = PageKind.read(this);
            return "📍 " + kindOf(f).title() + " (" + f.describe() + ")\n";
        } catch (RuntimeException e) {
            return "";
        }
    }

    // ---- Tick, Clear and Book --------------------------------------------------------

    private TextView tickButton, clearButton, bookButton, goButton;
    private Ticker ticker, clearer;
    private Booker booker;
    /** The rows not added in the Tick run, renumbered as after removing the earlier ones. */
    private MissedBox missedBox;
    private View ask;

    private void showTickButton() {
        missedBox = new MissedBox(this, windowManager);
        ticker = new Ticker(this, new Ticker.Listener() {
            @Override
            public void done(String summary, String log) {
                saveReport(log);
                tickButton.setText("☑\nTick");
                finished(summary);
                // Page 3 decides now, not at the next page change: Continue when every box
                // is ticked, back to page 1 when one is still empty.
                // (Not when you stopped it yourself: then nothing goes back.)
                // Page 3's names on its rows, for Delete to check it deletes the same sevaks.
                try {
                    rowNames = readRowNames();
                } catch (RuntimeException e) {
                    rowNames = new ArrayList<>();
                }
                if (!summary.startsWith("Stopped")) ledgerSave();
                if (summary.startsWith("Stopped")) endGo();
                boolean autoRun = tickAuto;
                tickAuto = false;
                if (autoRun && !summary.startsWith("Stopped") && !lastMissed.isEmpty() && !testMode()) {
                    // Long-pressed Tick: the rows it couldn't add - back, deleted, forward by itself.
                    handler.postDelayed(InspectorService.this::deleteNow, 300);
                } else if (flow != null && !summary.startsWith("Stopped")) {
                    if (AutoFlow.enabled(InspectorService.this)) {
                        flow.tickEnded(); // Auto decides on page 3: Continue, the retry, or the test trip
                    } else if (testMode()) {
                        // Test mode with Auto off: the test trip runs by itself all the same.
                        handler.postDelayed(() -> startTestTripNow(), 300);
                    }
                }
                handler.post(InspectorService.this::checkPage);
            }

            @Override
            public void notAdded(java.util.List<String> rows) {
                // Live, in the corner: stays after the run, until the next Tick run starts.
                missedBox.show(rows);
                lastMissed = new ArrayList<>(rows);
            }
        });
        tickButton = floating("☑\nTick", 0xEE6A2C91, 226, v -> tickTap(false), v -> tickTap(true));
        clearer = new Ticker(this, (summary, log) -> {
            saveReport(log);
            clearButton.setText("✖\nClear");
            finished(summary);
        });
        clearButton = floating("✖\nClear", 0xEEE65100, 292, v -> {
            closeCard();
            if (clearer.isRunning()) {
                clearer.stop("Stopped");
            } else if (!busy()) {
                clearButton.setText("■\nStop");
                clearer.clearNow();
            }
        }, v -> toggleAutoClear());
        booker = new Booker(this, (summary, log) -> {
            saveReport(log);
            goButton.setText(goLabel());
            bookButton.setText("📅\nBook");
            finished(summary);
            if (retrying) {
                rlog("page 2: Go - " + summary.replace('\n', ' '));
                // Its own steps too (slot, checkbox, Continue), so the report shows what happened.
                int steps = log.indexOf("STEPS");
                if (steps >= 0) retryLog.append("    ").append(log.substring(steps).replace("\n", "\n    ")).append('\n');
                // Page 2 done (moved on): on to page 3.
                if (booker.handedOver()) retryPage3(0);
                else endRetry("Go didn't get past page 2");
            } else if (linkOn() && booker.handedOver()) {
                // Go started on page 3: no page change to wait for - Tick at once.
                if (booker.startedOnSevaks()) tickNow();
                else tickAfterGo();
            } else if (AutoFlow.goActive) {
                // Page 2 didn't get through: Go's run stops here - finish it by hand, then ▶ Go.
                endGo();
                Toast.makeText(this, "⏸ Go stopped on page 2 - do it by hand, then ▶ Go goes on", Toast.LENGTH_LONG).show();
            }
        });
        // The calendar's screenshot (which days are green) is taken with our buttons off it.
        booker.setOverlayHider(new java.util.function.Consumer<Boolean>() {
            private int[] was;

            @Override
            public void accept(Boolean hide) {
                FastTick.hideForShot(hide); // ⚡ off the calendar's screenshot too
                LiveClock.hideForShot(hide);
                View[] round = shownButtons();
                View[] vs = java.util.Arrays.copyOf(round, round.length + 2);
                vs[round.length] = pageBadge;
                vs[round.length + 1] = missedBox == null ? null : missedBox.view();
                if (hide) {
                    was = new int[vs.length];
                    for (int i = 0; i < vs.length; i++) {
                        if (vs[i] == null) continue;
                        was[i] = vs[i].getVisibility();
                        vs[i].setVisibility(View.INVISIBLE);
                    }
                } else if (was != null) {
                    for (int i = 0; i < vs.length; i++) if (vs[i] != null) vs[i].setVisibility(was[i]);
                    was = null;
                }
            }
        });
        // Book: choose what Go fills - the dropdown option (from the page's own list), the date, the slot.
        bookButton = floating("📅\nBook", 0xEE1565C0, 358, v -> {
            closeCard();
            if (booker.isRunning()) booker.stop("Stopped");
            else if (!busy()) {
                Toast.makeText(this, "Reading the dropdown's options…", Toast.LENGTH_SHORT).show();
                Booker.options(this, handler, this::askBooking);
            }
        });
        // Go: fill the page straight away with the saved choices - no form, no reading first.
        goButton = floating("▶\nGo", 0xEE00897B, 424, v -> {
            closeCard();
            if (goRunning()) {
                stopGo();
            } else if (!busy()) {
                startGo();
            }
        }, v -> {
            // Long press: choose what Go fills (from the page's own dropdown list) and save it.
            closeCard();
            if (booker.isRunning() || busy()) return;
            Toast.makeText(this, "Reading the dropdown's options…", Toast.LENGTH_SHORT).show();
            Booker.options(this, handler, this::askBooking);
        });
        showReportButton();
        showAutoButton();
        showDeleteButton();
        showWatchButton();
        applyShown();
        getSharedPreferences("settings", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(shownListener);
        FastTick.showButton(this); // ⚡ Fast and ⚡⚡ All at once: their own buttons, all their code in FastTick.java
        LiveClock.show(this); // 🕒 the live clock in the top-right corner
    }

    // ---- Go then Tick (part of 🤖 Auto) ----------------------------------------------------

    /** With 🤖 Auto on, Go and Tick are linked: past the slot page, Tick (or ⚡ Fast: its switch) starts 1 s later by itself. */
    private boolean linkOn() {
        return AutoFlow.enabled(this);
    }

    /** Tick, waiting out the 1 s after Go (null when none waits). */
    private Runnable pendingTick;

    // ---- 🤖 Auto: page 3's Continue (or Back to pages 2 and 1), page 4's Confirm ------------

    private TextView autoButton;

    private void showAutoButton() {
        autoButton = floating("🤖\nAuto", 0xEE37474F, 622, v -> {
            closeCard();
            boolean on = !AutoFlow.enabled(this);
            getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("auto_flow", on).apply();
            booker.setHandOver(on); // also for a Go running now
            if (flow != null) flow.clearTickEnded(); // a Tick that ended before is never acted on now
            if (!on) cancelLinkedTick();
            Toast.makeText(this, on
                    ? "🤖 Auto ON: page 3 ticks by itself (as a long-pressed Tick), then Continue → Confirm"
                    : "🤖 Auto OFF - each button runs on its own", Toast.LENGTH_SHORT).show();
        }, v -> markPage1());
        showAuto();
    }

    /** Long press on 🤖: this page is page 1 - pages 2, 3, 4 follow it in order from here. */
    private void markPage1() {
        closeCard();
        try {
            PageKind.Facts f = PageKind.read(this);
            if (f.texts.size() < 3 || f.pkg.isEmpty()) throw new IllegalStateException();
            keepPage1(f);
            getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("page1_lock_" + f.pkg, true).apply();
            PageOrder order = orders.get(f.pkg);
            if (order == null) orders.put(f.pkg, order = new PageOrder());
            order.set(1);
            lastFacts = f;
            lastKind = PageKind.Kind.SEVAK_LIST;
            pageKind = PageKind.Kind.SEVAK_LIST;
            Toast.makeText(this, "📍 Page 1 set (and locked): pages 2, 3, 4 follow - Back never goes past it",
                    Toast.LENGTH_LONG).show();
            checkPage();
        } catch (RuntimeException e) {
            Toast.makeText(this, "📍 Couldn't read this page", Toast.LENGTH_SHORT).show();
        }
    }

    private void showAuto() {
        if (autoButton == null) return;
        boolean on = AutoFlow.enabled(this);
        autoButton.setText(on ? "🤖\nOn" : "🤖\nAuto");
        autoButton.setContentDescription(on ? "Auto on" : "Auto off");
        Glass.mode(autoButton, on, getResources().getDisplayMetrics().density);
    }

    // ---- 👁 Watch: the red box follows the ticks you make by hand on page 3 ----------------

    private TextView watchButton;
    private boolean watching, watchQueued;
    private long lastWatch;
    private String watchedLast = "";

    /**
     * 👁 Watch on: on page 3, every row whose box isn't ticked goes in the red box as you tick
     * by hand - numbered as Tick numbers them (its place among the page's checkboxes), shown as
     * after each delete (3, 7, 11 → 3, 6, 9), with page 3's names - so 🗑 on page 1 deletes them
     * exactly as after a Tick run.
     */
    private void showWatchButton() {
        watching = getSharedPreferences("settings", MODE_PRIVATE).getBoolean("watch_on", false);
        watchButton = floating("👁\nWatch", 0xEE5D4037, 754, v -> {
            closeCard();
            watching = !watching;
            getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("watch_on", watching).apply();
            watchedLast = "";
            showWatch();
            Toast.makeText(this, watching ? "👁 Watch ON: on page 3 the red box shows the rows you haven't ticked yet"
                    : "👁 Watch off", Toast.LENGTH_SHORT).show();
            if (watching) {
                checkPage();
                watchSoon();
            }
        });
        showWatch();
    }

    private void showWatch() {
        if (watchButton == null) return;
        watchButton.setText(watching ? "👁\nOn" : "👁\nWatch");
        watchButton.setContentDescription(watching ? "Watch on" : "Watch off");
        Glass.mode(watchButton, watching, getResources().getDisplayMetrics().density);
    }

    /**
     * A change on the page: the red box looked at again 60 ms later (a burst of changes counts
     * once), at most every 150 ms - on its own, not waiting for the page pill's read.
     */
    private void watchSoon() {
        if (watchQueued || destroyed) return;
        watchQueued = true;
        long since = android.os.SystemClock.uptimeMillis() - lastWatch;
        handler.postDelayed(() -> {
            watchQueued = false;
            lastWatch = android.os.SystemClock.uptimeMillis();
            if (!watching || ticker == null || ticker.isRunning() || deleting()
                    || (booker != null && booker.isRunning())) return;
            // ⚡ ticking: not looked at (each look reads the whole page - after every tick it held ⚡
            // up, 2 s a box on a slower phone, the red box's numbers changing all the while). After
            // the run ⚡'s own look fills the red box the same way, so 👁 stands aside till it ends.
            if (FastTick.busy() || FastTick.looking()) return;
            if (pageKind != PageKind.Kind.TICKING) return; // only on page 3
            watchRows();
        }, Math.max(60, 150 - since));
    }

    /** Page 3 now: the rows not ticked (as Tick numbers them) into the red box, and their names. */
    private void watchRows() {
        List<String> rows = new ArrayList<>();
        int i = 0;
        for (AccessibilityNodeInfo n : Page.nodes(this)) {
            if (!Page.isCheckbox(n)) continue;
            i++;
            if (!n.isChecked()) rows.add(String.valueOf(i));
        }
        String key = String.join(",", rows);
        if (key.equals(watchedLast)) return; // nothing changed since the last look
        watchedLast = key;
        missedBox.show(rows);
        lastMissed = new ArrayList<>(rows);
        try {
            rowNames = readRowNames();
        } catch (RuntimeException e) {
            rowNames = new ArrayList<>();
        }
        ledgerSave();
    }

    // ---- 🗑 Delete (testing): sevak profiles by their numbers, each with its 2 pop-ups --------

    private TextView deleteButton;
    private DeleteRun deleter;

    private boolean deleting() {
        return deleter != null && deleter.isRunning();
    }

    private void showDeleteButton() {
        deleter = new DeleteRun(this, (summary, log) -> {
            // The saved list (who, deleted or not) goes in the report too.
            saveReport(log + "\nSAVED LIST (who to delete, and what became of each)\n"
                    + DeleteLedger.text(DeleteLedger.load(this)) + "\n");
            // Everyone deleted: nothing is left to resume, so the list is emptied (never half-kept).
            if (summary.startsWith("✅")) DeleteLedger.clear(this);
            deleteButton.setText("🗑\nDelete");
            finished(summary);
            if (retrying) {
                rlog("page 1: delete - " + summary.replace('\n', ' '));
                if (summary.startsWith("Stopped")) endRetry("Delete was stopped");
                else handler.postDelayed(this::retryContinuePage1, 150);
            }
        });
        deleter.setProfileListener((who, number, ok, why) -> DeleteLedger.result(this, who, number, ok, why));
        // 🗑 tap (no long press any more): on page 3 (or 2) - back to page 1, delete, forward to
        // page 4; on page 1 - delete there, then forward. Tapped while it runs: stops it.
        deleteButton = floating("🗑\nDelete", 0xEEC62828, 688, v -> {
            closeCard();
            if (deleter.isRunning()) deleter.stop("Stopped");
            else if (retrying) stopGo(); // the trip (back, delete, forward) stops
            else if (!busy()) {
                Toast.makeText(this, "🗑 Delete: back to page 1 if needed, delete, then forward", Toast.LENGTH_SHORT).show();
                deleteNow();
            }
        });
    }

    /** The running Tick was long-pressed: when it ends, the rows it couldn't add are deleted by itself. */
    private boolean tickAuto;

    /**
     * ☑ Tick. Tap (manual): only ticks, and notes who it couldn't add. Long-press (automatic):
     * ticks, then - rows not added - back to page 1, delete them, forward to page 4 by itself.
     * While it runs, either one stops it.
     */
    /** Page 3 was reached with 🤖 Auto on: Tick's automatic trip has started (until page 3 is left). */
    private boolean autoTickDone;

    /** ⚙ Settings → 🤖 Auto flow: "Start ⚡ Fast by itself on page 3" (off until you check it). */
    static final String FAST_BY_ITSELF = "auto_fast_page3";

    private static boolean fastByItself(android.content.SharedPreferences sp) {
        return sp.getBoolean(FAST_BY_ITSELF, false);
    }

    /** Something you (or a trip) started is running: ⚡ by itself then stands aside, never stops it. */
    private boolean othersRunning() {
        return scanning || deleting() || retrying || ticker.isRunning() || clearer.isRunning() || booker.isRunning();
    }

    /**
     * ⚡ ticks page 3 by itself now (🤖 Auto, ▶ Go / 📅 Book past page 2): its switch checked - not
     * in 🧪 test mode (Tick's test trip never presses Confirm; ⚡'s finish would), not when the
     * admin turned ⚡ off. Else ☑ Tick, as it always did.
     */
    private boolean fastTicksPage3() {
        return fastByItself(getSharedPreferences("settings", MODE_PRIVATE)) && !testMode() && !adminBlocks("fast");
    }

    /** What ticks page 3 by itself, said: "⚡ Fast", or "Tick" - and why not ⚡ when its switch is on. */
    private String page3Says() {
        if (fastTicksPage3()) return "⚡ Fast";
        if (!fastByItself(getSharedPreferences("settings", MODE_PRIVATE))) return "Tick";
        return testMode() ? "Tick (🧪 test mode: not ⚡ - a test never books)" : "Tick (⚡ turned off by the admin)";
    }

    /**
     * Page 3 by itself, ⚡'s switch on: ⚡ Fast starts (it says so itself) with all its automation -
     * once the rows are all drawn, if still {@code wanted} then, nothing you started meanwhile and
     * the switch still on. False: Tick starts, as before.
     */
    private boolean fastOnPage3(java.util.function.BooleanSupplier wanted) {
        return fastTicksPage3() && FastTick.autoStart(this, false, () -> wanted.getAsBoolean() && !othersRunning()
                && fastByItself(getSharedPreferences("settings", MODE_PRIVATE)));
    }

    /**
     * 700 ms after page 3 came (Auto on): still page 3 and nothing running - ⚡ Fast starts when
     * "Start ⚡ Fast by itself on page 3" is checked (⚙ Settings), else the automatic Tick.
     */
    private void autoTickStart() {
        android.content.SharedPreferences sp = getSharedPreferences("settings", MODE_PRIVATE);
        boolean fast = fastByItself(sp);
        if (destroyed || !AutoFlow.enabled(this) || adminBlocks("auto")
                || !(sp.getBoolean("auto_start_page3", true) || fast)
                || ticker.isRunning() || clearer.isRunning() || booker.isRunning() || FastTick.busy()
                || deleting() || scanning || retrying || (flow != null && flow.busy())) return;
        PageKind.Kind k;
        try {
            k = PageKind.decide(PageKind.read(this));
        } catch (RuntimeException e) {
            autoTickDone = false;
            return;
        }
        if (k != PageKind.Kind.TICKING) {
            autoTickDone = false; // not page 3 after all: looked at again when it is
            return;
        }
        // ⚡ Fast by itself (its switch on), if 🤖 Auto is still on once the rows are all drawn.
        if (fastOnPage3(() -> AutoFlow.enabled(this) && !adminBlocks("auto"))) return;
        if (fast && !fastTicksPage3()) { // why Tick, not ⚡ (test mode, the admin)
            Toast.makeText(this, "🤖 Page 3: " + page3Says(), Toast.LENGTH_SHORT).show();
            FastTick.autoSay("🤖 Auto on page 3: " + page3Says());
        }
        if (adminBlocks("tick")) return;
        Toast.makeText(this, "🤖 Auto: page 3 - ticking started", Toast.LENGTH_SHORT).show();
        tickTap(true);
    }

    private void tickTap(boolean auto) {
        closeCard();
        if (ticker.isRunning()) {
            ticker.stop("Stopped");
            return;
        }
        if (busy()) return;
        // The badge's last reading: no extra page read before Tick starts.
        PageKind.Kind kind = pageKind;
        if (kind == PageKind.Kind.CALENDAR || kind == PageKind.Kind.SEVAK_LIST) {
            // Only said: Tick still runs (the page may be read wrongly).
            Toast.makeText(this, "📍 This looks like " + kind.title() + " - Tick is for Page 3",
                    Toast.LENGTH_SHORT).show();
        }
        if (auto) {
            Toast.makeText(this, "☑ Tick AUTOMATIC: rows it can't add → back, 🗑 delete, forward by itself",
                    Toast.LENGTH_SHORT).show();
        }
        tickAuto = auto;
        retryUsed = false; // a new booking: its one retry again
        // ...and its own list: nothing of the last booking's delete list (who, deleted or not) is kept.
        tripNumbers = null;
        tripNames = null;
        DeleteLedger.clear(this);
        if (flow != null) flow.holdConfirm(false);
        tickButton.setText(auto ? "■\nStop\nauto" : "■\nStop");
        ticker.start();
    }

    // ---- ▶ Go: the whole booking from the page in front, stoppable and resumable ----------

    private final Runnable goTimeout = () -> {
        if (AutoFlow.goActive) endGo();
    };

    private String goLabel() {
        return AutoFlow.goActive ? "■\nStop" : "▶\nGo";
    }

    /** Anything of Go's run is going on now. */
    private boolean goRunning() {
        return AutoFlow.goActive || pendingTick != null || booker.isRunning() || retrying
                || (flow != null && flow.busy());
    }

    /**
     * ▶ Go: fully automatic from whichever page is open - page 1: Continue; page 2: fill it;
     * page 3: Tick (rows not added: back, delete, forward); page 4: Confirm. It goes on by
     * itself until page 4 is confirmed. Stopped (or something fails): do that step by hand,
     * then ▶ Go again goes on from the page you're on.
     */
    private void startGo() {
        AutoFlow.goActive = true;
        handler.removeCallbacks(goTimeout);
        handler.postDelayed(goTimeout, 4 * 60_000); // never left on by itself for long
        goButton.setText(goLabel());
        PageKind.Facts f = null;
        try {
            f = PageKind.read(this);
        } catch (RuntimeException ignored) {
        }
        if (f != null && PageKind.decide(f) == PageKind.Kind.CONFIRM) {
            AccessibilityNodeInfo c = pressableButton(PageKind::isConfirm);
            if (testMode() || testTrip()) {
                Toast.makeText(this, "🧪 Test: page 4 - Confirm is left for you", Toast.LENGTH_SHORT).show();
            } else if (c != null) {
                press(c);
                Toast.makeText(this, "▶ Go: page 4 - Confirm pressed", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "▶ Go: page 4 but its Confirm is off", Toast.LENGTH_SHORT).show();
            }
            endGo();
            return;
        }
        startSaved();
    }

    /** ■ Stop: everything of Go's run stops - do the step by hand, then ▶ Go goes on from there. */
    private void stopGo() {
        AutoFlow.goActive = false; // first: what stops below doesn't report it as a failure
        cancelLinkedTick();
        if (booker.isRunning()) booker.stop("Stopped");
        if (ticker.isRunning()) ticker.stop("Stopped");
        if (deleting()) deleter.stop("Stopped");
        if (flow != null) flow.cancel();
        fastTripConfirm = false;
        if (retrying) {
            retrying = false;
            testTripEnded();
            saveRetryLog("↻ Retry stopped: ■ Stop on Go");
        }
        endGo();
        Toast.makeText(this, "⏸ Stopped - do this step by hand, then ▶ Go goes on from the page you're on",
                Toast.LENGTH_LONG).show();
    }

    private void endGo() {
        AutoFlow.goActive = false;
        handler.removeCallbacks(goTimeout);
        if (goButton != null) goButton.setText(goLabel());
    }

    private String lastPkg() {
        return lastFacts != null ? lastFacts.pkg
                : getSharedPreferences("settings", MODE_PRIVATE).getString("booking_pkg", "");
    }

    /** You marked page 1 (long-press 🤖) for this app. */
    private boolean page1Locked(String pkg) {
        return pkg != null && !pkg.isEmpty()
                && getSharedPreferences("settings", MODE_PRIVATE).getBoolean("page1_lock_" + pkg, false);
    }

    /**
     * Go got past the slot page: Tick starts 1 s from now - ⚡ Fast when its switch is on (⚙
     * Settings) - tap Go in the gap to cancel it.
     */
    private void tickAfterGo() {
        cancelLinkedTick();
        Toast.makeText(this, "Go done - " + page3Says() + " starts in 1 s", Toast.LENGTH_SHORT).show();
        goButton.setText("⏱\nCancel");
        pendingTick = () -> {
            pendingTick = null;
            goButton.setText(goLabel());
            if (!linkOn() || ticker.isRunning() || clearer.isRunning() || booker.isRunning() || FastTick.busy()) return;
            if (fastOnPage3(this::linkOn)) return; // it reads the page itself: never starts on page 2
            if (fastByItself(getSharedPreferences("settings", MODE_PRIVATE)) && !fastTicksPage3()) {
                FastTick.autoSay("▶ Go past page 2: " + page3Says());
            }
            if (adminBlocks("tick")) return;
            if (stillPage2()) return;
            tickButton.setText("■\nStop");
            ticker.start();
        };
        handler.postDelayed(pendingTick, 1000);
    }

    /** Page 2 still in front: a linked Tick isn't started there (it would untick the declaration). */
    private boolean stillPage2() {
        PageKind.Kind k;
        try {
            k = PageKind.decide(PageKind.read(this));
        } catch (RuntimeException e) {
            return false;
        }
        if (k != PageKind.Kind.CALENDAR) return false;
        Toast.makeText(this, "📍 Still on page 2 - Tick not started", Toast.LENGTH_SHORT).show();
        return true;
    }

    /** Go started on page 3 (Auto on): Tick starts now, no 1 s gap - ⚡ Fast when its switch is on (⚙ Settings). */
    private void tickNow() {
        if (!linkOn() || ticker.isRunning() || clearer.isRunning() || booker.isRunning() || FastTick.busy()) return;
        if (fastOnPage3(this::linkOn)) return;
        if (adminBlocks("tick")) return;
        Toast.makeText(this, "Go: already on page 3 - Tick now", Toast.LENGTH_SHORT).show();
        tickButton.setText("■\nStop");
        ticker.start();
    }

    private void cancelLinkedTick() {
        if (pendingTick == null) return;
        handler.removeCallbacks(pendingTick);
        pendingTick = null;
        goButton.setText(goLabel());
    }

    /**
     * ⚡ Fast pressed: everything else stops first - Tick, Clear, Go / Book, Delete, the retry
     * trip, a Tick waiting to start - and 🤖 Auto is turned off, so nothing starts again by itself
     * while Fast ticks. (Added for FastTick only; nothing above calls it.) True when something was
     * running.
     */
    boolean stopAllForFast() {
        fastFinishGen++; // a ⚡ finish under way (clear, Continue) gives up
        fastTripConfirm = false;
        boolean any = pendingTick != null || retrying || AutoFlow.goActive || deleting()
                || ticker.isRunning() || clearer.isRunning() || booker.isRunning()
                || (flow != null && flow.busy());
        AutoFlow.goActive = false; // first: what stops below doesn't report it as a failure
        cancelLinkedTick();
        if (booker.isRunning()) booker.stop("Stopped");
        if (ticker.isRunning()) ticker.stop("Stopped");
        if (clearer.isRunning()) clearer.stop("Stopped");
        if (deleting()) deleter.stop("Stopped");
        if (flow != null) flow.cancel();
        if (retrying) {
            retrying = false;
            testTripEnded();
            saveRetryLog("↻ Retry stopped: ⚡ Fast pressed");
        }
        endGo();
        if (AutoFlow.enabled(this)) {
            any = true;
            fastOwesAuto = true; // turned back on when the next booking starts (page 1 or 2)
            // Off the way the 🤖 button turns it off.
            getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("auto_flow", false).apply();
            booker.setHandOver(false);
            if (flow != null) flow.clearTickEnded();
        }
        return any;
    }

    // ---- ⚡ finished: the last pop-up cleared, then Continue and Confirm when every box is ticked ----

    /** Bumped when ⚡ starts again or everything is stopped: a finish under way gives up. */
    private int fastFinishGen;

    /**
     * ⚡ ended with every box tried: its pop-ups are cleared (as ✖ Clear does, again while it finds
     * more), then - every box on page 3 still ☑ (a refused row unticks when its pop-up goes) -
     * page 3's Continue is pressed and page 4's Confirm after it. A row not added: nothing is
     * pressed, the red box shows it and 🗑 deletes it. (FastTick only.)
     */
    void fastFinish() {
        int g = ++fastFinishGen;
        // The pop-ups cleared FIRST: a refused sevak's box stays ☑ until its pop-up goes, so a
        // check before clearing would miss it. Then: every box ☑ - page 3's Continue, page 4's
        // Confirm; a box not ☑ - back, deleted, forward to page 4 and Confirm (fully automatic).
        Toast.makeText(this, "⚡ Ticked - clearing the pop-ups, then checking", Toast.LENGTH_SHORT).show();
        FastTick.finishStart();
        fastClear(g, 0, () -> fastCheck(g, 0, true));
    }

    private boolean fastFinishGone(int g) {
        return g != fastFinishGen || destroyed || License.stopped(this) || deleting() || retrying || ticker.isRunning()
                || booker.isRunning() || FastTick.busy();
    }

    /** The pop-ups cleared (as ✖ Clear does, again while it finds more), then {@code then}. */
    private void fastClear(int g, int round, Runnable then) {
        if (fastFinishGone(g)) return;
        if (clearer.isRunning()) {
            handler.postDelayed(() -> fastClear(g, round, then), 150);
            return;
        }
        clearButton.setText("■\nStop");
        FastTick.note("clearing the pop-ups (round " + (round + 1) + ")");
        clearer.clearNow();
        long until = android.os.SystemClock.uptimeMillis() + 15000;
        Runnable[] look = new Runnable[1];
        look[0] = () -> {
            if (fastFinishGone(g)) return;
            if (clearer.isRunning() && android.os.SystemClock.uptimeMillis() < until) {
                handler.postDelayed(look[0], 40); // looked at often: on at once when Clear ends
                return;
            }
            if (clearer.isRunning()) clearer.stop("Stopped");
            // One cleared: another may be under it (pop-ups that came one after another) - again.
            FastTick.note("Clear: " + lastSummary.replace('\n', ' '));
            if (lastSummary.startsWith("Pop-ups cleared") && round < 5) {
                handler.postDelayed(() -> fastClear(g, round + 1, then), 100);
                return;
            }
            // The page unticks a refused row the moment its pop-up goes (Tick sees it ☐ at once):
            // a short wait, and page 3 read twice 150 ms apart.
            handler.postDelayed(then, 150);
        };
        handler.postDelayed(look[0], 40);
    }

    /** Page 3 read (twice, a moment apart): every box ☑ - Continue; else (pop-ups cleared) the trip. */
    private void fastCheck(int g, int read, boolean cleared) {
        if (fastFinishGone(g)) return;
        PageKind.Kind k;
        try {
            k = PageKind.decide(PageKind.read(this));
        } catch (RuntimeException e) {
            k = PageKind.Kind.OTHER;
        }
        if (k != PageKind.Kind.TICKING) {
            Toast.makeText(this, "⚡ Not page 3 any more - nothing pressed", Toast.LENGTH_SHORT).show();
            return;
        }
        int boxes = 0;
        List<String> empty = new ArrayList<>();
        for (AccessibilityNodeInfo n : Page.nodes(this)) {
            if (!Page.isCheckbox(n)) continue;
            boxes++;
            if (!n.isChecked()) empty.add(String.valueOf(boxes));
        }
        if (boxes == 0) return;
        if (!empty.isEmpty() && !cleared) {
            Toast.makeText(this, "⚡ Row " + String.join(", ", empty) + " not ticked - clearing the pop-ups first",
                    Toast.LENGTH_SHORT).show();
            fastClear(g, 0, () -> fastCheck(g, 0, true));
            return;
        }
        if (read == 0) {
            handler.postDelayed(() -> fastCheck(g, 1, cleared), 150);
            return;
        }
        if (!empty.isEmpty()) {
            FastTick.note("decided: row " + String.join(", ", empty) + " not added - back to delete");
            fastTrip(g, empty);
            return;
        }
        FastTick.note("decided: every box ☑ - Continue");
        fastContinue(g, android.os.SystemClock.uptimeMillis() + 3000, cleared);
    }

    private void fastContinue(int g, long until, boolean cleared) {
        if (fastFinishGone(g)) return;
        AccessibilityNodeInfo c = pressableButton(PageKind::isContinue);
        if (c == null) {
            if (android.os.SystemClock.uptimeMillis() < until) {
                handler.postDelayed(() -> fastContinue(g, until, cleared), 150);
            } else if (!cleared) {
                // Continue off with every box ☑: a refused row may still read ☑ behind its pop-up.
                Toast.makeText(this, "⚡ Continue is off - clearing the pop-ups", Toast.LENGTH_SHORT).show();
                fastClear(g, 0, () -> fastCheck(g, 0, true));
            } else {
                Toast.makeText(this, "⚡ All ticked, but Continue stayed off - press it yourself", Toast.LENGTH_LONG).show();
            }
            return;
        }
        String pkg = c.getPackageName() == null ? "" : c.getPackageName().toString();
        if (flow != null) flow.confirmAfterFast(pkg); // page 4's Confirm pressed the moment it comes
        press(c);
        FastTick.note("Continue pressed");
        Toast.makeText(this, "⚡ All ticked - Continue pressed, Confirm next", Toast.LENGTH_SHORT).show();
        fastAfterContinue(g, android.os.SystemClock.uptimeMillis(), cleared);
    }

    /** Up to 2.5 s for page 3 to go; still there: the pop-ups cleared and looked at again (once). */
    private void fastAfterContinue(int g, long since, boolean cleared) {
        handler.postDelayed(() -> {
            if (fastFinishGone(g)) return;
            PageKind.Kind k;
            try {
                k = PageKind.decide(PageKind.read(this));
            } catch (RuntimeException e) {
                k = PageKind.Kind.OTHER;
            }
            if (k != PageKind.Kind.TICKING) return; // moved on: Confirm is waited for on page 4
            if (android.os.SystemClock.uptimeMillis() - since < 2500) {
                fastAfterContinue(g, since, cleared);
                return;
            }
            if (!cleared) {
                Toast.makeText(this, "⚡ Continue didn't move on - clearing the pop-ups", Toast.LENGTH_SHORT).show();
                fastClear(g, 0, () -> fastCheck(g, 0, true));
            } else {
                Toast.makeText(this, "⚡ Continue didn't move on - over to you", Toast.LENGTH_LONG).show();
            }
        }, 150);
    }

    /** ⚡'s trip: the trip back will press page 4's Confirm also with 🤖 Auto off. */
    private boolean fastTripConfirm;

    /** Rows not added after ⚡ (pop-ups cleared): noted, then back, deleted, forward, Confirm. */
    private void fastTrip(int g, List<String> rows) {
        if (fastFinishGone(g)) return;
        FastTick.stopWatchNow(); // its look at page 3 must not note the rows again after the trip takes them
        missedBox.show(rows);
        lastMissed = new ArrayList<>(rows);
        watchedLast = String.join(",", rows);
        try {
            rowNames = readRowNames();
        } catch (RuntimeException e) {
            rowNames = new ArrayList<>();
        }
        ledgerSave();
        Toast.makeText(this, "⚡ Not added: row " + String.join(", ", rows) + " - back, delete, forward",
                Toast.LENGTH_SHORT).show();
        deleteNow(true); // Confirm also with Auto off - only for this trip, once it really starts
    }

    /** What Auto and Delete hold now, and the trip's steps so far - for ⚡'s long-press copy. (FastTick only.) */
    String fastState() {
        StringBuilder b = new StringBuilder();
        b.append("🤖 Auto on: ").append(AutoFlow.enabled(this))
                .append(" · Go running: ").append(AutoFlow.goActive)
                .append(" · ⚡ owes Auto: ").append(fastOwesAuto).append('\n');
        b.append("auto-start Tick on page 3: ")
                .append(getSharedPreferences("settings", MODE_PRIVATE).getBoolean("auto_start_page3", true))
                .append(" · ⚡ Fast by itself on page 3: ").append(fastByItself(getSharedPreferences("settings", MODE_PRIVATE)))
                .append(" · test mode: ").append(testMode()).append('\n');
        b.append("page (badge): ").append(pageKind == null ? "?" : pageKind.title()).append('\n');
        b.append("Tick running: ").append(ticker != null && ticker.isRunning())
                .append(" · Delete running: ").append(deleting())
                .append(" · trip running: ").append(retrying)
                .append(" · Auto busy (Back/Continue): ").append(flow != null && flow.busy()).append('\n');
        b.append("Tick running as automatic: ").append(tickAuto)
                .append(" · this booking's retry used: ").append(retryUsed).append('\n');
        b.append("rows not added (red box): ").append(lastMissed)
                .append(" · names: ").append(rowNames).append('\n');
        b.append("trip's numbers: ").append(tripNumbers).append(" · names: ").append(tripNames).append('\n');
        b.append("last result: ").append(lastSummary.replace('\n', ' ')).append('\n');
        b.append("\nSAVED DELETE LIST\n");
        try {
            b.append(DeleteLedger.text(DeleteLedger.load(this))).append('\n');
        } catch (RuntimeException e) {
            b.append("(not readable: ").append(e).append(")\n");
        }
        b.append("\nTRIP STEPS NOT SAVED YET\n").append(retryLog.length() == 0 ? "(none)\n" : retryLog.toString());
        return b.toString();
    }

    /** ⚡ turned 🤖 Auto off: it is owed back (turned on again on page 1 or 2). (FastTick only.) */
    private boolean fastOwesAuto;

    boolean fastOwesAuto() {
        return fastOwesAuto;
    }

    /**
     * 🤖 Auto back on, the way the 🤖 button turns it on - called by FastTick when page 1 or 2 is
     * reached after ⚡ (the next booking, or Delete's trip back): there Auto does nothing by
     * itself, so nothing is pressed by surprise. Not when you turned it on yourself meanwhile.
     */
    void fastAutoBack() {
        if (!fastOwesAuto) return;
        fastOwesAuto = false;
        if (AutoFlow.enabled(this)) return;
        getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("auto_flow", true).apply();
        booker.setHandOver(true);
        if (flow != null) flow.clearTickEnded();
        Toast.makeText(this, "🤖 Auto back ON (⚡ had turned it off)", Toast.LENGTH_SHORT).show();
    }

    /** ⚡ Fast started: a new booking's ticking, the lists reset as ☑ Tick does. (Used by FastTick only.) */
    void fastStarted() {
        fastFinishGen++; // the last ⚡'s finish (clear, Continue) never runs into this one
        fastTripConfirm = false;
        retryUsed = false;
        tripNumbers = null;
        tripNames = null;
        DeleteLedger.clear(this);
        lastMissed = new ArrayList<>();
        rowNames = new ArrayList<>();
        watchedLast = "";
        if (missedBox != null) missedBox.hide();
        if (flow != null) flow.holdConfirm(false);
    }

    /**
     * ⚡ Fast's look at page 3 after its run: the rows not ☑ into the red box and the saved delete
     * list, exactly as 👁 Watch does - 🗑 Delete then deletes them as before. False when Delete,
     * Tick or the retry trip is running (Fast's look then stops). (Used by FastTick only.)
     */
    boolean fastRows(List<String> rows) {
        if (destroyed || deleting() || ticker.isRunning() || retrying) return false;
        String key = String.join(",", rows);
        if (key.equals(watchedLast)) return true; // nothing changed since the last look
        // Only on page 3: the page is read fresh (not the badge, it can lag) before anything is
        // noted. Page 2's declaration box or page 4's rows never go to the list - the list noted
        // last on page 3 is kept, and Fast's look ends.
        PageKind.Kind kind;
        try {
            kind = PageKind.decide(PageKind.read(this));
        } catch (RuntimeException e) {
            return true; // not readable this time: nothing noted, looked at again 0.5 s later
        }
        if (kind != PageKind.Kind.TICKING) return false;
        watchedLast = key;
        missedBox.show(rows);
        lastMissed = new ArrayList<>(rows);
        try {
            rowNames = readRowNames();
        } catch (RuntimeException e) {
            rowNames = new ArrayList<>();
        }
        ledgerSave();
        return true;
    }

    // ---- which round buttons are on the screen (chosen in the app) ---------------------

    /** The round buttons by name, in their order down the screen. */
    private View[] shownButtons() {
        return new View[] {button, tickButton, clearButton, bookButton, goButton, autoButton, reportButton, deleteButton, watchButton};
    }

    /** Down the screen from one round button to the next: 56 dp button + 20 dp gap. */
    private static final int BUTTON_STEP = 76;

    static final String[] SHOWN_KEYS = {"scan", "tick", "clear", "book", "go", "auto", "report", "delete", "watch"};
    /** Each one's name, icon and colour, as its round button has them (the app's ⚙ Settings shows them). */
    static final String[] SHOWN_NAMES = {"Scan", "Tick", "Clear", "Book", "Go", "Auto", "Report", "Delete", "Watch"};
    static final String[] SHOWN_ICONS = {"🔍", "☑", "✖", "📅", "▶", "🤖", "📋", "🗑", "👁"};
    static final int[] SHOWN_COLOURS = {0x2E7D32, 0x6A2C91, 0xE65100, 0x1565C0, 0x00897B, 0x37474F, 0x455A64, 0xC62828, 0x5D4037};

    /** Shown until you choose otherwise: only ☑ Tick, 🤖 Auto and 🗑 Delete (the others are in Settings). */
    static boolean shownDefault(String key) {
        return key.equals("tick") || key.equals("auto") || key.equals("delete");
    }

    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener shownListener =
            (sp, key) -> Safe.run("settings", () -> shownChanged(key));

    private void shownChanged(String key) {
        if ("show_fast".equals(key) || FastTick.SHOW_ALL.equals(key)) {
            FastTick.applyAdmin(this); // ⚡ or ⚡⚡ shown / hidden from ⚙ Settings
        } else if (key != null && key.startsWith("show_")) {
            applyShown();
            checkPage();
        } else if ("test_mode".equals(key)) {
            applyShown();
            checkPage(); // the badge's 🧪 TEST
        } else if ("auto_flow".equals(key)) {
            showAuto();
            checkPage(); // the badge's "· auto", and a page already ready goes on
        }
    }

    /** Shows the chosen buttons (all, until you choose), stacked down the left edge in order. */
    private void applyShown() {
        android.content.SharedPreferences sp = getSharedPreferences("settings", MODE_PRIVATE);
        View[] views = shownButtons();
        // As far apart as the screen allows (up to 20 dp between): every shown button fits, any phone.
        int shown = 0;
        for (int i = 0; i < views.length; i++) {
            if (views[i] == null || !sp.getBoolean("show_" + SHOWN_KEYS[i], shownDefault(SHOWN_KEYS[i]))) continue;
            if (License.buttonOff(this, SHOWN_KEYS[i]) || License.stopped(this)) continue; // hidden by the admin
            shown++;
        }
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int screenDp = Math.round(dm.heightPixels / dm.density);
        // Bottom right, where the thumb reaches when the phone is held: the first button lowest, the
        // others stacked up above it (as far apart as the screen allows).
        int bottomMargin = 128; // dp: above the navigation bar and the thumb's rest
        int step = shown <= 1 ? BUTTON_STEP
                : Math.max(58, Math.min(BUTTON_STEP, (screenDp - bottomMargin - 56 - 60) / (shown - 1)));
        int x = dm.widthPixels - dp(56) - dp(14);
        int k = 0;
        for (int i = 0; i < views.length; i++) {
            View v = views[i];
            if (v == null) continue;
            boolean on = sp.getBoolean("show_" + SHOWN_KEYS[i], shownDefault(SHOWN_KEYS[i]));
            // The admin turned this button off, or stopped the whole phone: it goes.
            if (License.buttonOff(this, SHOWN_KEYS[i]) || License.stopped(this)) on = false;
            // 🗑 only in test mode: no stray tap can delete.
            v.setVisibility(on ? View.VISIBLE : View.GONE);
            try {
                WindowManager.LayoutParams lp = (WindowManager.LayoutParams) v.getLayoutParams();
                // A hidden button's window lets every touch through to the page under it.
                if (on) {
                    lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                    lp.x = x;
                    lp.y = dm.heightPixels - dp(56) - dp(bottomMargin) - dp(step) * k;
                } else {
                    lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                }
                windowManager.updateViewLayout(v, lp);
            } catch (RuntimeException ignored) {
            }
            if (on) k++;
        }
    }

    // ---- the last run's result: kept for the 📋 Report button, not shown by itself ----

    private String lastSummary = "";
    private TextView reportButton;

    /** A run ended: its result is kept (📋 Report shows it), only its first line is said. */
    private void finished(String summary) {
        lastSummary = summary;
        String[] lines = summary.split("\n");
        String head = lines[0] + (lines.length > 1 ? " · " + lines[1] : "");
        Toast.makeText(this, head + " - 📋 Report for more", Toast.LENGTH_SHORT).show();
    }

    private void showReportButton() {
        reportButton = floating("📋\nReport", 0xEE455A64, 490, v -> {
            if (card != null) {
                closeCard();
                return;
            }
            showCard(lastSummary.isEmpty() ? "No run yet - Tick, Clear, Book or Go first." : lastSummary);
        });
    }

    /** Choices saved for Go (an option or a date). */
    private boolean hasSavedPlan() {
        android.content.SharedPreferences p = getSharedPreferences("settings", MODE_PRIVATE);
        Booker.Plan saved = new Booker.Plan();
        Booker.loadPicks(p, saved);
        return saved.hasPick() || !p.getString("book_date", "").isEmpty();
    }

    /** Starts Book with the choices saved in its form; with none saved, opens the form. */
    private void startSaved() {
        android.content.SharedPreferences prefs = getSharedPreferences("settings", MODE_PRIVATE);
        Booker.Plan plan = new Booker.Plan();
        Booker.loadPicks(prefs, plan);
        plan.radio = prefs.getString("book_radio", "");
        String d = prefs.getString("book_date", "");
        if (!d.isEmpty() && !Booker.parseDate(d, plan)) d = "";
        if (!plan.hasPick() && d.isEmpty()) {
            endGo();
            Toast.makeText(this, "Nothing chosen yet - choose in Book first", Toast.LENGTH_SHORT).show();
            Booker.options(this, handler, this::askBooking);
            return;
        }
        Toast.makeText(this, "Go: " + plan.picksText() + (d.isEmpty() || !plan.hasPick() ? "" : " · ") + d
                + (plan.radio.isEmpty() ? "" : " · " + plan.radio), Toast.LENGTH_SHORT).show();
        goButton.setText(AutoFlow.goActive ? goLabel() : "■\nStop");
        cancelLinkedTick();
        if (!retrying) {
            retryUsed = false; // a new booking: its one retry again
            if (flow != null) flow.holdConfirm(false);
        }
        booker.setHandOver(linkOn() || retrying);
        // One read of the page for Go's checks (page 3, page 1) - Go isn't held up by a second.
        PageKind.Facts goFacts = null;
        if (!retrying) {
            try {
                goFacts = PageKind.read(this);
            } catch (RuntimeException ignored) {
            }
        }
        // Go on page 3 with every box ticked already: only its Continue is left.
        if (!retrying) {
            PageKind.Facts f3 = goFacts;
            // Empty boxes: Tick ticks them (it clears each pop-up) - with 🤖 on or off.
            if (f3 != null && PageKind.decide(f3) == PageKind.Kind.TICKING && f3.empty() > 0 && !f3.contOn) {
                goButton.setText(goLabel());
                Toast.makeText(this, "Go: already on page 3 - Tick", Toast.LENGTH_SHORT).show();
                tickButton.setText("■\nStop");
                ticker.start();
                return;
            }
            if (f3 != null && PageKind.decide(f3) == PageKind.Kind.TICKING && f3.empty() == 0 && f3.contOn) {
                AccessibilityNodeInfo c3 = pressableButton(PageKind::isContinue);
                goButton.setText(goLabel());
                if (c3 != null) {
                    if (linkOn() && flow != null && !testTrip()) {
                        flow.watchConfirm(c3.getPackageName() == null ? "" : c3.getPackageName().toString());
                    }
                    press(c3);
                    Toast.makeText(this, "Go: page 3 is all ticked - Continue pressed", Toast.LENGTH_SHORT).show();
                }
                return;
            }
        }
        // Go on page 1: its Continue first, then page 2 is filled the moment it shows.
        if (!retrying && onPage1(goFacts)) {
            AccessibilityNodeInfo c = pressableButton(PageKind::isContinue);
            if (c == null) {
                endGo();
                Toast.makeText(this, "Go: on page 1 but its Continue is off", Toast.LENGTH_SHORT).show();
                return;
            }
            Toast.makeText(this, "Go: page 1 - Continue, then page 2", Toast.LENGTH_SHORT).show();
            press(c);
            boolean go = AutoFlow.goActive;
            awaitPage(PageKind.Kind.CALENDAR, 6000, ok -> {
                if (go && !AutoFlow.goActive) return; // ■ Stop meanwhile
                if (!ok) {
                    endGo();
                    Toast.makeText(this, "Go: page 2 didn't come after page 1's Continue", Toast.LENGTH_SHORT).show();
                    return;
                }
                booker.start(plan);
            });
            return;
        }
        booker.start(plan);
    }

    /** Page 1 open now: the page kept as the one before page 2, or the booking app's page with only a Continue. */
    private boolean onPage1(PageKind.Facts f) {
        if (f == null) return false;
        try {
            PageKind.Kind k = kindOf(f);
            if (k == PageKind.Kind.SEVAK_LIST || PageKind.isPage1(f.texts)) return true;
            String booking = getSharedPreferences("settings", MODE_PRIVATE).getString("booking_pkg", "");
            return k == PageKind.Kind.OTHER && f.cont && f.boxes == 0 && f.days == 0 && f.dropdowns == 0
                    && !booking.isEmpty() && booking.equals(f.pkg) && SevakDeleter.cards(this).size() > 0;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Up to {@code ms} (looked at every 60 ms) for a page of this kind, then {@code then}. */
    private void awaitPage(PageKind.Kind want, long ms, java.util.function.Consumer<Boolean> then) {
        long until = android.os.SystemClock.uptimeMillis() + ms;
        Runnable[] look = new Runnable[1];
        look[0] = () -> {
            if (destroyed) return;
            boolean ok;
            try {
                ok = PageKind.decide(PageKind.read(this)) == want;
            } catch (RuntimeException e) {
                ok = false;
            }
            if (ok || android.os.SystemClock.uptimeMillis() >= until) then.accept(ok);
            else handler.postDelayed(look[0], 60);
        };
        handler.post(look[0]);
    }

    // ---- Retry once after rows Tick missed: delete them on page 1, then pages 2 → 3 → 4 ----

    /** The rows the last Tick run didn't add (as Tick numbers them). */
    private List<String> lastMissed = new ArrayList<>();
    /** This booking's one retry is used (Tick missing rows again leaves it on page 3). */
    private boolean retryUsed;
    /** The retry runs: delete on page 1, Continue, page 2's checkbox, page 3's Tick. */
    private boolean retrying;

    /**
     * Rows Tick didn't add are taken back to page 1, deleted and retried: when 🤖 Auto is ON (that is
     * what Auto mode is for), or when the Settings chip asks for it with Auto off.
     */
    private boolean retryOn() {
        return AutoFlow.enabled(this)
                || getSharedPreferences("settings", MODE_PRIVATE).getBoolean("auto_delete_missed", false);
    }

    /** Back on page 1 for rows Tick missed: delete them (numbered as after each delete), then Continue. */
    // Test mode (set in the app): the numbers to delete on the trip instead of the rows not
    // added - "0" deletes none - and after any Tick run (all ticked too) the trip runs once.

    /** This trip is a test (Confirm never pressed): set when it starts, kept until a new booking. */
    private boolean testTrip() {
        return flow != null && flow.confirmHeld();
    }

    private boolean testMode() {
        return getSharedPreferences("settings", MODE_PRIVATE).getBoolean("test_mode", false);
    }

    /** Test mode's numbers ("0": none - only the trip back and forward). */
    private List<Integer> testNumbers() {
        return DeleteRun.parse(getSharedPreferences("settings", MODE_PRIVATE).getString("test_delete", "0"));
    }

    /** The numbers the next trip deletes (null: the rows Tick didn't add), and their names (null: by number). */
    private List<Integer> tripNumbers;
    private List<String> tripNames;

    /** Page 3's sevak name on each row (in checkbox order), read when Tick ended. */
    private List<String> rowNames = new ArrayList<>();

    /** The rows Tick didn't add, as numbers to delete one after another, with page 3's names. */
    private static final class Missed {
        final List<Integer> numbers = new ArrayList<>();
        final List<String> names = new ArrayList<>();
    }

    /**
     * The rows the last Tick didn't add - taken once: deleted, they are forgotten (a later 🗑
     * never deletes the same numbers again, now other people).
     */
    private Missed takeMissed() {
        Missed fromTick = takeFromTick();
        if (!fromTick.numbers.isEmpty()) return fromTick;
        // Nothing new from Tick: the people still to delete in the saved list (a delete that stopped
        // or failed half way) - by their names; a number kept from before may be someone else now.
        Missed m = new Missed();
        List<DeleteLedger.Entry> todo = DeleteLedger.todo(DeleteLedger.load(this));
        for (DeleteLedger.Entry e : todo) {
            m.numbers.add(Math.max(1, e.row));
            m.names.add(e.name);
        }
        return m;
    }

    private String nothingToDelete() {
        int hand = DeleteLedger.byHand(DeleteLedger.load(this)).size();
        return "🗑 Nothing to delete - the last Tick added every row"
                + (hand == 0 ? "" : " (" + hand + " row(s) with no readable name are left for you - Settings → 🗑 Delete list)");
    }

    /** Page 3 rows and names -> the ledger (also what the red box shows): who is to be deleted, saved. */
    private void ledgerSave() {
        List<Integer> nums = new ArrayList<>();
        List<String> names = new ArrayList<>();
        List<Integer> rows = new ArrayList<>();
        int unknown = 0;
        for (String r : lastMissed) {
            try {
                rows.add(Integer.parseInt(r.trim()));
            } catch (NumberFormatException e) {
                unknown++;
            }
        }
        java.util.Collections.sort(rows);
        for (int row : rows) {
            nums.add(row);
            String n = row - 1 < rowNames.size() ? rowNames.get(row - 1) : "";
            names.add(n == null ? "" : n);
        }
        for (int i = 0; i < unknown; i++) { // a box that never came on screen: left for you
            nums.add(-1);
            names.add("");
        }
        DeleteLedger.saveMissed(this, nums, names);
    }

    private Missed takeFromTick() {
        Missed m = new Missed();
        m.numbers.addAll(MissedBox.afterRemoving(lastMissed));
        List<Integer> rows = new ArrayList<>();
        for (String r : lastMissed) {
            try {
                rows.add(Integer.parseInt(r.trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        java.util.Collections.sort(rows);
        for (int row : rows) {
            String n = row - 1 < rowNames.size() ? rowNames.get(row - 1) : "";
            m.names.add(n == null || n.isEmpty() ? null : n);
        }
        lastMissed = new ArrayList<>();
        rowNames = new ArrayList<>();
        watchedLast = ""; // 👁 Watch fills the red box again on page 3
        return m;
    }



    /** Each checkbox's row (page order): the first word-like text around it that isn't a label word. */
    private List<String> readRowNames() {
        List<String> out = new ArrayList<>();
        for (AccessibilityNodeInfo n : Page.nodes(this)) {
            if (!Page.isCheckbox(n)) continue;
            String name = "";
            AccessibilityNodeInfo a = n.getParent();
            // Only the row's own box: climbing stops where another checkbox (another row) is inside.
            for (int up = 0; up < 4 && a != null && name.isEmpty(); up++, a = a.getParent()) {
                if (checkboxesIn(a, 0) > 1) break;
                name = firstName(a, 0);
            }
            out.add(name);
        }
        // (Two rows with the same name keep their names: the delete checks the card at the number
        // has that name, and stops - never deletes blind - when two cards have it.)
        return out;
    }

    private static int checkboxesIn(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 6) return 0;
        int c = Page.isCheckbox(n) ? 1 : 0;
        for (int i = 0; i < n.getChildCount() && c < 2; i++) c += checkboxesIn(n.getChild(i), depth + 1);
        return c;
    }

    private static String firstName(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 3) return "";
        String l = Page.label(n);
        if (DeleteRun.looksLikeName(l) && !Page.isCheckbox(n)) return l;
        for (int i = 0; i < n.getChildCount(); i++) {
            String c = firstName(n.getChild(i), depth + 1);
            if (!c.isEmpty()) return c;
        }
        return "";
    }

    /**
     * 🗑 tapped (manual): on page 1 - the rows the last Tick didn't add (test mode: its numbers)
     * are deleted right here, nothing else pressed. On page 2 / 3 - you're told to go back first
     * (test mode: the trip). Long-press is the automatic trip.
     */
    private void deleteTap() {
        PageKind.Kind k;
        try {
            k = PageKind.decide(PageKind.read(this));
        } catch (RuntimeException e) {
            k = PageKind.Kind.OTHER;
        }
        boolean inBooking = k == PageKind.Kind.CALENDAR || k == PageKind.Kind.TICKING || k == PageKind.Kind.CONFIRM;
        if (!inBooking) {
            deleteHere();
        } else if (testMode()) {
            deleteNow();
        } else {
            Toast.makeText(this, "🗑 Go back to page 1 and tap 🗑 there - or long-press 🗑 for the automatic trip",
                    Toast.LENGTH_LONG).show();
        }
    }

    /** 🗑 Delete: the trip now - test mode's numbers, else the rows the last Tick didn't add. */
    private void deleteNow() {
        deleteNow(false);
    }

    /**
     * {@code fast}: ⚡'s trip - page 4's Confirm is pressed also with 🤖 Auto off. Any other trip
     * (🗑, a long-pressed Tick) leaves Confirm to Auto, as before ⚡ could do it.
     */
    private void deleteNow(boolean fast) {
        if (flow == null) return;
        if (adminBlocks("delete")) {
            Toast.makeText(this, License.stopped(this) ? License.adminMessage(this)
                    : "🗑 Delete is turned off by the admin - not going back", Toast.LENGTH_LONG).show();
            return;
        }
        if (flow.busy()) {
            // Never a silent stop: said, and in the report.
            Toast.makeText(this, "🗑 Not going back: a Back or Continue is still going - tap 🗑 again in a moment",
                    Toast.LENGTH_LONG).show();
            rlog("🗑 not going back: Auto was still busy with a Back / Continue");
            saveRetryLog("↩ Trip not started: Auto was busy");
            return;
        }
        // Which page first: it can read as nothing for a moment (a pop-up cover, a page redrawing) -
        // that is never taken for page 1.
        whenPageKnown(android.os.SystemClock.uptimeMillis() + 3000, k -> deleteNowOn(k, fast));
    }

    /** The page in front, waiting up to the time given while it reads as nothing. */
    private void whenPageKnown(long until, java.util.function.Consumer<PageKind.Kind> then) {
        PageKind.Facts f = null;
        PageKind.Kind k;
        try {
            f = PageKind.read(this);
            k = PageKind.decide(f);
        } catch (RuntimeException e) {
            k = PageKind.Kind.OTHER;
        }
        if (k == PageKind.Kind.OTHER && onPage1(f)) k = PageKind.Kind.SEVAK_LIST;
        if (k != PageKind.Kind.OTHER || android.os.SystemClock.uptimeMillis() >= until) {
            then.accept(k);
            return;
        }
        handler.postDelayed(() -> whenPageKnown(until, then), 120);
    }

    private void deleteNowOn(PageKind.Kind k, boolean fast) {
        boolean test = testMode();
        if (k == PageKind.Kind.OTHER || k == PageKind.Kind.CONFIRM) {
            Toast.makeText(this, "🗑 Couldn't tell which page this is (" + k.title() + ") - not going back. "
                    + "Open page 3 or page 1 and tap 🗑 again", Toast.LENGTH_LONG).show();
            rlog("🗑 not going back: the page read as " + k.title() + " for 3 s");
            saveRetryLog("↩ Trip not started: page not known");
            return; // nothing was taken: the list of who to delete is still there
        }
        Missed m = test ? null : takeMissed();
        List<Integer> numbers = test ? testNumbers() : m.numbers;
        if (!test && numbers.isEmpty()) {
            Toast.makeText(this, nothingToDelete(), Toast.LENGTH_SHORT).show();
            return;
        }
        retryUsed = false;
        tripNumbers = numbers;
        tripNames = test ? null : m.names;
        // Set only here, as a trip really starts: ⚡'s trip yes, any other no - a refused ⚡ trip
        // never leaves it on for a later 🗑 trip (pressed at page 3's Continue, then cleared).
        fastTripConfirm = fast && !test;
        flow.holdConfirm(test); // a test trip never presses Confirm
        rlog("🗑 trip: " + k.title() + " - " + (numbers.isEmpty() ? "no delete" : "delete " + numbers
                + (tripNames == null ? "" : " " + tripNames)));
        if (k == PageKind.Kind.TICKING || k == PageKind.Kind.CALENDAR) {
            Toast.makeText(this, "↻ " + (numbers.isEmpty() ? "No delete" : "Delete " + numbers)
                    + ": back to page 1, then forward", Toast.LENGTH_SHORT).show();
            flow.backForRetry(testMode() ? "Test mode" : "Delete"); // page 1 reached: startRetry goes on
        } else {
            startRetry(); // on page 1 already
        }
    }

    /**
     * Long press on 🗑: only delete, here on page 1 - test mode's numbers, else the rows the
     * last Tick didn't add - no Back before, no Continue after.
     */
    private void deleteHere() {
        boolean test = testMode();
        Missed m = test ? null : takeMissed();
        List<Integer> numbers = test ? testNumbers() : m.numbers;
        if (numbers.isEmpty()) {
            Toast.makeText(this, test ? "🗑 Test mode's numbers are 0 - nothing to delete"
                    : nothingToDelete(), Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, "🗑 Deleting " + numbers + " here only (no Continue after)", Toast.LENGTH_SHORT).show();
        retrying = false;
        deleteButton.setText("■\nStop");
        deleter.start(numbers, test ? null : m.names);
    }

    /** Tick ended: in test mode the trip runs once whatever was ticked (AutoFlow goes back). */
    private boolean testTripAfterTick() {
        if (!testMode()) return false;
        if (retryUsed) {
            Toast.makeText(this, "🧪 Test trip not started - one already ran for this booking (press Tick or Go to start a new one)",
                    Toast.LENGTH_LONG).show();
            return false;
        }
        tripNumbers = testNumbers();
        tripNames = null;
        if (flow != null) flow.holdConfirm(true); // a test never books
        // One test trip, then test mode is off - when the trip ends (🗑 stays to stop it meanwhile).
        autoTestTrip = true;
        Toast.makeText(this, "🧪 Test trip " + (tripNumbers.isEmpty() ? "(no delete)" : "deleting " + tripNumbers)
                + " - test mode turns off when it ends", Toast.LENGTH_LONG).show();
        return true;
    }

    private void startRetry() {
        boolean given = tripNumbers != null;
        List<Integer> numbers;
        List<String> expect;
        if (given) {
            numbers = tripNumbers;
            expect = tripNames;
        } else {
            if (deleting() || !retryOn() || retryUsed || lastMissed.isEmpty()) {
                tripNumbers = null;
                testTripEnded();
                checkPage();
                return;
            }
            Missed m = takeMissed();
            numbers = m.numbers;
            expect = m.names;
        }
        tripNumbers = null;
        tripNames = null;
        if (deleting() || !given && numbers.isEmpty()) {
            testTripEnded();
            checkPage();
            return;
        }
        retryUsed = true;
        retrying = true;
        if (numbers.isEmpty()) {
            Toast.makeText(this, "↻ Nothing deleted - Continue, page 2's checkbox, page 3", Toast.LENGTH_SHORT).show();
            retryContinuePage1();
            return;
        }
        Toast.makeText(this, "🗑 Deleting " + numbers + ", then Continue", Toast.LENGTH_SHORT).show();
        deleteButton.setText("■\nStop");
        deleter.start(numbers, expect);
    }

    /** The automatic test trip runs: test mode turns off when it ends. */
    private boolean autoTestTrip;

    private void testTripEnded() {
        if (!autoTestTrip) return;
        autoTestTrip = false;
        getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("test_mode", false).apply();
        Toast.makeText(this, "🧪 Test trip done - test mode is off", Toast.LENGTH_SHORT).show();
    }

    /** Tick ended in test mode with Auto off: on page 3, the test trip now (back, delete, forward). */
    private void startTestTripNow() {
        boolean running = scanning || deleting() || pendingTick != null || ticker.isRunning()
                || clearer.isRunning() || booker.isRunning();
        if (flow == null || flow.busy() || retrying || running) {
            Toast.makeText(this, "🧪 Test trip not started - something else was running", Toast.LENGTH_SHORT).show();
            testTripEnded();
            return;
        }
        PageKind.Kind k;
        try {
            k = PageKind.decide(PageKind.read(this));
        } catch (RuntimeException e) {
            return;
        }
        if (k != PageKind.Kind.TICKING) {
            Toast.makeText(this, "🧪 Test trip not started - this doesn't read as page 3 (" + k.title() + ")",
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (!testTripAfterTick()) return;
        flow.backForRetry("Test mode");
    }

    private void endRetry(String why) {
        retrying = false;
        fastTripConfirm = false; // the trip is over: never carried into a later one
        tripNumbers = null;
        tripNames = null;
        endGo();
        testTripEnded();
        saveRetryLog("↻ Retry stopped: " + why);
        Toast.makeText(this, "↻ Retry stopped: " + why, Toast.LENGTH_LONG).show();
        checkPage();
    }

    /** Up to {@code ms} for {@code test} (looked at every 60 ms), then {@code then}. */
    private void waitUntil(java.util.function.BooleanSupplier test, long ms, java.util.function.Consumer<Boolean> then) {
        long until = android.os.SystemClock.uptimeMillis() + ms;
        Runnable[] look = new Runnable[1];
        look[0] = () -> {
            if (destroyed || !retrying) return;
            boolean ok;
            try {
                ok = test.getAsBoolean();
            } catch (RuntimeException e) {
                ok = false;
            }
            if (ok || android.os.SystemClock.uptimeMillis() >= until) then.accept(ok);
            else handler.postDelayed(look[0], 60);
        };
        handler.post(look[0]);
    }

    /** A button with these words, on and on screen (itself or the box around it), or null. */
    private AccessibilityNodeInfo pressableButton(java.util.function.Predicate<String> words) {
        for (AccessibilityNodeInfo n : Page.nodes(this)) {
            if (!words.test(Page.label(n))) continue; // also below the screen (TTD's Continue often is)
            AccessibilityNodeInfo b = PageKind.pressable(n);
            if (b != null && b.isEnabled() && n.isEnabled()) return b;
        }
        return null;
    }

    private void press(AccessibilityNodeInfo b) {
        if (b == null) return; // gone since it was seen: the step's own wait notices
        if (!b.isVisibleToUser()) b.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.getId());
        if (b.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return;
        android.graphics.Rect r = Page.bounds(b);
        android.graphics.Path p = new android.graphics.Path();
        p.moveTo(r.centerX(), r.centerY());
        dispatchGesture(new android.accessibilityservice.GestureDescription.Builder()
                .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(p, 0, 50))
                .build(), null, null);
    }

    /** Page 1, deletes done: Continue (up to 3 s for it to turn on), then page 2. */
    private void retryContinuePage1() {
        waitUntil(() -> pressableButton(PageKind::isContinue) != null, 3000, on -> {
            if (!on) {
                endRetry("Continue on page 1 stayed off");
                return;
            }
            rlog("page 1: Continue pressed");
            press(pressableButton(PageKind::isContinue));
            waitUntil(() -> PageKind.decide(PageKind.read(this)) == PageKind.Kind.CALENDAR, 6000, at2 -> {
                if (at2) retryPage2();
                else endRetry("page 2 didn't come after Continue");
            });
        });
    }

    /** The retry's steps, with their times (saved for 📋 Report when it ends). */
    private final StringBuilder retryLog = new StringBuilder();
    private long retryStart;

    private void rlog(String step) {
        if (retryLog.length() > 20000) retryLog.setLength(0);
        if (retryLog.length() == 0) retryStart = android.os.SystemClock.uptimeMillis();
        retryLog.append(String.format(java.util.Locale.ROOT, "%6d ms  ",
                android.os.SystemClock.uptimeMillis() - retryStart)).append(step).append('\n');
    }

    private void saveRetryLog(String end) {
        rlog(end);
        saveReport("A11y Inspector - Auto retry\n=========================\n" + end + "\n\nSTEPS\n" + retryLog);
        retryLog.setLength(0);
    }

    /** Page 2's first empty checkbox, or null (not drawn yet). */
    private AccessibilityNodeInfo emptyBox() {
        for (AccessibilityNodeInfo n : Page.nodes(this)) if (Page.isCheckbox(n) && !n.isChecked()) return n;
        return null;
    }

    private boolean anyBoxTicked() {
        for (AccessibilityNodeInfo n : Page.nodes(this)) if (Page.isCheckbox(n) && n.isChecked()) return true;
        return false;
    }

    /**
     * Page 2 again: everything is still chosen but its checkbox. TTD keeps Continue on all the
     * time and its checkbox doesn't report a tick (it reads empty after it) - so the checkbox is
     * ticked with ONE action (a second try would untick it) and Continue pressed right after.
     */
    private void retryPage2() {
        rlog("page 2: waiting for its checkbox");
        long t0 = android.os.SystemClock.uptimeMillis();
        // Page 2 coming back keeps its date and slot, so its declaration is there at once. With
        // neither a checkbox nor a slot after 2.5 s it came back empty (reset): filled in, as Go does.
        waitUntil(() -> emptyBox() != null || anyBoxTicked()
                || android.os.SystemClock.uptimeMillis() - t0 > 2500 && !Booker.slotShown(this), 3500, seen -> {
            AccessibilityNodeInfo box = emptyBox();
            if (box == null && !anyBoxTicked() && !Booker.slotShown(this)) {
                refillPage2();
                return;
            }
            if (box == null) {
                rlog(seen ? "page 2: checkbox already ticked" : "page 2: no checkbox came in 3 s");
                page2Continue();
                return;
            }
            if (box.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                rlog("page 2: checkbox \"" + cutLabel(box) + "\" - clicked once");
            } else {
                android.graphics.Rect r = Page.visible(box);
                if (r != null) tapAt(r.centerX(), r.centerY());
                rlog("page 2: checkbox click refused - tapped once" + (r == null ? " (not on screen ✗)" : ""));
            }
            handler.postDelayed(() -> {
                if (!destroyed && retrying) page2Continue();
            }, 250);
        });
    }

    private static String cutLabel(AccessibilityNodeInfo n) {
        String l = Page.label(n);
        if (l.isEmpty() && n.getParent() != null) l = Page.label(n.getParent());
        return l.length() > 40 ? l.substring(0, 40) + "…" : l;
    }

    private void tapAt(int x, int y) {
        android.graphics.Path p = new android.graphics.Path();
        p.moveTo(x, y);
        dispatchGesture(new android.accessibilityservice.GestureDescription.Builder()
                .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(p, 0, 50))
                .build(), null, null);
    }

    /**
     * Page 2's Continue (also below the screen - brought up and pressed), then page 3. No
     * Continue at all in 2.5 s: a full Go.
     */
    /** Page 2 came back with nothing chosen on it (no slot, no checkbox): Go's full fill, then page 3. */
    private void refillPage2() {
        if (getSharedPreferences("settings", MODE_PRIVATE).getString("book_date", "").isEmpty()) {
            endRetry("page 2 came back empty and no date is saved (📅 Book) to fill it with");
            return;
        }
        rlog("page 2: nothing chosen on it (no slot, no checkbox) - filling it with Go");
        Toast.makeText(this, "↻ Page 2 came back empty - filling it with Go", Toast.LENGTH_SHORT).show();
        startSaved();
    }

    private void page2Continue() {
        waitUntil(() -> pressableButton(PageKind::isContinue) != null, 2500, on -> {
            if (!on) {
                rlog("page 2: no Continue - filling it with Go");
                Toast.makeText(this, "↻ Page 2: no Continue - filling it with Go", Toast.LENGTH_SHORT).show();
                startSaved();
                return;
            }
            rlog("page 2: Continue pressed");
            press(pressableButton(PageKind::isContinue));
            waitUntil(() -> PageKind.decide(PageKind.read(this)) == PageKind.Kind.TICKING, 6000, at3 -> {
                if (at3) retryPage3(0);
                else endRetry("page 3 didn't come after Continue");
            });
        });
    }

    /** Page 3 again: nothing ticked - Continue the moment it is on, then Confirm on page 4 at once. */
    private void retryPage3(int tries) {
        waitUntil(() -> pressableButton(PageKind::isContinue) != null, 3000, on -> {
            if (!on) {
                endRetry("Continue on page 3 stayed off");
                return;
            }
            AccessibilityNodeInfo c = pressableButton(PageKind::isContinue);
            if (c == null) {
                endRetry("Continue on page 3 went");
                return;
            }
            String pkg = c.getPackageName() == null ? "" : c.getPackageName().toString();
            if (flow != null && !testTrip()) flow.watchConfirm(pkg); // page 4's Confirm pressed the moment it comes
            if (fastTripConfirm && flow != null && !testTrip()) flow.confirmAfterFast(pkg); // ⚡'s trip: also with Auto off
            fastTripConfirm = false;
            press(c);
            rlog("page 3: Continue pressed - " + (testTrip() ? "test: Confirm left for you" : "Confirm next"));
            Toast.makeText(this, "↻ Page 3: Continue pressed - " + (testTrip() ? "test: Confirm left for you" : "Confirm next"),
                    Toast.LENGTH_SHORT).show();
            // The retry stays on (Auto's own steps paused) until page 3 has gone: no second Continue.
            waitUntil(() -> PageKind.decide(PageKind.read(this)) != PageKind.Kind.TICKING, 6000, gone -> {
                retrying = false;
                testTripEnded();
                saveRetryLog(gone ? "page 3 left - retry done" : "page 3 still shown 6 s after Continue - retry done");
                checkPage();
            });
        });
    }

    // ---- Auto-clear: press the OK of every new pop-up the moment it comes up ----------

    private boolean autoClear, autoPending;
    private Page.Before autoBaseline;
    private long autoLastPress;
    private String autoLastKey = "";
    private int autoSameTries, autoPressed;

    /** Long press on Clear: watch the page and press the OK of each pop-up that comes up. */
    private void toggleAutoClear() {
        closeCard();
        autoClear = !autoClear;
        if (autoClear) {
            autoBaseline = new Page.Before(this);
            autoPressed = 0;
            autoLastKey = "";
            clearButton.setText("✖\nAuto");
            Glass.mode(clearButton, true, getResources().getDisplayMetrics().density);
            Toast.makeText(this, "Auto-clear ON: the OK of every new pop-up is pressed. Long-press again to stop.",
                    Toast.LENGTH_LONG).show();
        } else {
            clearButton.setText("✖\nClear");
            Glass.mode(clearButton, false, getResources().getDisplayMetrics().density);
            Toast.makeText(this, "Auto-clear OFF - " + autoPressed + " pop-up(s) cleared", Toast.LENGTH_SHORT).show();
        }
    }

    /** The page changed: look for a new pop-up shortly (changes come in bursts). */
    private void autoCheckSoon() {
        if (autoPending) return;
        autoPending = true;
        handler.postDelayed(() -> {
            autoPending = false;
            if (!autoClear) return;
            try {
                autoCheck();
            } catch (RuntimeException ignored) {
            }
        }, 150);
    }

    private void autoCheck() {
        // Tick and Clear clear their own pop-ups: never tap the same one twice.
        if (scanning || deleting() || ticker.isRunning() || clearer.isRunning() || booker.isRunning()) return;
        AccessibilityNodeInfo ok = Page.newOk(this, autoBaseline);
        if (ok == null && Page.coverCame(this, autoBaseline)) {
            // A web pop-up that hides its OK: its cover came; tap the OK where Tick learned it is.
            android.content.SharedPreferences sp = getSharedPreferences("popup", MODE_PRIVATE);
            String spot = sp.getString("ok_spot_" + appInFront(), sp.getString("ok_spot", null));
            android.graphics.Rect r = spot == null ? null : android.graphics.Rect.unflattenFromString(spot);
            long now = android.os.SystemClock.uptimeMillis();
            if (r != null && now - autoLastPress >= 700) {
                autoLastPress = now;
                autoPressed++;
                android.graphics.Path p = new android.graphics.Path();
                p.moveTo(r.centerX(), r.centerY());
                dispatchGesture(new android.accessibilityservice.GestureDescription.Builder()
                        .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(p, 0, 60))
                        .build(), null, null);
                Toast.makeText(this, "Auto-clear: tapped the pop-up's OK", Toast.LENGTH_SHORT).show();
                handler.postDelayed(this::autoCheckSoon, 800);
                return;
            }
        }
        if (ok == null) {
            // No pop-up: this is the page as it is now; a pop-up is what comes on top of it.
            autoBaseline = new Page.Before(this);
            autoSameTries = 0;
            autoShot();
            return;
        }
        long now = android.os.SystemClock.uptimeMillis();
        if (now - autoLastPress < 700) {
            autoCheckSoon(); // pressed a moment ago: look again once it has had time to go
            return;
        }
        String key = Page.key(ok);
        autoSameTries = key.equals(autoLastKey) ? autoSameTries + 1 : 0;
        autoLastKey = key;
        if (autoSameTries >= 3) return; // it won't go: leave it, don't keep pressing
        android.graphics.Rect r = Page.bounds(ok);
        if (!ok.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            android.graphics.Path p = new android.graphics.Path();
            p.moveTo(r.centerX(), r.centerY());
            dispatchGesture(new android.accessibilityservice.GestureDescription.Builder()
                    .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(p, 0, 60))
                    .build(), null, null);
        }
        autoLastPress = now;
        if (autoSameTries == 0) autoPressed++;
        Toast.makeText(this, "Auto-clear: pressed \"" + Page.label(ok) + "\"", Toast.LENGTH_SHORT).show();
        handler.postDelayed(this::autoCheckSoon, 800);
    }

    private PurpleFinder autoFinder;
    private boolean autoShotQueued;

    /**
     * A pop-up the page draws without reporting it: its purple button found on a screenshot
     * (at most ~3 a second, only while the page is changing) and tapped.
     */
    private void autoShot() {
        if (!PurpleFinder.available() || autoShotQueued) return;
        if (autoFinder == null) autoFinder = new PurpleFinder(this);
        autoShotQueued = true;
        handler.postDelayed(() -> autoFinder.find(r -> {
            autoShotQueued = false;
            if (!autoClear || scanning || r == null || ticker.isRunning() || clearer.isRunning() || booker.isRunning()) return;
            long now = android.os.SystemClock.uptimeMillis();
            if (now - autoLastPress < 700) return;
            autoLastPress = now;
            autoPressed++;
            android.graphics.Path p = new android.graphics.Path();
            p.moveTo(r.centerX(), r.centerY());
            dispatchGesture(new android.accessibilityservice.GestureDescription.Builder()
                    .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(p, 0, 60))
                    .build(), null, null);
            Toast.makeText(this, "Auto-clear: tapped the pop-up's button", Toast.LENGTH_SHORT).show();
            handler.postDelayed(this::autoCheckSoon, 800);
        }, why -> autoShotQueued = false, autoBaseline), autoFinder.waitMs());
    }

    /** Another run is on: say so instead of starting a second one over it. */
    private boolean busy() {
        boolean on = scanning || deleting() || pendingTick != null || ticker.isRunning() || clearer.isRunning() || booker.isRunning();
        if (on) Toast.makeText(this, "Stop the running one first", Toast.LENGTH_SHORT).show();
        return on;
    }

    private void saveReport(String text) {
        FastTick.keepReport(text); // the last few reports, for ⚡'s long-press copy
        try (FileOutputStream out = openFileOutput(REPORT_FILE, MODE_PRIVATE)) {
            out.write(text.getBytes());
        } catch (java.io.IOException ignored) {
        }
    }

    private TextView floating(String label, int colour, int yDp, View.OnClickListener onTap) {
        return floating(label, colour, yDp, onTap, null);
    }

    /** A round floating button you can drag; a tap runs {@code onTap}, a long press {@code onLong}. */
    @SuppressLint("ClickableViewAccessibility")
    private TextView floating(String label, int colour, int yDp, View.OnClickListener onTap,
                              View.OnClickListener onLong) {
        TextView b = new Glass.RoundText(this);
        b.setText(label);
        b.setTextColor(Glass.INK);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setLineSpacing(0, 0.9f);
        b.setGravity(Gravity.CENTER);
        b.setContentDescription(label.replace('\n', ' '));
        b.setBackground(Glass.button(colour, getResources().getDisplayMetrics().density));
        b.setElevation(dp(8));
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(dp(56), dp(56),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = dp(12);
        lp.y = dp(yDp);
        String name = label.replace('\n', ' ');
        // 🗑 deletes people: a press the phone called off is never taken as a tap for it.
        boolean deletes = label.contains("Delete");
        b.setOnTouchListener(new RoundTouch(name, handler, ViewConfiguration.get(this).getScaledTouchSlop(), mover(b, lp),
                () -> {
                    if (!locked() && !adminStopped()) Safe.run(name, () -> onTap.onClick(b));
                },
                onLong == null ? null : () -> {
                    if (!locked() && !adminStopped()) onLong.onClick(b);
                },
                !deletes, () -> Toast.makeText(this, name + ": the phone called that press off - tap again", Toast.LENGTH_SHORT).show()));
        windowManager.addView(b, lp);
        return b;
    }

    /** A round button's window, moved as it is dragged. */
    private RoundTouch.Mover mover(View b, WindowManager.LayoutParams lp) {
        return new RoundTouch.Mover() {
            @Override
            public void moveTo(int x, int y) {
                lp.x = x;
                lp.y = y;
                try {
                    windowManager.updateViewLayout(b, lp);
                } catch (RuntimeException ignored) {
                    // the button was taken off meanwhile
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
    }

    /** Asks for the dropdown option, the date and the radio button, then fills the page. */
    private void askBooking(List<String> choices) {
        closeAsk();
        android.content.SharedPreferences prefs = getSharedPreferences("settings", MODE_PRIVATE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(16), dp(18), dp(10));
        box.setBackground(Glass.darkPanel(getResources().getDisplayMetrics().density));
        box.setElevation(dp(12));
        TextView title = new TextView(this);
        title.setText("Book: what to fill");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        box.addView(title);
        TextView hint = new TextView(this);
        hint.setText("Chooses the four dropdowns (State, Location, Name, Type - an empty one is kept as the "
                + "page has it), the date (moving months if needed), ticks the checkbox, picks the slot, then "
                + "presses Continue.");
        hint.setTextColor(0xCCFFFFFF);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setPadding(0, dp(4), 0, dp(6));
        box.addView(hint);
        // The four dropdowns: each empty = keep what the page has (shown as "page has"); words of
        // the option to choose otherwise; "▾ choices" lists the page's own options to tap.
        android.widget.EditText[] pickBox = new android.widget.EditText[Booker.LEVELS.length];
        for (int lv = 0; lv < Booker.LEVELS.length; lv++) {
            int level = lv;
            String shown = lv < choices.size() ? choices.get(lv) : "";
            String saved = prefs.getString("book_pick" + lv, Booker.DEFAULT_PICKS[lv]);
            pickBox[lv] = field(box, Booker.LEVELS[lv] + (shown.isEmpty() ? "" : "  ·  page has: " + shown),
                    "empty = keep what the page has (default: " + Booker.DEFAULT_PICKS[lv] + ")", saved,
                    android.text.InputType.TYPE_CLASS_TEXT);
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setVisibility(View.GONE);
            TextView more = new TextView(this);
            more.setText("▾ choices");
            more.setTextColor(0xFFC7C6FF);
            more.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            more.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            more.setPadding(dp(4), dp(6), dp(10), dp(4));
            more.setOnClickListener(v -> {
                if (list.getVisibility() == View.VISIBLE) {
                    list.setVisibility(View.GONE);
                    return;
                }
                more.setText("… reading the page's list");
                Booker.readOptions(this, handler, level, got -> {
                    more.setText("▾ choices");
                    list.removeAllViews();
                    if (got.isEmpty()) {
                        TextView none = new TextView(this);
                        none.setText("The page showed no list (is it page 2?)");
                        none.setTextColor(0xCCFFFFFF);
                        none.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                        list.addView(none);
                    }
                    for (String c : got) {
                        TextView t = new TextView(this);
                        t.setText(c);
                        t.setTextColor(Color.WHITE);
                        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                        t.setPadding(dp(10), dp(8), dp(10), dp(8));
                        t.setOnClickListener(x -> {
                            pickBox[level].setText(c);
                            list.setVisibility(View.GONE);
                        });
                        list.addView(t);
                    }
                    GradientDrawable lbg = new GradientDrawable();
                    lbg.setColor(0x33FFFFFF);
                    lbg.setCornerRadius(dp(8));
                    list.setBackground(lbg);
                    list.setVisibility(View.VISIBLE);
                });
            });
            box.addView(more);
            box.addView(list);
        }
        TextView defaults = new TextView(this);
        defaults.setText("↺ Use the defaults (" + String.join(" · ", Booker.DEFAULT_PICKS) + ")");
        defaults.setTextColor(0xFFC7C6FF);
        defaults.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        defaults.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        defaults.setPadding(dp(4), dp(10), dp(10), dp(4));
        defaults.setOnClickListener(v -> {
            for (int i = 0; i < pickBox.length; i++) pickBox[i].setText(Booker.DEFAULT_PICKS[i]);
        });
        box.addView(defaults);
        // The date: picked on a calendar (tap the date to open / close it) - no typing.
        String[] picked = {prefs.getString("book_date", "")};
        TextView dateLabel = new TextView(this);
        dateLabel.setTextColor(0xFFC7C6FF);
        dateLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        dateLabel.setPadding(0, dp(8), 0, 0);
        dateLabel.setText("Date");
        box.addView(dateLabel);
        TextView dateShown = new TextView(this);
        dateShown.setTextColor(Color.WHITE);
        dateShown.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        dateShown.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        dateShown.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable dbg = new GradientDrawable();
        dbg.setCornerRadius(dp(14));
        dbg.setColor(0x26FFFFFF);
        dbg.setStroke(dp(1), 0x66FFFFFF);
        dateShown.setBackground(dbg);
        Runnable showDate = () -> dateShown.setText(picked[0].isEmpty()
                ? "📅 Pick a date  (none: left as the page has it)" : "📅 " + picked[0] + "   ▾");
        showDate.run();
        box.addView(dateShown);
        android.widget.FrameLayout calHolder = new android.widget.FrameLayout(this);
        calHolder.setBackground(Glass.lightCard(getResources().getDisplayMetrics().density));
        calHolder.setVisibility(View.GONE);
        android.widget.CalendarView cal = new android.widget.CalendarView(this);
        cal.setMinDate(System.currentTimeMillis() - 1000);
        Booker.Plan was = new Booker.Plan();
        if (Booker.parseDate(picked[0], was)) {
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.set(was.year, was.month - 1, was.day);
            try {
                cal.setDate(c.getTimeInMillis(), false, true);
            } catch (RuntimeException ignored) {
            }
        }
        cal.setOnDateChangeListener((v, y, m, d) -> {
            picked[0] = d + "/" + (m + 1) + "/" + y;
            showDate.run();
            calHolder.setVisibility(View.GONE);
        });
        calHolder.addView(cal, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT, dp(300)));
        // The day already chosen can't be "changed" to itself: this keeps it and closes the calendar.
        TextView keep = new TextView(this);
        keep.setText("✓ Use this date");
        keep.setTextColor(Glass.ACCENT);
        keep.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        keep.setPadding(dp(14), dp(8), dp(14), dp(8));
        keep.setOnClickListener(v -> {
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.setTimeInMillis(cal.getDate());
            picked[0] = c.get(java.util.Calendar.DAY_OF_MONTH) + "/" + (c.get(java.util.Calendar.MONTH) + 1)
                    + "/" + c.get(java.util.Calendar.YEAR);
            showDate.run();
            calHolder.setVisibility(View.GONE);
        });
        calHolder.addView(keep, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END));
        LinearLayout.LayoutParams calLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        calLp.topMargin = dp(6);
        box.addView(calHolder, calLp);
        dateShown.setOnClickListener(v -> calHolder.setVisibility(
                calHolder.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        dateShown.setOnLongClickListener(v -> {
            picked[0] = "";
            showDate.run();
            Toast.makeText(this, "No date: Go leaves it as the page has it", Toast.LENGTH_SHORT).show();
            return true;
        });
        // If that date isn't open (green / yellow): which day to take - the same setting as in the app's Settings.
        TextView fbHead = new TextView(this);
        fbHead.setText("If that date isn't open (green / yellow), take:");
        fbHead.setTextColor(0xFFC7C6FF);
        fbHead.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        fbHead.setPadding(0, dp(10), 0, dp(2));
        box.addView(fbHead);
        List<TextView> fbRows = new ArrayList<>();
        Runnable fbPaint = () -> {
            String cur = prefs.getString("date_fallback", DayPick.WEEK);
            for (TextView t : fbRows) {
                boolean on = t.getTag().equals(cur);
                t.setText((on ? "●  " : "○  ") + DayPick.label((String) t.getTag()));
                t.setTextColor(on ? Color.WHITE : 0xCCFFFFFF);
                t.setTypeface(on ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
            }
        };
        for (String mode : DayPick.MODES) {
            TextView t = new TextView(this);
            t.setTag(mode);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            t.setPadding(dp(6), dp(7), dp(6), dp(7));
            t.setOnClickListener(v -> {
                prefs.edit().putString("date_fallback", mode).apply();
                fbPaint.run();
            });
            fbRows.add(t);
            box.addView(t);
        }
        fbPaint.run();
        android.widget.EditText radio = field(box, "Radio button (a few of its words; empty = the first)",
                "e.g. Batch A", prefs.getString("book_radio", ""), android.text.InputType.TYPE_CLASS_TEXT);

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.END);
        LinearLayout.LayoutParams formRowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        formRowLp.topMargin = dp(10);
        row.setLayoutParams(formRowLp);
        row.addView(cardButton("Cancel", v -> closeAsk()), cardButtonLp(true));
        // Save: kept for ▶ Go. Save & Start: kept, and filled now.
        for (boolean startNow : new boolean[] {false, true}) {
            row.addView(cardButton(startNow ? "Save & Start" : "Save", v -> {
                Booker.Plan plan = new Booker.Plan();
                android.content.SharedPreferences.Editor save = prefs.edit();
                for (int i = 0; i < Booker.LEVELS.length; i++) {
                    plan.pick[i] = pickBox[i].getText().toString().trim();
                    save.putString("book_pick" + i, plan.pick[i]);
                }
                plan.radio = radio.getText().toString().trim();
                String d = picked[0];
                if (!d.isEmpty() && !Booker.parseDate(d, plan)) d = "";
                save.putString("book_date", d).putString("book_radio", plan.radio).apply();
                closeAsk();
                if (!startNow) {
                    Toast.makeText(this, "Saved - press ▶ Go to fill the page", Toast.LENGTH_SHORT).show();
                    return;
                }
                bookButton.setText("■\nStop");
                handler.postDelayed(() -> { // the keyboard goes down first
                    cancelLinkedTick();
                    booker.setHandOver(linkOn());
                    booker.start(plan);
                }, 400);
            }, startNow), cardButtonLp(true));
        }
        box.addView(row);

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                getResources().getDisplayMetrics().widthPixels * 90 / 100,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                0, // kept inside the screen: a tall form scrolls
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(90);
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN;
        ScrollView formScroll = new ScrollView(this);
        formScroll.addView(box);
        try {
            windowManager.addView(formScroll, lp);
            ask = formScroll;
        } catch (RuntimeException e) {
            Toast.makeText(this, "Couldn't show the form: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private android.widget.EditText field(LinearLayout box, String label, String hint, String value, int type) {
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(0xFFC7C6FF);
        l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        l.setPadding(0, dp(8), 0, 0);
        box.addView(l);
        android.widget.EditText e = new android.widget.EditText(this);
        e.setInputType(type);
        e.setSingleLine(true);
        e.setText(value);
        e.setHint(hint);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(0x88FFFFFF);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        box.addView(e, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return e;
    }

    private void closeAsk() {
        if (ask == null) return;
        try {
            windowManager.removeView(ask);
        } catch (RuntimeException ignored) {
        }
        ask = null;
    }

    // ---- scanning ---------------------------------------------------------------

    /** Scans the screen in front; {@code deep}: wake the web views first and wait. */
    private void scan(boolean deep) {
        if (busy()) return;
        scanning = true;
        closeCard();
        button.setAlpha(0.5f);
        if (!deep) {
            handler.postDelayed(() -> finish(false), 100);
            return;
        }
        int woken = 0;
        for (AccessibilityNodeInfo root : roots()) {
            List<AccessibilityNodeInfo> stack = new ArrayList<>();
            stack.add(root);
            while (!stack.isEmpty()) {
                AccessibilityNodeInfo n = stack.remove(stack.size() - 1);
                if (n == null) continue;
                for (int i = 0; i < n.getChildCount(); i++) stack.add(n.getChild(i));
                CharSequence c = n.getClassName();
                if (c != null && c.toString().contains("WebView")) {
                    n.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
                    woken++;
                }
            }
        }
        Toast.makeText(this, "Deep scan: waking " + woken + " web view(s)…", Toast.LENGTH_SHORT).show();
        handler.postDelayed(() -> finish(true), 1500);
    }

    private WholePage wholePage;
    private final java.util.Map<String, String> openScreen = new java.util.HashMap<>();
    private final RawScan.Recorder recorder = new RawScan.Recorder();
    private String recordPkg = "";

    /** The app in front (not us, not the status bar). */
    private String appInFront() {
        AccessibilityNodeInfo active = getRootInActiveWindow();
        if (active != null && active.getPackageName() != null && !getPackageName().contentEquals(active.getPackageName())) {
            return active.getPackageName().toString();
        }
        for (AccessibilityNodeInfo r : roots()) {
            if (r.getPackageName() != null && !"com.android.systemui".contentEquals(r.getPackageName())) {
                return r.getPackageName().toString();
            }
        }
        return "";
    }

    /** Records the app's accessibility events for 15 s while you use it. */
    private void record() {
        closeCard();
        if (busy()) return;
        recordPkg = appInFront();
        if (recordPkg.isEmpty()) {
            Toast.makeText(this, "No app in front to record", Toast.LENGTH_SHORT).show();
            return;
        }
        scanning = true;
        recorder.start();
        Toast.makeText(this, "Recording " + recordPkg + " for 15 s - use the app now", Toast.LENGTH_LONG).show();
        button.setAlpha(0.5f);
        handler.postDelayed(() -> {
            String rep = recorder.stop(recordPkg);
            button.setAlpha(1f);
            done(recorder.summary(), rep, false);
        }, 15000);
    }

    private void finish(boolean deep) {
        Scanner.Result r;
        try {
            String pkg = appInFront();
            r = Scanner.scan(this, deep, openScreen.get(pkg));
            String page = pageLine();
            r = new Scanner.Result(page + r.summary, page + r.report);
        } catch (RuntimeException e) {
            r = new Scanner.Result("Scan failed: " + e, "Scan failed: " + e);
        }
        if (!deep) {
            done(r.summary, r.report, false);
            return;
        }
        Scanner.Result scan = r;
        String evidence;
        try { evidence = PopupDiagnostics.treeEvidence(this); }
        catch (RuntimeException e) { evidence = "\nPopup diagnostics failed: " + e; }
        String details = evidence;
        // Hide our buttons briefly so the screenshot shows the page underneath.
        View[] overlays = shownButtons();
        int[] visibility = new int[overlays.length];
        for (int i = 0; i < overlays.length; i++) {
            visibility[i] = overlays[i] == null ? View.GONE : overlays[i].getVisibility();
            if (overlays[i] != null) overlays[i].setVisibility(View.INVISIBLE);
        }
        handler.postDelayed(() -> PopupDiagnostics.capture(this, visual -> {
            if (destroyed) return;
            for (int i = 0; i < overlays.length; i++)
                if (overlays[i] != null) overlays[i].setVisibility(visibility[i]);
            String watch = popupWatchReport;
            popupWatchReport = "";
            done(scan.summary + "\nVisual popup evidence collected; see Full report for the PNG or capture error.",
                    scan.report + details + watch + visual, true);
        }), 400);
    }

    private void done(String summary, String report, boolean deep) {
        saveReport(report);
        lastSummary = summary;
        scanning = false;
        button.setAlpha(1f);
        if (deep) {
            showCard(summary, new String[] {"Page code", "Whole page ↓", "Record 15 s", "Watch popup 15 s"},
                    new View.OnClickListener[] {v -> pageCode(), v -> wholePage(), v -> record(), v -> watchPopup()});
        } else {
            showCard(summary);
        }
    }

    /** The web page on screen written out as HTML-like code (from what the browser reports). */
    private void pageCode() {
        closeCard();
        String code;
        try {
            code = PageCode.write(this);
        } catch (RuntimeException e) {
            code = "Page code failed: " + e;
        }
        String when = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.ROOT).format(new java.util.Date());
        saveReport("A11y Inspector - page code - " + when + "\n=================================================\n" + code);
        String[] lines = code.split("\n");
        StringBuilder head = new StringBuilder();
        for (int i = 0; i < Math.min(lines.length, 60); i++) head.append(lines[i]).append('\n');
        showCard(head + (lines.length > 60 ? "… open Full report for all " + lines.length + " lines" : ""));
    }

    /** Scrolls the page to the end, screen by screen, listing what each screen brings. */
    private void wholePage() {
        closeCard();
        if (busy()) return;
        if (wholePage == null) wholePage = new WholePage(this);
        scanning = true;
        button.setAlpha(0.5f);
        wholePage.walk((sum, rep) -> done(sum, rep, false));
    }

    /** Start before triggering the popup; leave it open for the final screenshot. */
    private void watchPopup() {
        if (busy()) return;
        closeCard();
        scanning = true;
        button.setAlpha(0.5f);
        final String pkg = appInFront();
        final java.util.Map<String, String> baseline;
        try { baseline = PopupDiagnostics.snapshot(this); }
        catch (RuntimeException e) {
            done("Popup watch failed", "Popup watch failed: " + e, false);
            return;
        }
        Toast.makeText(this, "15 s: trigger the popup now and leave it open. Auto-clear pauses during capture.",
                Toast.LENGTH_LONG).show();
        watchPopupStep(pkg, baseline, baseline, new StringBuilder("\nPOPUP WATCH (500 ms samples, 15 s)\n"
                + "Node IDs are per snapshot/session; index matching on older Android is approximate.\n"), 0);
    }

    private void watchPopupStep(String pkg, java.util.Map<String, String> baseline,
                               java.util.Map<String, String> previous, StringBuilder log, int step) {
        handler.postDelayed(() -> {
            if (destroyed) return;
            try {
                if (!pkg.equals(appInFront())) {
                    done("Popup watch stopped: app changed", log + "\nApp changed; capture stopped.", false);
                    return;
                }
                java.util.Map<String, String> now = PopupDiagnostics.snapshot(this);
                String delta = PopupDiagnostics.changes(previous, now);
                if (!delta.isEmpty() && log.length() < 150000)
                    log.append("\nAt ").append((step + 1) * 500).append(" ms\n").append(delta);
                if (step + 1 < 30) watchPopupStep(pkg, baseline, now, log, step + 1);
                else {
                    log.append("\nFINAL COMPARED WITH START\n").append(PopupDiagnostics.changes(baseline, now));
                    popupWatchReport = log.toString();
                    finish(true);
                }
            } catch (RuntimeException e) {
                done("Popup watch failed", log + "\n" + e, false);
            }
        }, 500);
    }

    private List<AccessibilityNodeInfo> roots() {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        try {
            for (android.view.accessibility.AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r != null && !getPackageName().contentEquals(
                        r.getPackageName() == null ? "" : r.getPackageName())) out.add(r);
            }
        } catch (RuntimeException ignored) {
        }
        return out;
    }

    // ---- the result card over the page --------------------------------------------

    private void showCard(String summary) {
        showCard(summary, new String[0], new View.OnClickListener[0]);
    }

    private void showCard(String summary, String[] extraLabels, View.OnClickListener[] extras) {
        closeCard();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(14), dp(16), dp(12));
        box.setBackground(Glass.darkPanel(getResources().getDisplayMetrics().density));
        box.setElevation(dp(12));

        TextView text = new TextView(this);
        text.setText(summary);
        text.setTextColor(Color.WHITE);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        text.setLineSpacing(dp(2), 1f);
        text.setTextIsSelectable(false);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(text);
        box.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                Math.min(dp(360), getResources().getDisplayMetrics().heightPixels / 2)));

        View line = new View(this);
        line.setBackgroundColor(0x33FFFFFF);
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        lineLp.topMargin = dp(10);
        lineLp.bottomMargin = dp(6);
        box.addView(line, lineLp);
        if (extras.length > 0) {
            // The deeper looks: two to a row, each button the same width, with a gap between.
            for (int i = 0; i < extras.length; i += 2) {
                LinearLayout more = new LinearLayout(this);
                for (int j = i; j < i + 2; j++) {
                    View b = j < extras.length ? cardButton(extraLabels[j], extras[j], false) : new View(this);
                    more.addView(b, cardButtonLp(true));
                }
                box.addView(more);
            }
        }
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.END);
        row.addView(cardButton("Close", v -> closeCard(), false), cardButtonLp(false));
        row.addView(cardButton("Full report", v -> {
            closeCard();
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }, true), cardButtonLp(false));
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(4);
        box.addView(row, rowLp);

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                getResources().getDisplayMetrics().widthPixels * 92 / 100,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.CENTER;
        try {
            windowManager.addView(box, lp);
            card = box;
        } catch (RuntimeException e) {
            Toast.makeText(this, summary, Toast.LENGTH_LONG).show();
        }
    }

    private TextView cardButton(String label, View.OnClickListener onClick) {
        return cardButton(label, onClick, false);
    }

    /** A rounded button on a card: outlined green, or filled green when it's the main one. */
    private TextView cardButton(String label, View.OnClickListener onClick, boolean main) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setTextColor(main ? Glass.ACCENT : Color.WHITE);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(44));
        b.setPadding(dp(12), dp(8), dp(12), dp(8));
        // Glass buttons: the main one bright white, the others clear with a white rim.
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(22));
        if (main) bg.setColor(0xF2FFFFFF);
        else {
            bg.setColor(0x26FFFFFF);
            bg.setStroke(dp(1), 0x66FFFFFF);
        }
        b.setBackground(bg);
        b.setOnClickListener(onClick);
        return b;
    }

    /** Space around a card button, so buttons side by side never touch; {@code fill}: share the row equally. */
    private LinearLayout.LayoutParams cardButtonLp(boolean fill) {
        LinearLayout.LayoutParams lp = fill
                ? new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(5), dp(5), dp(5), dp(5));
        return lp;
    }

    private void closeCard() {
        if (card == null) return;
        try {
            windowManager.removeView(card);
        } catch (RuntimeException ignored) {
        }
        card = null;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
