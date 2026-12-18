package com.kunukuntla.gowthamadmin;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.time.Instant;

/**
 * Draws Gowtham Admin's screens to PNG files (sign-in, loading, the phones list with sample
 * people, an error), to check the look without a phone. Run by .github/workflows/ui-preview.yml (app: admin)
 * only (it copies this file into the admin app's test sources for that run). The people are made
 * up (example.com).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h923dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AdminShots {

    static final File DIR = new File(System.getProperty("shots.dir", "shots"));
    static final int W = 1080, H = 2424;

    static void save(Bitmap b, String name) throws Exception {
        DIR.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(DIR, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        // A small copy (half size, JPEG) for the run's log.
        Bitmap small = Bitmap.createScaledBitmap(b, b.getWidth() / 2, b.getHeight() / 2, true);
        try (FileOutputStream o = new FileOutputStream(new File(DIR, name + ".jpg"))) {
            small.compress(Bitmap.CompressFormat.JPEG, 82, o);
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

    /** The scrolling list's full height (the page drawn that tall, for a "-full" picture). */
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
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) m = Math.max(m, extra(g.getChildAt(i)));
        }
        return m;
    }

    /** Lets the screen go through a real frame first (single-line, centred texts are placed then). */
    static void settle() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(150));
    }

    static void screen(Activity a, String name) throws Exception {
        settle();
        View root = a.getWindow().getDecorView();
        shot(root, W, H, name);
        int more = extra(root);
        if (more > 0) shot(root, W, Math.min(H + more, 12000), name + "-full");
    }

    static Object call(Object o, String name, Class<?>[] types, Object... args) throws Exception {
        Method m = o.getClass().getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m.invoke(o, args);
    }

    static String ago(long ms) {
        return Instant.ofEpochMilli(System.currentTimeMillis() - ms).toString();
    }

    static JSONObject phone(String email, String id, String model, long seenAgo, boolean stopped, boolean revoked,
                            boolean active, String message, String... off) throws Exception {
        JSONArray o = new JSONArray();
        for (String s : off) o.put(s);
        return new JSONObject().put("email", email).put("device_id", id).put("model", model)
                .put("last_seen", ago(seenAgo)).put("stopped", stopped).put("revoked", revoked)
                .put("active", active).put("admin_message", message).put("buttons_off", o);
    }

    @Test
    public void login() throws Exception {
        RuntimeEnvironment.getApplication().getSharedPreferences("session", 0).edit().clear()
                .putString("email", "admin@example.com").commit();
        Activity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        screen(a, "x0-admin-login");
    }

    @Test
    public void phones() throws Exception {
        RuntimeEnvironment.getApplication().getSharedPreferences("session", 0).edit().clear()
                .putString("email", "admin@example.com").commit();
        Activity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        View loading = (View) call(a, "loadingView", new Class<?>[] {String.class}, "Loading phones…");
        a.setContentView(loading);
        screen(a, "x1-admin-loading");

        JSONArray arr = new JSONArray()
                .put(phone("ramesh@example.com", "d1", "Pixel 7", 20_000, false, false, true, ""))
                .put(phone("ramesh@example.com", "d2", "Redmi Note 12", 3 * 3_600_000L, true, false, true,
                        "Contact Gowtham to continue", "fast", "auto"))
                .put(phone("lakshmi@example.com", "d3", "Galaxy A54", 12 * 60_000L, false, true, true, ""))
                .put(phone("srinivas@example.com", "d4", "Vivo Y20", 4 * 86_400_000L, false, false, false, ""));
        arr.getJSONObject(0).put("name", "Ramesh Babu");
        arr.getJSONObject(1).put("name", "Ramesh Babu");
        JSONObject status = new JSONObject().put("stop_all", false).put("kill", false);
        // 🔔 One person waiting for approval, one denied (approval.sql).
        JSONArray reqs = new JSONArray()
                .put(new JSONObject().put("user_id", "u1").put("email", "ravi@example.com").put("name", "Ravi Kumar")
                        .put("model", "vivo V2318").put("status", "pending").put("requested_at", ago(4 * 60_000L))
                        .put("decided_at", JSONObject.NULL))
                .put(new JSONObject().put("user_id", "u2").put("email", "sita@example.com").put("name", "Sita")
                        .put("model", "Redmi 12").put("status", "denied").put("requested_at", ago(2 * 86_400_000L))
                        .put("decided_at", ago(86_400_000L)));
        Class<?>[] sig = {JSONArray.class, JSONObject.class, JSONArray.class};
        call(a, "showDevices", sig, arr, status, reqs);
        screen(a, "x2-admin-phones");

        JSONObject stopped = new JSONObject().put("stop_all", true).put("kill", false);
        call(a, "showDevices", sig, arr, stopped, null);
        screen(a, "x3-admin-everyone-stopped");
    }

    @Test
    public void error() throws Exception {
        RuntimeEnvironment.getApplication().getSharedPreferences("session", 0).edit().clear().commit();
        Activity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        View err = (View) call(a, "errorView", new Class<?>[] {String.class},
                "This login isn't an admin.\n\nIn Supabase → SQL Editor run:\ninsert into public.admins (email) values ('admin@example.com');");
        a.setContentView(err);
        screen(a, "x4-admin-error");
    }
}
