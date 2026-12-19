package com.kunukuntla.a11yinspector;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The app's own screen: a header saying whether the round buttons are on, whether the phone is
 * ready to book (and a newer build, or the admin's stop), then four tabs - ✅ Ready (what can
 * make a booking fail on this phone, with a button to fix each), 📋 Report (the last run's
 * report, to share), ⚙ Settings (grouped cards of switches and choices) and ❓ Help (the flows,
 * step by step). Light or dark, as the phone is set.
 */
public class MainActivity extends Activity {

    private Ui ui;
    private TextView status;
    private Runnable refreshDate;
    private TextView report;
    private TextView reportHead;
    private TextView ledgerText;
    /** The header, padded under the status bar once its height is known. */
    private LinearLayout header;
    /** The round picture at the top (the header's, or the sign-in screen's): where the intro's picture lands. */
    private View badgeView;
    /** The header's gold name, and the ready card's mandala (both shine now and then). */
    private TextView titleView;
    /** What is alive on the screen (the dawn, the flames): it rests when untouched, a touch wakes it. */
    private final List<View> living = new ArrayList<>();
    private Ornament.Mandala readyGlow;
    /** The tabs in the bottom bar (the header's ready chip opens the first). */
    private final List<View> tabViews = new ArrayList<>();
    /** ✅ Ready: its lines, the header's chip, the "checked at" line, what was drawn last. */
    private LinearLayout readyBox;
    private TextView readyChip;
    private TextView readyTime;
    private TextView updateChip;
    private String readyKey = "";
    /** When this screen opened (the service may still be connecting for a moment). */
    private long openedAt;
    /** The newest build: 0 = still looking, -1 = couldn't tell. */
    private int latestBuild;
    private final android.os.Handler tick = new android.os.Handler(android.os.Looper.getMainLooper());
    /** While the screen is open: looked at again every 3 s (redrawn only when something changed). */
    private final Runnable readyLoop = new Runnable() {
        @Override
        public void run() {
            renderReady(false);
            tick.postDelayed(this, 3000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ui = new Ui(this);
        // Black and gold: dialogs (the date picker) and the keyboard dark too.
        setTheme(ui.dark ? R.style.Gowtham : R.style.GowthamLight);
        super.onCreate(savedInstanceState);
        bars();
        // ✨ The opening: only when the app is opened fresh (not when the screen is only redrawn).
        boolean intro = savedInstanceState == null
                && getSharedPreferences("settings", MODE_PRIVATE).getBoolean("show_intro", true);
        // Signed out (or no valid licence): only the sign-in screen.
        if (!Auth.signedIn(this)) {
            // Signed in to the account, but the admin hasn't approved it: ask / wait / told no.
            if (Auth.hasSession(this) && !License.waiting(this).isEmpty()) {
                onAccessGate = true;
                setContentView(accessPage());
                return;
            }
            setContentView(signInPage());
            if (intro) Intro.play(this, ui, badgeView);
            return;
        }
        Auth.refreshIfNeeded(this);
        // 📍 Signed in, but location isn't on yet (shared with the admin, required to run): its gate first.
        if (!Locator.ok(this)) {
            onLocationGate = true;
            setContentView(locationPage());
            return;
        }
        Locator.report(this, false);
        openedAt = android.os.SystemClock.uptimeMillis();

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackground(warmPage());
        page.setClipChildren(false);
        header = header();
        // The header in a dawn over the seven hills, a gold lotus line under it.
        Ornament.Dawn dawn = new Ornament.Dawn(this, ui.density);
        living.add(dawn);
        dawn.addView(header, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        page.addView(dawn);
        page.addView(new Ornament.Divider(this, ui.density), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(16)));

        // The four tabs, one shown at a time (the last one opened comes back; ✅ Ready the first time).
        View[] panes = {readyTab(), reportTab(), settingsTab(), helpTab()};
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        for (View v : panes) {
            body.addView(v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }
        SharedPreferences sp = getSharedPreferences("settings", MODE_PRIVATE);
        View tabs = bottomTabs(new String[] {"Ready", "Report", "Settings", "Help"},
                sp.getInt("open_tab", 0), k -> {
                    sp.edit().putInt("open_tab", k).apply();
                    for (int i = 0; i < panes.length; i++) panes[i].setVisibility(i == k ? View.VISIBLE : View.GONE);
                    // The tab comes in softly: a short fade and rise.
                    panes[k].setAlpha(0f);
                    panes[k].setTranslationY(ui.dp(14));
                    panes[k].animate().alpha(1f).translationY(0f).setDuration(240)
                            .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f)).start();
                });
        int open = Math.max(0, Math.min(panes.length - 1, sp.getInt("open_tab", 0)));
        for (int i = 0; i < panes.length; i++) panes[i].setVisibility(i == open ? View.VISIBLE : View.GONE);
        page.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMargins(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(10));
        page.addView(tabs, tlp);
        insets(page, header, ui.dp(10));
        setContentView(page);
        renderReady(true);
        if (intro) Intro.play(this, ui, badgeView);
    }

    /** The page: the theme's dark (or cream), warmed by a soft light of its accent from the top-left. */
    private android.graphics.drawable.Drawable warmPage() {
        GradientDrawable light = new GradientDrawable();
        light.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        light.setColors(new int[] {ui.th.accentAt(ui.dark ? 0x33 : 0x40), ui.th.accentAt(0x0F), ui.th.accentAt(0)});
        light.setGradientCenter(0.1f, 0.02f);
        light.setGradientRadius(getResources().getDisplayMetrics().widthPixels * 1.05f);
        // A big lotus mandala in faint gold lines, low on the right, behind everything.
        Ornament.Mandala mandala = new Ornament.Mandala(Theme.a(ui.dark ? 0x14 : 0x1F, ui.accent), 0.9f, 0.84f, 0.3f, ui.dp(1.1f), 0);
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {
                new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, ui.wash), light, mandala});
    }

    /** The picture in its ring of living flames; a tap shows the darshan (the intro) again. */
    private View emblem(View picture) {
        picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); // the emblem says it, once
        Ornament.Emblem e = new Ornament.Emblem(this, picture, ui.density);
        living.add(e);
        e.setContentDescription("Gowtham - tap for the darshan again");
        e.setOnClickListener(v -> Intro.play(this, ui, badgeView));
        return ui.pressScale(e);
    }

    /** The name's letters: light at the top, deep below, in the theme's colours (set again whenever its size changes). */
    private void goldLetters(TextView t) {
        t.setTextColor(ui.th.titleMid);
        t.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> {
            if (b - tp != ob - ot) goldShader(t);
        });
    }

    private void goldShader(TextView t) {
        float top = t.getPaddingTop(), bottom = Math.max(top + 1, t.getHeight() - t.getPaddingBottom());
        t.getPaint().setShader(new android.graphics.LinearGradient(0, top, 0, bottom,
                new int[] {ui.th.titleTop, ui.th.titleMid, ui.th.titleBottom}, new float[] {0f, 0.5f, 1f},
                android.graphics.Shader.TileMode.CLAMP));
        t.invalidate();
    }

    /** Now and then a band of light runs across the gold: the title, and the ready card. */
    private final Runnable shineLoop = new Runnable() {
        @Override
        public void run() {
            shine();
            tick.postDelayed(this, 8000);
        }
    };

    private void shine() {
        if (!Ornament.moving(this)) return; // resting: no shine either
        TextView t = titleView;
        if (t != null && t.getWidth() > 0 && t.isShown()) {
            float w = t.getWidth();
            android.graphics.LinearGradient g = new android.graphics.LinearGradient(0, 0, w * 0.3f, 0,
                    new int[] {ui.th.titleMid, ui.dark ? 0xFFFFF8E0 : ui.th.titleTop, ui.th.titleMid}, new float[] {0f, 0.5f, 1f},
                    android.graphics.Shader.TileMode.CLAMP);
            android.graphics.Matrix m = new android.graphics.Matrix();
            t.getPaint().setShader(g);
            android.animation.ValueAnimator run = android.animation.ValueAnimator.ofFloat(-w * 0.35f, w * 1.05f);
            run.setDuration(900);
            run.addUpdateListener(v -> {
                m.setTranslate((float) v.getAnimatedValue(), 0);
                g.setLocalMatrix(m);
                t.invalidate();
            });
            run.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator a) {
                    goldShader(t);
                }
            });
            run.start();
        }
        Ornament.Mandala glow = readyGlow;
        if (glow != null && readyBox != null && readyBox.isShown()) {
            android.animation.ValueAnimator run = android.animation.ValueAnimator.ofFloat(0f, 1f);
            run.setStartDelay(350);
            run.setDuration(1100);
            run.addUpdateListener(v -> glow.setShine((float) v.getAnimatedValue()));
            run.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator a) {
                    glow.setShine(-1);
                }
            });
            run.start();
        }
    }

    /** The round picture (Sri Venkateswara and Padmavati) in a thin gold ring. */
    private View badge(int sizeDp) {
        android.widget.ImageView b = new android.widget.ImageView(this);
        b.setImageResource(R.drawable.gowtham_badge);
        b.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        GradientDrawable ring = ui.gold(sizeDp);
        ring.setShape(GradientDrawable.OVAL);
        b.setBackground(ring);
        int p = Math.max(1, ui.dp(sizeDp >= 60 ? 3 : 2));
        b.setPadding(p, p, p, p);
        b.setClipToOutline(true);
        b.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setOval(0, 0, v.getWidth(), v.getHeight());
            }
        });
        b.setElevation(ui.dp(6));
        b.setContentDescription("Gowtham");
        return b;
    }

    @Override
    protected void onPause() {
        super.onPause();
        tick.removeCallbacks(readyLoop);
        tick.removeCallbacks(shineLoop);
        tick.removeCallbacks(accessPoll);
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        if (ev.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) wake();
        return super.dispatchTouchEvent(ev);
    }

    /** The dawn and the flames move again (they rest 45 s after the last touch). */
    private void wake() {
        Ornament.touched();
        for (View v : living) v.invalidate();
    }

    @Override
    protected void onResume() {
        super.onResume();
        wake();
        // On the location gate: open the app the moment location is allowed (back from Settings), or
        // go to sign-in if signed out.
        if (onLocationGate) {
            if (Locator.ok(this) || !Auth.signedIn(this)) recreate();
            return;
        }
        // Waiting for the admin's approval: looked at again now and every few seconds while open.
        if (onAccessGate) {
            if (Auth.signedIn(this) || !Auth.hasSession(this) || !License.waiting(this).equals(accessShown)) {
                recreate();
                return;
            }
            tick.removeCallbacks(accessPoll);
            if (!"need".equals(accessShown)) tick.post(accessPoll);
            return;
        }
        // Signed out meanwhile (here, or the server ended the session / licence): back to sign-in.
        if ((status != null) != Auth.signedIn(this)) {
            recreate();
            return;
        }
        if (status == null) return;
        if (refreshDate != null) refreshDate.run();
        if (ledgerText != null) ledgerText.setText(DeleteLedger.text(DeleteLedger.load(this)));
        boolean on = serviceOn();
        status.setText(on ? "●  Buttons on" : "○  Off · tap to turn on");
        status.setContentDescription(on ? "The Gowtham service is on" : "Off - tap to turn on in Accessibility");
        status.setTextColor(on ? ui.green : ui.red);
        GradientDrawable sb = ui.round(Theme.a(on ? 0x1F : 0x24, on ? ui.green : ui.red), 18);
        sb.setStroke(Math.max(1, ui.dp(1)), Theme.a(on ? 0x59 : 0x66, on ? ui.green : ui.red));
        status.setBackground(sb);
        String text = lastReport();
        reportHead.setText(reportTitle(text));
        report.setText(styled(text.isEmpty() ? "No report yet.\n\nRun 🔍 Scan, ☑ Tick, ⚡ or ▶ Go on the TTD app - its report comes here."
                : reportBody(text)));
        // ✅ Ready looked at again (you may have just fixed something in Settings), then every 3 s.
        renderReady(false);
        tick.removeCallbacks(readyLoop);
        tick.postDelayed(readyLoop, 3000);
        tick.removeCallbacks(shineLoop);
        tick.postDelayed(shineLoop, 2500);
    }

    // ---- the window: drawn under the status and navigation bars (Android 15 does it anyway) --

    private void bars() {
        Window w = getWindow();
        // The window's decor made first: its insets controller is read from it (null before).
        w.getDecorView();
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            android.view.WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                // A light theme: the clock and icons at the top and bottom drawn dark.
                int light = android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                        | android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
                c.setSystemBarsAppearance(ui.dark ? 0 : light, light);
            }
        } else {
            // Older Android: the bars keep their place, coloured to match.
            w.setStatusBarColor(ui.wash[0]);
            w.setNavigationBarColor(ui.bg);
            if (!ui.dark) {
                w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
            }
        }
    }

    /** The status bar's height on {@code top} (as padding), the navigation bar's (and keyboard's) under {@code root}. */
    private void insets(View root, View top, int topPad) {
        root.setOnApplyWindowInsetsListener((v, in) -> {
            int t, b;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets s = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                android.graphics.Insets k = in.getInsets(WindowInsets.Type.ime());
                t = s.top;
                b = Math.max(s.bottom, k.bottom);
            } else {
                t = in.getSystemWindowInsetTop();
                b = in.getSystemWindowInsetBottom();
            }
            if (top != null) top.setPadding(top.getPaddingLeft(), t + topPad, top.getPaddingRight(), top.getPaddingBottom());
            v.setPadding(v.getPaddingLeft(), top == null ? t : v.getPaddingTop(), v.getPaddingRight(), b);
            return in;
        });
    }

    // ---- the header -----------------------------------------------------------------------

    private LinearLayout header() {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(ui.dp(22), ui.dp(12), ui.dp(22), ui.dp(8));
        head.setClipChildren(false);
        head.setClipToPadding(false); // the picture's flames and halo reach into the margin

        // The picture in its ring of flames on the left (a tap: the darshan again), ఓం నమో వేంకటేశాయ,
        // the build as a pill on the right.
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setClipChildren(false);
        badgeView = badge(54);
        top.addView(emblem(badgeView), new LinearLayout.LayoutParams(ui.dp(54), ui.dp(54)));
        TextView om = ui.text("ఓం నమో వేంకటేశాయ", 13, ui.th.omText(), true);
        om.setGravity(Gravity.CENTER);
        om.setSingleLine(true);
        om.setEllipsize(TextUtils.TruncateAt.END);
        om.setLetterSpacing(0.04f);
        om.setShadowLayer(ui.dp(6), 0, 0, ui.th.glowAt(0x99));
        om.setPadding(ui.dp(8), 0, ui.dp(8), 0);
        top.addView(om, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView build = ui.chip("Build " + Updater.current(), ui.th.chip, ui.accent);
        build.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        GradientDrawable bb = ui.round(ui.th.chip, 18);
        bb.setStroke(Math.max(1, ui.dp(1)), Theme.a(ui.dark ? 0x66 : 0x80, ui.accent));
        build.setBackground(bb);
        top.addView(build);
        head.addView(top);

        // The name in big gold letters (a shine runs across now and then), and who is signed in.
        TextView title = ui.display("Gowtham", 36, ui.accent);
        title.setPadding(0, ui.dp(12), 0, 0);
        title.setShadowLayer(ui.dp(12), 0, 0, ui.th.glowAt(0x66));
        goldLetters(title);
        titleView = title;
        head.addView(title);
        String who = Auth.email(this);
        TextView sub = ui.text(who.isEmpty() ? "Signed in" : who, 13.5f, ui.text2, false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        head.addView(sub);

        // Whether the round buttons are on (tap: Accessibility settings), ready to book, a newer build.
        LinearLayout chips = new LinearLayout(this);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        status = ui.chip("", Theme.a(0x1F, ui.green), ui.green);
        status.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        chips.addView(status);
        // Ready to book, or how many things to fix: tap to see them.
        readyChip = ui.chip("", ui.th.chip, ui.text);
        readyChip.setOnClickListener(v -> {
            if (!tabViews.isEmpty()) tabViews.get(0).performClick();
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.leftMargin = ui.dp(8);
        chips.addView(readyChip, rlp);
        updateChip = ui.chip("", ui.th.chip, ui.accent);
        GradientDrawable ub = ui.round(ui.th.chip, 18);
        ub.setStroke(Math.max(1, ui.dp(1)), ui.accent);
        updateChip.setBackground(ub);
        updateChip.setVisibility(View.GONE);
        updateChip.setOnClickListener(v -> Updater.install(this, m -> Toast.makeText(this, m, Toast.LENGTH_LONG).show()));
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        ulp.leftMargin = ui.dp(8);
        chips.addView(updateChip, ulp);
        HorizontalScrollView chipsWide = new HorizontalScrollView(this);
        chipsWide.setHorizontalScrollBarEnabled(false);
        chipsWide.addView(chips);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = ui.dp(14);
        head.addView(chipsWide, clp);
        // ⬆ A newer build of this app is out: tap to update (checked each time the app opens).
        lookForBuild();

        // The admin stopped this phone: said at the top, in red.
        if (License.stopped(this)) {
            TextView stop = ui.text(License.adminMessage(this), 14, Color.WHITE, true);
            stop.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
            stop.setBackground(ui.round(0xE6D70015, 16));
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = ui.dp(12);
            head.addView(stop, slp);
        }
        return head;
    }

    /** The newest build's number: the header's ⬆ chip, and ✅ Ready's build line. */
    private void lookForBuild() {
        latestBuild = 0;
        Updater.latest(n -> {
            latestBuild = n > 0 ? n : -1;
            if (n > Updater.current() && updateChip != null) {
                updateChip.setText("⬆ Build " + n + " ready · tap to update");
                updateChip.setVisibility(View.VISIBLE);
            }
            renderReady(false);
        });
    }

    /**
     * The tabs as a floating dark pill bar at the bottom: each a line icon over its name; the
     * open one sits on a gold pill that glides across to the tab tapped (a light tick under the
     * finger). {@code pick} gets the tab tapped.
     */
    private View bottomTabs(String[] names, int chosen, java.util.function.IntConsumer pick) {
        tabViews.clear();
        int[] at = {Math.max(0, Math.min(names.length - 1, chosen))};
        boolean[] gliding = {false};
        // The gold pill under the open tab (its shadow gold, where the phone can colour shadows).
        View pill = new View(this);
        pill.setBackground(ui.gold(24));
        pill.setElevation(ui.dp(6));
        if (Build.VERSION.SDK_INT >= 28) {
            pill.setOutlineSpotShadowColor(ui.goldMid);
            pill.setOutlineAmbientShadowColor(ui.goldMid);
        }
        LinearLayout items = new LinearLayout(this);
        items.setTranslationZ(ui.dp(8)); // drawn over the pill
        // The pill is laid out under the first tab, as big as a tab, and moved across to the open one.
        android.widget.FrameLayout bar = new android.widget.FrameLayout(this) {
            @Override
            protected void onLayout(boolean changed, int l, int t, int r, int b) {
                super.onLayout(changed, l, t, r, b);
                if (items.getChildCount() == 0) return;
                View first = items.getChildAt(0);
                int x = items.getLeft() + first.getLeft(), y = items.getTop() + first.getTop();
                pill.layout(x, y, x + first.getWidth(), y + first.getHeight());
                if (!gliding[0]) pill.setTranslationX(items.getChildAt(at[0]).getLeft() - first.getLeft());
            }
        };
        bar.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
        bar.setBackground(ui.edged(ui.th.barTop, ui.th.barBottom, 30));
        bar.setElevation(ui.dp(10));
        bar.addView(pill, new android.widget.FrameLayout.LayoutParams(0, 0));
        bar.addView(items, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        int[] kinds = {Ornament.TabIcon.READY, Ornament.TabIcon.REPORT, Ornament.TabIcon.SETTINGS, Ornament.TabIcon.HELP};
        List<Ornament.TabIcon> icons = new ArrayList<>();
        List<TextView> labels = new ArrayList<>();
        Runnable paint = () -> {
            for (int i = 0; i < icons.size(); i++) {
                boolean on = i == at[0];
                icons.get(i).setColour(on ? ui.onGold : ui.text2);
                labels.get(i).setTextColor(on ? ui.onGold : ui.text2);
                tabViews.get(i).setContentDescription(names[i] + (on ? ", open" : ""));
            }
        };
        for (int i = 0; i < names.length; i++) {
            int k = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(7));
            Ornament.TabIcon icon = new Ornament.TabIcon(this, kinds[Math.min(i, kinds.length - 1)]);
            item.addView(icon, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
            TextView name = ui.text(names[i], 11.5f, ui.text2, true);
            name.setGravity(Gravity.CENTER);
            name.setSingleLine(true);
            name.setLineSpacing(0, 1f);
            name.setPadding(0, ui.dp(3), 0, 0);
            item.addView(name);
            item.setOnClickListener(v -> {
                boolean moved = at[0] != k;
                at[0] = k;
                paint.run();
                if (moved) {
                    Ui.tick(v);
                    gliding[0] = true;
                    pill.animate().translationX(v.getLeft() - items.getChildAt(0).getLeft()).setDuration(360)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(1.2f))
                            .withEndAction(() -> gliding[0] = false).start();
                }
                pick.accept(k);
            });
            ui.pressScale(item);
            icons.add(icon);
            labels.add(name);
            tabViews.add(item);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) lp.leftMargin = ui.dp(4);
            items.addView(item, lp);
        }
        paint.run();
        return bar;
    }

    // ---- ✅ Ready: what can make a booking fail on this phone --------------------------------

    private View readyTab() {
        readyBox = new LinearLayout(this);
        readyBox.setOrientation(LinearLayout.VERTICAL);
        readyBox.setPadding(0, ui.dp(4), 0, ui.dp(32));
        ScrollView scroll = scroller();
        scroll.addView(readyBox);
        return scroll;
    }

    /** A scrolling page whose content fades softly away at its top and bottom edges. */
    private ScrollView scroller() {
        ScrollView s = new ScrollView(this);
        s.setVerticalFadingEdgeEnabled(true);
        s.setFadingEdgeLength(ui.dp(26));
        return s;
    }

    /** What ✅ Ready's buttons need from this screen. */
    private final ReadyCheck.Host readyHost = new ReadyCheck.Host() {
        @Override
        public void pickDate() {
            MainActivity.this.pickDate(getSharedPreferences("settings", MODE_PRIVATE), () -> {
                if (refreshDate != null) refreshDate.run();
                renderReady(true);
            });
        }

        @Override
        public void update() {
            Updater.install(MainActivity.this, m -> Toast.makeText(MainActivity.this, m, Toast.LENGTH_LONG).show());
        }

        @Override
        public void checkBuildAgain() {
            lookForBuild();
            renderReady(false);
        }

        @Override
        public void settingChanged() {
            // Drawn again everywhere (⚙ Settings' switches show the change too); ✅ Ready stays open.
            runOnUiThread(MainActivity.this::recreate);
        }

        @Override
        public void recheck() {
            runOnUiThread(() -> renderReady(true));
        }
    };

    /** Every check again: the header's chip and the time always; the lines only when something changed. */
    private void renderReady(boolean force) {
        if (readyBox == null || isFinishing()) return;
        List<ReadyCheck.Item> items;
        try {
            items = ReadyCheck.run(this, readyHost, latestBuild, openedAt);
        } catch (RuntimeException e) {
            items = new ArrayList<>();
            items.add(new ReadyCheck.Item(ReadyCheck.WARN, "⚠", "Couldn't check everything", String.valueOf(e), null, null));
        }
        int bad = ReadyCheck.count(items, ReadyCheck.BAD), warn = ReadyCheck.count(items, ReadyCheck.WARN);
        if (readyChip != null) {
            readyChip.setText(ReadyCheck.chip(bad, warn));
            if (bad == 0 && warn == 0) {
                readyChip.setTextColor(ui.onGold);
                readyChip.setBackground(ui.gold(18));
            } else {
                int c = bad > 0 ? ui.red : ui.orange;
                readyChip.setTextColor(c);
                GradientDrawable rb = ui.round((c & 0xFFFFFF) | 0x24000000, 18);
                rb.setStroke(Math.max(1, ui.dp(1)), (c & 0xFFFFFF) | 0x66000000);
                readyChip.setBackground(rb);
            }
            readyChip.setContentDescription("Ready check: " + ReadyCheck.summary(bad, warn) + ". Tap to see it");
        }
        StringBuilder key = new StringBuilder();
        for (ReadyCheck.Item i : items) key.append(i.key()).append('\n');
        if (force || !key.toString().equals(readyKey)) {
            readyKey = key.toString();
            readyBox.removeAllViews();
            readyBox.addView(readySummary(bad, warn, ReadyCheck.count(items, ReadyCheck.OK)));
            readySection("To fix first", items, ReadyCheck.BAD);
            readySection("Worth checking", items, ReadyCheck.WARN);
            readySection("All good", items, ReadyCheck.OK);
            readySection("Good to know", items, ReadyCheck.INFO);
            readyBox.addView(ui.footnote("Open this about 10 minutes before booking. Nothing changes by itself: "
                    + "each button opens the place to fix it. Looked at again every few seconds."));
            if (force) {
                for (int i = 0; i < readyBox.getChildCount(); i++) {
                    View v = readyBox.getChildAt(i);
                    v.setAlpha(0f);
                    v.setTranslationY(ui.dp(18));
                    v.animate().alpha(1f).translationY(0f).setStartDelay(70L * i).setDuration(320)
                            .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f)).start();
                }
            }
        }
        // No time of day here: the 🕒 clock is the one to go by (a time here, redrawn every 3 s, lags it).
        if (readyTime != null) readyTime.setText("Checked just now");
    }

    /**
     * The big card at the top, raised on a deeper layer: gold when the phone is ready to book;
     * kumkum red in a gold rim when something is to fix; dark in an orange rim when there are only
     * things to check. Its ↻ button checks again; the ring round it fills with how much is good,
     * sweeping round each time the card is drawn afresh.
     */
    private View readySummary(int bad, int warn, int good) {
        boolean ready = bad == 0 && warn == 0;
        int ink, soft, lines, under;
        android.graphics.drawable.Drawable face;
        if (ready) {
            ink = ui.onGold;
            soft = Theme.a(0xB3, ui.onGold);
            lines = Theme.a(0x3D, ui.goldUnder);
            face = ui.gold(30);
            under = ui.goldUnder;
        } else if (bad > 0) {
            ink = 0xFFFFF4E6;
            soft = 0xBFFFE3C4;
            lines = Theme.a(0x33, ui.goldLight);
            face = ui.edged(0xFFB3241F, 0xFF6E0C0C, 30, Theme.a(0xF2, ui.goldLight));
            under = 0xFF3A0606;
        } else {
            ink = ui.dark ? 0xFFFFB347 : 0xFF9A4A00;
            soft = ui.dark ? 0xA6FFE3C4 : Theme.a(0xCC, ui.text2);
            lines = Theme.a(0x24, ui.accent);
            face = ui.edged(Theme.mix(ui.th.cardTop, ui.orange, ui.dark ? 0.10f : 0.08f),
                    Theme.mix(ui.th.cardBottom, ui.orange, ui.dark ? 0.04f : 0.03f), 30, Theme.a(0xE6, ui.orange));
            under = ui.dark ? Theme.mix(ui.bg, 0xFF000000, 0.3f) : Theme.mix(ui.bg, 0xFF6F5B45, 0.35f);
        }
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(ui.dp(22), ui.dp(20), ui.dp(16), ui.dp(20 + 12));
        // A lotus mandala pressed into it on the right, in fine lines; now and then a shine runs across.
        readyGlow = new Ornament.Mandala(lines, 0.84f, 0.5f, 0.42f, ui.dp(1.2f), ui.dp(30));
        android.graphics.drawable.LayerDrawable slab = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {
                ui.slab(face, under, 30, 12), readyGlow});
        slab.setLayerInset(1, 0, 0, 0, ui.dp(12));
        card.setBackground(slab);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView label = ui.text("READY CHECK", 11.5f, soft, true);
        label.setLetterSpacing(0.12f);
        words.addView(label);
        TextView big = ui.display(ReadyCheck.summary(bad, warn), 28, ink);
        big.setPadding(0, ui.dp(4), 0, ui.dp(2));
        words.addView(big);
        readyTime = ui.text("", 13.5f, soft, false);
        words.addView(readyTime);
        top.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        // Check again: a round button (dark on the gold card, gold on the others) in its ring.
        android.widget.FrameLayout dial = new android.widget.FrameLayout(this);
        Ornament.Ring ring = new Ornament.Ring(this, ui.dp(3.5f),
                ready ? Theme.a(0x26, ui.onGold) : bad > 0 || ui.dark ? 0x29FFFFFF : Theme.a(0x26, ui.text),
                ready ? Theme.a(0xD9, ui.onGold) : bad > 0 || ui.dark ? ui.goldLight : ui.goldDeep);
        dial.addView(ring, new android.widget.FrameLayout.LayoutParams(ui.dp(68), ui.dp(68), Gravity.CENTER));
        TextView again = ui.text("↻", 22, ready ? (ui.dark ? Color.WHITE : ui.bg) : ui.onGold, true);
        again.setGravity(Gravity.CENTER);
        again.setBackground(ui.pressable(ready ? ui.oval(ui.dark ? 0xFF141418 : ui.text) : ui.goldOval(), 28));
        again.setElevation(ui.dp(4));
        ui.pressScale(again);
        again.setContentDescription("Check again");
        again.setOnClickListener(v -> {
            NetTime.checkIfDue();
            renderReady(true);
            Toast.makeText(this, "Checked again", Toast.LENGTH_SHORT).show();
        });
        dial.addView(again, new android.widget.FrameLayout.LayoutParams(ui.dp(52), ui.dp(52), Gravity.CENTER));
        top.addView(dial, new LinearLayout.LayoutParams(ui.dp(68), ui.dp(68)));
        int all = good + warn + bad;
        ring.setPart(all == 0 ? 0 : good / (float) all, true);
        card.addView(top);

        // How it stands: a mark for each kind of line.
        LinearLayout counts = new LinearLayout(this);
        counts.setPadding(0, ui.dp(14), 0, 0);
        if (ready) {
            counts.addView(readyCount("✓ " + good + " good", Theme.a(0x26, ui.onGold), ink));
        } else if (bad > 0) {
            counts.addView(readyCount("✓ " + good + " good", 0x29FFFFFF, ink));
            if (warn > 0) counts.addView(readyCount("! " + warn + " to check", 0x33000000, 0xFFFFC46B));
            counts.addView(readyCount("✗ " + bad + " to fix", 0x4D000000, Color.WHITE));
        } else {
            counts.addView(readyCount("✓ " + good + " good", Theme.a(0x1F, ui.accent), ui.accent));
            counts.addView(readyCount("! " + warn + " to check", Theme.a(0x29, ui.orange), ink));
        }
        card.addView(counts);

        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(4));
        wrap.addView(card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return wrap;
    }

    /** A small count on the big card ("✓ 10 good"). */
    private TextView readyCount(String s, int fill, int colour) {
        TextView t = ui.chip(s, fill, colour);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        t.setPadding(ui.dp(10), ui.dp(5), ui.dp(10), ui.dp(5));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = ui.dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    /** One kind of line (to fix, to check, good, to know) as a titled card; nothing when there are none. */
    private void readySection(String title, List<ReadyCheck.Item> items, int level) {
        List<View> rows = new ArrayList<>();
        for (ReadyCheck.Item i : items) if (i.level == level) rows.add(readyRow(i));
        if (rows.isEmpty()) return;
        readyBox.addView(ui.group(title + (level == ReadyCheck.OK ? " · " + rows.size() : ""), rows.toArray(new View[0])));
    }

    /**
     * A line: its icon on the colour of how it stands (gold good, orange to check, red to fix),
     * what it is, and its fix button - or a round mark: ✓ on gold, ! on orange, ✗ on red.
     */
    private View readyRow(ReadyCheck.Item i) {
        int colour = i.level == ReadyCheck.BAD ? ui.red : i.level == ReadyCheck.WARN ? ui.orange
                : i.level == ReadyCheck.OK ? ui.accent : ui.text2;
        View end = null;
        if (i.fix != null) {
            TextView b = i.level == ReadyCheck.BAD ? ui.goldPill(i.fixLabel) : ui.tonal(i.fixLabel);
            b.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
            b.setOnClickListener(v -> i.fix.run());
            end = b;
        } else if (i.level == ReadyCheck.BAD) {
            end = ui.mark("✗", ui.oval(ui.red), Color.WHITE);
        } else if (i.level == ReadyCheck.WARN) {
            end = ui.mark("!", ui.oval(ui.orange), 0xFF1A1206);
        } else if (i.level == ReadyCheck.OK) {
            end = ui.mark("✓", ui.goldOval(), ui.onGold);
        }
        LinearLayout r = ui.row(i.icon, colour, i.title, i.detail, end, null);
        r.getChildAt(0).setBackground(ui.iconDisc(colour)); // the icon's disc in how it stands
        r.setContentDescription((i.level == ReadyCheck.BAD ? "To fix: " : i.level == ReadyCheck.WARN ? "To check: "
                : i.level == ReadyCheck.OK ? "Good: " : "") + i.title + ". " + i.detail);
        return r;
    }

    // ---- 📋 Report ------------------------------------------------------------------------

    private View reportTab() {
        LinearLayout tab = new LinearLayout(this);
        tab.setOrientation(LinearLayout.VERTICAL);
        tab.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(12));

        // Share / Copy / Save / ⚡ Full report: four equal buttons, an icon over a word.
        LinearLayout actions = new LinearLayout(this);
        View shareButton = action("📤", "Share", v -> share());
        shareButton.setBackground(ui.pressable(ui.gold(20), 20));
        ((TextView) ((LinearLayout) shareButton).getChildAt(1)).setTextColor(ui.onGold);
        actions.addView(shareButton, actionLp(0));
        actions.addView(action("📋", "Copy", v -> copy()), actionLp(1));
        actions.addView(action("💾", "Save", v -> save()), actionLp(1));
        // Everything to find a fault (was long-press ⚡, which now ticks all at once).
        actions.addView(action("⚡", "Full report", v -> {
            String all = FastTick.fullReport();
            if (all == null) {
                Toast.makeText(this, "Turn the Gowtham service on first", Toast.LENGTH_SHORT).show();
                return;
            }
            ClipboardManager cb = getSystemService(ClipboardManager.class);
            if (cb != null) cb.setPrimaryClip(ClipData.newPlainText("Gowtham report", all));
            Toast.makeText(this, "⚡ Full report copied - paste it in a chat", Toast.LENGTH_LONG).show();
        }), actionLp(1));
        tab.addView(actions);

        // The report itself, in a card: its first line as a title, the rest as it was written.
        LinearLayout card = ui.cardBox();
        reportHead = ui.text("", 15, ui.text, true);
        reportHead.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(10));
        card.addView(reportHead);
        card.addView(ui.hairline(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(0.6f))));
        report = new TextView(this);
        report.setTypeface(Typeface.MONOSPACE);
        report.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        report.setTextColor(ui.text);
        report.setLineSpacing(ui.dp(1.5f), 1f);
        report.setTextIsSelectable(true);
        report.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(24));
        HorizontalScrollView wide = new HorizontalScrollView(this);
        wide.setHorizontalScrollBarEnabled(false);
        wide.setHorizontalFadingEdgeEnabled(true);
        wide.setFadingEdgeLength(ui.dp(20));
        wide.addView(report);
        ScrollView scroll = scroller();
        scroll.addView(wide);
        card.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        lp.topMargin = ui.dp(14);
        tab.addView(card, lp);
        return tab;
    }

    /**
     * The report as shown (its text unchanged): what came of it bold and larger, headings gold,
     * a step's time dimmed, ✓ green, ✗ red, ⚠ orange.
     */
    private CharSequence styled(String body) {
        android.text.SpannableString out = new android.text.SpannableString(body);
        int flags = android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
        for (int[] m : ReportText.marks(body)) {
            switch (m[2]) {
                case ReportText.LEAD:
                    out.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), m[0], m[1], flags);
                    out.setSpan(new android.text.style.RelativeSizeSpan(1.12f), m[0], m[1], flags);
                    out.setSpan(new android.text.style.ForegroundColorSpan(ui.dark ? 0xFFFFF4DC : ui.text), m[0], m[1], flags);
                    break;
                case ReportText.HEADING:
                    out.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), m[0], m[1], flags);
                    out.setSpan(new android.text.style.ForegroundColorSpan(ui.dark ? ui.goldLight : ui.accent), m[0], m[1], flags);
                    break;
                case ReportText.TIME:
                    out.setSpan(new android.text.style.ForegroundColorSpan(Theme.mix(ui.text2, ui.accent, 0.25f)), m[0], m[1], flags);
                    break;
                case ReportText.GOOD:
                    out.setSpan(new android.text.style.ForegroundColorSpan(ui.green), m[0], m[1], flags);
                    break;
                case ReportText.BAD:
                    out.setSpan(new android.text.style.ForegroundColorSpan(ui.red), m[0], m[1], flags);
                    break;
                default:
                    out.setSpan(new android.text.style.ForegroundColorSpan(ui.orange), m[0], m[1], flags);
                    break;
            }
        }
        return out;
    }

    /** The report without its first line (that is the card's title); Share / Copy / Save still give all of it. */
    private static String reportBody(String text) {
        int nl = text.indexOf('\n');
        if (nl < 0) return "";
        int from = nl + 1;
        while (from < text.length() && text.charAt(from) == '\n') from++;
        return text.substring(from);
    }

    /** The report's first line (what ran), for the card's title. */
    private static String reportTitle(String text) {
        if (text.isEmpty()) return "📋 Last report";
        int nl = text.indexOf('\n');
        String first = (nl < 0 ? text : text.substring(0, nl)).trim();
        return first.isEmpty() ? "📋 Last report" : first;
    }

    private LinearLayout.LayoutParams actionLp(int i) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        if (i > 0) lp.leftMargin = ui.dp(10);
        return lp;
    }

    /** A square button: an icon over its name. */
    private View action(String icon, String name, View.OnClickListener onTap) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setPadding(ui.dp(4), ui.dp(14), ui.dp(4), ui.dp(12));
        b.setBackground(ui.pressable(ui.edged(ui.th.cardTop, ui.card, 20), 20));
        TextView i = ui.text(icon, 21, ui.accent, false);
        i.setGravity(Gravity.CENTER);
        b.addView(i);
        TextView n = ui.text(name, 12.5f, ui.text, true);
        n.setGravity(Gravity.CENTER);
        n.setSingleLine(true);
        n.setPadding(0, ui.dp(4), 0, 0);
        b.addView(n);
        b.setContentDescription(name);
        b.setOnClickListener(onTap);
        return ui.pressScale(b);
    }

    private String lastReport() {
        try (FileInputStream in = openFileInput(InspectorService.REPORT_FILE)) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) buf.write(b, 0, n);
            return buf.toString(StandardCharsets.UTF_8.name());
        } catch (java.io.IOException e) {
            return "";
        }
    }

    private void share() {
        String text = lastReport();
        if (text.isEmpty()) {
            Toast.makeText(this, "No scan yet", Toast.LENGTH_SHORT).show();
            return;
        }
        // Very long reports go as a file (text shares have size limits).
        if (text.length() > 90000) {
            Uri uri = saveFile(text);
            if (uri == null) return;
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newRawUri("report", uri));
            startActivity(Intent.createChooser(send, "Share the scan"));
            return;
        }
        startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, text), "Share the scan"));
    }

    private void copy() {
        String text = lastReport();
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        cm.setPrimaryClip(ClipData.newPlainText("A11y scan", text));
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
    }

    private void save() {
        String text = lastReport();
        if (text.isEmpty()) {
            Toast.makeText(this, "No scan yet", Toast.LENGTH_SHORT).show();
            return;
        }
        if (saveFile(text) != null) {
            Toast.makeText(this, "Saved to Downloads", Toast.LENGTH_LONG).show();
        }
    }

    /** Writes the report into Downloads (Android 10+); returns its address, or null. */
    private Uri saveFile(String text) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Toast.makeText(this, "Saving needs Android 10 or newer - use Share or Copy",
                    Toast.LENGTH_LONG).show();
            return null;
        }
        ContentValues v = new ContentValues();
        v.put(MediaStore.Downloads.DISPLAY_NAME, "a11y-scan-" + System.currentTimeMillis() + ".txt");
        v.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
        v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
        Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        if (uri == null) return null;
        try (OutputStream out = getContentResolver().openOutputStream(uri)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            return uri;
        } catch (java.io.IOException e) {
            Toast.makeText(this, "Couldn't save: " + e.getMessage(), Toast.LENGTH_LONG).show();
            return null;
        }
    }

    // ---- ⚙ Settings -----------------------------------------------------------------------

    private View settingsTab() {
        SharedPreferences sp = getSharedPreferences("settings", MODE_PRIVATE);
        LinearLayout s = new LinearLayout(this);
        s.setOrientation(LinearLayout.VERTICAL);
        s.setPadding(0, ui.dp(2), 0, ui.dp(32));

        s.addView(ui.group("🎨 Colour theme", themePicker(sp)));
        s.addView(ui.footnote("The app's screen in the colours you like. The round buttons over the TTD page and the intro keep their black and gold."));

        s.addView(ui.group("Round buttons on the screen", buttonTiles(sp),
                ui.switchRow(sp, "show_page", true, "📍", 0x1565C0, "Page badge", "The pill at the top: which page is open"),
                ui.switchRow(sp, "show_clock", true, "🕒", 0x37474F, "Clock", "Internet time, top right - drag it anywhere")));
        s.addView(ui.footnote("Tap a button to show or hide it. A hidden one only leaves the screen - what it does keeps working."));

        s.addView(ui.group("⚡ Fast tick", fastSpeed(sp)));
        s.addView(ui.footnote("A pause before each next box: Fastest none, Fast 0.1 s, Medium 0.25 s, Slow 0.5 s."));

        s.addView(autoPage2(sp));
        List<View> dayRows = ui.pickList(dayLabels(), dayIndex(sp), k -> sp.edit().putString("date_fallback", DayPick.MODES[k]).apply());
        s.addView(ui.group("If that date isn't open (green / yellow), take", dayRows.toArray(new View[0])));

        s.addView(ui.group("🤖 Auto flow · pages 3 and 4",
                ui.switchRow(sp, "auto_start_page3", true, "☑", 0x6A2C91, "Start Tick by itself on page 3",
                        "Off: you start Tick"),
                ui.switchRow(sp, "auto_delete_missed", false, "🗑", 0xC62828, "After every Tick, delete the rows not ticked",
                        "Back to page 1, delete them, try once more"),
                ui.switchRow(sp, "delete_name_check", true, "🔎", 0x455A64, "Delete checks each name",
                        "Off: deletes by number only - careful"),
                ui.row("✅", 0x2E7D32, "Page 4", "Confirm is pressed the moment it shows", null, null)));
        s.addView(ui.footnote("The 🤖 button turns the Auto flow on and off."));

        s.addView(ui.group("🗑 Delete list · this booking only", deleteList()));
        s.addView(ui.group("🧪 Test mode", testMode(sp)));
        s.addView(ui.group("✨ App",
                ui.switchRow(sp, "show_intro", true, "✨", 0xFFB81C, "Intro animation",
                        "A darshan at dawn on the seven hills when the app starts - the temple doors open, the aarti goes round - a tap skips it"),
                ui.switchRow(sp, "intro_bell", true, "🔔", 0xFFB81C, "Intro sounds",
                        "A conch at daybreak, the temple bell as the doors open, the aarti bell - never when the phone is silent, on vibrate or Do Not Disturb")));
        s.addView(ui.group("📱 Phone setup", phoneSetup()));
        s.addView(ui.group("⬆ Updates", updates()));
        s.addView(ui.group("👤 Account", account()));
        ScrollView scroll = scroller();
        scroll.addView(s);
        return scroll;
    }

    /**
     * 🎨 The colour themes, three to a row, each a small picture of itself (its dawn, its hills, its
     * accent card); the one on is ringed. A tap puts another on: the screen is drawn again in it.
     */
    private View themePicker(SharedPreferences sp) {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(ui.dp(10), ui.dp(12), ui.dp(10), ui.dp(8));
        LinearLayout row = null;
        for (int i = 0; i < Theme.ALL.length; i++) {
            Theme t = Theme.ALL[i];
            if (i % 3 == 0) {
                row = new LinearLayout(this);
                grid.addView(row);
            }
            boolean on = t == ui.th;
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER_HORIZONTAL);
            tile.setPadding(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(6));
            tile.addView(new Ornament.Swatch(this, t, on, ui.line, ui.density),
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(98)));
            TextView name = ui.text((on ? "✓ " : "") + t.name, 12.5f, on ? ui.accent : ui.text, on);
            name.setGravity(Gravity.CENTER);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setPadding(0, ui.dp(6), 0, 0);
            tile.addView(name);
            tile.setContentDescription(t.name + " colour theme" + (on ? ", on" : ""));
            tile.setBackground(ui.rippleOnly());
            tile.setOnClickListener(v -> {
                if (t == ui.th) return;
                sp.edit().putString("theme", t.key).apply();
                Ui.tick(v);
                v.postDelayed(this::recreate, 140); // the press seen first, then the screen in its new colours
            });
            ui.pressScale(tile);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            lp.setMargins(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));
            row.addView(tile, lp);
        }
        return grid;
    }

    /** The round buttons as tiles, three in a row, each showing how it looks; tap to show / hide. */
    private View buttonTiles(SharedPreferences sp) {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(6));
        grid.addView(wideTile(sp, "show_fast", "⚡\nFast", "⚡ Fast", "Tap: box by box · long-press: all at once", "Fast"));
        grid.addView(wideTile(sp, FastTick.SHOW_ALL, "⚡⚡\nAll", "⚡⚡ All at once",
                "Tap: every box at once - then the same finish as ⚡", "All at once"));
        LinearLayout row = null;
        int n = InspectorService.SHOWN_KEYS.length;
        for (int i = 0; i < n; i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(this);
                grid.addView(row);
            }
            String key = "show_" + InspectorService.SHOWN_KEYS[i];
            String name = InspectorService.SHOWN_NAMES[i];
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER_HORIZONTAL);
            tile.setPadding(ui.dp(4), ui.dp(10), ui.dp(4), ui.dp(8));
            TextView disc = ui.text(InspectorService.SHOWN_ICONS[i], 19, Glass.INK, false);
            disc.setGravity(Gravity.CENTER);
            disc.setBackground(Glass.button(InspectorService.SHOWN_COLOURS[i], ui.density));
            tile.addView(disc, new LinearLayout.LayoutParams(ui.dp(46), ui.dp(46)));
            TextView label = ui.text(name, 13.5f, ui.text, true);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, ui.dp(6), 0, 0);
            tile.addView(label);
            TextView state = ui.text("", 12, ui.text2, false);
            state.setGravity(Gravity.CENTER);
            tile.addView(state);
            Runnable paint = () -> {
                boolean on = sp.getBoolean(key, InspectorService.shownDefault(key.substring(5)));
                disc.setAlpha(on ? 1f : 0.35f);
                state.setText(on ? "✓ Shown" : "Hidden");
                state.setTextColor(on ? ui.accent : ui.text2);
                GradientDrawable bg = ui.round(on ? ui.accentSoft : ui.field, 14);
                if (on) bg.setStroke(ui.dp(1.5f), ui.accent);
                tile.setBackground(bg);
                tile.setContentDescription(name + (on ? ", shown" : ", hidden"));
            };
            paint.run();
            tile.setOnClickListener(v -> {
                sp.edit().putBoolean(key, !sp.getBoolean(key, InspectorService.shownDefault(key.substring(5)))).apply();
                paint.run();
                Ui.tick(v);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            lp.setMargins(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
            ui.pressScale(tile);
            row.addView(tile, lp);
        }
        return grid;
    }

    /**
     * A round button as a wide tile (⚡ Fast, ⚡⚡ All at once): the button as it looks ({@code face}),
     * its name, what it does, and shown / hidden - a tap changes it (setting {@code key}, on until hidden).
     */
    private View wideTile(SharedPreferences sp, String key, String face, String title, String what, String says) {
        LinearLayout tile = new LinearLayout(this);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPadding(ui.dp(12), ui.dp(12), ui.dp(14), ui.dp(12));
        Glass.RoundText disc = new Glass.RoundText(this);
        disc.setText(face);
        disc.setTextColor(Glass.INK);
        disc.setTypeface(Typeface.DEFAULT_BOLD);
        disc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        disc.setLineSpacing(0, 0.9f);
        disc.setGravity(Gravity.CENTER);
        disc.setBackground(Glass.button(0xEF6C00, ui.density));
        tile.addView(disc, new LinearLayout.LayoutParams(ui.dp(54), ui.dp(54)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(ui.dp(14), 0, ui.dp(8), 0);
        words.addView(ui.text(title, 16, ui.text, true));
        words.addView(ui.text(what, 13, ui.text2, false));
        tile.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView state = ui.text("", 12.5f, ui.text2, true);
        tile.addView(state);
        Runnable paint = () -> {
            boolean on = sp.getBoolean(key, true);
            disc.setAlpha(on ? 1f : 0.35f);
            state.setText(on ? "✓ Shown" : "Hidden");
            state.setTextColor(on ? ui.accent : ui.text2);
            GradientDrawable bg = ui.round(on ? ui.accentSoft : ui.field, 16);
            if (on) bg.setStroke(ui.dp(1.5f), ui.accent);
            tile.setBackground(bg);
            tile.setContentDescription(says + (on ? ", shown" : ", hidden"));
        };
        paint.run();
        tile.setOnClickListener(v -> {
            sp.edit().putBoolean(key, !sp.getBoolean(key, true)).apply();
            paint.run();
            Ui.tick(v);
        });
        ui.pressScale(tile);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(6));
        tile.setLayoutParams(lp);
        return tile;
    }

    /** ⚡'s ticking speed as four choices side by side (a pause before each next box). */
    private View fastSpeed(SharedPreferences sp) {
        long gap = sp.getLong("fast_gap_ms", 0);
        int chosen = 0;
        for (int k = 0; k < FastTick.GAPS.length; k++) if (FastTick.GAPS[k] == gap) chosen = k;
        TextView value = ui.value("");
        Runnable say = () -> {
            long g = sp.getLong("fast_gap_ms", 0);
            value.setText(g == 0 ? "no pause" : g + " ms a box");
        };
        say.run();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(ui.row("⚡", 0xEF6C00, "Speed", null, value, null));
        View seg = ui.segmented(FastTick.GAP_NAMES, chosen, k -> {
            sp.edit().putLong("fast_gap_ms", FastTick.GAPS[k]).apply();
            say.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(ui.dp(14), 0, ui.dp(14), ui.dp(14));
        box.addView(seg, lp);
        return box;
    }

    /** Page 2: what ▶ Go picks (as 📅 Book saved it), and the date - tap to choose it on a calendar. */
    private View autoPage2(SharedPreferences sp) {
        List<View> rows = new ArrayList<>();
        Booker.Plan sv = new Booker.Plan();
        Booker.loadPicks(sp, sv);
        for (int i = 0; i < Booker.LEVELS.length; i++) {
            rows.add(info(Booker.LEVELS[i], sv.pick[i].isEmpty() ? "As the page has it" : sv.pick[i]));
        }
        String radio = sp.getString("book_radio", "");
        rows.add(info("Slot", radio.isEmpty() ? "The first" : radio));

        // The date picked on a calendar (no typing): tap the row; ✕ clears it.
        TextView clear = ui.text("✕", 17, ui.text2, true);
        clear.setPadding(ui.dp(12), ui.dp(6), ui.dp(4), ui.dp(6));
        clear.setContentDescription("No date");
        TextView dateValue = ui.value("");
        LinearLayout end = new LinearLayout(this);
        end.setGravity(Gravity.CENTER_VERTICAL);
        end.addView(dateValue);
        end.addView(clear);
        Runnable showDate = () -> {
            String d = sp.getString("book_date", "");
            dateValue.setText(d.isEmpty() ? "Pick a date ›" : d);
            dateValue.setTextColor(d.isEmpty() ? ui.accent : ui.text);
            clear.setVisibility(d.isEmpty() ? View.GONE : View.VISIBLE);
        };
        refreshDate = showDate; // shown afresh when you come back (📅 Book may have changed it)
        showDate.run();
        LinearLayout dateRow = ui.row("📅", 0x1565C0, "Date", null, end, v -> pickDate(sp, showDate));
        clear.setOnClickListener(v -> {
            sp.edit().putString("book_date", "").apply();
            showDate.run();
        });
        rows.add(dateRow);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(ui.group("🤖 Auto flow · page 2", rows.toArray(new View[0])));
        box.addView(ui.footnote("With 🤖 on, one press of ▶ Go fills page 2 (the four dropdowns, the date, the checkbox and the slot), then Continue. "
                + "Choose them from the page's own lists with 📅 Book on page 2."));
        return box;
    }

    /** ▶ Go's date, picked on a calendar (no typing) - from ⚙ Settings or ✅ Ready; {@code then} once saved. */
    private void pickDate(SharedPreferences sp, Runnable then) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        Booker.Plan p = new Booker.Plan();
        if (Booker.parseDate(sp.getString("book_date", ""), p)) c.set(p.year, p.month - 1, p.day);
        android.app.DatePickerDialog dlg = new android.app.DatePickerDialog(this, (view, y, m, d) -> {
            sp.edit().putString("book_date", d + "/" + (m + 1) + "/" + y).apply();
            then.run();
        }, c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH), c.get(java.util.Calendar.DAY_OF_MONTH));
        dlg.getDatePicker().setMinDate(System.currentTimeMillis() - 1000);
        dlg.show();
    }

    /** "SEVA STATE / Andhra Pradesh": a small name over its value. */
    private View info(String name, String value) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(ui.dp(16), ui.dp(9), ui.dp(16), ui.dp(9));
        r.addView(ui.text(name, 12.5f, ui.text2, false));
        TextView v = ui.text(value, 15.5f, ui.text, false);
        v.setPadding(0, ui.dp(1), 0, 0);
        r.addView(v);
        return r;
    }

    private static String[] dayLabels() {
        String[] out = new String[DayPick.MODES.length];
        for (int i = 0; i < out.length; i++) out[i] = DayPick.label(DayPick.MODES[i]);
        return out;
    }

    private static int dayIndex(SharedPreferences sp) {
        String mode = sp.getString("date_fallback", DayPick.WEEK);
        for (int i = 0; i < DayPick.MODES.length; i++) if (DayPick.MODES[i].equals(mode)) return i;
        return 0;
    }

    /** Who is to be deleted and what became of each: kept on the phone, shown here. */
    private View deleteList() {
        ledgerText = ui.body(DeleteLedger.text(DeleteLedger.load(this)));
        TextView refresh = ui.tonal("Refresh");
        refresh.setOnClickListener(v -> ledgerText.setText(DeleteLedger.text(DeleteLedger.load(this))));
        TextView clear = ui.destructive("Clear list");
        clear.setOnClickListener(v -> {
            DeleteLedger.clear(this);
            ledgerText.setText(DeleteLedger.text(DeleteLedger.load(this)));
            Toast.makeText(this, "Delete list cleared", Toast.LENGTH_SHORT).show();
        });
        LinearLayout buttons = ui.buttonRow(refresh, clear);
        buttons.setPadding(0, ui.dp(10), 0, 0);
        return ui.pad(ledgerText, buttons);
    }

    /** Test mode: the trip back to page 1 and forward, with numbers to delete (0 = none). */
    private View testMode(SharedPreferences sp) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(ui.switchRow(sp, "test_mode", false, "🧪", 0xC62828, "Test mode",
                "The red 🗑 shows; the page badge says 🧪 TEST"));
        box.addView(ui.hairline(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(0.6f))));
        EditText numbers = new EditText(this);
        numbers.setSingleLine(true);
        numbers.setText(sp.getString("test_delete", "0"));
        numbers.setHint("0 or 2, 5");
        numbers.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        numbers.setTextColor(ui.text);
        numbers.setHintTextColor(ui.text2);
        numbers.setMinWidth(ui.dp(110));
        numbers.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        numbers.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
        numbers.setBackground(ui.round(ui.field, 10));
        numbers.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        numbers.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence c, int a, int b, int d) {
            }

            @Override
            public void onTextChanged(CharSequence c, int a, int b, int d) {
            }

            @Override
            public void afterTextChanged(android.text.Editable e) {
                sp.edit().putString("test_delete", e.toString().trim()).apply();
            }
        });
        box.addView(ui.row("#", 0x455A64, "Numbers to delete", "0 = delete nobody", numbers, null));
        box.addView(ui.hairline(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(0.6f))));
        box.addView(ui.pad(
                ui.body("• After the next Tick (🤖 on or off), it goes back to page 1, deletes these numbers (0 = none), "
                        + "then forward: page 2's checkbox, Continue, page 3's Continue - and stops on page 4: "
                        + "a test never presses Confirm. Then test mode turns itself off."),
                ui.body("• 🗑 tap: the same trip now. 🗑 long-press: only delete, here on page 1."),
                ui.body("• Numbers go in order, each as numbered on screen at its turn (2, 5: 2, then whoever is 5 after).")));
        return box;
    }

    /** What other phones may need: battery, restricted settings, and what older Android can't do. */
    private View phoneSetup() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            TextView old = ui.body("⚠ Android " + Build.VERSION.RELEASE + ": screenshots need Android 11+. Hidden "
                    + "pop-ups are cleared only at their remembered OK place, and Go can't see green / yellow days.");
            old.setTextColor(ui.red);
            box.addView(old);
        }
        box.addView(ui.body("• Buttons disappear after a while, or a first press on them does nothing (Xiaomi, Redmi, "
                + "POCO, Oppo, Realme, Vivo, OnePlus): set Battery to No restrictions and allow Autostart."));
        box.addView(ui.body("• Android 13+: the Accessibility switch is greyed out (\"Restricted setting\"): App info → ⋮ → "
                + "Allow restricted settings."));
        box.addView(ui.body("• Dark mode or a vivid screen colour setting can change colours: if Go picks the wrong "
                + "day, its 📋 Report lists each day's colour."));
        TextView battery = ui.tonal("Battery settings");
        battery.setOnClickListener(v -> open(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
        TextView info = ui.tonal("App info");
        info.setOnClickListener(v -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()))));
        LinearLayout buttons = ui.buttonRow(battery, info);
        buttons.setPadding(0, ui.dp(10), 0, 0);
        box.addView(buttons);
        // A press on a round button that did nothing: what the phone passed on, to send.
        TextView taps = ui.body("👆 A press on a round button did nothing? Copy what the phone passed on for the last "
                + "presses (only button names and times) and send it.");
        taps.setPadding(0, ui.dp(14), 0, ui.dp(2));
        box.addView(taps);
        TextView copyTaps = ui.tonal("Copy the last presses");
        copyTaps.setOnClickListener(v -> {
            String log = TouchLog.text();
            if (log.isEmpty()) {
                Toast.makeText(this, "No press on a round button yet (since the buttons came on)", Toast.LENGTH_LONG).show();
                return;
            }
            String head = "Gowtham build " + Updater.current() + " · Android " + Build.VERSION.RELEASE + " · "
                    + (Build.MANUFACTURER + " " + Build.MODEL).trim() + "\n";
            ClipboardManager cb = getSystemService(ClipboardManager.class);
            if (cb != null) cb.setPrimaryClip(ClipData.newPlainText("Gowtham presses", head + log));
            Toast.makeText(this, "👆 Copied - paste it in the chat", Toast.LENGTH_LONG).show();
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = ui.dp(8);
        box.addView(copyTaps, clp);
        return ui.pad(box);
    }

    private void open(Intent i) {
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            Toast.makeText(this, "This phone has no such settings screen", Toast.LENGTH_SHORT).show();
        }
    }

    /** ⬆ This build's number, and a button that checks for a newer one and installs it. */
    private View updates() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(ui.row("⬆", 0xEF6C00, "This build", null, ui.value(String.valueOf(Updater.current())), null));
        if (!Updater.enabled()) {
            box.addView(ui.pad(ui.body("This build wasn't made for in-app updates.")));
            return box;
        }
        TextView check = ui.tonal("Check for update");
        check.setOnClickListener(v -> {
            Toast.makeText(this, "Looking for a newer build…", Toast.LENGTH_SHORT).show();
            Updater.latest(n -> {
                if (n < 0) {
                    Toast.makeText(this, "Couldn't check - connect to the internet and try again", Toast.LENGTH_LONG).show();
                } else if (n <= Updater.current()) {
                    Toast.makeText(this, "You have the newest build (" + Updater.current() + ")", Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, "Build " + n + " found - updating", Toast.LENGTH_SHORT).show();
                    Updater.install(this, m -> Toast.makeText(this, m, Toast.LENGTH_LONG).show());
                }
            });
        });
        LinearLayout p = ui.pad(ui.body("A newer build downloads and installs here."), check);
        ((LinearLayout.LayoutParams) check.getLayoutParams()).topMargin = ui.dp(10);
        box.addView(p);
        return box;
    }

    /** Settings: who is signed in, the location shared with the admin, Check now, and Sign out. */
    private View account() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        String who = Auth.email(this);
        box.addView(ui.row("👤", 0x5856D6, who.isEmpty() ? "Signed in" : who, "Signed in", null, null));
        // 📍 Location, shared with the admin - always shown, so the person always knows.
        boolean locOk = Locator.ok(this);
        String locState = !locOk ? Locator.missing(this)
                : Locator.fine(this) ? "On · exact location" : "On · approximate";
        box.addView(ui.row("📍", 0xEF6C00, "Location shared with the admin", locState, null, null));
        if (locOk && !Locator.background(this)) {
            box.addView(ui.pad(ui.body("The admin sees your location while the app is open. To share it while the "
                    + "app is closed too, set this app's Location to \"Allow all the time\" in the phone's Settings.")));
        }

        TextView check = ui.tonal("🔄 Check now");
        check.setOnClickListener(v -> {
            check.setEnabled(false);
            check.setAlpha(0.5f);
            Toast.makeText(this, "Checking…", Toast.LENGTH_SHORT).show();
            Auth.check(this, ok -> {
                Locator.report(this, true);
                Toast.makeText(this, ok ? "✓ Checked just now - no more checks or sign-outs for the next 4 hours"
                        : "Couldn't reach the server - try on the internet", Toast.LENGTH_LONG).show();
                recreate();
            });
        });

        TextView out = ui.destructive("Sign out");
        out.setOnClickListener(v -> {
            Auth.signOut(this);
            Toast.makeText(this, "Signed out", Toast.LENGTH_SHORT).show();
            recreate();
        });
        LinearLayout p = ui.pad(ui.body("Checked with Supabase every 4 hours"
                + (License.enforced() ? " (and this phone's licence renewed daily)" : "")
                + "; without internet for 24 h the app locks until it's online again. 🔄 Check now checks straight away, "
                + "so it stays signed in. Your location is shared with the admin and is needed to use the app; "
                + "signing out turns it off."), check, out);
        ((LinearLayout.LayoutParams) check.getLayoutParams()).topMargin = ui.dp(10);
        ((LinearLayout.LayoutParams) out.getLayoutParams()).topMargin = ui.dp(8);
        box.addView(p);
        return box;
    }

    // ---- ❓ Help: the flows, drawn step by step, and every button ------------------------

    private static final int PAGE1 = 0xFF1565C0, PAGE2 = 0xFF00897B, PAGE3 = 0xFF6A2C91, PAGE4 = 0xFFC62828;

    private View helpTab() {
        ScrollView scroll = scroller();
        scroll.addView(helpGuide());
        return scroll;
    }

    private View helpGuide() {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.VERTICAL);
        h.setPadding(0, ui.dp(6), 0, ui.dp(32));

        LinearLayout start = new LinearLayout(this);
        start.setOrientation(LinearLayout.VERTICAL);
        start.addView(numbered(1, "Turn Gowtham on in Accessibility (the chip at the top of this app)."));
        start.addView(numbered(2, "⚙ Settings → 🤖 Auto flow: choose page 2's option, date and slot (or 📅 Book on page 2)."));
        start.addView(numbered(3, "Open the TTD app. The round buttons float at the side - drag them anywhere."));
        start.addView(numbered(4, "On the sevaks list, long-press 🤖 once: \"this is page 1\" (locked - Back never goes past it)."));
        start.addView(numbered(5, "Tap ▶ Go on any page - it runs the rest by itself."));
        start.addView(numbered(6, "About 10 minutes before booking: open ✅ Ready and fix anything red or orange."));
        h.addView(card("🚀 Getting started", 0xFF2E7D32, start));

        LinearLayout flow = new LinearLayout(this);
        flow.setOrientation(LinearLayout.VERTICAL);
        flow.addView(note("One tap on ▶ Go runs it all from the page you're on (🤖 Auto on or off):"));
        flow.addView(flowStep(PAGE1, "Page 1 · Sevaks list", "▶ Go presses Continue"));
        flow.addView(flowArrow());
        flow.addView(flowStep(PAGE2, "Page 2 · Calendar & slot", "Go picks the option, the date, the slot, ticks \"I hereby declare\" once, then Continue"));
        flow.addView(flowArrow());
        flow.addView(flowStep(PAGE3, "Page 3 · Ticking sevaks", "☑ Tick starts 1 s later, ticks every sevak and clears each pop-up. All ticked → Continue"));
        flow.addView(flowArrow());
        flow.addView(flowStep(PAGE4, "Page 4 · Confirm", "Confirm is pressed the moment it shows"));
        flow.addView(note("Rows Tick couldn't add: back to page 1, deleted, forward - by itself.\n■ Stop (tap Go while it runs) or a step that fails: do that step by hand, then tap ▶ Go again - it goes on from the page you're on."));
        h.addView(card("🤖 A booking, start to end", 0xFF37474F, flow));

        LinearLayout fast = new LinearLayout(this);
        fast.setOrientation(LinearLayout.VERTICAL);
        fast.addView(note("⚡ ticks every empty box on page 3 without clearing pop-ups between them - box by box, or ⚡⚡ all at once:"));
        fast.addView(flowStep(PAGE3, "Page 3 · tap ⚡ Fast", "box by box, each read until it shows ☑ (up to 3 rounds for the ones that didn't)"));
        fast.addView(note("or"));
        fast.addView(flowStep(PAGE3, "Page 3 · tap ⚡⚡ All", "every box clicked at once, then all read; any that didn't show ☑ clicked again one by one"));
        fast.addView(flowArrow());
        fast.addView(flowStep(PAGE3, "Then, by itself", "the pop-ups cleared; every box still ☑ → Continue, then Confirm. A sevak not added → back, deleted, forward, Confirm"));
        fast.addView(note("✋ Long-press ⚡ does the same as ⚡⚡ All. Speed: ⚙ Settings → ⚡ Fast tick. Show or hide either: ⚙ Settings → Round buttons. Tap ⚡ or ⚡⚡ while it runs: stop. The full report: 📋 Report → ⚡ Full report."));
        h.addView(card("⚡ Fast tick", 0xFFEF6C00, fast));

        LinearLayout manual = new LinearLayout(this);
        manual.setOrientation(LinearLayout.VERTICAL);
        manual.addView(note("👆 TAP = manual. ☑ Tick only ticks and remembers who it couldn't add; you go back and 🗑 deletes them:"));
        manual.addView(flowStep(PAGE3, "Page 3 · you tap ☑ Tick", "it only ticks. Rows not ticked go in the red ❌ box, e.g. 3, 7, 11"));
        manual.addView(flowArrow("you go Back to page 1"));
        manual.addView(flowStep(PAGE1, "Page 1 · you tap 🗑 Delete", "deletes exactly those people: 3, then 6 (old 7), then 9 (old 11) - each checked by its name. Nothing else is pressed"));
        manual.addView(flowArrow("you go on"));
        manual.addView(flowStep(PAGE2, "Page 2 → 3 → 4", "▶ Go, ☑ Tick ... as you like"));
        manual.addView(note("🗑 tapped on page 2 or 3: it says to go back first."));
        h.addView(card("👆 Manual: tap ☑ Tick, then tap 🗑", 0xFF6A2C91, manual));

        LinearLayout retry = new LinearLayout(this);
        retry.setOrientation(LinearLayout.VERTICAL);
        retry.addView(note("✋ LONG-PRESS = automatic. Long-press ☑ Tick (or long-press 🗑 after a Tick) and it all runs by itself:"));
        retry.addView(flowStep(PAGE3, "Page 3 · you long-press ☑ Tick", "it ticks; rows not ticked go in the red ❌ box, e.g. rows 3, 7, 11"));
        retry.addView(flowArrow("Back"));
        retry.addView(flowStep(PAGE2, "Page 2", "passed straight through"));
        retry.addView(flowArrow("Back"));
        retry.addView(flowStep(PAGE1, "Page 1", "🗑 deletes them one by one: 3, then 6 (old 7), then 9 (old 11) - each checked by its name. Then Continue"));
        retry.addView(flowArrow());
        retry.addView(flowStep(PAGE2, "Page 2", "only the checkbox (ticked once), then Continue"));
        retry.addView(flowArrow());
        retry.addView(flowStep(PAGE3, "Page 3", "nothing to tick - Continue at once"));
        retry.addView(flowArrow());
        retry.addView(flowStep(PAGE4, "Page 4", "Confirm at once"));
        retry.addView(note("All rows ticked: nothing to delete - with 🤖 Auto on, Continue → Confirm as usual. ⚙ Settings can make 🤖 Auto do this trip after every Tick."));
        h.addView(card("✋ Automatic: long-press ☑ Tick", 0xFFC62828, retry));

        LinearLayout test = new LinearLayout(this);
        test.setOrientation(LinearLayout.VERTICAL);
        test.addView(note("Try the trip back and forward without booking:"));
        test.addView(flowStep(0xFF455A64, "⚙ Settings", "🧪 Test mode on, type the numbers to delete (\"2,5\"; 0 = delete nobody)"));
        test.addView(flowArrow());
        test.addView(flowStep(PAGE3, "Page 3", "☑ Tick (or 🗑 Delete) - the trip starts by itself"));
        test.addView(flowArrow("Back, Back"));
        test.addView(flowStep(PAGE1, "Page 1", "deletes your numbers (2, then whoever is 5 now), Continue"));
        test.addView(flowArrow());
        test.addView(flowStep(PAGE2, "Page 2 → 3", "checkbox, Continue, Continue"));
        test.addView(flowArrow());
        test.addView(flowStep(PAGE4, "Page 4", "Confirm is NOT pressed - left for you. Test mode turns off"));
        h.addView(card("🧪 Test mode", 0xFFC62828, test));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.VERTICAL);
        buttons.addView(buttonHelp(0x2E7D32, "🔍", "Scan", "any page",
                "what the screen has, in a card",
                "deep scan + screenshot, saved in 📋 Report - send it when something goes wrong"));
        buttons.addView(buttonHelp(0x6A2C91, "☑", "Tick", "page 3",
                "MANUAL - ticks every sevak and clears the pop-up after each; rows it couldn't add go in the red ❌ box. Tap again: stop",
                "AUTOMATIC - ticks, then rows not added → back to page 1, delete them, forward to page 4 by itself"));
        buttons.addView(buttonHelp(0xEF6C00, "⚡", "Fast", "page 3",
                "ticks every empty box one after another, then clears the pop-ups and presses Continue → Confirm (a sevak not added: back, delete, forward)",
                "every box clicked at once, then the same finish (as ⚡⚡ All)"));
        buttons.addView(buttonHelp(0xEF6C00, "⚡⚡", "All", "page 3",
                "every empty box clicked at once, then the same finish as ⚡: the pop-ups cleared, Continue → Confirm (a sevak not added: back, delete, forward). Tap again: stop",
                null));
        buttons.addView(buttonHelp(0xE65100, "✖", "Clear", "any page",
                "closes the pop-ups on the screen now",
                "Auto-clear on / off (solid gold = on): every new pop-up closed by itself"));
        buttons.addView(buttonHelp(0x1565C0, "📅", "Book", "page 2",
                "a form: the four dropdowns (State, Location, Name, Type - empty = as the page has it; ▾ choices lists the page's own options), the date (calendar) and the slot - Save fills the page",
                null));
        buttons.addView(buttonHelp(0x00897B, "▶", "Go", "page 1, 2 or 3",
                "FULLY AUTOMATIC from the page you're on - page 1: Continue, page 2: fills it, page 3: Tick (missed rows: back, delete, forward), page 4: Confirm. While it runs (■ Stop): tap to stop; do a step by hand, tap ▶ Go to go on",
                "the same form as 📅 Book"));
        buttons.addView(buttonHelp(0x37474F, "🤖", "Auto", "any page",
                "Auto on (solid gold): reaching page 3 starts Tick by itself - the same automatic trip as a long-pressed Tick (rows not added: back, delete, forward), then Continue → Confirm. Off: nothing starts by itself",
                "\"this page is page 1\" (locked) - pages 2, 3, 4 follow in order, and Back never goes past page 1"));
        buttons.addView(buttonHelp(0x455A64, "📋", "Report", "any page",
                "the last run's result; tap again to close. The full reports are in this app's 📋 Report tab",
                null));
        buttons.addView(buttonHelp(0xC62828, "🗑", "Delete", "page 1",
                "MANUAL (on page 1) - deletes the people the last Tick couldn't add (the red ❌ box; test mode: its numbers), nothing else pressed",
                "AUTOMATIC (any page) - back to page 1, delete them, forward to page 4 by itself"));
        buttons.addView(buttonHelp(0x5D4037, "👁", "Watch", "page 3",
                "on / off (solid gold = on). On: as you tick by hand on page 3, the red ❌ box shows the rows not ticked yet - numbered as Tick numbers them, as after each delete (3, 7, 11 → 3, 6, 9). Then 🗑 on page 1 deletes exactly them",
                null));
        h.addView(card("🔘 The round buttons", 0xFF2E7D32, buttons));

        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.addView(note("📍 Page 1-4 - the pill at the top: which page is open (🧪 TEST in test mode)."));
        screen.addView(note("❌ Not added - the red box: the rows Tick couldn't add, numbered as they will be after each delete."));
        screen.addView(note("🕒 The clock - internet time, the same on every phone (✓ checked)."));
        h.addView(card("👀 On the screen", 0xFF1565C0, screen));

        LinearLayout problem = new LinearLayout(this);
        problem.setOrientation(LinearLayout.VERTICAL);
        problem.addView(numbered(1, "Right after it goes wrong: open this app → 📋 Report."));
        problem.addView(numbered(2, "Share that report (Book, Tick, Delete or Auto retry) - or ⚡ Full report after ⚡."));
        problem.addView(numbered(3, "On a page that looks wrong: long-press 🔍 for a deep scan and send it with its screenshot."));
        h.addView(card("🛠 Something wrong?", 0xFF455A64, problem));
        return h;
    }

    /** A titled card in the Help tab: a coloured bar and its title, then the content. */
    private View card(String title, int colour, View content) {
        LinearLayout c = ui.cardBox();
        c.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        View bar = new View(this);
        bar.setBackground(ui.gold(2));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ui.dp(4), ui.dp(20));
        blp.rightMargin = ui.dp(10);
        head.addView(bar, blp);
        TextView t = ui.text(title, 17, ui.text, true);
        head.addView(t);
        head.setPadding(0, 0, 0, ui.dp(8));
        c.addView(head);
        c.addView(content);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(ui.dp(16), ui.dp(12), ui.dp(16), 0);
        c.setLayoutParams(lp);
        return c;
    }

    private TextView note(String text) {
        TextView t = ui.text(text, 14, ui.text2, false);
        t.setPadding(0, ui.dp(4), 0, ui.dp(4));
        return t;
    }

    /** A page of a flow: its coloured pill and what happens there. */
    private View flowStep(int colour, String page, String what) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(ui.dp(12), ui.dp(9), ui.dp(12), ui.dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(ui.dp(14));
        bg.setColor((colour & 0x00FFFFFF) | (ui.dark ? 0x33000000 : 0x14000000));
        bg.setStroke(ui.dp(1), (colour & 0x00FFFFFF) | (ui.dark ? 0x80000000 : 0x55000000));
        r.setBackground(bg);
        TextView p = ui.text(page, 12.5f, Color.WHITE, true);
        p.setPadding(ui.dp(9), ui.dp(3), ui.dp(9), ui.dp(3));
        p.setBackground(ui.round(colour | 0xFF000000, 10));
        r.addView(p, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView w = ui.text(what, 14, ui.text, false);
        w.setPadding(ui.dp(2), ui.dp(6), 0, 0);
        r.addView(w);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(4);
        r.setLayoutParams(lp);
        return r;
    }

    private View flowArrow() {
        return flowArrow(null);
    }

    /** A gold link down between two steps, with what takes it there ("you go Back to page 1"). */
    private View flowArrow(String how) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(new Ornament.FlowLink(this, ui.density), new LinearLayout.LayoutParams(ui.dp(44), ui.dp(how == null ? 24 : 28)));
        if (how != null) {
            TextView t = ui.text(how, 13.5f, ui.dark ? Theme.a(0xD9, ui.goldLight) : ui.accent, true);
            t.setPadding(0, 0, ui.dp(8), 0);
            r.addView(t);
        }
        r.setContentDescription(how == null ? "then" : "then, " + how);
        return r;
    }

    /** "1  Turn it on ..." - a numbered step. */
    private View numbered(int n, String text) {
        LinearLayout r = new LinearLayout(this);
        r.setPadding(0, ui.dp(6), 0, ui.dp(3));
        TextView num = ui.text(String.valueOf(n), 12.5f, ui.onGold, true);
        num.setGravity(Gravity.CENTER);
        GradientDrawable bg = ui.gold(12);
        bg.setShape(GradientDrawable.OVAL);
        num.setBackground(bg);
        r.addView(num, new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)));
        TextView t = ui.text(text, 14.5f, ui.text, false);
        t.setPadding(ui.dp(12), ui.dp(1), 0, 0);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return r;
    }

    /** A round button as it floats on the screen, with where it works, its tap and its long-press. */
    private View buttonHelp(int colour, String icon, String name, String where, String tap, String longPress) {
        LinearLayout r = new LinearLayout(this);
        r.setPadding(0, ui.dp(10), 0, ui.dp(8));
        TextView b = new Glass.RoundText(this);
        b.setText(icon + "\n" + name);
        b.setTextColor(Glass.INK);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        b.setLineSpacing(0, 0.9f);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Glass.button(colour, ui.density));
        r.addView(b, new LinearLayout.LayoutParams(ui.dp(58), ui.dp(58)));
        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setPadding(ui.dp(12), 0, 0, 0);
        TextView title = ui.text(name + "  ·  " + where, 15, ui.accent, true);
        text.addView(title);
        text.addView(note("👆 Tap: " + tap));
        if (longPress != null) text.addView(note("✋ Long-press: " + longPress));
        r.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return r;
    }

    // ---- 🔒 Sign in (Supabase) --------------------------------------------------------------

    /** The sign-in screen: email, password - Sign in, Create account, Forgot password. */
    private View signInPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_VERTICAL);
        page.setPadding(ui.dp(20), ui.dp(24), ui.dp(20), ui.dp(24));

        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ui.dp(96), ui.dp(96));
        llp.gravity = Gravity.CENTER_HORIZONTAL;
        llp.topMargin = ui.dp(16);
        page.setClipChildren(false);
        page.setClipToPadding(false);
        badgeView = badge(96);
        page.addView(emblem(badgeView), llp);
        TextView title = ui.display("Gowtham", 36, ui.accent);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, ui.dp(22), 0, 0);
        title.setShadowLayer(ui.dp(12), 0, 0, ui.th.glowAt(0x66));
        goldLetters(title);
        titleView = title;
        page.addView(title);
        TextView om = ui.text("ఓం నమో వేంకటేశాయ", 14, ui.th.omText(), true);
        om.setGravity(Gravity.CENTER);
        om.setLetterSpacing(0.04f);
        om.setShadowLayer(ui.dp(6), 0, 0, ui.th.glowAt(0x99));
        page.addView(om);
        TextView sub = ui.text("🔒 Sign in to use the app", 15, ui.text2, false);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, ui.dp(8), 0, ui.dp(22));
        page.addView(sub);

        LinearLayout box = ui.cardBox();
        box.setPadding(ui.dp(18), ui.dp(20), ui.dp(18), ui.dp(18));
        box.setElevation(ui.dp(6));
        box.addView(fieldLabel("Email"));
        EditText email = field("you@example.com", android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        email.setText(Auth.email(this));
        box.addView(email);
        box.addView(fieldLabel("Password"));
        EditText password = field("At least 6 characters", android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setTypeface(Typeface.DEFAULT); // not the password fields' typewriter letters
        box.addView(password);
        TextView show = ui.text("Show password", 13.5f, ui.accent, true);
        show.setPadding(ui.dp(2), ui.dp(2), ui.dp(2), ui.dp(4));
        boolean[] shown = {false};
        show.setOnClickListener(v -> {
            shown[0] = !shown[0];
            int at = password.getSelectionEnd();
            password.setInputType(android.text.InputType.TYPE_CLASS_TEXT | (shown[0]
                    ? android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    : android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD));
            password.setTypeface(Typeface.DEFAULT);
            password.setSelection(Math.max(0, Math.min(at, password.getText().length())));
            show.setText(shown[0] ? "Hide password" : "Show password");
        });
        box.addView(show);
        TextView message = ui.text("", 13.5f, ui.text, false);
        message.setPadding(ui.dp(2), ui.dp(6), ui.dp(2), ui.dp(6));
        box.addView(message);

        TextView signIn = ui.primary("Sign in");
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = ui.dp(4);
        box.addView(signIn, slp);
        TextView create = ui.tonal("Create account");
        TextView forgot = ui.tonal("Forgot password?");
        LinearLayout more = ui.buttonRow(create, forgot);
        more.setPadding(0, ui.dp(12), 0, 0);
        box.addView(more);
        page.addView(box);

        java.util.function.Consumer<String> say = (text) -> {
            message.setText(text);
            message.setTextColor(ui.text);
        };
        java.util.function.Consumer<Auth.Result> after = r -> {
            signIn.setEnabled(true);
            signIn.setAlpha(1f);
            if (r.ok && Auth.hasSession(this) && License.enforced() && !License.ok(this)) {
                // Signed in with Supabase: now this phone's licence.
                message.setText("Checking your licence…");
                message.setTextColor(ui.text);
                License.renew(this, got -> {
                    if (got && Auth.signedIn(this)) {
                        recreate();
                    } else if (!License.waiting(this).isEmpty()) {
                        recreate(); // a new login the admin hasn't approved: the ask / wait screen (still signed in)
                    } else {
                        String why = License.lastError(this);
                        message.setText(why.isEmpty() ? "No licence - connect to the internet and sign in again" : why);
                        message.setTextColor(ui.red);
                        if (!why.isEmpty()) Auth.signOut(this);
                    }
                });
                return;
            }
            if (r.ok && Auth.signedIn(this)) {
                Toast.makeText(this, "✓ " + r.message, Toast.LENGTH_SHORT).show();
                recreate();
                return;
            }
            message.setText(r.message);
            message.setTextColor(r.ok ? ui.green : ui.red);
        };
        java.util.function.BooleanSupplier check = () -> {
            String e = email.getText().toString().trim();
            if (!e.contains("@") || e.length() < 5) {
                message.setText("Type your email");
                message.setTextColor(ui.red);
                return false;
            }
            if (password.getText().length() < 6) {
                message.setText("The password needs at least 6 characters");
                message.setTextColor(ui.red);
                return false;
            }
            signIn.setEnabled(false);
            signIn.setAlpha(0.6f);
            say.accept("Please wait…");
            return true;
        };
        signIn.setOnClickListener(v -> {
            if (check.getAsBoolean()) Auth.signIn(this, email.getText().toString(), password.getText().toString(), after);
        });
        create.setOnClickListener(v -> {
            if (check.getAsBoolean()) Auth.signUp(this, email.getText().toString(), password.getText().toString(), after);
        });
        forgot.setOnClickListener(v -> {
            String e = email.getText().toString().trim();
            if (!e.contains("@")) {
                message.setText("Type your email first");
                message.setTextColor(ui.red);
                return;
            }
            say.accept("Please wait…");
            Auth.resetPassword(this, e, after);
        });
        if (Auth.offlineTooLong(this)) {
            // Signed in, but not checked online for 24 h: checked now - opens the moment it answers.
            message.setText("🔒 Not checked online for 24 h - checking your account (needs internet)…");
            message.setTextColor(ui.text);
            Auth.check(this, ok -> {
                if (ok) {
                    recreate();
                } else {
                    message.setText(Auth.hasSession(this)
                            ? "🔒 Offline - connect to the internet and reopen the app (or sign in again)"
                            : "Signed out - sign in again");
                    message.setTextColor(ui.red);
                }
            });
        }
        if (!Auth.configured()) {
            message.setText("Sign-in isn't set up in this build (the Supabase URL and key are missing).");
            message.setTextColor(ui.red);
            signIn.setEnabled(false);
            signIn.setAlpha(0.5f);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipChildren(false);
        scroll.addView(page);
        insets(scroll, null, 0);
        // Behind it all, dawn over the seven hills.
        Ornament.Dawn dawn = new Ornament.Dawn(this, ui.density);
        living.add(dawn);
        dawn.addView(scroll, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        return dawn;
    }

    // ---- 🔐 a new login, approved by the admin first ----------------------------------------

    /** Signed in, but the admin hasn't approved this login yet: this screen until they do. */
    private boolean onAccessGate;
    /** Which of its three it shows: "need" (ask), "pending" (wait) or "denied". */
    private String accessShown = "";
    /** The line that says when it last asked the server. */
    private TextView accessStatus;
    /** A check is on its way (one at a time, however often Check now is tapped). */
    private boolean accessChecking;

    /**
     * While it waits, the server is asked again every 15 s (after a "no", every 60 s), and the app
     * opens by itself the moment the admin approves. A sign-in older than an hour is renewed first.
     */
    private final Runnable accessPoll = new Runnable() {
        @Override
        public void run() {
            if (!onAccessGate || isFinishing() || accessChecking) return;
            accessChecking = true;
            java.util.function.Consumer<Boolean> after = ok -> {
                accessChecking = false;
                if (!onAccessGate || isFinishing()) return;
                if (ok || !Auth.hasSession(MainActivity.this) || !License.waiting(MainActivity.this).equals(accessShown)) {
                    recreate(); // approved (on to the app), signed out, or the answer changed
                    return;
                }
                if (accessStatus != null) {
                    accessStatus.setText(("denied".equals(accessShown) ? "Not approved" : "Still waiting") + " · checked "
                            + new java.text.SimpleDateFormat("h:mm:ss a", java.util.Locale.ROOT).format(new java.util.Date()));
                }
                tick.removeCallbacks(accessPoll);
                tick.postDelayed(accessPoll, "denied".equals(accessShown) ? 60_000 : 15_000);
            };
            if (Auth.tokenFresh(MainActivity.this)) License.renew(MainActivity.this, after);
            else Auth.check(MainActivity.this, after);
        }
    };

    /**
     * A signed-in login the admin hasn't approved. "need": the person types their name and asks;
     * "pending": it waits (and opens the app by itself once approved); "denied": told so plainly.
     * Sign out on every one. Nothing else of the app runs meanwhile.
     */
    private View accessPage() {
        accessShown = License.waiting(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_VERTICAL);
        page.setPadding(ui.dp(20), ui.dp(24), ui.dp(20), ui.dp(24));
        page.setClipChildren(false);
        page.setClipToPadding(false);

        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ui.dp(88), ui.dp(88));
        llp.gravity = Gravity.CENTER_HORIZONTAL;
        llp.topMargin = ui.dp(12);
        badgeView = badge(88);
        page.addView(emblem(badgeView), llp);
        TextView title = ui.display("Gowtham", 30, ui.accent);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, ui.dp(16), 0, 0);
        goldLetters(title);
        page.addView(title);
        TextView sub = ui.text("🔐 Access", 15, ui.text2, false);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, ui.dp(6), 0, ui.dp(18));
        page.addView(sub);

        LinearLayout box = ui.cardBox();
        box.setPadding(ui.dp(18), ui.dp(20), ui.dp(18), ui.dp(18));
        box.setElevation(ui.dp(6));
        String who = Auth.email(this);
        String asked = License.requestedName(this);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = ui.dp(6);
        TextView message = ui.text("", 13.5f, ui.text, false);
        message.setPadding(ui.dp(2), ui.dp(8), ui.dp(2), ui.dp(4));

        if ("need".equals(accessShown)) {
            box.addView(ui.text("Ask the admin for access", 17, ui.text, true));
            TextView body = ui.text("Each new person is approved by the admin before Gowtham works. Type your name and "
                    + "send the request - the admin is told, and this screen opens the app by itself once they "
                    + "approve." + (who.isEmpty() ? "" : "\nSigned in as " + who), 14, ui.text2, false);
            body.setPadding(0, ui.dp(8), 0, ui.dp(10));
            box.addView(body);
            box.addView(fieldLabel("Your name"));
            EditText name = field("Your full name", android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_VARIATION_PERSON_NAME | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS);
            name.setText(asked);
            box.addView(name);
            box.addView(message);
            TextView ask = ui.primary("Request access");
            ask.setOnClickListener(v -> {
                String n = name.getText().toString().trim();
                if (n.length() < 2) {
                    message.setText("Type your name");
                    message.setTextColor(ui.red);
                    return;
                }
                ask.setEnabled(false);
                ask.setAlpha(0.5f);
                message.setText("Sending…");
                message.setTextColor(ui.text);
                License.requestAccess(this, n, err -> {
                    if (err == null || !License.waiting(this).equals(accessShown)) {
                        recreate(); // sent: now it waits (or the answer changed meanwhile)
                        return;
                    }
                    ask.setEnabled(true);
                    ask.setAlpha(1f);
                    message.setText(err);
                    message.setTextColor(ui.red);
                });
            });
            box.addView(ask, blp);
        } else {
            boolean denied = "denied".equals(accessShown);
            box.addView(ui.text(denied ? "The admin didn't approve this login" : "⏳ Waiting for the admin", 17,
                    denied ? ui.red : ui.text, true));
            TextView body = ui.text(denied
                    ? "If you think this is a mistake, ask the admin. If they approve it later, this screen opens "
                            + "the app by itself."
                    : "Your request went to the admin" + (asked.isEmpty() ? "" : " as " + asked)
                            + (who.isEmpty() ? "" : " (" + who + ")") + ". This screen opens the app by itself the "
                            + "moment they approve - you can close it and come back later.", 14, ui.text2, false);
            body.setPadding(0, ui.dp(8), 0, ui.dp(4));
            box.addView(body);
            accessStatus = ui.text(denied ? "Not approved" : "Checking…", 13, ui.text2, false);
            accessStatus.setPadding(ui.dp(2), ui.dp(8), ui.dp(2), ui.dp(4));
            box.addView(accessStatus);
            TextView check = ui.tonal(denied ? "🔄 Check again" : "🔄 Check now");
            check.setOnClickListener(v -> {
                accessStatus.setText("Checking…");
                tick.removeCallbacks(accessPoll);
                tick.post(accessPoll);
            });
            box.addView(check, blp);
        }
        TextView out = ui.tonal("Sign out");
        out.setOnClickListener(v -> {
            Auth.signOut(this);
            recreate();
        });
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        olp.topMargin = ui.dp(10);
        box.addView(out, olp);
        page.addView(box);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipChildren(false);
        scroll.addView(page);
        insets(scroll, null, 0);
        Ornament.Dawn dawn = new Ornament.Dawn(this, ui.density);
        living.add(dawn);
        dawn.addView(scroll, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        return dawn;
    }

    /** The permission request's answer comes back to {@link #onRequestPermissionsResult}. */
    private static final int REQ_LOCATION = 71;
    /** Signed in, but location isn't on yet: this gate is shown until it is. */
    private boolean onLocationGate;

    /**
     * Signed in, but location isn't allowed yet. It is shared with the admin and required to use
     * the app, so this screen tells the person plainly and asks for it (Android's own prompt, or
     * the phone's settings), before anything else. They can sign out instead.
     */
    private View locationPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_VERTICAL);
        page.setPadding(ui.dp(20), ui.dp(24), ui.dp(20), ui.dp(24));
        page.setClipChildren(false);
        page.setClipToPadding(false);

        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ui.dp(88), ui.dp(88));
        llp.gravity = Gravity.CENTER_HORIZONTAL;
        llp.topMargin = ui.dp(12);
        badgeView = badge(88);
        page.addView(emblem(badgeView), llp);

        TextView title = ui.display("Gowtham", 30, ui.accent);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, ui.dp(16), 0, 0);
        goldLetters(title);
        page.addView(title);
        TextView sub = ui.text("📍 Location", 15, ui.text2, false);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, ui.dp(6), 0, ui.dp(18));
        page.addView(sub);

        LinearLayout box = ui.cardBox();
        box.setPadding(ui.dp(18), ui.dp(20), ui.dp(18), ui.dp(18));
        box.setElevation(ui.dp(6));
        TextView head = ui.text("Your location is shared with the admin", 17, ui.text, true);
        box.addView(head);
        TextView body = ui.text("The admin can see who is using Gowtham, on which phone, and where the phone is. "
                + "Location is needed to use the app. Allow it below, or sign out instead.", 14, ui.text2, false);
        body.setPadding(0, ui.dp(8), 0, ui.dp(2));
        box.addView(body);
        TextView message = ui.text(Locator.servicesOn(this) ? "" : "Location is turned off on this phone - turn it on.",
                13.5f, ui.orange, false);
        message.setPadding(ui.dp(2), ui.dp(8), ui.dp(2), ui.dp(4));
        box.addView(message);

        TextView allow = ui.primary(Locator.permission(this) ? "Turn location on" : "Allow location");
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = ui.dp(6);
        allow.setOnClickListener(v -> {
            Locator.setConsent(this, true);
            if (!Locator.permission(this)) {
                requestPermissions(Locator.foregroundPermissions(), REQ_LOCATION);
            } else if (!Locator.servicesOn(this)) {
                openLocationSettings();
                message.setText("Turn location on, then come back to this screen.");
            } else {
                Locator.report(this, true);
                recreate();
            }
        });
        box.addView(allow, blp);

        TextView appSettings = ui.tonal("Open app settings");
        appSettings.setOnClickListener(v -> openAppSettings());
        TextView out = ui.tonal("Sign out");
        out.setOnClickListener(v -> {
            Auth.signOut(this);
            recreate();
        });
        LinearLayout more = ui.buttonRow(appSettings, out);
        more.setPadding(0, ui.dp(10), 0, 0);
        box.addView(more);
        page.addView(box);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipChildren(false);
        scroll.addView(page);
        insets(scroll, null, 0);
        Ornament.Dawn dawn = new Ornament.Dawn(this, ui.density);
        living.add(dawn);
        dawn.addView(scroll, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        return dawn;
    }

    private void openLocationSettings() {
        try {
            startActivity(new android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        } catch (RuntimeException e) {
            openAppSettings();
        }
    }

    private void openAppSettings() {
        try {
            startActivity(new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", getPackageName(), null)));
        } catch (RuntimeException e) {
            Toast.makeText(this, "Open Settings → Apps → Gowtham → Permissions → Location", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != REQ_LOCATION) return;
        if (Locator.permission(this)) {
            Locator.report(this, true);
            recreate();
        } else {
            Toast.makeText(this, "📍 Location is needed to use Gowtham - allow it, or Open app settings → Permissions",
                    Toast.LENGTH_LONG).show();
            if (onLocationGate) recreate();
        }
    }

    private TextView fieldLabel(String s) {
        TextView t = ui.text(s, 13, ui.text2, true);
        t.setPadding(ui.dp(2), 0, 0, ui.dp(6));
        return t;
    }

    private EditText field(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setSingleLine(true);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        e.setTextColor(ui.text);
        e.setHintTextColor(ui.text2);
        e.setPadding(ui.dp(14), ui.dp(13), ui.dp(14), ui.dp(13));
        GradientDrawable bg = ui.round(ui.field, 12);
        bg.setStroke(ui.dp(1), ui.dark ? 0x33FFFFFF : 0x1F000000);
        e.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = ui.dp(12);
        e.setLayoutParams(lp);
        return e;
    }

    private boolean serviceOn() {
        String enabled = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return false;
        TextUtils.SimpleStringSplitter split = new TextUtils.SimpleStringSplitter(':');
        split.setString(enabled);
        while (split.hasNext()) {
            if (split.next().startsWith(getPackageName() + "/")) return true;
        }
        return false;
    }
}
