package com.kunukuntla.a11yinspector;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Draws the app's own screens, and the round buttons over a TTD-like page, to PNG files - so the
 * look can be checked without a phone. Run by .github/workflows/ui-preview.yml only (it copies
 * this file into the test sources for that run).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h923dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PreviewShots {

    static final File DIR = new File(System.getProperty("shots.dir", "shots"));
    static final int W = 1080, H = 2424;

    static void signedIn(Context c) {
        long now = System.currentTimeMillis();
        c.getSharedPreferences("auth", 0).edit().putString("refresh_token", "x").putString("access_token", "y")
                .putLong("verified_at", now).putLong("seen_at", now).putLong("expires_at", now + 3_600_000)
                .putString("email", "you@example.com").commit();
        c.getSharedPreferences("license", 0).edit().putLong("yes_at", now).putLong("seen", now).commit();
        locationGranted(c, true); // the signed-in screens render as if location is allowed
    }

    /** Grant (or deny) location + consent + services, so the app runs (or shows the location gate). */
    static void locationGranted(Context c, boolean on) {
        org.robolectric.shadows.ShadowApplication sa =
                org.robolectric.Shadows.shadowOf((android.app.Application) c.getApplicationContext());
        String[] perms = {android.Manifest.permission.ACCESS_FINE_LOCATION,
                android.Manifest.permission.ACCESS_COARSE_LOCATION,
                android.Manifest.permission.ACCESS_BACKGROUND_LOCATION};
        if (on) sa.grantPermissions(perms);
        else sa.denyPermissions(perms);
        c.getSharedPreferences("location", 0).edit().putBoolean("consent", on).commit();
        try {
            android.location.LocationManager lm =
                    (android.location.LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
            org.robolectric.shadows.ShadowLocationManager slm = org.robolectric.Shadows.shadowOf(lm);
            slm.setLocationEnabled(on);
            slm.setProviderEnabled(android.location.LocationManager.GPS_PROVIDER, on);
        } catch (Throwable ignored) {
        }
    }

    static void save(Bitmap b, String name) throws Exception {
        DIR.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(DIR, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        // A small JPEG copy (big pictures at half size), for printing into the run's log.
        Bitmap small = b.getWidth() > 600 ? Bitmap.createScaledBitmap(b, b.getWidth() / 2, b.getHeight() / 2, true) : b;
        try (FileOutputStream o = new FileOutputStream(new File(DIR, name + ".jpg"))) {
            small.compress(Bitmap.CompressFormat.JPEG, 80, o);
        }
    }

    static void shot(View v, int w, int h, String name) throws Exception {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        cv.drawColor(0xFFFFFFFF);
        v.draw(cv);
        save(b, name);
    }

    /** How much longer than its box the visible scrolling content is. */
    static int extra(View v) {
        if (v.getVisibility() != View.VISIBLE) return 0;
        if (v instanceof android.widget.ScrollView) {
            android.widget.ScrollView s = (android.widget.ScrollView) v;
            if (s.getChildCount() == 0) return 0;
            View c = s.getChildAt(0);
            c.measure(View.MeasureSpec.makeMeasureSpec(s.getWidth(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            return Math.max(0, c.getMeasuredHeight() - s.getHeight());
        }
        int m = 0;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) m = Math.max(m, extra(g.getChildAt(i)));
        }
        return m;
    }

    static void screen(View root, String name) throws Exception {
        shot(root, W, H, name);
        root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, W, H);
        int more = extra(root);
        if (more > 0) shot(root, W, Math.min(H + more, 16000), name + "-full");
    }

    static Activity open() {
        ActivityController<MainActivity> ac = Robolectric.buildActivity(MainActivity.class);
        ac.setup();
        return ac.get();
    }

    /** Opened, and its first moments played out (the lines coming in, the ring sweeping round). */
    static Activity openSettled() {
        Activity a = open();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1800));
        return a;
    }

    static final String SAMPLE = "⚡ FAST TICK\n⚡ All ticked - 12 of 12 in 2.4 s\nAlready ticked: 0 · ticked now: 12\n\n"
            + "STEPS\n 0.000 s  ⚡ Fast tick: every empty box, one after another\n 0.180 s  row 1: ticked ✓ by a click (180 ms)\n"
            + " 0.350 s  row 2: ticked ✓ by a click (170 ms)\n 0.540 s  row 3: ticked ✓ by a click (190 ms)\n"
            + " ...\n 2.400 s  ⚡ All ticked - clearing the pop-ups, then Continue (or back to delete)\n";

    /** NetTime as if the internet time was (or wasn't) reached, the phone {@code ahead} ms off. */
    static void netTime(boolean synced, long ahead) throws Exception {
        java.lang.reflect.Field fix = NetTime.class.getDeclaredField("fix");
        java.lang.reflect.Field source = NetTime.class.getDeclaredField("source");
        java.lang.reflect.Field failed = NetTime.class.getDeclaredField("failedAt");
        fix.setAccessible(true);
        source.setAccessible(true);
        failed.setAccessible(true);
        long el = Math.max(1, android.os.SystemClock.elapsedRealtime());
        fix.set(null, synced ? new long[] {System.currentTimeMillis() - ahead, el} : null);
        source.set(null, synced ? "time.google.com ±12 ms" : "");
        failed.setLong(null, synced ? 0 : el); // not synced: no check started for 30 s (no real network)
    }

    /** The phone as the ✅ Ready check will find it: all fine, or with the usual problems. */
    static void phone(Application app, boolean fine) throws Exception {
        android.content.ContentResolver cr = app.getContentResolver();
        android.provider.Settings.Secure.putString(cr, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                fine ? app.getPackageName() + "/.InspectorService" : "");
        InspectorService.alive = fine;
        android.provider.Settings.System.putInt(cr, android.provider.Settings.System.SCREEN_OFF_TIMEOUT, fine ? 120_000 : 30_000);
        netTime(fine, fine ? 300 : 0);
        SharedPreferences sp = app.getSharedPreferences("settings", 0);
        sp.edit().putBoolean("test_mode", !fine).putString("book_date", fine ? "12/12/2030" : "1/11/2026")
                .putBoolean("auto_flow", false).commit();
        try {
            android.os.PowerManager pm = app.getSystemService(android.os.PowerManager.class);
            org.robolectric.Shadows.shadowOf(pm).setIgnoringBatteryOptimizations(app.getPackageName(), fine);
            org.robolectric.Shadows.shadowOf(pm).setIsPowerSaveMode(!fine);
        } catch (Throwable ignored) {
        }
        try {
            android.os.BatteryManager bm = app.getSystemService(android.os.BatteryManager.class);
            org.robolectric.Shadows.shadowOf(bm).setIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY, fine ? 82 : 14);
            org.robolectric.Shadows.shadowOf(bm).setIsCharging(fine);
        } catch (Throwable ignored) {
        }
        try {
            android.app.NotificationManager nm = app.getSystemService(android.app.NotificationManager.class);
            org.robolectric.Shadows.shadowOf(nm).setNotificationPolicyAccessGranted(true);
            nm.setInterruptionFilter(fine ? android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
                    : android.app.NotificationManager.INTERRUPTION_FILTER_ALL);
        } catch (Throwable ignored) {
        }
        try {
            android.net.ConnectivityManager cm = app.getSystemService(android.net.ConnectivityManager.class);
            android.net.NetworkCapabilities nc = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance();
            org.robolectric.Shadows.shadowOf(nc).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
            org.robolectric.Shadows.shadowOf(nc).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
            org.robolectric.Shadows.shadowOf(nc).addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI);
            org.robolectric.Shadows.shadowOf(cm).setNetworkCapabilities(cm.getActiveNetwork(), nc);
        } catch (Throwable ignored) {
        }
        org.robolectric.shadows.ShadowBuild.setManufacturer(fine ? "Xiaomi" : "Google");
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(fine ? "Asia/Kolkata" : "UTC"));
    }

    @Test
    public void screens() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        SharedPreferences ui = app.getSharedPreferences("settings", 0);
        ui.edit().putBoolean("show_intro", false).commit();
        app.getSharedPreferences("auth", 0).edit().clear().commit();
        screen(openSettled().getWindow().getDecorView(), "a0-signin");

        signedIn(app);
        try (FileOutputStream o = app.openFileOutput(InspectorService.REPORT_FILE, 0)) {
            o.write(SAMPLE.getBytes("UTF-8"));
        }
        ui.edit().putInt("open_tab", 0).putBoolean("show_intro", false).commit();
        phone(app, false);
        screen(openSettled().getWindow().getDecorView(), "r1-ready-problems");
        phone(app, true);
        ui.edit().putString("book_date", "1/11/2026").commit(); // only one thing to check: the date has passed
        screen(openSettled().getWindow().getDecorView(), "r3-ready-check");
        phone(app, true);
        screen(openSettled().getWindow().getDecorView(), "r2-ready-fine");
        String[] names = {"a1-report", "a2-settings", "a3-help"};
        for (int tab = 1; tab < 4; tab++) {
            ui.edit().putInt("open_tab", tab).commit();
            screen(openSettled().getWindow().getDecorView(), names[tab - 1]);
        }
        // 📍 Signed in, but location not allowed yet: the gate that asks for it.
        locationGranted(app, false);
        screen(openSettled().getWindow().getDecorView(), "g-location");
        locationGranted(app, true);
        // 🔐 A new login the admin hasn't approved: ask with a name, wait, not approved.
        for (String st : new String[] {"need", "pending", "denied"}) {
            app.getSharedPreferences("license", 0).edit().remove("yes_at").putString("access", st)
                    .putString("name", "Ravi Kumar").commit();
            screen(openSettled().getWindow().getDecorView(), "h-access-" + st);
        }
        app.getSharedPreferences("license", 0).edit().remove("access")
                .putLong("yes_at", System.currentTimeMillis()).commit();
    }

    /** The colour themes: ✅ Ready in each, then Sandal Light's problems card and ⚙ Settings (the picker) in two of them. */
    @Test
    public void themes() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        signedIn(app);
        try (FileOutputStream o = app.openFileOutput(InspectorService.REPORT_FILE, 0)) {
            o.write(SAMPLE.getBytes("UTF-8"));
        }
        SharedPreferences ui = app.getSharedPreferences("settings", 0);
        String[] keys = {"gold", "peacock", "tulasi", "maroon", "lotus", "sandal"};
        for (String k : keys) {
            ui.edit().putString("theme", k).putInt("open_tab", 0).putBoolean("show_intro", false).commit();
            phone(app, true);
            shot(openSettled().getWindow().getDecorView(), W, H, "t-" + k + "-ready");
        }
        ui.edit().putString("theme", "sandal").commit();
        phone(app, false);
        shot(openSettled().getWindow().getDecorView(), W, H, "t-sandal-problems");
        ui.edit().putInt("open_tab", 2).commit();
        shot(openSettled().getWindow().getDecorView(), W, H, "t-sandal-settings");
        ui.edit().putString("theme", "peacock").commit();
        shot(openSettled().getWindow().getDecorView(), W, H, "t-peacock-settings");
        ui.edit().putString("theme", "maroon").putInt("open_tab", 1).commit();
        shot(openSettled().getWindow().getDecorView(), W, H, "t-maroon-report");
    }

    /** One frame of the window, made small (for the animated GIF). */
    static void frame(View v, String name, int outW) throws Exception {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, W, H);
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        cv.drawColor(0xFF000000);
        v.draw(cv);
        save(Bitmap.createScaledBitmap(b, outW, Math.round(H * outW / (float) W), true), name);
    }

    /** The intro, frame by frame (the frame clock paused, moved on 16 ms at a time): small frames for a GIF, and some big ones. */
    @Test
    public void intro() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        signedIn(app);
        phone(app, true);
        app.getSharedPreferences("settings", 0).edit().putBoolean("show_intro", true).putInt("open_tab", 0).commit();
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
        try {
            Activity a = open();
            View decor = a.getWindow().getDecorView();
            int[] keys = {700, 1000, 1760, 1830, 2000, 2250, 2700, 3250, 3480, 3700, 4300, 4900, 5100, 5300, 5450, 5700};
            int key = 0, next = 0, k = 0;
            for (int t = 0; t <= 6300; t += 16) {
                if (t >= next) {
                    frame(decor, String.format(java.util.Locale.ROOT, "g-%03d", k++), 360);
                    next += 66;
                }
                if (key < keys.length && t >= keys[key]) {
                    shot(decor, W, H, "i-intro-" + keys[key]);
                    key++;
                }
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16));
            }
        } finally {
            org.robolectric.shadows.ShadowChoreographer.setPaused(false);
        }
    }

    @Test
    @Config(qualifiers = "+night")
    public void screensNight() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        SharedPreferences ui = app.getSharedPreferences("settings", 0);
        ui.edit().putBoolean("show_intro", false).commit();
        signedIn(app);
        phone(app, false);
        String[] names = {"n0-ready", "n1-report", "n2-settings"};
        for (int tab = 0; tab < 3; tab++) {
            ui.edit().putInt("open_tab", tab).commit();
            shot(open().getWindow().getDecorView(), W, H, names[tab]);
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    public void narrowPhone() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        signedIn(app);
        phone(app, true);
        app.getSharedPreferences("settings", 0).edit().putInt("open_tab", 0).putBoolean("show_intro", false).commit();
        shot(open().getWindow().getDecorView(), 640, 1280, "s1-narrow-ready");
    }

    // ---- the round buttons over a TTD-like page ----------------------------------------

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    /** A round button exactly as InspectorService.floating() makes it. */
    static TextView round(Context c, String label, int colour) {
        TextView b = new Glass.RoundText(c);
        b.setText(label);
        b.setTextColor(Glass.INK);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setLineSpacing(0, 0.9f);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Glass.button(colour, c.getResources().getDisplayMetrics().density));
        return b;
    }

    static void place(Canvas cv, View v, int x, int y, int w, int h) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, w > 0 ? View.MeasureSpec.EXACTLY : View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(h, h > 0 ? View.MeasureSpec.EXACTLY : View.MeasureSpec.UNSPECIFIED));
        v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight());
        cv.save();
        cv.translate(x, y);
        v.draw(cv);
        cv.restore();
    }

    /** A white TTD-like page 3: the purple header, and sevak rows with their checkboxes. */
    static void page(Context c, Canvas cv) {
        cv.drawColor(0xFFF6F4FA);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF6A2C91);
        cv.drawRect(0, 0, W, dp(c, 110), p);
        p.setColor(0xFFFFFFFF);
        p.setTextSize(dp(c, 20));
        p.setFakeBoldText(true);
        cv.drawText("Srivari Seva", dp(c, 20), dp(c, 82), p);
        for (int i = 0; i < 9; i++) {
            float top = dp(c, 130) + i * dp(c, 92);
            p.setColor(0xFFFFFFFF);
            cv.drawRoundRect(new RectF(dp(c, 14), top, W - dp(c, 14), top + dp(c, 80)), dp(c, 12), dp(c, 12), p);
            p.setColor(0xFF22262A);
            p.setTextSize(dp(c, 15));
            p.setFakeBoldText(true);
            cv.drawText((i + 1) + ".  Sevak name " + (i + 1), dp(c, 30), top + dp(c, 34), p);
            p.setFakeBoldText(false);
            p.setColor(0xFF6A6F78);
            p.setTextSize(dp(c, 13));
            cv.drawText("Male · 34 · Aadhaar ••••" + (1000 + i * 37), dp(c, 30), top + dp(c, 58), p);
            p.setColor(i < 5 ? 0xFF6A2C91 : 0xFFB0A8BC);
            p.setStyle(i < 5 ? Paint.Style.FILL : Paint.Style.STROKE);
            p.setStrokeWidth(dp(c, 2));
            cv.drawRoundRect(new RectF(W - dp(c, 56), top + dp(c, 26), W - dp(c, 30), top + dp(c, 52)), dp(c, 5), dp(c, 5), p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    static void overlay(String name, String[] keys) throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        page(c, cv);
        String[] all = {"scan", "tick", "clear", "book", "go", "auto", "report", "delete", "watch"};
        String[] labels = {"🔍\nScan", "☑\nTick", "✖\nClear", "📅\nBook", "▶\nGo", "🤖\nAuto", "📋\nReport", "🗑\nDelete", "👁\nWatch"};
        int[] colours = {0x2E7D32, 0xEE6A2C91, 0xEEE65100, 0xEE1565C0, 0xEE00897B, 0xEE37474F, 0xEE455A64, 0xEEC62828, 0xEE5D4037};
        java.util.List<String> on = java.util.Arrays.asList(keys);
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        int screenDp = Math.round(H / dm.density);
        int shown = keys.length, bottomMargin = 128;
        int step = shown <= 1 ? 76 : Math.max(58, Math.min(76, (screenDp - bottomMargin - 56 - 60) / (shown - 1)));
        int x = W - dp(c, 56) - dp(c, 14), k = 0;
        for (int i = 0; i < all.length; i++) {
            if (!on.contains(all[i])) continue;
            TextView rb = round(c, labels[i], colours[i]);
            if (all[i].equals("auto") && keys.length > 3) {
                rb.setText("🤖\nOn");
                Glass.mode(rb, true, dm.density);
            }
            place(cv, rb, x, H - dp(c, 56) - dp(c, bottomMargin) - dp(c, step) * k, dp(c, 56), dp(c, 56));
            k++;
        }
        // ⚡ Fast: left of the lowest button; ⚡⚡ All at once one step above it.
        place(cv, round(c, "⚡\nFast", 0xEEEF6C00), W - dp(c, 56 + 14 + 70), H - dp(c, 56 + 128), dp(c, 56), dp(c, 56));
        place(cv, round(c, "⚡⚡\nAll", 0xEEEF6C00), W - dp(c, 56 + 14 + 70), H - dp(c, 56 + 128 + 76), dp(c, 56), dp(c, 56));
        // 📍 the page badge (top middle), ❌ the red box and 🕒 the clock (top right).
        TextView badge = new TextView(c);
        badge.setTextColor(0xFFFFFFFF);
        badge.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        badge.setPadding(dp(c, 12), dp(c, 5), dp(c, 12), dp(c, 5));
        badge.setText("📍 Page 3 · Ticking sevaks · auto");
        badge.setBackground(Glass.pill(0xEE2E7D32, dm.density));
        badge.measure(0, 0);
        place(cv, badge, (W - badge.getMeasuredWidth()) / 2, dp(c, 30), 0, 0);
        TextView missed = new TextView(c);
        missed.setTextColor(0xFFFFFFFF);
        missed.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        missed.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        missed.setGravity(Gravity.CENTER);
        missed.setPadding(dp(c, 12), dp(c, 8), dp(c, 12), dp(c, 8));
        missed.setText("❌ Not added\n3, 6, 9");
        missed.setBackground(Glass.pill(0xC62828, dm.density));
        missed.measure(0, 0);
        place(cv, missed, W - dp(c, 10) - missed.getMeasuredWidth(), dp(c, 64) + dp(c, 120), 0, 0);
        TextView clock = new TextView(c);
        clock.setTextColor(0xFFFFFFFF);
        clock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        clock.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
        clock.setPadding(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 4));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(14 * dm.density);
        bg.setColor(0xCC1B1B1F);
        clock.setBackground(bg);
        clock.setText("10:29:00.4 ✓");
        clock.measure(0, 0);
        place(cv, clock, W - dp(c, 8) - clock.getMeasuredWidth(), dp(c, 62), 0, 0);
        save(b, name);
    }

    @Test
    public void buttons() throws Exception {
        overlay("b1-buttons-default", new String[] {"tick", "auto", "delete"});
        overlay("b2-buttons-all", new String[] {"scan", "tick", "clear", "book", "go", "auto", "report", "delete", "watch"});
    }
}
