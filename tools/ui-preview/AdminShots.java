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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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
        // ... and approval.sql not run yet on that server: the list says so.
        java.lang.reflect.Field missing = MainActivity.class.getDeclaredField("requestsMissing");
        missing.setAccessible(true);
        missing.setBoolean(a, true);
        call(a, "showDevices", sig, arr, stopped, null);
        screen(a, "x3-admin-everyone-stopped");
    }

    /**
     * The checks Android 14+ makes when an app sets up a background job (its JobSchedulerService):
     * a job it refuses makes it throw, which closes the app - as admin-15 did on real phones (a
     * job waiting for internet, without ACCESS_NETWORK_STATE). Robolectric doesn't make these
     * checks, so this does, the same way.
     */
    static List<String> androidRefuses(android.app.job.JobInfo job, Set<String> perms, String servicePermission,
                                       int targetSdk) {
        List<String> no = new ArrayList<>();
        if (!"android.permission.BIND_JOB_SERVICE".equals(servicePermission)) {
            no.add(job.getService().getClassName() + " needs android:permission=\"android.permission.BIND_JOB_SERVICE\"");
        }
        if (job.isPersisted() && !perms.contains("android.permission.RECEIVE_BOOT_COMPLETED")) {
            no.add("a job kept across restarts needs RECEIVE_BOOT_COMPLETED");
        }
        if (job.getRequiredNetwork() != null && targetSdk > 33) {
            if (!perms.contains("android.permission.ACCESS_NETWORK_STATE")) {
                no.add("a job that waits for internet needs ACCESS_NETWORK_STATE (Android 14+)");
            }
            if (!perms.contains("android.permission.INTERNET")) no.add("a job that waits for internet needs INTERNET");
        }
        return no;
    }

    /** Every background job the phones list sets up passes Android 14's checks (no closing app). */
    @Test
    public void jobsPassAndroidChecks() throws Exception {
        android.app.Application app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("session", 0).edit().clear().putString("email", "admin@example.com").commit();
        Activity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        JSONArray arr = new JSONArray().put(phone("ramesh@example.com", "d1", "Pixel 7", 20_000, false, false, true, ""));
        call(a, "showDevices", new Class<?>[] {JSONArray.class, JSONObject.class, JSONArray.class},
                arr, new JSONObject().put("stop_all", false).put("kill", false), new JSONArray());
        List<android.app.job.JobInfo> jobs = app.getSystemService(android.app.job.JobScheduler.class).getAllPendingJobs();
        if (jobs.isEmpty()) throw new AssertionError("The phones list set up no background check (RequestCheckJob)");
        android.content.pm.PackageManager pm = app.getPackageManager();
        Set<String> perms = new HashSet<>(Arrays.asList(pm.getPackageInfo(app.getPackageName(),
                android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions));
        int target = app.getApplicationInfo().targetSdkVersion;
        for (android.app.job.JobInfo j : jobs) {
            String servicePermission = pm.getServiceInfo(j.getService(), 0).permission;
            List<String> no = androidRefuses(j, perms, servicePermission, target);
            if (!no.isEmpty()) throw new AssertionError("Android would refuse this job and close the app: " + no);
            // The check itself bites: with admin-15's permissions (no ACCESS_NETWORK_STATE) it must say no.
            Set<String> admin15 = new HashSet<>(perms);
            admin15.remove("android.permission.ACCESS_NETWORK_STATE");
            if (j.getRequiredNetwork() != null && androidRefuses(j, admin15, servicePermission, 35).isEmpty()) {
                throw new AssertionError("The check missed admin-15's problem");
            }
        }
        System.out.println("JOBS-OK: " + jobs.size() + " background job(s) pass Android 14's checks (target SDK "
                + target + ", permissions " + perms + ")");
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

    // ---- 📷 WhatsApp → Share → Gowtham Admin → one Batch card; 🔑 the kept keys (admin-18) ----

    static byte[] picture(int color, Bitmap.CompressFormat f) {
        Bitmap b = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888);
        b.eraseColor(color);
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        b.compress(f, 90, o);
        return o.toByteArray();
    }

    static android.webkit.WebView webOf(Activity a) throws Exception {
        java.lang.reflect.Field f = RegistryActivity.class.getDeclaredField("web");
        f.setAccessible(true);
        return (android.webkit.WebView) f.get(a);
    }

    /** The page calling the app (window.GowthamApp.<name>(...)), as the WebView would. */
    static Object page(android.webkit.WebView w, String name, Object... args) throws Exception {
        Object bridge = org.robolectric.Shadows.shadowOf(w).getJavascriptInterface("GowthamApp");
        for (Method m : bridge.getClass().getDeclaredMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == args.length) {
                if (m.getAnnotation(android.webkit.JavascriptInterface.class) == null) {
                    throw new AssertionError(name + " is not reachable from the page (@JavascriptInterface)");
                }
                m.setAccessible(true);
                return m.invoke(bridge, args);
            }
        }
        throw new AssertionError("No GowthamApp." + name + " with " + args.length + " arguments");
    }

    /** The WebView saying a page started and finished loading at that address. */
    static void pageLoads(android.webkit.WebView w, String url) {
        android.webkit.WebViewClient c = org.robolectric.Shadows.shadowOf(w).getWebViewClient();
        c.onPageStarted(w, url, null);
        c.onPageFinished(w, url);
    }

    static String lastJs(android.webkit.WebView w) {
        String s = org.robolectric.Shadows.shadowOf(w).getLastEvaluatedJavascript();
        return s == null ? "" : s;
    }

    static void expect(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    static String latestToast() {
        return String.valueOf(org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void shareToBatch() throws Exception {
        android.app.Application app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("session", 0).edit().clear().putString("email", "admin@example.com")
                .putString("refresh", "test-refresh").commit();

        // In the Share list for photos (one, or several at once).
        android.content.pm.PackageManager pm = app.getPackageManager();
        for (String action : new String[] {android.content.Intent.ACTION_SEND, android.content.Intent.ACTION_SEND_MULTIPLE}) {
            boolean listed = false;
            for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(new android.content.Intent(action).setType("image/jpeg"), 0)) {
                listed |= r.activityInfo.name.endsWith(".ShareActivity") && r.activityInfo.exported;
            }
            expect(listed, "Gowtham Admin is not in the Share list for photos (" + action + ")");
        }

        // One person's photos from WhatsApp: two pictures, a file that isn't one, and a file:// link
        // into the app's own storage (refused).
        byte[] jpg = picture(0xFFCC3333, Bitmap.CompressFormat.JPEG), png = picture(0xFF3366CC, Bitmap.CompressFormat.PNG);
        android.net.Uri u1 = android.net.Uri.parse("content://com.whatsapp.provider.media/item/101");
        android.net.Uri u2 = android.net.Uri.parse("content://com.whatsapp.provider.media/item/102");
        android.net.Uri u3 = android.net.Uri.parse("content://com.whatsapp.provider.media/item/103");
        android.net.Uri own = android.net.Uri.parse("file:///data/data/com.kunukuntla.gowthamadmin/shared_prefs/session.xml");
        org.robolectric.shadows.ShadowContentResolver cr = org.robolectric.Shadows.shadowOf(app.getContentResolver());
        cr.registerInputStream(u1, new java.io.ByteArrayInputStream(jpg));
        cr.registerInputStream(u2, new java.io.ByteArrayInputStream(png));
        cr.registerInputStream(u3, new java.io.ByteArrayInputStream("not a photo".getBytes("UTF-8")));
        android.content.Intent share = new android.content.Intent(android.content.Intent.ACTION_SEND_MULTIPLE).setType("image/*")
                .putParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, new ArrayList<>(Arrays.asList(u1, u2, u3, own)));
        expect(ShareActivity.shared(share).equals(Arrays.asList(u1, u2, u3)), "content:// kept, file:// refused: " + ShareActivity.shared(share));

        org.robolectric.android.controller.ActivityController<ShareActivity> sc = Robolectric.buildActivity(ShareActivity.class, share).setup();
        expect(latestToast().contains("Adding 3 photos"), "share toast: " + latestToast());
        android.content.Intent open = null;
        for (int i = 0; i < 250 && open == null; i++) {
            Thread.sleep(20);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            open = org.robolectric.Shadows.shadowOf(sc.get()).getNextStartedActivity();
        }
        expect(open != null, "The registry was not opened after the share");
        expect(open.getComponent() != null && open.getComponent().getClassName().endsWith(".RegistryActivity"), "opened: " + open);
        int want = android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
                | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP;
        expect((open.getFlags() & want) == want, "the open registry must be reused (flags " + Integer.toHexString(open.getFlags()) + ")");
        expect(sc.get().isFinishing(), "the share screen should close");
        ArrayList<String> paths = open.getStringArrayListExtra(RegistryActivity.EXTRA_SHARED);
        expect(paths != null && paths.size() == 2, "the two pictures only: " + paths);
        File dir = new File(paths.get(0)).getParentFile();
        expect(new File(app.getCacheDir(), "shared").equals(dir.getParentFile()), "copies in the app's cache: " + dir);
        for (String p : paths) {
            File f = new File(p);
            expect(f.isFile() && f.length() > 0 && p.endsWith(".jpg"), "copied picture: " + p);
            expect(android.graphics.BitmapFactory.decodeFile(p) != null, "a readable picture: " + p);
        }

        // The registry, opened with them: nothing goes to the page before the site has loaded.
        org.robolectric.android.controller.ActivityController<RegistryActivity> rc = Robolectric.buildActivity(RegistryActivity.class, open).setup();
        android.webkit.WebView w = webOf(rc.get());
        expect((int) page(w, "shareCount") == 0, "nothing before the page has loaded");
        // Another site in that window: still nothing, and no key taken from it.
        pageLoads(w, "https://example.com/");
        expect((int) page(w, "shareCount") == 0 && "".equals(page(w, "shareData", 0)), "another site gets nothing");
        page(w, "keepKey", "cfg-gemini", "AIzaFromAnotherSite_000000000000000000");
        expect(!app.getSharedPreferences("registry", 0).contains("key_cfg-gemini"), "a key from another site must not be kept");

        // The registry loads: the page is handed the photos (hand-over 1) ...
        pageLoads(w, RegistryActivity.SITE);
        String js = lastJs(w);
        expect(js.contains("bxFiles(c.id,files)") && js.endsWith("(1);"), "the page was not handed the photos: " + js);
        expect((int) page(w, "shareCount") == 2, "count");
        for (int i = 0; i < 2; i++) {
            byte[] got = android.util.Base64.decode((String) page(w, "shareData", i), android.util.Base64.DEFAULT);
            expect(Arrays.equals(got, java.nio.file.Files.readAllBytes(new File(paths.get(i)).toPath())), "photo " + i + " bytes");
            expect(page(w, "shareName", i).equals(new File(paths.get(i)).getName()) && "image/jpeg".equals(page(w, "shareType", i)), "name/type " + i);
        }
        // ... an answer from an earlier page is ignored ...
        page(w, "shareResult", 7, 1, 2, "");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        expect(dir.isDirectory(), "a stale answer must not finish the share");
        // ... the page's answer: in Person 1, 2 photos → said so, the copies deleted.
        page(w, "shareResult", 1, 1, 2, "");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        expect(latestToast().equals("📷 2 photos added to Person 1 on Batch"), "done toast: " + latestToast());
        expect(!dir.exists(), "the copies should be deleted once in the card");
        expect((int) page(w, "shareCount") == 0, "nothing left to hand over");

        // A second person while the registry is open: the same screen; the page not ready (-1) →
        // kept, said so, and handed over again once it has loaded → Person 2.
        File dir2 = new File(new File(app.getCacheDir(), "shared"), "2");
        expect(dir2.mkdirs(), "mkdirs");
        File p2 = new File(dir2, "1-photo-1.jpg");
        java.nio.file.Files.write(p2.toPath(), jpg);
        rc.newIntent(new android.content.Intent(app, RegistryActivity.class)
                .putStringArrayListExtra(RegistryActivity.EXTRA_SHARED, new ArrayList<>(Arrays.asList(p2.getAbsolutePath()))));
        expect(lastJs(w).endsWith("(2);"), "second person handed over: " + lastJs(w));
        page(w, "shareResult", 2, -1, 0, "");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        expect(latestToast().contains("once the registry has loaded") && p2.isFile(), "kept for later: " + latestToast());
        pageLoads(w, RegistryActivity.SITE);
        expect(lastJs(w).endsWith("(3);") && (int) page(w, "shareCount") == 1, "handed over again after loading");
        page(w, "shareResult", 3, 2, 1, "");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        expect(latestToast().equals("📷 1 photo added to Person 2 on Batch") && !dir2.exists(), "second done: " + latestToast());

        // A file outside the share folder is never handed to the page.
        File privateFile = new File(app.getFilesDir(), "private.jpg");
        java.nio.file.Files.write(privateFile.toPath(), jpg);
        rc.newIntent(new android.content.Intent(app, RegistryActivity.class)
                .putStringArrayListExtra(RegistryActivity.EXTRA_SHARED, new ArrayList<>(Arrays.asList(privateFile.getAbsolutePath()))));
        expect(lastJs(w).endsWith("(3);") && (int) page(w, "shareCount") == 0, "a path outside the share folder must be ignored");

        // Back after a share offers KEEP OPEN (to WhatsApp, the batch kept), besides Leave / Stay.
        rc.get().onBackPressed();
        android.app.AlertDialog d = (android.app.AlertDialog) org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        expect(d != null && d.isShowing(), "Back should ask");
        expect("Keep open".contentEquals(d.getButton(android.content.DialogInterface.BUTTON_NEUTRAL).getText()), "Keep open button");
        d.getButton(android.content.DialogInterface.BUTTON_NEUTRAL).performClick();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        expect(!rc.get().isFinishing(), "Keep open must not close the registry");
        System.out.println("SHARE-OK: in the Share list; 2 of 3 photos copied (file:// refused, a non-photo left out); "
                + "handed over only on the registry; stale answer ignored; Person 1 and 2 filled; copies deleted; Keep open");
    }

    /** A share screen's box over WhatsApp, once its copying (a background thread) is done. */
    static android.app.AlertDialog boxAfter(android.app.Dialog before) throws Exception {
        for (int i = 0; i < 250; i++) {
            Thread.sleep(20);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            android.app.Dialog d = org.robolectric.shadows.ShadowAlertDialog.getLatestDialog();
            if (d != null && d != before && d.isShowing()) return (android.app.AlertDialog) d;
        }
        throw new AssertionError("No box over WhatsApp after the share");
    }

    static String titleOf(android.app.AlertDialog d) {
        return String.valueOf(org.robolectric.Shadows.shadowOf(d).getTitle());
    }

    /** WhatsApp shares one photo at a time: they wait together, then go into ONE card. */
    @Test
    public void shareOneAtATime() throws Exception {
        android.app.Application app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("session", 0).edit().clear().putString("email", "admin@example.com")
                .putString("refresh", "test-refresh").commit();
        org.robolectric.shadows.ShadowContentResolver cr = org.robolectric.Shadows.shadowOf(app.getContentResolver());
        android.net.Uri a = android.net.Uri.parse("content://com.whatsapp.provider.media/item/201");
        android.net.Uri b = android.net.Uri.parse("content://com.whatsapp.provider.media/item/202");
        cr.registerInputStream(a, new java.io.ByteArrayInputStream(picture(0xFF22AA55, Bitmap.CompressFormat.JPEG)));
        cr.registerInputStream(b, new java.io.ByteArrayInputStream(picture(0xFFAA2255, Bitmap.CompressFormat.JPEG)));
        File pile = new File(new File(app.getCacheDir(), "shared"), ShareActivity.PILE);

        // Photo 1, shared alone: kept, a box says 1 is waiting; nothing opened yet.
        org.robolectric.android.controller.ActivityController<ShareActivity> s1 = Robolectric.buildActivity(ShareActivity.class,
                new android.content.Intent(android.content.Intent.ACTION_SEND).setType("image/jpeg")
                        .putExtra(android.content.Intent.EXTRA_STREAM, a)).setup();
        android.app.AlertDialog d1 = boxAfter(null);
        expect(titleOf(d1).equals("📷 1 photo of this person"), "box 1: " + titleOf(d1));
        expect(org.robolectric.Shadows.shadowOf(s1.get()).getNextStartedActivity() == null, "nothing opened after photo 1");
        expect(ShareActivity.photos(pile).size() == 1, "photo 1 waiting");
        d1.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).performClick(); // MORE PHOTOS
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        expect(s1.get().isFinishing() && latestToast().contains("share the next photo"), "more photos: back to WhatsApp, " + latestToast());

        // Photo 2: the box says 2 are waiting → PUT IN CARD → the registry gets both, as one person.
        org.robolectric.android.controller.ActivityController<ShareActivity> s2 = Robolectric.buildActivity(ShareActivity.class,
                new android.content.Intent(android.content.Intent.ACTION_SEND).setType("image/jpeg")
                        .putExtra(android.content.Intent.EXTRA_STREAM, b)).setup();
        android.app.AlertDialog d2 = boxAfter(d1);
        expect(titleOf(d2).equals("📷 2 photos of this person"), "box 2: " + titleOf(d2));
        d2.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick(); // PUT IN CARD
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        android.content.Intent open = org.robolectric.Shadows.shadowOf(s2.get()).getNextStartedActivity();
        expect(open != null && open.getComponent().getClassName().endsWith(".RegistryActivity"), "registry opened: " + open);
        ArrayList<String> paths = open.getStringArrayListExtra(RegistryActivity.EXTRA_SHARED);
        expect(paths != null && paths.size() == 2, "both photos, one person: " + paths);
        expect(new File(paths.get(0)).getName().startsWith("1-") && new File(paths.get(1)).getName().startsWith("2-"), "in the order shared: " + paths);
        File dir = new File(paths.get(0)).getParentFile();
        expect(!dir.equals(pile) && new File(app.getCacheDir(), "shared").equals(dir.getParentFile()), "handed over from its own folder: " + dir);
        expect(!pile.exists(), "nothing left waiting");
        expect(s2.get().isFinishing(), "the box closes");
        // The registry takes them as one hand-over (one card).
        RegistryActivity reg = Robolectric.buildActivity(RegistryActivity.class, open).setup().get();
        android.webkit.WebView w = webOf(reg);
        pageLoads(w, RegistryActivity.SITE);
        expect(lastJs(w).endsWith("(1);") && (int) page(w, "shareCount") == 2, "one hand-over with 2 photos");

        // Several at once (the gallery), nothing waiting: straight into a card, no box (shareToBatch).
        System.out.println("ONE-AT-A-TIME-OK: 1 waiting → 2 waiting → PUT IN CARD → one card with both, in order");
    }

    @Test
    public void shareSignedOut() throws Exception {
        android.app.Application app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("session", 0).edit().clear().commit();
        android.net.Uri u = android.net.Uri.parse("content://com.whatsapp.provider.media/item/1");
        android.content.Intent share = new android.content.Intent(android.content.Intent.ACTION_SEND).setType("image/jpeg")
                .putExtra(android.content.Intent.EXTRA_STREAM, u);
        org.robolectric.android.controller.ActivityController<ShareActivity> sc = Robolectric.buildActivity(ShareActivity.class, share).setup();
        android.content.Intent next = org.robolectric.Shadows.shadowOf(sc.get()).getNextStartedActivity();
        expect(next != null && next.getComponent().getClassName().endsWith(".MainActivity"), "signed out → the sign-in screen: " + next);
        expect(latestToast().contains("Sign in to Gowtham Admin first"), "toast: " + latestToast());
        expect(!new File(app.getCacheDir(), "shared").exists(), "nothing copied when signed out");
        // Plain Back (nothing shared): only Leave / Stay, as before.
        RegistryActivity reg = Robolectric.buildActivity(RegistryActivity.class).setup().get();
        reg.onBackPressed();
        android.app.AlertDialog d = (android.app.AlertDialog) org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        android.widget.Button neutral = d.getButton(android.content.DialogInterface.BUTTON_NEUTRAL);
        expect(neutral == null || neutral.getVisibility() != View.VISIBLE, "no Keep open without a share");
        System.out.println("SHARE-SIGNED-OUT-OK");
    }

    @Test
    public void keysKept() throws Exception {
        android.app.Application app = RuntimeEnvironment.getApplication();
        android.content.SharedPreferences prefs = app.getSharedPreferences("registry", 0);
        prefs.edit().clear().commit();
        RegistryActivity reg = Robolectric.buildActivity(RegistryActivity.class).setup().get();
        android.webkit.WebView w = webOf(reg);
        pageLoads(w, RegistryActivity.SITE);
        expect(lastJs(w).startsWith("(function(saved){") && lastJs(w).endsWith("})({});"), "nothing saved yet: " + lastJs(w));
        String key = "AIzaSyTESTONLY_not_a_real_key_000000";
        page(w, "keepKey", "cfg-gemini", "  " + key + " ");
        expect(key.equals(prefs.getString("key_cfg-gemini", "")), "typed key kept, trimmed");
        page(w, "keepKey", "cfg-url", "https://example.com");
        expect(!prefs.contains("key_cfg-url"), "only the two key boxes");
        page(w, "keepKey", "cfg-gemini", "two words");
        expect(key.equals(prefs.getString("key_cfg-gemini", "")), "not a key → not kept");
        page(w, "keepKey", "cfg-openrouter", "sk-or-v1-test");
        // The next time the registry opens (app closed and opened again): the boxes are filled.
        RegistryActivity again = Robolectric.buildActivity(RegistryActivity.class).setup().get();
        android.webkit.WebView w2 = webOf(again);
        pageLoads(w2, RegistryActivity.SITE);
        String js = lastJs(w2);
        expect(js.contains("\"cfg-gemini\":\"" + key + "\"") && js.contains("\"cfg-openrouter\":\"sk-or-v1-test\""), "refilled: " + js);
        // Not on another site.
        pageLoads(w2, "https://example.com/");
        expect(!lastJs(w2).contains(key), "a saved key must not be given to another site");
        // An emptied box forgets it.
        pageLoads(w2, RegistryActivity.SITE);
        page(w2, "keepKey", "cfg-gemini", "");
        expect(!prefs.contains("key_cfg-gemini") && prefs.contains("key_cfg-openrouter"), "emptied box forgets");
        System.out.println("KEYS-OK: kept on the phone, refilled on each load, only on the registry, emptied box forgets");
    }
}
