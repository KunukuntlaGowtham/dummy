package com.kunukuntla.a11yinspector;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Sign-in with Supabase (email + password), through its Auth REST API - no SDK. The project's
 * URL and anon key come from the build (GitHub secrets SUPABASE_URL / SUPABASE_ANON_KEY).
 * <p>
 * The session (access + refresh token) is kept in this app's private storage. The app and its
 * round buttons work only while signed in; signing out - or the account being removed or
 * signed out on the server - locks them again.
 */
final class Auth {

    private static final String PREFS = "auth";
    private static final ExecutorService NET = Executors.newSingleThreadExecutor();
    private static Handler main;
    /** A renewal is on its way: no second one with the same (soon used) refresh token. */
    private static volatile boolean refreshing;

    /** The result of a call: ok, or the message to show. */
    static final class Result {
        final boolean ok;
        final String message;

        Result(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }
    }

    private Auth() {
    }

    static boolean configured() {
        return !BuildConfig.SUPABASE_URL.isEmpty() && !BuildConfig.SUPABASE_ANON_KEY.isEmpty();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Without reaching Supabase for this long, the app locks until it is online again. */
    static final long OFFLINE_LIMIT_MS = 24L * 60 * 60 * 1000;
    /**
     * How often the account (and its licence) is checked with Supabase: every 4 hours - the only
     * time it can sign anyone out or lock the app. "Check now" checks straight away, and the next
     * check is then 4 hours later. The app still works offline until {@link #OFFLINE_LIMIT_MS}.
     */
    static final long CHECK_EVERY_MS = 4L * 60 * 60 * 1000;

    /** What the account needs now: see {@link #due}. */
    static final int NOTHING = 0, RENEW = 1, CHECK = 2;

    /**
     * {@link #CHECK}: the full check (session + licence) - 4 hours since the last one, none yet,
     * or the clock moved back. {@link #RENEW}: between checks, only the hour-long access token
     * renewed (the admin's Stop / messages need it) - quietly: no licence check, and a refusal
     * never signs anyone out (the next check decides). {@link #NOTHING} otherwise.
     */
    static int due(long nowMs, long checkedAtMs, long expiresAtSec) {
        if (checkedAtMs <= 0 || nowMs - checkedAtMs >= CHECK_EVERY_MS || nowMs + 5 * 60_000 < checkedAtMs) return CHECK;
        if (nowMs / 1000 >= expiresAtSec - 120) return RENEW;
        return NOTHING;
    }

    /** A session is kept (signed in, not signed out since) - checked online or not. */
    static boolean hasSession(Context c) {
        return configured() && !prefs(c).getString("refresh_token", "").isEmpty();
    }

    /**
     * Signed in AND checked with Supabase within the last 24 h. The clock set back (to get
     * round the 24 h) counts as not checked.
     */
    static boolean signedIn(Context c) {
        if (!hasSession(c)) return false;
        if (!License.ok(c)) return false; // the licence layer (device-bound token), when on
        long now = System.currentTimeMillis();
        SharedPreferences p = prefs(c);
        long checked = p.getLong("verified_at", 0), seen = p.getLong("seen_at", 0);
        if (now + 5 * 60_000 < seen || now + 5 * 60_000 < checked) return false; // clock moved back
        if (now > seen + 60_000) p.edit().putLong("seen_at", now).apply();
        return now - checked < OFFLINE_LIMIT_MS;
    }

    /** Signed in, but not checked online for 24 h: locked until it is. */
    static boolean offlineTooLong(Context c) {
        return hasSession(c) && !signedIn(c);
    }

    static String userId(Context c) {
        return prefs(c).getString("user_id", "");
    }

    static String accessToken(Context c) {
        return prefs(c).getString("access_token", "");
    }

    static String email(Context c) {
        return prefs(c).getString("email", "");
    }

    /** The access token is good for at least 2 more minutes (else a call first renews it: {@link #check}). */
    static boolean tokenFresh(Context c) {
        return System.currentTimeMillis() / 1000 < prefs(c).getLong("expires_at", 0) - 120;
    }

    /** When the account was last checked with Supabase (ms since 1970), 0 = never. */
    static long verifiedAt(Context c) {
        return prefs(c).getLong("verified_at", 0);
    }

    static void signIn(Context c, String email, String password, Consumer<Result> done) {
        JSONObject body = new JSONObject();
        try {
            body.put("email", email.trim());
            body.put("password", password);
        } catch (JSONException e) {
            done.accept(new Result(false, "Couldn't send that"));
            return;
        }
        call(c, "/auth/v1/token?grant_type=password", body, null, (code, json) -> {
            if (code == 200 && keep(c, json)) {
                reportDevice(c);
                return new Result(true, "Signed in");
            }
            return new Result(false, message(code, json, "Wrong email or password"));
        }, done);
    }

    static void signUp(Context c, String email, String password, Consumer<Result> done) {
        JSONObject body = new JSONObject();
        try {
            body.put("email", email.trim());
            body.put("password", password);
        } catch (JSONException e) {
            done.accept(new Result(false, "Couldn't send that"));
            return;
        }
        call(c, "/auth/v1/signup", body, null, (code, json) -> {
            if (code == 200 || code == 201) {
                // With "Confirm email" on, there is no session yet: the link in the email first.
                if (json != null && json.has("access_token") && keep(c, json)) return new Result(true, "Account made - signed in");
                return new Result(false, "Account made - open the link in the email we sent, then sign in");
            }
            return new Result(false, message(code, json, "Couldn't make the account"));
        }, done);
    }

    static void resetPassword(Context c, String email, Consumer<Result> done) {
        JSONObject body = new JSONObject();
        try {
            body.put("email", email.trim());
        } catch (JSONException e) {
            done.accept(new Result(false, "Couldn't send that"));
            return;
        }
        call(c, "/auth/v1/recover", body, null, (code, json) -> code == 200
                ? new Result(true, "A reset link was sent to " + email.trim())
                : new Result(false, message(code, json, "Couldn't send the reset link")), done);
    }

    /**
     * Signs out here at once; the server is told too - for this phone only ("local"): the same
     * login on another phone stays signed in (Supabase's default would end it on every phone).
     */
    static void signOut(Context c) {
        String token = prefs(c).getString("access_token", "");
        prefs(c).edit().clear().apply();
        License.forget(c);
        if (!token.isEmpty() && configured()) {
            call(c, "/auth/v1/logout?scope=local", new JSONObject(), token, (code, json) -> new Result(true, ""), r -> { });
        }
    }

    /**
     * Called often (a button pressed, the app opened, every 30 min in the background): the full
     * account check only when 4 hours have passed since the last one; in between at most the
     * quiet token renewal ({@link #due}).
     */
    static void refreshIfNeeded(Context c) {
        if (!hasSession(c)) return;
        int what = due(System.currentTimeMillis(), prefs(c).getLong("checked_at", 0), prefs(c).getLong("expires_at", 0));
        if (what == CHECK) check(c, ok -> { });
        else if (what == RENEW) renewQuietly(c);
    }

    /** When a quiet renewal was last tried (a refused one isn't tried again at every press). */
    private static volatile long quietTried;

    /**
     * Between checks: the hour-long access token renewed. No licence check, and a "no" from the
     * server never signs out here - that waits for the 4-hourly check.
     */
    private static void renewQuietly(Context c) {
        long now = System.currentTimeMillis();
        if (refreshing || now - quietTried < 5 * 60_000) return;
        quietTried = now;
        String used = prefs(c).getString("refresh_token", "");
        JSONObject body = new JSONObject();
        try {
            body.put("refresh_token", used);
        } catch (JSONException e) {
            return;
        }
        refreshing = true;
        call(c, "/auth/v1/token?grant_type=refresh_token", body, null, (code, json) ->
                // Kept only while it is still the session sent (a sign-in or sign-out meanwhile wins).
                new Result(code == 200 && used.equals(prefs(c).getString("refresh_token", "")) && keep(c, json, false), ""),
                r -> refreshing = false);
    }

    /**
     * Checks the account with Supabase now (the session renewed): {@code done} gets true when
     * Supabase took it. Refused (banned, deleted, signed out elsewhere): signed out here.
     * Offline: kept as it is (locked only once 24 h pass without a check).
     */
    static void check(Context c, Consumer<Boolean> done) {
        if (!hasSession(c) || refreshing) {
            done.accept(false);
            return;
        }
        String used = prefs(c).getString("refresh_token", "");
        JSONObject body = new JSONObject();
        try {
            body.put("refresh_token", used);
        } catch (JSONException e) {
            done.accept(false);
            return;
        }
        refreshing = true;
        call(c, "/auth/v1/token?grant_type=refresh_token", body, null, (code, json) -> {
            if (code == 200 && keep(c, json)) return new Result(true, "");
            // Refused: signed out - only when the session is still the one sent (a sign-in
            // meanwhile is never undone), and never for a network or server fault (kept).
            if ((code == 400 || code == 401 || code == 403) && used.equals(prefs(c).getString("refresh_token", ""))) {
                prefs(c).edit().clear().apply();
            }
            return new Result(false, "");
        }, r -> {
            refreshing = false;
            if (!r.ok) {
                done.accept(false);
                return;
            }
            reportDevice(c);
            if (License.enforced() && License.dueForRenewal(c)) License.renew(c, done);
            else done.accept(true);
        });
    }

    // ---- the calls ----------------------------------------------------------------------

    private interface Reply {
        Result read(int code, JSONObject json);
    }

    // ---- which phones use this login (for you to see sharing in Supabase) ----------------

    /** This phone's own id: made once, kept across sign-outs (one phone = one id). */
    static String deviceId(Context c) {
        SharedPreferences d = c.getApplicationContext().getSharedPreferences("device", Context.MODE_PRIVATE);
        String id = d.getString("id", "");
        if (id.isEmpty()) {
            id = java.util.UUID.randomUUID().toString();
            d.edit().putString("id", id).apply();
        }
        return id;
    }

    /**
     * This phone written to the table "devices" (its model, Android, app version, last seen),
     * one row per login and phone - a login on several phones shows as several rows. Quiet: a
     * missing table or no internet changes nothing in the app.
     */
    static void reportDevice(Context c) {
        String access = prefs(c).getString("access_token", ""), user = prefs(c).getString("user_id", "");
        if (access.isEmpty() || user.isEmpty()) return;
        JSONObject row = new JSONObject();
        try {
            row.put("user_id", user);
            row.put("device_id", deviceId(c));
            row.put("email", email(c));
            row.put("model", (android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL).trim());
            row.put("android", android.os.Build.VERSION.RELEASE);
            row.put("app_version", BuildConfig.VERSION_NAME);
            java.text.SimpleDateFormat iso = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.ROOT);
            iso.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            row.put("last_seen", iso.format(new java.util.Date()));
        } catch (JSONException e) {
            return;
        }
        call(c, "/rest/v1/devices?on_conflict=user_id,device_id", row, access,
                "resolution=merge-duplicates,return=minimal", (code, json) -> new Result(code < 300, ""), r -> { });
        // Also the licence row (model, Android, build and - once allowed - location) for the admin app.
        Locator.report(c, false);
    }

    /** What a raw call answered: HTTP code (0 = no connection) and its JSON body (maybe null). */
    interface Raw {
        void got(int code, JSONObject json);
    }

    /** A POST to Supabase (Auth, REST or an Edge Function) with this bearer token; {@code done} runs on the main thread. */
    static void post(Context c, String path, JSONObject body, String bearer, Raw done) {
        if (main == null) main = new Handler(Looper.getMainLooper());
        if (!configured()) {
            done.got(0, null);
            return;
        }
        NET.execute(() -> {
            int code = 0;
            JSONObject json = null;
            HttpURLConnection http = null;
            try {
                http = (HttpURLConnection) new URL(BuildConfig.SUPABASE_URL.replaceAll("/+$", "") + path).openConnection();
                http.setRequestMethod("POST");
                http.setConnectTimeout(10000);
                http.setReadTimeout(20000);
                http.setDoOutput(true);
                http.setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY);
                http.setRequestProperty("Authorization", "Bearer " + bearer);
                http.setRequestProperty("Content-Type", "application/json");
                try (OutputStream out = http.getOutputStream()) {
                    out.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
                code = http.getResponseCode();
                InputStream in = code >= 400 ? http.getErrorStream() : http.getInputStream();
                if (in != null) {
                    String text = read(in);
                    if (!text.trim().isEmpty()) {
                        try {
                            json = new JSONObject(text);
                        } catch (JSONException ignored) {
                        }
                    }
                }
            } catch (java.io.IOException e) {
                code = 0;
            } finally {
                if (http != null) http.disconnect();
            }
            int fc = code;
            JSONObject fj = json;
            main.post(() -> done.got(fc, fj));
        });
    }

    private static void call(Context c, String path, JSONObject body, String bearer, Reply reply, Consumer<Result> done) {
        call(c, path, body, bearer, null, reply, done);
    }

    private static void call(Context c, String path, JSONObject body, String bearer, String prefer, Reply reply,
                             Consumer<Result> done) {
        if (main == null) main = new Handler(Looper.getMainLooper());
        if (!configured()) {
            done.accept(new Result(false, "Supabase isn't set up in this build"));
            return;
        }
        NET.execute(() -> {
            Result r;
            HttpURLConnection http = null;
            try {
                http = (HttpURLConnection) new URL(BuildConfig.SUPABASE_URL.replaceAll("/+$", "") + path).openConnection();
                http.setRequestMethod("POST");
                http.setConnectTimeout(10000);
                http.setReadTimeout(15000);
                http.setDoOutput(true);
                http.setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY);
                http.setRequestProperty("Authorization", "Bearer " + (bearer != null ? bearer : BuildConfig.SUPABASE_ANON_KEY));
                http.setRequestProperty("Content-Type", "application/json");
                if (prefer != null) http.setRequestProperty("Prefer", prefer);
                try (OutputStream out = http.getOutputStream()) {
                    out.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
                int code = http.getResponseCode();
                InputStream in = code >= 400 ? http.getErrorStream() : http.getInputStream();
                JSONObject json = null;
                if (in != null) {
                    String text = read(in);
                    if (!text.trim().isEmpty()) {
                        try {
                            json = new JSONObject(text);
                        } catch (JSONException ignored) {
                        }
                    }
                }
                r = reply.read(code, json);
            } catch (java.io.IOException e) {
                r = new Result(false, "No connection - check the internet and try again");
            } finally {
                if (http != null) http.disconnect();
            }
            Result result = r;
            main.post(() -> done.accept(result));
        });
    }

    private static String read(InputStream in) throws java.io.IOException {
        try (InputStream s = in) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = s.read(b)) > 0) buf.write(b, 0, n);
            return buf.toString(StandardCharsets.UTF_8.name());
        }
    }

    /** A session in the reply, kept: true when there was one. Counts as the account check. */
    private static boolean keep(Context c, JSONObject json) {
        return keep(c, json, true);
    }

    /**
     * A session in the reply, kept. {@code checked}: a sign-in or the full check (the next one is
     * 4 hours from now); false for a quiet renewal in between, which leaves that time alone.
     */
    private static boolean keep(Context c, JSONObject json, boolean checked) {
        if (json == null) return false;
        String access = json.optString("access_token", ""), refresh = json.optString("refresh_token", "");
        if (access.isEmpty() || refresh.isEmpty()) return false;
        long expiresIn = json.optLong("expires_in", 3600);
        String email = "";
        JSONObject user = json.optJSONObject("user");
        String userId = "";
        if (user != null) {
            email = user.optString("email", "");
            userId = user.optString("id", "");
        }
        SharedPreferences.Editor e = prefs(c).edit()
                .putString("access_token", access)
                .putString("refresh_token", refresh)
                .putLong("expires_at", System.currentTimeMillis() / 1000 + expiresIn)
                .putLong("verified_at", System.currentTimeMillis())
                .putLong("seen_at", System.currentTimeMillis())
                .putString("email", email.isEmpty() ? prefs(c).getString("email", "") : email)
                .putString("user_id", userId.isEmpty() ? prefs(c).getString("user_id", "") : userId);
        if (checked) e.putLong("checked_at", System.currentTimeMillis());
        e.apply();
        return true;
    }

    /** The server's own words for what went wrong, else {@code fallback}. */
    private static String message(int code, JSONObject json, String fallback) {
        if (code == 429) return "Too many tries - wait a minute";
        if (json == null) return fallback;
        for (String k : new String[] {"error_description", "msg", "message"}) {
            String m = json.optString(k, "");
            if (!m.isEmpty()) return explain(m);
        }
        return fallback;
    }

    /**
     * Supabase's refusals that keep a new person out, in words that say what to do (anything
     * else as it is).
     */
    static String explain(String m) {
        String s = m.toLowerCase(java.util.Locale.ROOT);
        if (s.contains("signups not allowed") || s.contains("signup_disabled")) {
            return "New accounts are switched off - tell the admin (Supabase → Authentication → "
                    + "\"Allow new users to sign up\")";
        }
        if (s.contains("database error saving new user")) {
            return "This email can't make an account yet - tell the admin to run approval.sql "
                    + "(it lets new people ask for access)";
        }
        if (s.contains("email not confirmed")) return "Open the link in the email we sent first, then sign in";
        return m;
    }
}
