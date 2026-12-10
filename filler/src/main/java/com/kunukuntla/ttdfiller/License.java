package com.kunukuntla.ttdfiller;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.util.function.Consumer;

/**
 * The licence, kept on your Supabase server: after sign-in, and then every 2 hours, TTD Filler
 * asks check_filler() (filler/supabase/filler_license.sql) whether this login may use it on this
 * phone - the same licences as Gowtham, with TTD Filler's phones counted on their own. A "yes"
 * keeps the app working for 24 h without internet; a "no" (no licence, licence ended or switched
 * off, kill switch, "stop everyone", phone blocked, too many phones) locks 📝 Fill, ▶ Go and 👥
 * at once, until a later check says yes. Until the SQL has been run the check is skipped.
 */
final class License {

    /** How often the server is asked (Gowtham asks every 15 min; TTD Filler every 2 hours). */
    static final long CHECK_EVERY_MS = 2L * 60 * 60 * 1000;
    /** A "yes" holds this long without another answer (no internet for a while is fine). */
    private static final long VALID_MS = 24L * 60 * 60 * 1000;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean checking;

    private License() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("license", Context.MODE_PRIVATE);
    }

    /** This phone's id for TTD Filler: made once, kept across sign-outs. */
    static String deviceId(Context c) {
        SharedPreferences d = c.getApplicationContext().getSharedPreferences("device", Context.MODE_PRIVATE);
        String id = d.getString("id", "");
        if (id.isEmpty()) {
            id = java.util.UUID.randomUUID().toString();
            d.edit().putString("id", id).apply();
        }
        return id;
    }

    /** May the app be used now: signed in, and a "yes" less than 24 h ago (the clock not set back). */
    static boolean ok(Context c) {
        if (!Supa.signedIn(c)) return false;
        SharedPreferences sp = prefs(c);
        long now = System.currentTimeMillis();
        long yes = sp.getLong("yes_at", 0), seen = sp.getLong("seen", 0);
        if (yes == 0 || now + 300_000 < seen || now + 300_000 < yes) return false;
        if (now > seen + 60_000) sp.edit().putLong("seen", now).apply();
        return now - yes < VALID_MS;
    }

    /** Why it is locked, for the screen. */
    static String why(Context c) {
        if (!Supa.signedIn(c)) return "Open TTD Filler and sign in";
        String e = prefs(c).getString("error", "");
        if (!e.isEmpty()) return e;
        if (prefs(c).getLong("yes_at", 0) == 0) {
            String f = prefs(c).getString("fail", "");
            return f.isEmpty() ? "Licence not checked yet - open TTD Filler (needs internet)" : f;
        }
        return "No licence check for 24 h - connect to the internet and open TTD Filler";
    }

    /** When the server last answered (0 = never). */
    static long checkedAt(Context c) {
        return prefs(c).getLong("checked_at", 0);
    }

    static void forget(Context c) {
        prefs(c).edit().clear().apply();
    }

    /**
     * Asks the server when it is due: 2 hours after its last answer; sooner when the last try got
     * no answer (10 min), after a "no" (5 min - a licence switched back on is seen soon), and while
     * it has never answered (1 min). Cheap to call often: it only reads two times.
     */
    static void checkIfDue(Context c) {
        if (!Supa.signedIn(c) || checking) return;
        SharedPreferences sp = prefs(c);
        long now = System.currentTimeMillis(), answered = sp.getLong("checked_at", 0), tried = sp.getLong("tried_at", 0);
        boolean yes = sp.getLong("yes_at", 0) != 0, refused = !sp.getString("error", "").isEmpty();
        long gap = refused ? 5 * 60_000L : !yes ? 60_000L : tried > answered ? 10 * 60_000L : CHECK_EVERY_MS;
        if (now - Math.max(answered, tried) < gap && now >= Math.max(answered, tried)) return;
        check(c, ok -> { });
    }

    /** Asks the server now (off the main thread); {@code done} gets {@link #ok} afterwards, on the main thread. */
    static void check(Context c, Consumer<Boolean> done) {
        Context app = c.getApplicationContext();
        if (!Supa.signedIn(app) || checking) {
            MAIN.post(() -> done.accept(ok(app)));
            return;
        }
        checking = true;
        prefs(app).edit().putLong("tried_at", System.currentTimeMillis()).apply();
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject()
                        .put("p_device", deviceId(app))
                        .put("p_model", (android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL).trim() + " · TTD Filler");
                Supa.Reply r = Supa.post(app, "rpc/check_filler", body);
                SharedPreferences.Editor e = prefs(app).edit();
                long now = System.currentTimeMillis();
                if (r.code == 404) {
                    // No check_filler() on the server yet: not set up - the sign-in alone applies.
                    e.putLong("yes_at", now).putLong("seen", now).putLong("checked_at", now).remove("error").apply();
                } else if (r.code == 200) {
                    JSONObject j = new JSONObject(r.body);
                    if (j.optBoolean("ok", false)) {
                        e.putLong("yes_at", now).putLong("seen", now).putLong("checked_at", now).remove("error").apply();
                    } else {
                        // A real "no": locked at once.
                        e.remove("yes_at").putLong("checked_at", now)
                                .putString("error", j.optString("message", "No licence for this login")).apply();
                    }
                } else if (r.code == 401) {
                    e.remove("yes_at").putString("error", "Your sign-in ended - sign in again").apply();
                } else {
                    // A server fault (not a "no"): said only while there has never been a yes.
                    e.putString("fail", "The licence check failed (" + r.code + ") " + Supa.authError(r.body)).apply();
                }
                // Anything else (no internet, a server fault): nothing changes - the 24 h still run.
            } catch (Exception ignored) {
            } finally {
                checking = false;
                MAIN.post(() -> done.accept(ok(app)));
            }
        }, "licence").start();
    }
}
