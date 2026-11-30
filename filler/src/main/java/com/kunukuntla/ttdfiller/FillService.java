package com.kunukuntla.ttdfiller;

import android.accessibilityservice.AccessibilityService;
import android.annotation.SuppressLint;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The 📝 Fill button over the TTD app (drag it anywhere): a tap fills the pilgrim boxes on the
 * page from the booking you picked; a tap while it fills stops it. 👥 picks the booking right
 * there, without leaving the TTD page. With "fill by itself" on, the page is filled the moment
 * its pilgrim boxes come up. The TTD site in a browser works too (the button shows on its form).
 */
public class FillService extends AccessibilityService {

    static final String TTD = "com.ttdapp";
    private static final Set<String> BROWSERS = new HashSet<>(Arrays.asList(
            "com.android.chrome", "com.chrome.beta", "com.sec.android.app.sbrowser", "org.mozilla.firefox",
            "com.microsoft.emmx", "com.brave.browser", "com.opera.browser", "com.mi.globalbrowser"));

    static FillService instance;

    private final Handler h = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private LinearLayout pill;
    private WindowManager.LayoutParams pillLp;
    private Button fillBtn;
    private TextView info;
    private boolean pillShown;
    private View picker;
    private Filler filler;
    private GoRun go;
    private Button goBtn;
    /** 🗑 on the button: shown while a card is kept; two taps delete it. */
    private Button binBtn;
    private long binArmedUntil;
    /** ⏻ on the button: on the payment page (and a while after Go pressed Pay Now) - accessibility off for paying. */
    private Button offBtn;
    private long payAt = -1;
    /** The page in front has a Pay Now / Pay / Proceed button (the review page, the payment page). */
    private boolean onPayPage;
    private CardFill cardFill;
    private boolean onCardPage, cardDone;
    private int cardLooks, cardGone;

    private boolean checkQueued, autoDone, wasTtd;
    private long lastListTry;
    /** The page as the last look read it (a fill started right after uses it instead of reading again). */
    private Form lastForm;
    private long lastFormAt;
    private long lastCheck;
    private int formLooks, lastBoxes, goneLooks;
    private String report = "";
    private boolean reportOk;
    private long reportUntil;

    private final Runnable secondLook = () -> {
        if (!checkQueued) check();
    };

    private SharedPreferences prefs() {
        return Booking.prefs(this);
    }

    /** The licence asked again every 2 hours while the filler is on. */
    private final Runnable licenceTick = new Runnable() {
        @Override
        public void run() {
            License.check(FillService.this, ok -> showInfo());
            h.postDelayed(this, License.CHECK_EVERY_MS);
        }
    };

    /** Locked (no licence, or none checked for 24 h): says why, asks the server once more, and does nothing else. */
    private boolean locked() {
        if (License.ok(this)) return false;
        say("⛔ " + License.why(this), 0xFFFF8A80);
        License.check(this, ok -> {
            if (ok) say("✓ Licence OK - tap again", 0xFFA5D6A7);
            else say("⛔ " + License.why(this), 0xFFFF8A80);
        });
        return true;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        A11yOff.settle(this); // on again after paying
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        buildPill();
        NetTime.checkIfDue();
        License.checkIfDue(this);
        h.postDelayed(licenceTick, License.CHECK_EVERY_MS);
        LiveClock.show(this);
        LiveClock.setShown(false);
        queueCheck();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        queueCheck();
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        if (go != null) go.cancel();
        if (filler != null) filler.cancel();
        if (cardFill != null) cardFill.cancel();
        LiveClock.hide();
        closePicker();
        if (pillShown) {
            try {
                wm.removeView(pill);
            } catch (RuntimeException ignored) {
            }
        }
        pillShown = false;
        instance = null;
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // ---- what is in front, looked at most every 0.3 s ----

    private void queueCheck() {
        if (checkQueued) return;
        checkQueued = true;
        long wait = Math.max(0, 300 - (SystemClock.uptimeMillis() - lastCheck));
        h.postDelayed(this::check, wait);
    }

    private void check() {
        checkQueued = false;
        lastCheck = SystemClock.uptimeMillis();
        License.checkIfDue(this); // only asks the server when 2 hours have passed
        boolean busy = filler != null && filler.running() || goRunning() || cardRunning();
        String front = Nodes.frontPackage(this);
        boolean ttd = TTD.equals(front);
        if (ttd && !busy) {
            long age = System.currentTimeMillis() - Booking.refreshedAt(this);
            long sinceTry = SystemClock.uptimeMillis() - lastListTry;
            if ((!wasTtd && age > 20_000 || age > 2 * 60_000) && (lastListTry == 0 || sinceTry > 30_000)) {
                lastListTry = SystemClock.uptimeMillis(); // offline: tried again at most every 30 s
                Booking.refreshAsync(this, this::showInfo);
            }
        }
        wasTtd = ttd;
        int boxes = 0;
        boolean cardPage = false;
        if (!busy && (ttd || BROWSERS.contains(front))) {
            lastForm = Form.read(this);
            lastFormAt = SystemClock.uptimeMillis();
            boxes = lastForm.pilgrims.size();
            cardPage = lastForm.isCardPage();
        }
        if (!busy) {
            onCardPage = cardPage;
            onPayPage = lastForm != null && (ttd || BROWSERS.contains(front)) && lastForm.proceedButton != null;
        }
        setPillShown(ttd || boxes > 0 || cardPage || busy || picker != null);
        updateBin();
        if (busy) return;
        if (cardPage) {
            cardGone = 0;
            cardLooks++;
            maybeCardAuto();
            if (!cardDone && cardLooks < 2) {
                h.removeCallbacks(secondLook);
                h.postDelayed(secondLook, 120);
            }
        } else {
            cardLooks = 0;
            // Off the card page for a moment: the next time it comes up it is filled again.
            if (++cardGone >= 3) cardDone = false;
        }
        if (boxes > 0) {
            goneLooks = 0;
            formLooks = boxes == lastBoxes ? formLooks + 1 : 1;
            lastBoxes = boxes;
            maybeAuto();
            // A page that went quiet after one look still gets its second look (for "by itself").
            // The second look soon (the boxes holding still), not after the usual 0.3 s.
            if (!autoDone && formLooks < 2) {
                h.removeCallbacks(secondLook);
                h.postDelayed(secondLook, 120);
            }
        } else {
            formLooks = 0;
            lastBoxes = 0;
            // Off the pilgrim page for a moment: the next time it comes up is a new page to fill.
            if (++goneLooks >= 3) autoDone = false;
        }
        showInfo();
    }

    /** Fill by itself: once per visit of the page, when its boxes held still for two looks. */
    private void maybeAuto() {
        if (autoDone || formLooks < 2 || picker != null || goRunning() || !prefs().getBoolean("auto", true)) return;
        if (!License.ok(this)) return;
        Booking b = Booking.picked(this);
        if (b == null) return;
        autoDone = true;
        startFill(b);
    }

    private void startFill(Booking b) {
        if (filler != null && filler.running()) return;
        autoDone = true;
        filler = new Filler(this, b, prefs().getBoolean("continue", false), new Filler.Listener() {
            @Override
            public void progress(String text) {
                say(text, 0xFFFFE082);
            }

            @Override
            public void finished(boolean ok, String r, String details) {
                report = r;
                reportOk = ok;
                reportUntil = SystemClock.uptimeMillis() + 15_000;
                prefs().edit().putString("last_report", r).putString("last_details", details)
                        .putLong("last_report_at", System.currentTimeMillis()).apply();
                fillBtn.setText("📝 Fill");
                showInfo();
                h.postDelayed(FillService.this::showInfo, 15_100);
            }
        });
        fillBtn.setText("⏹ Stop");
        Form recent = lastForm != null && SystemClock.uptimeMillis() - lastFormAt < 1500 ? lastForm : null;
        lastForm = null;
        filler.start(recent);
    }

    private boolean goRunning() {
        return go != null && go.running();
    }

    private boolean cardRunning() {
        return cardFill != null && cardFill.running();
    }

    // ---- 💳 the payment page ----

    /** The card filled by itself: once per visit of the payment page, when its boxes held still for two looks. */
    private void maybeCardAuto() {
        if (cardDone || cardLooks < 2 || picker != null || !prefs().getBoolean("card_auto", true)) return;
        if (!Card.has(this) || !License.ok(this)) return;
        cardDone = true;
        startCard(lastForm);
    }

    private void startCard(Form f) {
        if (cardRunning()) return;
        cardDone = true;
        Card c = Card.load(this);
        if (c == null) {
            say("💳 No card kept - add it in the TTD Filler app", 0xFFFFE082);
            updateBin();
            return;
        }
        cardFill = new CardFill(this, c, (ok, r, details) -> {
            if (ok && prefs().getBoolean("card_forget", false)) {
                Card.clear(this);
                r += "\n🗑 Card deleted from this phone (as you set)";
            }
            report = r;
            reportOk = ok;
            reportUntil = SystemClock.uptimeMillis() + 20_000;
            prefs().edit().putString("last_report", r).putString("last_details", details)
                    .putLong("last_report_at", System.currentTimeMillis()).apply();
            fillBtn.setText("📝 Fill");
            updateBin();
            showInfo();
            h.postDelayed(FillService.this::showInfo, 20_100);
            // Payment pages refuse to pay while an accessibility app is on: off, once the card is in.
            if (ok && prefs().getBoolean("a11y_off", true)) {
                prefs().edit().putString("last_report", r + "\n⏻ Accessibility turned off for paying").apply();
                h.postDelayed(this::turnOffNow, 700);
            }
        });
        fillBtn.setText("⏹ Stop");
        say("💳 Filling the card…", 0xFFFFE082);
        lastForm = null;
        cardFill.start(f);
    }

    private void updateBin() {
        if (binBtn == null) return;
        int want = Card.has(this) ? View.VISIBLE : View.GONE;
        if (binBtn.getVisibility() != want) binBtn.setVisibility(want);
        boolean paying = onCardPage || onPayPage || payAt >= 0 && SystemClock.uptimeMillis() - payAt < 15 * 60_000;
        int off = paying ? View.VISIBLE : View.GONE;
        if (offBtn != null && offBtn.getVisibility() != off) offBtn.setVisibility(off);
    }

    /** ⏻: accessibility off now, for paying (every accessibility app when it may, else TTD Filler). */
    private void turnOffNow() {
        if (go != null) go.cancel();
        if (filler != null) filler.cancel();
        if (cardRunning()) cardFill.cancel();
        String msg = A11yOff.turnOff(this);
        android.widget.Toast.makeText(getApplicationContext(), "⏻ " + msg, android.widget.Toast.LENGTH_LONG).show();
    }

    /** 🗑: a first tap asks, a second one within 3 s deletes the card from this phone. */
    private void binTapped() {
        if (!Card.has(this)) {
            updateBin();
            return;
        }
        if (SystemClock.uptimeMillis() > binArmedUntil) {
            binArmedUntil = SystemClock.uptimeMillis() + 3000;
            say("Tap 🗑 again to delete the card " + Card.label(this) + " from this phone", 0xFFFFAB91);
            h.postDelayed(this::showInfo, 3100);
            return;
        }
        binArmedUntil = 0;
        if (cardRunning()) cardFill.cancel();
        Card.clear(this);
        updateBin();
        report = "🗑 Card deleted from this phone";
        reportOk = true;
        reportUntil = SystemClock.uptimeMillis() + 5000;
        showInfo();
        h.postDelayed(this::showInfo, 5100);
    }

    private void fillTapped() {
        if (goRunning()) {
            go.cancel();
            return;
        }
        if (filler != null && filler.running()) {
            filler.cancel();
            return;
        }
        if (cardRunning()) {
            cardFill.cancel();
            return;
        }
        if (locked()) return;
        // On the payment page 📝 fills the card.
        Form f = lastForm != null && SystemClock.uptimeMillis() - lastFormAt < 1500 ? lastForm : Form.read(this);
        if (f.isCardPage()) {
            if (!Card.has(this)) say("💳 No card kept - add it in the TTD Filler app (💳 Card)", 0xFFFFE082);
            else startCard(f);
            return;
        }
        Booking b = Booking.picked(this);
        if (b == null) {
            openPicker();
            return;
        }
        startFill(b);
    }

    /** ▶ Go: on the slot page - date, tickets, slot, Continue, the pilgrims, Continue, Pay Now. A tap while it runs stops it. */
    private void goTapped() {
        if (goRunning()) {
            go.cancel();
            return;
        }
        if (filler != null && filler.running()) filler.cancel();
        if (cardRunning()) cardFill.cancel();
        if (locked()) return;
        Booking b = Booking.picked(this);
        if (b == null) {
            openPicker();
            return;
        }
        autoDone = true;
        go = new GoRun(this, b, new GoRun.Listener() {
            @Override
            public void progress(String text) {
                say("▶ " + text, 0xFFFFE082);
            }

            @Override
            public void finished(boolean ok, String r, String details) {
                report = r;
                reportOk = ok;
                reportUntil = SystemClock.uptimeMillis() + 20_000;
                prefs().edit().putString("last_report", r).putString("last_details", details)
                        .putLong("last_report_at", System.currentTimeMillis()).apply();
                goBtn.setText("▶ Go");
                fillBtn.setText("📝 Fill");
                if (ok && r.contains("Pressed Pay Now")) payAt = SystemClock.uptimeMillis();
                updateBin();
                showInfo();
                h.postDelayed(FillService.this::showInfo, 20_100);
            }
        });
        goBtn.setText("⏹ Stop");
        go.start();
    }

    // ---- the button ----

    @SuppressLint("ClickableViewAccessibility")
    private void buildPill() {
        pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.VERTICAL);
        pill.setPadding(dp(6), dp(6), dp(6), dp(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xEE311B92);
        bg.setCornerRadius(dp(14));
        pill.setBackground(bg);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        fillBtn = chip("📝 Fill", 0xFF7E57C2);
        goBtn = chip("▶ Go", 0xFF2E7D32);
        Button pick = chip("👥", 0xFF5E35B1);
        binBtn = chip("🗑", 0xFFC62828);
        offBtn = chip("⏻", 0xFF455A64);
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        gap.leftMargin = dp(6);
        LinearLayout.LayoutParams gap2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        gap2.leftMargin = dp(6);
        row.addView(fillBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
        row.addView(goBtn, gap2);
        row.addView(pick, gap);
        LinearLayout.LayoutParams gap3 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        gap3.leftMargin = dp(6);
        row.addView(binBtn, gap3);
        LinearLayout.LayoutParams gap4 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        gap4.leftMargin = dp(6);
        row.addView(offBtn, gap4);
        pill.addView(row);

        info = new TextView(this);
        info.setTextColor(Color.WHITE);
        info.setTextSize(11);
        info.setMaxWidth(dp(230));
        info.setPadding(dp(2), dp(4), dp(2), 0);
        pill.addView(info);

        pillLp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        pillLp.gravity = Gravity.TOP | Gravity.START;
        pillLp.x = prefs().getInt("btn_x", dp(8));
        pillLp.y = prefs().getInt("btn_y", dp(260));

        dragger(fillBtn, this::fillTapped);
        dragger(goBtn, this::goTapped);
        dragger(pick, this::openPicker);
        dragger(binBtn, this::binTapped);
        dragger(offBtn, this::turnOffNow);
        updateBin();
        dragger(info, () -> {
            // A tap on the words: the last report in full for a while.
            if (!report.isEmpty()) {
                reportUntil = SystemClock.uptimeMillis() + 15_000;
                showInfo();
            }
        });
        showInfo();
    }

    /** Drags the whole button when moved; a tap when not. */
    @SuppressLint("ClickableViewAccessibility")
    private void dragger(View v, Runnable tap) {
        final float[] start = new float[4];
        final boolean[] moved = {false};
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    start[0] = e.getRawX();
                    start[1] = e.getRawY();
                    start[2] = pillLp.x;
                    start[3] = pillLp.y;
                    moved[0] = false;
                    view.setAlpha(0.7f);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - start[0], dy = e.getRawY() - start[1];
                    if (!moved[0] && Math.hypot(dx, dy) < dp(8)) return true;
                    moved[0] = true;
                    pillLp.x = Math.max(0, (int) (start[2] + dx));
                    pillLp.y = Math.max(0, (int) (start[3] + dy));
                    if (pillShown) wm.updateViewLayout(pill, pillLp);
                    return true;
                case MotionEvent.ACTION_UP:
                    view.setAlpha(1f);
                    if (moved[0]) prefs().edit().putInt("btn_x", pillLp.x).putInt("btn_y", pillLp.y).apply();
                    else tap.run();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    view.setAlpha(1f);
                    return true;
                default:
                    return false;
            }
        });
    }

    /** Where the 📝 button is on screen (a tap there would hit it, not the page); null when hidden. */
    Rect pillRect() {
        if (!pillShown || pill == null) return null;
        int[] at = new int[2];
        pill.getLocationOnScreen(at);
        return new Rect(at[0], at[1], at[0] + pill.getWidth(), at[1] + pill.getHeight());
    }

    private void setPillShown(boolean show) {
        LiveClock.setShown(show); // the clock comes and goes with the button
        if (show == pillShown || wm == null) return;
        try {
            if (show) wm.addView(pill, pillLp);
            else wm.removeView(pill);
            pillShown = show;
        } catch (RuntimeException ignored) {
        }
    }

    private void say(String text, int colour) {
        info.setText(text);
        info.setTextColor(colour);
    }

    /** The words under the button: the last fill's report for 15 s, else the booking picked. */
    private void showInfo() {
        if (info == null || filler != null && filler.running() || goRunning() || cardRunning()) return;
        if (SystemClock.uptimeMillis() < binArmedUntil) return; // "tap 🗑 again" stays up
        if (!report.isEmpty() && SystemClock.uptimeMillis() < reportUntil) {
            say(shortReport(), reportOk ? 0xFFA5D6A7 : 0xFFFFAB91);
            return;
        }
        Booking b = Booking.picked(this);
        if (Supa.signedIn(this) && !License.ok(this)) say("⛔ " + License.why(this), 0xFFFF8A80);
        else if (!Supa.signedIn(this)) say("Open TTD Filler and sign in", 0xFFFFAB91);
        else if (onCardPage) {
            if (!Card.has(this)) say("💳 No card kept - add it in the TTD Filler app", 0xFFFFE082);
            else say("💳 " + Card.label(this) + (prefs().getBoolean("card_auto", true)
                    ? "\nfills by itself on this page" : "\ntap 📝 Fill to fill it"), Color.WHITE);
        }
        else if (b == null) say("No booking picked - tap 👥", 0xFFFFE082);
        else say(b.title() + (prefs().getBoolean("auto", true) ? "\nfills by itself on the pilgrim page" : ""), Color.WHITE);
    }

    /** The report as it fits under the button: its first 4 lines (all of it is in the app). */
    private String shortReport() {
        String[] lines = report.split("\n");
        if (lines.length <= 4) return report;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 4; i++) b.append(i > 0 ? "\n" : "").append(lines[i]);
        return b.append("\n… ").append(lines.length - 4).append(" more - see the TTD Filler app").toString();
    }

    // ---- 👥 the picker, over the TTD page ----

    private void openPicker() {
        if (picker != null) {
            closePicker();
            return;
        }
        if (locked()) return;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        // Back closes it (it holds the keys while its search box is open).
        LinearLayout panel = new LinearLayout(this) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (e.getAction() == KeyEvent.ACTION_UP) closePicker();
                    return true;
                }
                return super.dispatchKeyEvent(e);
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12), dp(12), dp(12), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(2), 0xFF5E35B1);
        panel.setBackground(bg);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(this);
        t.setText("Pick a booking");
        t.setTextSize(17);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(0xFF311B92);
        head.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button reload = chip("⟳", 0xFF5E35B1);
        Button close = chip("✕", 0xFF757575);
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
        gap.leftMargin = dp(6);
        head.addView(reload, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)));
        head.addView(close, gap);
        panel.addView(head);

        EditText search = new EditText(this);
        search.setHint("Search code, name, mobile");
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setTextColor(Color.BLACK);
        panel.addView(search);

        TextView status = new TextView(this);
        status.setTextSize(12);
        status.setTextColor(0xFF616161);
        panel.addView(status);

        ScrollView sc = new ScrollView(this);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        sc.addView(rows);
        panel.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        Runnable render = () -> fillRows(rows, status, search.getText().toString());
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                render.run();
            }
        });
        Runnable load = () -> {
            status.setText(Booking.cached(this).isEmpty() ? "Loading bookings…" : "Updating the list…");
            new Thread(() -> {
                String err = Booking.refresh(this);
                h.post(() -> {
                    if (picker == null) return;
                    render.run();
                    if (!err.isEmpty()) status.setText("✗ " + err + (Booking.cached(this).isEmpty() ? "" : " - showing the last list"));
                });
            }).start();
        };
        reload.setOnClickListener(v -> load.run());
        close.setOnClickListener(v -> closePicker());

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                dm.widthPixels - dp(24), (int) (dm.heightPixels * 0.62f),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(70);
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        try {
            wm.addView(panel, lp);
            picker = panel;
        } catch (RuntimeException e) {
            return;
        }
        render.run();
        if (!Supa.signedIn(this)) status.setText("Sign in in the TTD Filler app first");
        else load.run(); // always the latest list (a booking just saved on the site shows); the last list meanwhile
    }

    private void fillRows(LinearLayout rows, TextView status, String query) {
        rows.removeAllViews();
        List<Booking> all = Booking.cached(this);
        Booking picked = Booking.picked(this);
        int shown = 0;
        for (Booking b : all) {
            if (!b.matches(query)) continue;
            if (++shown > 300) break;
            boolean on = picked != null && picked.id() == b.id();
            TextView r = new TextView(this);
            StringBuilder sb = new StringBuilder(on ? "✅ " : "").append(b.title());
            List<Booking.Person> ps = b.people();
            if (ps.size() > 1) {
                sb.append("\n   with ");
                for (int i = 1; i < ps.size(); i++) sb.append(i > 1 ? ", " : "").append(ps.get(i).name);
            }
            if (!b.s("mobile").isEmpty()) sb.append("\n   📞 ").append(b.s("mobile"));
            r.setText(sb);
            r.setTextSize(14);
            r.setTextColor(on ? 0xFF1B5E20 : 0xFF212121);
            r.setPadding(dp(8), dp(10), dp(8), dp(10));
            GradientDrawable rb = new GradientDrawable();
            rb.setColor(on ? 0xFFE8F5E9 : 0xFFF3E5F5);
            rb.setCornerRadius(dp(10));
            r.setBackground(rb);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(6);
            r.setOnClickListener(v -> {
                Booking.pick(this, b.id());
                closePicker();
                // Picked on the pilgrim page: filled with it straight away when "by itself" is on.
                autoDone = false;
                formLooks = Math.max(formLooks, 1);
                showInfo();
                queueCheck();
            });
            rows.addView(r, lp);
        }
        status.setText(all.isEmpty() ? "No bookings yet - press ⟳" : shown + " of " + all.size() + " bookings");
    }

    private void closePicker() {
        if (picker == null) return;
        try {
            wm.removeView(picker);
        } catch (RuntimeException ignored) {
        }
        picker = null;
    }

    // ---- small things ----

    private Button chip(String text, int colour) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(12), 0, dp(12), 0);
        GradientDrawable d = new GradientDrawable();
        d.setColor(colour);
        d.setCornerRadius(dp(10));
        b.setBackground(d);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
