package com.kunukuntla.gowthamadmin;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.net.HttpURLConnection;

/**
 * The admin's sign-in, kept in the app's private storage ("session": access, refresh, expires)
 * and renewed here only - by the open app and by its background check alike.
 *
 * <p>Every renewal hands out a new refresh token and retires the old one; a retired one used
 * again can make Supabase end the whole session (you'd be signed out). So renewals happen one at
 * a time (a lock for the whole app), each starts from the newest saved token, and a renewal that
 * finds a fresh token already there (the other one just renewed) does nothing.
 */
final class Session {

    private Session() {
    }

    private static final Object LOCK = new Object();

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("session", Context.MODE_PRIVATE);
    }

    static String access(Context c) {
        return prefs(c).getString("access", "");
    }

    static String refresh(Context c) {
        return prefs(c).getString("refresh", "");
    }

    static long expires(Context c) {
        return prefs(c).getLong("expires", 0);
    }

    /** Kept from a sign-in or a renewal (the reply of /auth/v1/token): false when it has no access token. */
    static boolean keep(Context c, JSONObject j) {
        String a = j.optString("access_token", "");
        if (a.isEmpty()) return false;
        prefs(c).edit().putString("access", a)
                .putString("refresh", j.optString("refresh_token", refresh(c)))
                .putLong("expires", System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000)
                .commit();
        return true;
    }

    /**
     * Off the main thread: a usable access token afterwards. Renewed when it has under a minute
     * left - or always with {@code force} (the server said it had ended), unless another renewal
     * since {@code staleToken} was read already replaced it.
     */
    static boolean ensure(Context c, boolean force, String staleToken) {
        synchronized (LOCK) {
            String refresh = refresh(c), access = access(c);
            if (refresh.isEmpty()) return false;
            boolean fresh = !access.isEmpty() && System.currentTimeMillis() < expires(c) - 60_000;
            if (fresh && (!force || (staleToken != null && !staleToken.equals(access)))) return true;
            try {
                HttpURLConnection h = Net.open("/auth/v1/token?grant_type=refresh_token", null,
                        new JSONObject().put("refresh_token", refresh));
                int code = h.getResponseCode();
                String s = Net.read(h);
                h.disconnect();
                return code == 200 && keep(c, new JSONObject(s));
            } catch (Exception e) {
                return false;
            }
        }
    }

    static void clear(Context c) {
        synchronized (LOCK) {
            prefs(c).edit().remove("access").remove("refresh").remove("expires").commit();
        }
    }
}
