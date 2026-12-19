package com.kunukuntla.gowthamadmin;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Gowtham Admin: signs in with your admin login (kept, renewed by itself) and controls every phone
 * running Gowtham - stop a phone (its buttons die, your message shows), turn single buttons off,
 * block a phone, remove a person (all their phones), or stop everyone at once. The list refreshes
 * every 20 s; a phone that checked in within the last 90 s shows as online.
 *
 * <p>In the Gowtham app's look: black and saffron gold, dawn over the seven hills behind the
 * header, the picture in its ring of living flames, ఓం నమో వేంకటేశాయ, gold-edged cards.
 */
public class MainActivity extends Activity {

    private final Handler main = new Handler(Looper.getMainLooper());
    /** The buttons that can be turned off one by one, as the app names them. */
    private static final String[] BTN_KEYS = {"fast", "tick", "auto", "delete", "go", "book", "clear", "watch", "scan"};
    private static final long ONLINE_MS = 90_000;
    private static final long REFRESH_MS = 20_000;

    private String token = "", refresh = "";
    private long expiresAt;
    private boolean listShown, busy;
    /** The server has no requests list yet (approval.sql not run): said on the list, so it's clear why nobody asks. */
    private boolean requestsMissing;
    private ScrollView listScroll;

    private Ui ui;
    /** The phones page while it is shown: a refresh redraws only its list and its counts. */
    private LinearLayout listPage, listBox, countsRow;
    private TextView whoView, titleView;
    /** What is alive on the screen (the dawn, the flames): it rests when untouched, a touch wakes it. */
    private final List<View> living = new ArrayList<>();

    private SharedPreferences prefs() {
        return getSharedPreferences("session", MODE_PRIVATE);
    }

    @Override
    protected void onCreate(Bundle b) {
        ui = new Ui(this);
        super.onCreate(b);
        bars();
        reloadSession();
        if (refresh.isEmpty()) {
            showLogin();
        } else {
            // Signed in before: renewed by itself, straight to the list.
            setContentView(loadingView("Signing in…"));
            renew(ok -> {
                if (ok) load(true);
                else showLogin();
            });
        }
    }

    /** The app is on the screen: the background check stays quiet (the list shows the requests itself). */
    static volatile boolean foreground;

    @Override
    protected void onResume() {
        super.onResume();
        foreground = true;
        wake();
        main.removeCallbacks(autoRefresh);
        main.postDelayed(autoRefresh, REFRESH_MS);
        main.removeCallbacks(shineLoop);
        main.postDelayed(shineLoop, 2500);
    }

    @Override
    protected void onPause() {
        super.onPause();
        foreground = false;
        main.removeCallbacks(autoRefresh);
        main.removeCallbacks(shineLoop);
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

    /** The list read again every 20 s while the app is open (last seen, online, states). */
    private final Runnable autoRefresh = new Runnable() {
        @Override
        public void run() {
            if (listShown && !busy) load(false);
            main.postDelayed(this, REFRESH_MS);
        }
    };

    // ---- sign in, kept and renewed ----

    private void showLogin() {
        listShown = false;
        listPage = null;
        living.clear();
        LinearLayout box = centred();
        brand(box, "🔐 Admin sign-in");
        LinearLayout card = ui.cardBox();
        card.setPadding(ui.dp(18), ui.dp(20), ui.dp(18), ui.dp(18));
        card.setElevation(ui.dp(6));
        card.addView(fieldLabel("Email"));
        EditText email = field("you@example.com", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        email.setText(prefs().getString("email", ""));
        card.addView(email);
        card.addView(fieldLabel("Password"));
        EditText pass = field("Your admin password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pass.setTypeface(Typeface.DEFAULT); // not the password fields' typewriter letters
        card.addView(pass);
        TextView note = ui.text("An admin login: an email listed in public.admins.", 12.5f, ui.text2, false);
        note.setPadding(ui.dp(2), 0, ui.dp(2), ui.dp(12));
        card.addView(note);
        TextView in = ui.primary("Sign in");
        card.addView(in, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        in.setOnClickListener(v -> {
            in.setEnabled(false);
            in.setAlpha(0.6f);
            String e = email.getText().toString().trim();
            signIn(e, pass.getText().toString(), err -> {
                in.setEnabled(true);
                in.setAlpha(1f);
                if (err.isEmpty()) {
                    prefs().edit().putString("email", e).apply();
                    load(true);
                } else {
                    toast("Sign-in failed: " + err);
                }
            });
        });
        setContentView(dawnPage(box));
    }

    private void signIn(String email, String password, java.util.function.Consumer<String> done) {
        new Thread(() -> {
            String err;
            try {
                JSONObject body = new JSONObject().put("email", email).put("password", password);
                HttpURLConnection c = open("/auth/v1/token?grant_type=password", null, body);
                int code = c.getResponseCode();
                String s = read(c);
                c.disconnect();
                if (code == 200) {
                    err = keepSession(new JSONObject(s)) ? "" : "no token returned";
                } else {
                    err = "(" + code + ") " + authError(s);
                }
            } catch (Exception e) {
                err = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            String fe = err;
            main.post(() -> done.accept(fe));
        }).start();
    }

    /**
     * The kept sign-in, renewed when it is about to end (sign-ins last an hour; this keeps you in).
     * Through {@link Session}, which the background check shares: never two renewals at once.
     */
    private void renew(java.util.function.Consumer<Boolean> done) {
        new Thread(() -> {
            boolean ok = Session.ensure(this, false, null);
            main.post(() -> {
                reloadSession();
                done.accept(ok);
            });
        }).start();
    }

    /** This screen's copy of the sign-in, read again (the background check may have renewed it). */
    private void reloadSession() {
        token = Session.access(this);
        refresh = Session.refresh(this);
        expiresAt = Session.expires(this);
    }

    private boolean keepSession(JSONObject j) {
        boolean ok = Session.keep(this, j);
        reloadSession();
        return ok;
    }

    private void signOut() {
        Session.clear(this);
        token = "";
        refresh = "";
        showLogin();
    }

    private static String authError(String s) {
        try {
            JSONObject j = new JSONObject(s);
            String m = j.optString("error_description", j.optString("msg", j.optString("error", "")));
            if (!m.isEmpty()) return m;
        } catch (Exception ignored) {
        }
        return s;
    }

    // ---- the list ----

    /** Reads the switches and every phone; {@code fresh}: a spinner first (else the list stays while it loads). */
    private void load(boolean fresh) {
        if (busy) return;
        busy = true;
        if (fresh) setContentView(loadingView("Loading phones…"));
        rpc("admin_status", new JSONObject(), (sc, sa, status) -> rpc("admin_list_devices", new JSONObject(), (code, arr, obj) -> {
            if (code != 200 || arr == null) {
                busy = false;
                if (!fresh && listShown) return; // a background refresh that failed: the list stays
                String msg = obj == null ? "" : obj.optString("message", "");
                String hint;
                if (msg.toLowerCase().contains("not an admin")) {
                    hint = "This login isn't an admin.\n\nIn Supabase → SQL Editor run:\ninsert into public.admins (email) values ('"
                            + prefs().getString("email", "your-login-email") + "');";
                } else if (code == 404) {
                    hint = "The admin functions aren't on the server yet.\nRun the WHOLE admin_controls.sql file once.";
                } else if (code == 401) {
                    hint = "Your sign-in ended. Sign in again.";
                } else {
                    hint = "Couldn't load (code " + code + ")" + (msg.isEmpty() ? "" : "\n" + msg);
                }
                setContentView(errorView(hint));
                return;
            }
            // 🔔 Who is asking for access (approval.sql; before it is run, there is simply no such list).
            rpc("admin_list_requests", new JSONObject(), (rc, reqs, ro) -> {
                busy = false;
                requestsMissing = rc == 404; // no such function on the server: approval.sql not run yet
                showDevices(arr, sc == 200 ? status : null, rc == 200 ? reqs : null);
            });
        }));
    }

    /** The phones from the last load, so the map can plot the ones with a location. */
    private JSONArray lastDevices;

    /** Opens every phone that has shared a location on one map (MapActivity). */
    private void openAllOnMap() {
        JSONArray pts = new JSONArray();
        if (lastDevices != null) {
            for (int i = 0; i < lastDevices.length(); i++) {
                JSONObject d = lastDevices.optJSONObject(i);
                if (d == null || d.isNull("lat") || d.isNull("lon")) continue;
                try {
                    String fix = d.isNull("loc_at") ? "" : " · located " + seen(d.optString("loc_at", ""));
                    pts.put(new JSONObject()
                            .put("lat", d.optDouble("lat")).put("lon", d.optDouble("lon"))
                            .put("who", d.optString("email", "?")).put("model", d.optString("model", ""))
                            .put("seen", seen(d.optString("last_seen", "")) + fix)
                            .put("online", isOnline(d))
                            .put("acc", d.optDouble("loc_acc", -1)));
                } catch (Exception ignored) {
                }
            }
        }
        if (pts.length() == 0) {
            Toast.makeText(this, "No phone has shared a location yet", Toast.LENGTH_LONG).show();
            return;
        }
        startActivity(new android.content.Intent(this, MapActivity.class).putExtra("pts", pts.toString()));
    }

    private void showDevices(JSONArray arr, JSONObject status, JSONArray reqs) {
        lastDevices = arr;
        boolean again = listShown && listPage != null; // a refresh: the page stays, its list is redrawn
        int keepY = again && listScroll != null ? listScroll.getScrollY() : 0;
        boolean stopAll = status != null && status.optBoolean("stop_all", false);
        boolean kill = status != null && status.optBoolean("kill", false);

        // Phones grouped by person (newest first within).
        Map<String, List<JSONObject>> people = new LinkedHashMap<>();
        int online = 0, stopped = 0;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject d = arr.optJSONObject(i);
            if (d == null) continue;
            people.computeIfAbsent(d.optString("email", "?"), k -> new ArrayList<>()).add(d);
            if (isOnline(d)) online++;
            if (d.optBoolean("stopped") || d.optBoolean("revoked") || !d.optBoolean("active", true)) stopped++;
        }

        if (!again) listPage();
        // The header: who is signed in, and the counts.
        String who = prefs().getString("email", "");
        whoView.setText(who.isEmpty() ? "Signed in" : who);
        countsRow.removeAllViews();
        countsRow.addView(count("📱 " + arr.length() + (arr.length() == 1 ? " phone" : " phones"), 0xFF1C1B21, ui.text));
        countsRow.addView(count("👥 " + people.size() + (people.size() == 1 ? " person" : " people"), 0xFF1C1B21, ui.text));
        countsRow.addView(count("● " + online + " online", 0x1F32D74B, ui.green));
        countsRow.addView(count("⛔ " + stopped + " stopped", stopped > 0 ? 0x24FF453A : 0xFF1C1B21, stopped > 0 ? ui.red : ui.text2));
        int waiting = 0;
        long newest = 0;
        if (reqs != null) {
            for (int i = 0; i < reqs.length(); i++) {
                JSONObject r = reqs.optJSONObject(i);
                if (r == null || !"pending".equals(r.optString("status"))) continue;
                waiting++;
                newest = Math.max(newest, millis(r.optString("requested_at", "")));
            }
        }
        if (waiting > 0) countsRow.addView(count("🔔 " + waiting + " waiting", 0x33FFB81C, ui.goldLight), 0);
        // What is on the screen now is not told again by the background check.
        RequestCheckJob.seen(this, newest);
        RequestCheckJob.schedule(this);
        askToNotify();

        listBox.removeAllViews();
        if (kill) listBox.addView(notice("⚠ The kill switch is ON (app_config 'kill'): every app is locked. Turn it off in SQL.", ui.red));
        if (stopAll) listBox.addView(notice("⛔ EVERYONE IS STOPPED. No phone can tick until you resume.", ui.red));
        if (status == null) listBox.addView(notice("Re-run admin_controls.sql to see the Stop-everyone state here.", ui.orange));
        if (requestsMissing) listBox.addView(notice("🔔 New people can't ask for access yet: run approval.sql in Supabase "
                + "(and turn on \"Allow new users to sign up\" in Authentication).", ui.orange));

        // 🔔 People asking for access, first: Approve / Deny (a denied one can still be approved later).
        if (reqs != null && reqs.length() > 0) {
            listBox.addView(sectionTitle(waiting > 0 ? "🔔 Requests · " + waiting + " waiting" : "🔔 Requests"));
            List<View> rows = new ArrayList<>();
            for (int i = 0; i < reqs.length(); i++) {
                JSONObject r = reqs.optJSONObject(i);
                if (r != null) rows.add(requestRow(r));
            }
            listBox.addView(ui.group(null, rows.toArray(new View[0])));
        }

        // Everyone at once, and the list again.
        TextView all = stopAll ? ui.primary("▶ Resume everyone") : ui.destructive("⛔ Stop everyone");
        all.setOnClickListener(v -> confirm(stopAll ? "Resume everyone?" : "Stop EVERY phone?",
                stopAll ? "All phones can tick again (unless stopped one by one)."
                        : "Every phone's buttons stop within ~30 s, with your message.",
                () -> rpcThen("admin_stop_all", obj("p_on", !stopAll), stopAll ? "Everyone resumed" : "Everyone stopped")));
        TextView again2 = ui.tonal("↻ Refresh");
        again2.setOnClickListener(v -> load(false));
        for (TextView b : new TextView[] {all, again2}) {
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            b.setPadding(ui.dp(12), ui.dp(13), ui.dp(12), ui.dp(13));
        }
        LinearLayout actions = ui.buttonRow(all, again2);
        actions.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), 0);
        listBox.addView(actions);
        // 🗺 All phones on one map (those that have shared a location).
        TextView map = ui.goldPill("🗺 Map of all phones");
        map.setOnClickListener(v -> openAllOnMap());
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.setMargins(ui.dp(16), ui.dp(12), ui.dp(16), 0);
        listBox.addView(map, mlp);

        TextView registry = ui.primary("🧾 Sevak Registry");
        registry.setOnClickListener(v -> startActivity(new android.content.Intent(this, RegistryActivity.class)));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.setMargins(ui.dp(16), ui.dp(10), ui.dp(16), 0);
        listBox.addView(registry, rlp);

        listBox.addView(sectionTitle(people.isEmpty() ? "People" : "People · " + people.size()));
        if (arr.length() == 0) listBox.addView(ui.footnote("No phones yet. A phone shows here after it signs in once."));
        boolean first = true;
        for (Map.Entry<String, List<JSONObject>> p : people.entrySet()) {
            View card = personCard(p.getKey(), p.getValue());
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.topMargin = first ? 0 : ui.dp(12);
            listBox.addView(card, clp);
            first = false;
        }
        listShown = true;
        int y = keepY;
        ScrollView sv = listScroll;
        sv.post(() -> sv.scrollTo(0, y)); // stays where you were after a change
    }

    /** The phones page: the header in its dawn (picture, ఓం నమో వేంకటేశాయ, Sign out, the name, the counts), a gold lotus line, the list. */
    private void listPage() {
        living.clear();
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackground(warmPage());
        page.setClipChildren(false);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(ui.dp(22), ui.dp(12), ui.dp(22), ui.dp(8));
        head.setClipChildren(false);
        head.setClipToPadding(false); // the picture's flames and halo reach into the margin
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setClipChildren(false);
        top.addView(emblem(badge(54)), new LinearLayout.LayoutParams(ui.dp(54), ui.dp(54)));
        TextView om = omLine(13);
        om.setPadding(ui.dp(8), 0, ui.dp(8), 0);
        om.setSingleLine(true);
        om.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(om, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView out = ui.tonal("Sign out");
        out.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        out.setPadding(ui.dp(12), ui.dp(7), ui.dp(12), ui.dp(7));
        out.setOnClickListener(v -> confirm("Sign out?", "You can sign in again with your admin login.", this::signOut));
        top.addView(out);
        head.addView(top);
        LinearLayout name = nameRow(36);
        name.setPadding(0, ui.dp(12), 0, 0);
        head.addView(name);
        whoView = ui.text("", 13.5f, ui.text2, false);
        whoView.setSingleLine(true);
        whoView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(whoView);
        countsRow = new LinearLayout(this);
        countsRow.setGravity(Gravity.CENTER_VERTICAL);
        HorizontalScrollView wide = new HorizontalScrollView(this);
        wide.setHorizontalScrollBarEnabled(false);
        wide.addView(countsRow);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.topMargin = ui.dp(12);
        head.addView(wide, wlp);

        Ornament.Dawn dawn = new Ornament.Dawn(this, ui.density);
        living.add(dawn);
        dawn.addView(head, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        page.addView(dawn);
        page.addView(new Ornament.Divider(this, ui.density), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(16)));

        listScroll = new ScrollView(this);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setPadding(0, ui.dp(2), 0, ui.dp(32));
        listScroll.addView(listBox);
        page.addView(listScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        insets(page, head, ui.dp(12));
        listPage = page;
        setContentView(page);
    }

    /** One person asking for access: name, email, phone, when - and Approve / Deny. */
    private View requestRow(JSONObject r) {
        final String uid = r.optString("user_id", "");
        final String name = r.optString("name", "?"), email = r.optString("email", "");
        String status = r.optString("status", "pending");
        boolean pending = "pending".equals(status), denied = "denied".equals(status);

        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(ui.dp(14), ui.dp(11), ui.dp(14), ui.dp(13));
        v.addView(ui.text((pending ? "🔔  " : denied ? "✕  " : "✓  ") + name, 15.5f,
                pending ? ui.text : denied ? ui.red : ui.green, true));
        String model = r.optString("model", "");
        TextView sub = ui.text(email + (model.isEmpty() ? "" : "  ·  📱 " + model), 13, ui.text2, false);
        sub.setPadding(0, ui.dp(2), 0, 0);
        v.addView(sub);
        String when = pending ? "asked " + ago(r.optString("requested_at", ""))
                : (denied ? "denied " : "approved ") + ago(r.optString("decided_at", ""));
        TextView w = ui.text(when, 12.5f, pending ? ui.goldLight : ui.text2, false);
        w.setPadding(0, ui.dp(2), 0, 0);
        v.addView(w);

        if (pending || denied) {
            TextView yes = ui.goldPill("✓ Approve");
            yes.setOnClickListener(x -> confirm("Approve " + name + "?",
                    email + " can use Gowtham from now on - their app opens by itself within a few seconds.",
                    () -> rpcThen("admin_decide_request", obj("p_user", uid, "p_approve", true),
                            "Approved - " + name + " can use the app")));
            View row = yes;
            if (pending) {
                TextView no = ui.destructive("✕ Deny");
                no.setOnClickListener(x -> confirm("Deny " + name + "?",
                        "Their app stays locked. You can still approve them later, here.",
                        () -> rpcThen("admin_decide_request", obj("p_user", uid, "p_approve", false), "Denied - " + name)));
                row = ui.buttonRow(yes, no);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = ui.dp(10);
            v.addView(row, lp);
        }
        return v;
    }

    /** "just now", "5 min ago", "3 h ago", "2 days ago" (an ISO time from the server). */
    private static String ago(String iso) {
        long ms = ageMs(iso);
        if (ms == Long.MAX_VALUE) return "";
        long min = Math.max(0, ms / 60_000);
        if (min < 1) return "just now";
        if (min < 60) return min + " min ago";
        long h = min / 60;
        if (h < 48) return h + " h ago";
        return (h / 24) + " days ago";
    }

    /** An ISO time from the server in ms since 1970, 0 when it can't be read. */
    private static long millis(String iso) {
        try {
            return OffsetDateTime.parse(iso).toInstant().toEpochMilli();
        } catch (Exception e) {
            return 0;
        }
    }

    /** Android 13+: asked once whether this app may post its "someone is asking for access" notification. */
    private void askToNotify() {
        if (android.os.Build.VERSION.SDK_INT < 33) return;
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) return;
        if (prefs().getBoolean("asked_notify", false)) return;
        prefs().edit().putBoolean("asked_notify", true).apply();
        requestPermissions(new String[] {android.Manifest.permission.POST_NOTIFICATIONS}, 9);
    }

    /** A person: who, how many phones, Remove / Restore - then each phone - in a gold-edged card. */
    private View personCard(String email, List<JSONObject> phones) {
        boolean active = phones.get(0).optBoolean("active", true);
        TextView act = active ? ui.destructive("Remove") : ui.goldPill("Restore");
        act.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        act.setPadding(ui.dp(12), ui.dp(7), ui.dp(12), ui.dp(7));
        act.setOnClickListener(v -> confirm(active ? "Remove " + email + "?" : "Restore " + email + "?",
                active ? "Every phone of this login stops within ~30 s, and no new phone can sign in with it."
                        : "This login can use the app again.",
                () -> rpcThen("admin_set_license", obj("p_email", email, "p_active", !active),
                        active ? "Removed - their phones stop" : "Restored")));
        String sub = (phones.size() == 1 ? "1 phone" : phones.size() + " phones") + (active ? "" : " · licence removed");
        // The name they asked with (approval.sql), else the email alone.
        String name = phones.get(0).optString("name", "");
        LinearLayout who = ui.row("👤", ui.accent, name.isEmpty() ? email : name,
                (name.isEmpty() ? "" : email + " · ") + sub, act, null);
        if (!active) {
            who.getChildAt(0).setBackground(ui.iconDisc(ui.red));
            View words = who.getChildAt(1);
            if (words instanceof LinearLayout && ((LinearLayout) words).getChildCount() > 1) {
                ((TextView) ((LinearLayout) words).getChildAt(1)).setTextColor(ui.red);
            }
        }
        List<View> rows = new ArrayList<>();
        rows.add(who);
        for (JSONObject d : phones) rows.add(phoneView(d));
        LinearLayout group = ui.group(null, rows.toArray(new View[0]));
        if (!active && group.getChildCount() > 0) group.getChildAt(0).setBackground(redEdged());
        return group;
    }

    private View phoneView(JSONObject d) {
        final String deviceId = d.optString("device_id", "");
        final boolean stopped = d.optBoolean("stopped", false);
        final boolean revoked = d.optBoolean("revoked", false);
        final String message = d.optString("admin_message", "");
        final List<String> off = new ArrayList<>();
        JSONArray offArr = d.optJSONArray("buttons_off");
        if (offArr != null) for (int i = 0; i < offArr.length(); i++) off.add(offArr.optString(i));

        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(ui.dp(14), ui.dp(11), ui.dp(14), ui.dp(13));

        // The phone, and when it was last seen.
        String model = d.optString("model", "");
        boolean on = isOnline(d);
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        TextView dot = ui.text(on ? "●" : "○", 13, on ? ui.green : ui.text2, true);
        dot.setPadding(0, 0, ui.dp(8), 0);
        line.addView(dot);
        TextView phone = ui.text(model.isEmpty() ? "Phone" : model, 15.5f, ui.text, true);
        phone.setSingleLine(true);
        phone.setEllipsize(android.text.TextUtils.TruncateAt.END);
        line.addView(phone, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView when = ui.text(seen(d.optString("last_seen", "")), 12.5f, on ? ui.green : ui.text2, false);
        when.setPadding(ui.dp(8), 0, 0, 0);
        line.addView(when);
        v.addView(line);

        // How it stands: running / stopped / blocked, the buttons turned off, the message it shows.
        String st = revoked ? "● Blocked" : stopped ? "● Stopped" : "● Running";
        if (!off.isEmpty()) st += " · off: " + String.join(", ", off);
        TextView state = ui.text(st, 13.5f, revoked || stopped ? ui.red : ui.green, true);
        state.setPadding(0, ui.dp(4), 0, 0);
        v.addView(state);
        if (!message.isEmpty()) {
            TextView said = ui.text("💬 " + message, 13.5f, ui.goldLight, false);
            said.setPadding(0, ui.dp(3), 0, 0);
            v.addView(said);
        }

        // 📱 Android version and app build.
        String android = d.optString("android", ""), app = d.optString("app_version", "");
        if (!android.isEmpty() || !app.isEmpty()) {
            String info = (android.isEmpty() ? "" : "Android " + android)
                    + (app.isEmpty() ? "" : (android.isEmpty() ? "" : " · ") + "build " + app);
            TextView av = ui.text("📱 " + info, 12.5f, ui.text2, false);
            av.setPadding(0, ui.dp(4), 0, 0);
            v.addView(av);
        }

        // 📍 Where the phone is, if it has shared a location.
        if (d.has("lat") && !d.isNull("lat") && d.has("lon") && !d.isNull("lon")) {
            final double lat = d.optDouble("lat"), lon = d.optDouble("lon");
            double acc = d.optDouble("loc_acc", -1);
            String within = acc > 0 ? " · ±" + Math.round(acc) + " m" : "";
            TextView loc = ui.text("📍 " + fmt(lat) + ", " + fmt(lon) + within + "  ·  " + seen(d.optString("loc_at", "")),
                    12.5f, ui.goldLight, false);
            loc.setPadding(0, ui.dp(4), 0, 0);
            v.addView(loc);
            TextView map = ui.text("🗺  Open in Maps", 13, 0xFF2EC4E8, true);
            map.setPadding(0, ui.dp(3), 0, ui.dp(1));
            map.setOnClickListener(x -> openMap(lat, lon));
            v.addView(map);
        } else {
            TextView loc = ui.text("📍 No location shared yet", 12.5f, ui.text2, false);
            loc.setPadding(0, ui.dp(4), 0, 0);
            v.addView(loc);
        }

        // Stop / Allow, Message, Block.
        TextView stop = stopped ? ui.goldPill("▶ Allow") : ui.destructive("⛔ Stop");
        stop.setOnClickListener(x -> setDevice(deviceId, !stopped, off, message,
                stopped ? "Allowed - it can tick within ~30 s" : "Stopped - lands within ~30 s"));
        TextView msg = ui.tonal("✏ Message");
        msg.setOnClickListener(x -> editMessage(deviceId, stopped, off, message));
        TextView block = ui.tonal(revoked ? "Unblock" : "🚫 Block");
        block.setOnClickListener(x -> confirm(revoked ? "Unblock this phone?" : "Block this phone?",
                revoked ? "It can sign in and work again."
                        : "This phone stops within ~30 s and is logged out at its next check.\n"
                        + "Note: its place on the licence becomes free - to stop the PERSON, use Remove.",
                () -> rpcThen("admin_revoke_device", obj("p_device", deviceId, "p_revoked", !revoked),
                        revoked ? "Unblocked" : "Blocked")));
        for (TextView b : new TextView[] {stop, msg, block}) {
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            b.setPadding(ui.dp(6), ui.dp(9), ui.dp(6), ui.dp(9));
        }
        LinearLayout row = ui.buttonRow(stop, msg, block);
        row.setPadding(0, ui.dp(10), 0, 0);
        v.addView(row);

        // Single buttons off / on (a scrolling row: fits any screen): gold when on, red when off.
        LinearLayout chips = new LinearLayout(this);
        for (String key : BTN_KEYS) {
            boolean isOff = off.contains(key);
            TextView chip = ui.text((isOff ? "✕ " : "") + key, 13, isOff ? Color.WHITE : ui.accent, true);
            chip.setSingleLine(true);
            chip.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6));
            GradientDrawable cb = ui.round(isOff ? 0xFFC62828 : 0xFF1C1B21, 16);
            cb.setStroke(Math.max(1, ui.dp(1)), isOff ? 0xFFE53935 : 0x66FFB81C);
            chip.setBackground(ui.pressable(cb, 16));
            chip.setContentDescription(key + (isOff ? " is off - tap to turn it on" : " is on - tap to turn it off"));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.setMargins(0, 0, ui.dp(6), 0);
            chip.setOnClickListener(x -> {
                List<String> next = new ArrayList<>(off);
                if (isOff) next.remove(key);
                else next.add(key);
                setDevice(deviceId, stopped, next, message, (isOff ? "Turned on: " : "Turned off: ") + key);
            });
            chips.addView(chip, clp);
        }
        HorizontalScrollView wide = new HorizontalScrollView(this);
        wide.setHorizontalScrollBarEnabled(false);
        wide.setPadding(0, ui.dp(10), 0, 0);
        wide.addView(chips);
        v.addView(wide);
        return v;
    }

    private void editMessage(String deviceId, boolean stopped, List<String> off, String current) {
        EditText e = new EditText(this);
        e.setText(current);
        e.setHint("e.g. Contact Gowtham to continue");
        e.setPadding(dp(20), dp(12), dp(20), dp(12));
        new AlertDialog.Builder(this)
                .setTitle("Message shown on this phone when it is stopped")
                .setView(e)
                .setPositiveButton("Save", (dl, w) -> setDevice(deviceId, stopped, off,
                        e.getText().toString().trim(), "Message saved"))
                .setNeutralButton("Clear", (dl, w) -> setDevice(deviceId, stopped, off, "", "Message cleared"))
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Saves one phone's orders - always with its message kept (a toggle never wipes it). */
    private void setDevice(String deviceId, boolean stopped, List<String> off, String message, String okMsg) {
        JSONArray a = new JSONArray();
        for (String s : off) a.put(s);
        rpcThen("admin_set_device", obj("p_device", deviceId, "p_stopped", stopped, "p_off", a, "p_message", message), okMsg);
    }

    // ---- server calls (renewed once on an expired sign-in) ----

    private interface RpcResult {
        void done(int code, JSONArray arr, JSONObject obj);
    }

    private void rpc(String fn, JSONObject body, RpcResult then) {
        new Thread(() -> {
            int[] code = {-1};
            JSONArray[] arr = {null};
            JSONObject[] obj = {null};
            // The newest sign-in (the background check may have renewed it), renewed ahead when it
            // is about to end (a minute's margin).
            Session.ensure(this, false, null);
            String used = Session.access(this);
            send(fn, body, used, code, arr, obj);
            // Ended anyway: renewed once (unless the other renewal already did), then the same call again.
            if (code[0] == 401 && Session.ensure(this, true, used)) send(fn, body, Session.access(this), code, arr, obj);
            main.post(() -> {
                reloadSession();
                then.done(code[0], arr[0], obj[0]);
            });
        }).start();
    }

    private void send(String fn, JSONObject body, String token, int[] code, JSONArray[] arr, JSONObject[] obj) {
        try {
            HttpURLConnection c = open("/rest/v1/rpc/" + fn, token, body);
            code[0] = c.getResponseCode();
            String s = read(c).trim();
            c.disconnect();
            arr[0] = null;
            obj[0] = null;
            if (s.startsWith("[")) arr[0] = new JSONArray(s);
            else if (s.startsWith("{")) obj[0] = new JSONObject(s);
        } catch (Exception e) {
            code[0] = -1;
        }
    }

    /** A change: said, then the list read again (staying where you were). */
    private void rpcThen(String fn, JSONObject body, String okMsg) {
        rpc(fn, body, (code, arr, obj) -> {
            if (code == 200 || code == 204) {
                toast(okMsg);
                load(false);
            } else {
                String m = obj == null ? "" : obj.optString("message", "");
                toast("Failed (code " + code + ")" + (m.isEmpty() ? "" : ": " + m));
            }
        });
    }

    private HttpURLConnection open(String path, String bearer, JSONObject body) throws Exception {
        return Net.open(path, bearer, body);
    }

    private String read(HttpURLConnection c) {
        return Net.read(c);
    }

    // ---- time ----

    private static long ageMs(String iso) {
        try {
            return Duration.between(OffsetDateTime.parse(iso).toInstant(), java.time.Instant.now()).toMillis();
        } catch (Exception e) {
            return Long.MAX_VALUE;
        }
    }

    private static boolean isOnline(JSONObject d) {
        return ageMs(d.optString("last_seen", "")) < ONLINE_MS;
    }

    /** "online now", "seen 5 min ago", "seen 2 h ago", "seen 3 days ago". */
    private static String seen(String iso) {
        long ms = ageMs(iso);
        if (ms == Long.MAX_VALUE) return "never seen";
        if (ms < ONLINE_MS) return "online now";
        long min = ms / 60_000;
        if (min < 60) return "seen " + min + " min ago";
        long h = min / 60;
        if (h < 48) return "seen " + h + " h ago";
        return "seen " + (h / 24) + " days ago";
    }

    // ---- dialogs and small helpers ----

    private void confirm(String title, String text, Runnable yes) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(text)
                .setPositiveButton("Yes", (d, w) -> yes.run())
                .setNegativeButton("Cancel", null).show();
    }

    /** A latitude or longitude to 6 places (about 10 cm), without a trailing-zero mess. */
    private static String fmt(double v) {
        return String.format(java.util.Locale.ROOT, "%.6f", v);
    }

    /** Opens this phone's spot in Maps (or the browser) on the admin's phone. */
    private void openMap(double lat, double lon) {
        String q = fmt(lat) + "," + fmt(lon);
        try {
            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://www.google.com/maps/search/?api=1&query=" + q)));
        } catch (RuntimeException e) {
            Toast.makeText(this, q, Toast.LENGTH_LONG).show();
        }
    }

    private JSONObject obj(Object... kv) {
        JSONObject o = new JSONObject();
        try {
            for (int i = 0; i + 1 < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]);
        } catch (Exception ignored) {
        }
        return o;
    }

    // ---- the look: black and gold, as the Gowtham app ----

    /** The window drawn under the status and navigation bars (Android 15 does it anyway), the bars see-through. */
    private void bars() {
        android.view.Window w = getWindow();
        w.getDecorView(); // made first: its insets controller is read from it (null before)
        w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            android.view.WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                c.setSystemBarsAppearance(0, android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                        | android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
            }
        } else {
            w.setStatusBarColor(ui.wash[0]);
            w.setNavigationBarColor(ui.bg);
        }
    }

    /** The status bar's height on {@code top} (as padding), the navigation bar's (and keyboard's) under {@code root}. */
    private void insets(View root, View top, int topPad) {
        root.setOnApplyWindowInsetsListener((v, in) -> {
            int t, b;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets s = in.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout());
                android.graphics.Insets k = in.getInsets(android.view.WindowInsets.Type.ime());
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

    /** The page: black, warmed by a soft gold light from the top-left, a faint gold lotus mandala low on the right. */
    private android.graphics.drawable.Drawable warmPage() {
        GradientDrawable light = new GradientDrawable();
        light.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        light.setColors(new int[] {0x33FFB81C, 0x0FFFB81C, 0x00FFB81C});
        light.setGradientCenter(0.1f, 0.02f);
        light.setGradientRadius(getResources().getDisplayMetrics().widthPixels * 1.05f);
        Ornament.Mandala mandala = new Ornament.Mandala(0x14FFB81C, 0.9f, 0.84f, 0.3f, ui.dp(1.1f), 0);
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {
                new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, ui.wash), light, mandala});
    }

    /** A screen in the dawn over the seven hills: {@code content} in the middle (scrolling if it must). */
    private View dawnPage(View content) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipChildren(false);
        scroll.addView(content);
        insets(scroll, null, 0);
        Ornament.Dawn dawn = new Ornament.Dawn(this, ui.density);
        living.add(dawn);
        dawn.addView(scroll, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        return dawn;
    }

    /** A column for the middle of a dawn screen. */
    private LinearLayout centred() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(ui.dp(20), ui.dp(24), ui.dp(20), ui.dp(24));
        box.setClipChildren(false);
        box.setClipToPadding(false);
        return box;
    }

    /** The picture in its flames, "Gowtham" in gold with its ADMIN tag, ఓం నమో వేంకటేశాయ - and {@code sub} under them. */
    private void brand(LinearLayout box, String sub) {
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ui.dp(96), ui.dp(96));
        llp.gravity = Gravity.CENTER_HORIZONTAL;
        llp.topMargin = ui.dp(16);
        box.addView(emblem(badge(96)), llp);
        LinearLayout name = nameRow(34);
        name.setPadding(0, ui.dp(22), 0, 0);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(name, nlp);
        TextView om = omLine(14);
        om.setGravity(Gravity.CENTER);
        box.addView(om);
        TextView s = ui.text(sub == null ? "" : sub, 15, ui.text2, false);
        s.setGravity(Gravity.CENTER);
        s.setPadding(0, ui.dp(8), 0, ui.dp(sub == null ? 8 : 22));
        box.addView(s);
    }

    /** "Gowtham" in big gold letters (a shine runs across now and then), a small gold ADMIN tag after it. */
    private LinearLayout nameRow(float sp) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = ui.display("Gowtham", sp, ui.accent);
        title.setShadowLayer(ui.dp(12), 0, 0, 0x66FF9A00);
        goldLetters(title);
        titleView = title;
        r.addView(title);
        TextView tag = ui.text("ADMIN", 11.5f, ui.accent, true);
        tag.setLetterSpacing(0.18f);
        tag.setPadding(ui.dp(9), ui.dp(3), ui.dp(9), ui.dp(3));
        GradientDrawable tb = ui.round(0x24FFB81C, 10);
        tb.setStroke(Math.max(1, ui.dp(1)), 0x99FFB81C);
        tag.setBackground(tb);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = ui.dp(10);
        tlp.topMargin = ui.dp(4);
        r.addView(tag, tlp);
        return r;
    }

    private TextView omLine(float sp) {
        TextView om = ui.text("ఓం నమో వేంకటేశాయ", sp, 0xE6FFD25E, true);
        om.setLetterSpacing(0.04f);
        om.setShadowLayer(ui.dp(6), 0, 0, 0x99FF9A00);
        return om;
    }

    /** The picture in its ring of living flames. */
    private View emblem(View picture) {
        picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); // the emblem says it, once
        Ornament.Emblem e = new Ornament.Emblem(this, picture, ui.density);
        e.setContentDescription("Gowtham Admin");
        living.add(e);
        return e;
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
        return b;
    }

    /** Gold letters: pale gold at the top, deep gold below (set again whenever its size changes). */
    private static void goldLetters(TextView t) {
        t.setTextColor(Color.WHITE);
        t.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> {
            if (b - tp != ob - ot) goldShader(t);
        });
    }

    private static void goldShader(TextView t) {
        float top = t.getPaddingTop(), bottom = Math.max(top + 1, t.getHeight() - t.getPaddingBottom());
        t.getPaint().setShader(new android.graphics.LinearGradient(0, top, 0, bottom,
                new int[] {0xFFFFF0B0, 0xFFFFC233, 0xFFE08A00}, new float[] {0f, 0.5f, 1f}, android.graphics.Shader.TileMode.CLAMP));
        t.invalidate();
    }

    /** Now and then a band of light runs across the gold name. */
    private final Runnable shineLoop = new Runnable() {
        @Override
        public void run() {
            shine();
            main.postDelayed(this, 8000);
        }
    };

    private void shine() {
        TextView t = titleView;
        if (t == null || t.getWidth() == 0 || !t.isShown() || !Ornament.moving(this)) return;
        float w = t.getWidth();
        android.graphics.LinearGradient g = new android.graphics.LinearGradient(0, 0, w * 0.3f, 0,
                new int[] {0xFFFFC233, 0xFFFFF8E0, 0xFFFFC233}, new float[] {0f, 0.5f, 1f}, android.graphics.Shader.TileMode.CLAMP);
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

    /** A section's title: a small gold lotus, the title in gold, a gold line fading out after it. */
    private View sectionTitle(String title) {
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(ui.dp(27), ui.dp(22), ui.dp(24), ui.dp(8));
        head.addView(new Ornament.Lotus(this), new LinearLayout.LayoutParams(ui.dp(13), ui.dp(13)));
        TextView t = ui.text(title.toUpperCase(java.util.Locale.ROOT), 12, ui.accent, true);
        t.setLetterSpacing(0.1f);
        t.setPadding(ui.dp(7), 0, ui.dp(10), 0);
        head.addView(t);
        View rule = new View(this);
        rule.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] {0x73FFB81C, 0x00FFB81C}));
        head.addView(rule, new LinearLayout.LayoutParams(0, Math.max(1, ui.dp(1)), 1));
        return head;
    }

    /** A count in the header ("📱 12 phones"). */
    private TextView count(String s, int fill, int colour) {
        TextView t = ui.chip(s, fill, colour);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        t.setPadding(ui.dp(11), ui.dp(6), ui.dp(11), ui.dp(6));
        GradientDrawable bg = ui.round(fill, 18);
        bg.setStroke(Math.max(1, ui.dp(1)), (colour & 0xFFFFFF) | 0x4D000000);
        t.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = ui.dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    /** A warning across the page, in its colour (red, orange). */
    private TextView notice(String s, int colour) {
        TextView t = ui.text(s, 14, colour, true);
        t.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        GradientDrawable bg = ui.round((colour & 0xFFFFFF) | 0x24000000, 16);
        bg.setStroke(Math.max(1, ui.dp(1)), (colour & 0xFFFFFF) | 0x66000000);
        t.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(ui.dp(16), ui.dp(10), ui.dp(16), 0);
        t.setLayoutParams(lp);
        return t;
    }

    /** A removed person's card: dark, edged in red. */
    private android.graphics.drawable.Drawable redEdged() {
        GradientDrawable edge = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0xB3FF453A, 0x4DFF453A, 0x26FF453A});
        edge.setCornerRadius(ui.dp(22));
        int k = Math.max(1, ui.dp(1));
        GradientDrawable fill = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0xFF241517, 0xFF171113});
        fill.setCornerRadius(Math.max(0, ui.dp(22) - k));
        android.graphics.drawable.LayerDrawable l = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[] {edge, fill});
        l.setLayerInset(1, k, k, k, k);
        return l;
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
        bg.setStroke(ui.dp(1), 0x33FFFFFF);
        e.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = ui.dp(12);
        e.setLayoutParams(lp);
        return e;
    }

    private View loadingView(String s) {
        listShown = false;
        listPage = null;
        living.clear();
        LinearLayout box = centred();
        brand(box, null);
        android.widget.ProgressBar spin = new android.widget.ProgressBar(this);
        spin.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ui.accent));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ui.dp(36), ui.dp(36));
        slp.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(spin, slp);
        TextView t = ui.text(s, 15, ui.text2, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, ui.dp(12), 0, 0);
        box.addView(t);
        return dawnPage(box);
    }

    private View errorView(String s) {
        listShown = false;
        listPage = null;
        living.clear();
        LinearLayout box = centred();
        brand(box, null);
        LinearLayout card = ui.cardBox();
        card.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(18));
        TextView t = ui.text(s, 14.5f, ui.text, false);
        t.setTextIsSelectable(true);
        card.addView(t);
        TextView again = ui.tonal("↻ Try again");
        again.setOnClickListener(v -> load(true));
        TextView out = ui.destructive("Sign in again");
        out.setOnClickListener(v -> signOut());
        LinearLayout row = ui.buttonRow(again, out);
        row.setPadding(0, ui.dp(16), 0, 0);
        card.addView(row);
        box.addView(card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return dawnPage(box);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }
}
