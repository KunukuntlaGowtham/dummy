package com.kunukuntla.ttdfiller;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.view.accessibility.AccessibilityManager;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Accessibility off for paying: TTD's payment page (and bank / UPI pages) refuse to pay while
 * an accessibility app is on. TTD Filler can always turn itself off. With the one-time
 * permission from a computer ({@link #GRANT}) it turns every accessibility app off at once -
 * keeping the list - and turns them all back on with one tap in the app afterwards.
 */
final class A11yOff {

    static final String PERM = "android.permission.WRITE_SECURE_SETTINGS";
    static final String GRANT = "adb shell pm grant com.kunukuntla.ttdfiller android.permission.WRITE_SECURE_SETTINGS";

    private A11yOff() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("a11y_off", Context.MODE_PRIVATE);
    }

    /** It may turn every accessibility app off and on (the permission was granted from a computer). */
    static boolean canAll(Context c) {
        return c.checkSelfPermission(PERM) == PackageManager.PERMISSION_GRANTED;
    }

    /** The accessibility apps turned off for paying, waiting to be turned back on. */
    static boolean waiting(Context c) {
        return !prefs(c).getString("saved", "").isEmpty();
    }

    /** The names of the other accessibility apps that are on now (they may block the payment too). */
    static List<String> others(Context c) {
        Set<String> out = new LinkedHashSet<>();
        try {
            AccessibilityManager am = (AccessibilityManager) c.getSystemService(Context.ACCESSIBILITY_SERVICE);
            PackageManager pm = c.getPackageManager();
            for (AccessibilityServiceInfo i : am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
                if (i.getResolveInfo() == null || i.getResolveInfo().serviceInfo == null) continue;
                String p = i.getResolveInfo().serviceInfo.packageName;
                if (c.getPackageName().equals(p)) continue;
                String name;
                try {
                    name = i.getResolveInfo().loadLabel(pm).toString();
                } catch (RuntimeException e) {
                    name = p;
                }
                out.add(name.isEmpty() ? p : name);
            }
        } catch (RuntimeException ignored) {
        }
        return new ArrayList<>(out);
    }

    /**
     * Turned off now, from the filler: every accessibility app (when it may), else TTD Filler
     * itself. What it did, for a message.
     */
    static String turnOff(AccessibilityService s) {
        if (canAll(s)) {
            try {
                String now = Settings.Secure.getString(s.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
                // Kept once: a second "off" before "back on" doesn't lose the list.
                if (now != null && !now.isEmpty() && !waiting(s)) prefs(s).edit().putString("saved", now).commit();
                Settings.Secure.putString(s.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "");
                Settings.Secure.putInt(s.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0);
                return "All accessibility apps turned off - pay now. Open TTD Filler after paying to turn them back on.";
            } catch (RuntimeException ignored) {
                // permission taken back: TTD Filler alone
            }
        }
        prefs(s).edit().putString("saved", s.getPackageName() + "/" + FillService.class.getName()).commit();
        s.disableSelf();
        return "TTD Filler turned off - pay now. Turn it on again in Accessibility after paying.";
    }

    /** Every app turned off for paying turned back on ("" when done, else why not). */
    static String restore(Context c) {
        String saved = prefs(c).getString("saved", "");
        if (saved.isEmpty()) return "";
        if (!canAll(c)) return "Turn TTD Filler on in Accessibility settings (Installed apps → TTD Filler → On).";
        try {
            String now = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            Set<String> all = new LinkedHashSet<>();
            for (String x : (now == null ? "" : now).split(":")) if (!x.trim().isEmpty()) all.add(x.trim());
            for (String x : saved.split(":")) if (!x.trim().isEmpty()) all.add(x.trim());
            Settings.Secure.putString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, String.join(":", all));
            Settings.Secure.putInt(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 1);
            prefs(c).edit().remove("saved").commit();
            return "";
        } catch (RuntimeException e) {
            return "Couldn't turn them back on: " + Supa.message(e);
        }
    }

    /** The filler is on again by hand: nothing is waiting any more. */
    static void forget(Context c) {
        prefs(c).edit().remove("saved").apply();
    }

    /** On again: forgotten when every app turned off for paying is on again (or only TTD Filler was). */
    static void settle(Context c) {
        String saved = prefs(c).getString("saved", "");
        if (saved.isEmpty()) return;
        if (!canAll(c)) {
            forget(c);
            return;
        }
        String now = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        Set<String> on = new LinkedHashSet<>();
        for (String x : (now == null ? "" : now).split(":")) on.add(x.trim());
        for (String x : saved.split(":")) if (!x.trim().isEmpty() && !on.contains(x.trim())) return;
        forget(c);
    }
}
