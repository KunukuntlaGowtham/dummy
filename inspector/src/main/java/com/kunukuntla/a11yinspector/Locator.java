package com.kunukuntla.a11yinspector;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Looper;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * The phone's location, shared with the admin - with the person's knowledge and only once they
 * have allowed it. The app tells them it is shared (⚙ sign-in and a line on the screen), asks
 * for Android's location permission, and does not run until it is given. Nothing is sent before
 * the person allows it.
 *
 * <p>Plain Android (no Google Play Services): the location comes from {@link LocationManager}'s
 * last known fix and one fresh update. It is reported with the phone's model, Android version and
 * app build through {@code report_location} on Supabase - each phone writes only its own row.
 */
final class Locator {

    private Locator() {
    }

    private static final String PREFS = "location";
    /** At most one fresh fix this often (a check is every 3 h; this guards the extra pushes). */
    private static final long MIN_FIX_GAP_MS = 10 * 60 * 1000;

    /** The person has been shown the notice and tapped Allow (before Android's own prompt). */
    static boolean consented(Context c) {
        return prefs(c).getBoolean("consent", false);
    }

    static void setConsent(Context c, boolean yes) {
        prefs(c).edit().putBoolean("consent", yes).apply();
    }

    /** Android's location permission is granted (coarse or fine). */
    static boolean permission(Context c) {
        return has(c, Manifest.permission.ACCESS_FINE_LOCATION) || has(c, Manifest.permission.ACCESS_COARSE_LOCATION);
    }

    /** Fine (exact) location is granted, not only coarse. */
    static boolean fine(Context c) {
        return has(c, Manifest.permission.ACCESS_FINE_LOCATION);
    }

    /** Location can be sent while the app's screen is closed (the person chose "Allow all the time"). */
    static boolean background(Context c) {
        if (Build.VERSION.SDK_INT < 29) return permission(c);
        return has(c, Manifest.permission.ACCESS_BACKGROUND_LOCATION);
    }

    private static boolean has(Context c, String perm) {
        return c.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    /** Location services are switched on for the phone. */
    static boolean servicesOn(Context c) {
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return false;
        try {
            if (Build.VERSION.SDK_INT >= 28) return lm.isLocationEnabled();
            return lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
                    || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Everything the app needs to run: the person allowed it, the permission is granted, services on. */
    static boolean ok(Context c) {
        return consented(c) && permission(c) && servicesOn(c);
    }

    /** Why it is not ready, for the person (short), or "" when it is. */
    static String missing(Context c) {
        if (!permission(c)) return "Allow location to use Gowtham";
        if (!servicesOn(c)) return "Turn location on in the phone's settings";
        return "";
    }

    /** The permissions to ask for (foreground first; background is granted by the person in Settings). */
    static String[] foregroundPermissions() {
        return new String[] {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION};
    }

    // ---- getting and sending the location --------------------------------------------------

    private static android.content.SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * Sends this phone's details (model, Android, build) and, when allowed and known, its
     * location to Supabase. The device details go even before location is allowed; a location is
     * added once the permission is on. Quiet: no permission, no fix or no internet changes nothing.
     * {@code force}: get a fresh fix now (else at most one every 10 min).
     */
    static void report(Context c, boolean force) {
        if (!Auth.hasSession(c)) return;
        Location loc = permission(c) ? best(c, force) : null;
        send(c, loc);
    }

    /** The best location to send now: a fresh fix if due, else the last one the phone kept. */
    private static Location best(Context c, boolean force) {
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null || !servicesOn(c)) return null;
        Location best = null;
        try {
            for (String p : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
        } catch (SecurityException | IllegalArgumentException e) {
            return null;
        }
        long now = System.currentTimeMillis();
        long lastFix = prefs(c).getLong("fix_at", 0);
        boolean stale = best == null || now - best.getTime() > MIN_FIX_GAP_MS;
        if ((force || stale) && now - lastFix > MIN_FIX_GAP_MS) {
            prefs(c).edit().putLong("fix_at", now).apply();
            requestOne(c, lm);
        }
        return best;
    }

    /** One fresh fix in the background, kept by the phone for the next report (not waited for here). */
    private static void requestOne(Context c, LocationManager lm) {
        try {
            String p = lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ? LocationManager.GPS_PROVIDER
                    : lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ? LocationManager.NETWORK_PROVIDER : null;
            if (p == null) return;
            android.location.LocationListener once = new android.location.LocationListener() {
                @Override
                public void onLocationChanged(Location location) {
                    send(c, location);
                    try {
                        lm.removeUpdates(this);
                    } catch (RuntimeException ignored) {
                    }
                }

                @Override
                public void onProviderDisabled(String provider) {
                }

                @Override
                public void onProviderEnabled(String provider) {
                }

                @Override
                public void onStatusChanged(String provider, int status, android.os.Bundle extras) {
                }
            };
            lm.requestSingleUpdate(p, once, Looper.getMainLooper());
        } catch (RuntimeException ignored) {
        }
    }

    /** The row for this phone (and {@code loc} when there is one) sent through report_location. */
    private static void send(Context c, Location loc) {
        String access = Auth.accessToken(c);
        if (access.isEmpty()) return;
        JSONObject body = new JSONObject();
        try {
            body.put("p_device", Auth.deviceId(c));
            body.put("p_model", (Build.MANUFACTURER + " " + Build.MODEL).trim());
            body.put("p_android", Build.VERSION.RELEASE);
            body.put("p_app", BuildConfig.VERSION_NAME);
            if (loc != null) {
                body.put("p_lat", loc.getLatitude());
                body.put("p_lon", loc.getLongitude());
                if (loc.hasAccuracy()) body.put("p_acc", (double) loc.getAccuracy());
            }
        } catch (JSONException e) {
            return;
        }
        Auth.post(c, "/rest/v1/rpc/report_location", body, access, (code, json) -> {
        });
    }
}
