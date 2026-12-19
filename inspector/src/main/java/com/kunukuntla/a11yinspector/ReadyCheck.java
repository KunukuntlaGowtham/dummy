package com.kunukuntla.a11yinspector;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * ✅ Ready check: what can make a booking fail on this phone, looked at before booking time -
 * each line ✓ (fine), ⚠ (worth fixing), ✗ (fix it first) or ⓘ (good to know), with a button
 * that opens the place to fix it. It only reads: nothing changes unless you tap a button.
 */
final class ReadyCheck {

    static final int OK = 0, INFO = 1, WARN = 2, BAD = 3;

    /** One line of the check. */
    static final class Item {
        final int level;
        final String icon, title, detail, fixLabel;
        final Runnable fix;

        Item(int level, String icon, String title, String detail, String fixLabel, Runnable fix) {
            this.level = level;
            this.icon = icon;
            this.title = title;
            this.detail = detail == null ? "" : detail;
            this.fixLabel = fix == null ? null : fixLabel;
            this.fix = fix;
        }

        /** What it shows: the screen is drawn again only when this changes. */
        String key() {
            return level + "|" + icon + "|" + title + "|" + detail + "|" + fixLabel;
        }
    }

    /** What only the app screen does: the date picker, the update, a setting changed here. */
    interface Host {
        void pickDate();

        void update();

        void checkBuildAgain();

        /** A setting was changed from here (test mode, the clock): the screen shows it everywhere. */
        void settingChanged();

        /** Look at everything again now. */
        void recheck();
    }

    private ReadyCheck() {
    }

    /**
     * Every check, in the order shown within each kind. {@code latestBuild}: the newest build
     * (0 = still looking, -1 = couldn't tell). {@code openedAt}: when the screen opened (the
     * service may still be connecting for a moment).
     */
    static List<Item> run(Activity a, Host host, int latestBuild, long openedAt) {
        List<Item> out = new ArrayList<>();
        SharedPreferences sp = a.getSharedPreferences("settings", Context.MODE_PRIVATE);
        Runnable a11y = () -> open(a, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));

        // ---- what blocks a booking ----
        boolean enabled = serviceEnabled(a);
        if (!enabled) {
            out.add(new Item(BAD, "🔘", "Gowtham's buttons are off", "Turn Gowtham on in Accessibility",
                    "Turn on", a11y));
        } else if (!InspectorService.alive) {
            boolean starting = SystemClock.uptimeMillis() - openedAt < 3000;
            out.add(starting
                    ? new Item(INFO, "🔘", "Gowtham's buttons are starting…", "", null, null)
                    : new Item(BAD, "🔘", "Gowtham is on, but not running",
                    "Turn it off and on again in Accessibility (Xiaomi, Vivo, Oppo, Realme: also allow Autostart)",
                    "Open", a11y));
        } else {
            out.add(new Item(OK, "🔘", "Gowtham's buttons are on", "", null, null));
        }

        if (License.stopped(a)) {
            out.add(new Item(BAD, "⛔", "Stopped by the admin", License.adminMessage(a).replaceFirst("^⛔ ", ""), null, null));
        } else {
            String off = offNames(License.offKeys(a), InspectorService.SHOWN_KEYS, InspectorService.SHOWN_ICONS,
                    InspectorService.SHOWN_NAMES);
            if (!off.isEmpty()) out.add(new Item(WARN, "⛔", "Turned off by the admin", off, null, null));
        }

        long checked = Auth.verifiedAt(a);
        long ago = checked == 0 ? -1 : System.currentTimeMillis() - checked;
        String who = Auth.email(a);
        if (ago > 20L * 60 * 60 * 1000) {
            out.add(new Item(WARN, "👤", "Account not checked for " + (ago / 3_600_000) + " hours",
                    "The app locks at 24 hours without internet - check it now", "Check now",
                    () -> Auth.check(a, ok -> host.settingChanged())));
        } else {
            out.add(new Item(OK, "👤", "Signed in" + (who.isEmpty() ? "" : " · " + who),
                    ago < 0 ? "" : "Account checked " + agoText(ago), null, null));
        }

        String net = network(a);
        Runnable wireless = () -> open(a, new Intent(Settings.ACTION_WIRELESS_SETTINGS));
        if (net == null) {
            out.add(new Item(BAD, "📶", "No internet", "Turn on mobile data or Wi-Fi", "Open", wireless));
        } else if (net.startsWith("!")) {
            out.add(new Item(WARN, "📶", "The internet isn't working",
                    "Connected to " + net.substring(1) + ", but nothing comes through", "Open", wireless));
        } else if (!net.isEmpty()) {
            out.add(new Item(OK, "📶", "Internet · " + net, "", null, null));
        }

        if (sp.getBoolean("test_mode", false)) {
            out.add(new Item(BAD, "🧪", "Test mode is ON", "A test stops at page 4 and never presses Confirm",
                    "Turn off", () -> {
                sp.edit().putBoolean("test_mode", false).apply();
                host.settingChanged();
            }));
        } else {
            out.add(new Item(OK, "🧪", "Test mode is off", "", null, null));
        }

        String saved = sp.getString("book_date", "");
        long today = java.time.Instant.ofEpochMilli(NetTime.now()).atZone(java.time.ZoneId.systemDefault())
                .toLocalDate().toEpochDay();
        Runnable pick = host::pickDate;
        switch (dateState(saved, today)) {
            case DATE_NONE:
                out.add(new Item(INFO, "📅", "No date saved for ▶ Go",
                        "Only ▶ Go (and the delete trip when page 2 comes back empty) use it", "Pick date", pick));
                break;
            case DATE_UNREADABLE:
                out.add(new Item(WARN, "📅", "The saved date can't be read", "\"" + saved + "\" - pick it again",
                        "Pick date", pick));
                break;
            case DATE_PAST:
                out.add(new Item(WARN, "📅", "The saved date has passed", dateText(saved) + " - pick the new one",
                        "Pick date", pick));
                break;
            default:
                out.add(new Item(OK, "📅", "Date for ▶ Go · " + dateText(saved),
                        "If it isn't open: " + DayPick.label(sp.getString("date_fallback", DayPick.WEEK)), null, null));
        }

        // ---- what slows the phone or stops the buttons ----
        NetTime.checkIfDue();
        if (!NetTime.synced()) {
            out.add(new Item(WARN, "🕒", "Internet time not reached yet", "Still trying (it needs internet)",
                    "Check again", host::recheck));
        } else {
            long ahead = NetTime.phoneAheadMs();
            boolean shown = sp.getBoolean("show_clock", true);
            if (!shown && Math.abs(ahead) >= 1000) {
                out.add(new Item(WARN, "🕒", "The phone's clock is off and 🕒 is hidden",
                        clockText(ahead) + " - show the 🕒 clock for the true time", "Show clock", () -> {
                    sp.edit().putBoolean("show_clock", true).apply();
                    host.settingChanged();
                }));
            } else {
                String from = NetTime.source();
                out.add(new Item(OK, "🕒", "Internet time reached", clockText(ahead)
                        + (shown && Math.abs(ahead) >= 1000 ? " - go by the 🕒 clock" : "")
                        + (from.isEmpty() ? "" : " · from " + from), null, null));
            }
        }

        // TTD opens on India's time: a phone set to another zone shows (and the 🕒 clock shows) another hour.
        int zone = java.util.TimeZone.getDefault().getOffset(NetTime.now());
        if (zone != IST_MS) {
            out.add(new Item(WARN, "🌐", "The time zone isn't India's (IST)",
                    "It's " + zoneText(zone) + " - the 🕒 clock shows that zone's time; TTD opens on India's time",
                    "Open", () -> open(a, new Intent(Settings.ACTION_DATE_SETTINGS))));
        }

        PowerManager pm = a.getSystemService(PowerManager.class);
        if (pm != null && !pm.isIgnoringBatteryOptimizations(a.getPackageName())) {
            out.add(new Item(WARN, "🛡", "Gowtham may be stopped in the background",
                    "Allow it to run with no battery restrictions", "Allow", () -> askNoRestrictions(a)));
        } else if (pm != null) {
            out.add(new Item(OK, "🛡", "No battery restrictions on Gowtham", "", null, null));
        }

        int level = batteryLevel(a);
        boolean charging = charging(a);
        if (pm != null && pm.isPowerSaveMode()) {
            out.add(new Item(WARN, "🔋", "Battery saver is on", "It slows the phone - turn it off for booking", "Open",
                    () -> open(a, new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))));
        } else if (level > 0 && level < 20 && !charging) {
            out.add(new Item(WARN, "🔋", "Battery " + level + "%", "Charge it before booking", null, null));
        } else if (level > 0) {
            out.add(new Item(OK, "🔋", "Battery " + level + "%" + (charging ? " · charging" : ""), "", null, null));
        }

        NotificationManager nm = a.getSystemService(NotificationManager.class);
        int filter = nm == null ? NotificationManager.INTERRUPTION_FILTER_UNKNOWN : nm.getCurrentInterruptionFilter();
        if (filter == NotificationManager.INTERRUPTION_FILTER_ALL) {
            out.add(new Item(WARN, "🔕", "Calls can pop up while booking",
                    "Turn on Do Not Disturb - a call over the page can take Gowtham's taps", "Open",
                    () -> open(a, new Intent("android.settings.ZEN_MODE_SETTINGS"),
                            new Intent("android.settings.ZEN_MODE_PRIORITY_SETTINGS"),
                            new Intent(Settings.ACTION_SOUND_SETTINGS))));
        } else if (filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN) {
            out.add(new Item(OK, "🔕", "Do Not Disturb is on", "", null, null));
        }

        int timeout = Settings.System.getInt(a.getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, -1);
        Runnable display = () -> open(a, new Intent(Settings.ACTION_DISPLAY_SETTINGS));
        if (timeout > 0 && timeout < 60_000) {
            out.add(new Item(WARN, "💡", "The screen turns off after " + timeoutText(timeout),
                    "Nobody touches it while ▶ Go or Tick runs - set 2 minutes or more", "Open", display));
        } else if (timeout > 0) {
            out.add(new Item(OK, "💡", timeout >= 86_400_000 ? "The screen never turns off by itself"
                    : "The screen stays on " + timeoutText(timeout), "", null, null));
        }

        String brand = autostartBrand(Build.MANUFACTURER);
        if (brand != null) {
            out.add(new Item(INFO, "🚀", brand + ": allow Autostart",
                    "These phones close apps by themselves - Autostart keeps Gowtham's buttons on", "Open",
                    () -> openAutostart(a)));
        }

        Configuration cfg = a.getResources().getConfiguration();
        boolean bigText = cfg.fontScale > 1.15f;
        boolean bigDisplay = DisplayMetrics.DENSITY_DEVICE_STABLE > 0
                && cfg.densityDpi > DisplayMetrics.DENSITY_DEVICE_STABLE * 1.08f;
        if (bigText || bigDisplay) {
            out.add(new Item(INFO, "🔠", "Bigger " + (bigText && bigDisplay ? "text and display" : bigText ? "text" : "display")
                    + " than normal", "Pages get longer and the round buttons cover more - normal size works best",
                    "Open", display));
        }

        // ---- good to know ----
        if (Updater.enabled()) {
            int now = Updater.current();
            if (latestBuild > now) {
                out.add(new Item(WARN, "⬆", "Build " + latestBuild + " is out", "This phone has build " + now
                        + " - update before booking", "Update", host::update));
            } else if (latestBuild == 0) {
                out.add(new Item(INFO, "⬆", "Build " + now, "Looking for a newer build…", null, null));
            } else if (latestBuild < 0) {
                out.add(new Item(INFO, "⬆", "Build " + now, "Couldn't look for a newer build", "Look again",
                        host::checkBuildAgain));
            } else {
                out.add(new Item(OK, "⬆", "Build " + now + " - the newest", "", null, null));
            }
        }

        List<String> others = new ArrayList<>();
        boolean filler = false;
        AccessibilityManager am = a.getSystemService(AccessibilityManager.class);
        if (am != null) {
            for (AccessibilityServiceInfo s : am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
                String pkg = s.getResolveInfo() == null ? "" : s.getResolveInfo().serviceInfo.packageName;
                if (pkg.equals(a.getPackageName())) continue;
                if (pkg.equals("com.kunukuntla.ttdfiller")) filler = true;
                String name;
                try {
                    name = s.getResolveInfo().loadLabel(a.getPackageManager()).toString();
                } catch (RuntimeException e) {
                    name = pkg;
                }
                if (!others.contains(name)) others.add(name);
            }
        }
        if (filler) {
            out.add(new Item(WARN, "🧩", "TTD Filler is on too",
                    "Both act on TTD's pages - turn TTD Filler off while booking Srivari Seva", "Open", a11y));
        } else if (!others.isEmpty()) {
            out.add(new Item(INFO, "🧩", "Also on: " + String.join(", ", others),
                    "Other accessibility apps can get in the way - turn off what you don't need", "Open", a11y));
        }

        boolean auto = sp.getBoolean("auto_flow", false);
        out.add(new Item(INFO, "🤖", auto ? "Auto is ON" : "Auto is OFF", auto
                ? "Page 4's Confirm is pressed by itself"
                : "Page 4's Confirm is left to you (⚡ still confirms its own run)", null, null));
        return out;
    }

    // ---- the summary ----------------------------------------------------------------------

    static int count(List<Item> items, int level) {
        int n = 0;
        for (Item i : items) if (i.level == level) n++;
        return n;
    }

    /** The big line at the top: "Ready to book", "2 to fix first", "1 to check". */
    static String summary(int bad, int warn) {
        if (bad > 0) return bad + " to fix first";
        if (warn > 0) return warn + " to check";
        return "Ready to book";
    }

    /** The header's chip: "✓ Ready", "⚠ 1 to check", "✗ 2 to fix". */
    static String chip(int bad, int warn) {
        if (bad > 0) return "✗ " + bad + " to fix";
        if (warn > 0) return "⚠ " + warn + " to check";
        return "✓ Ready";
    }

    // ---- pieces (kept free of Android, so the tests can run them) ---------------------------

    static final int DATE_NONE = 0, DATE_UNREADABLE = 1, DATE_PAST = 2, DATE_OK = 3;

    /** The saved ▶ Go date against today (both as days since 1970). */
    static int dateState(String saved, long today) {
        if (saved == null || saved.trim().isEmpty()) return DATE_NONE;
        Booker.Plan p = new Booker.Plan();
        if (!Booker.parseDate(saved, p)) return DATE_UNREADABLE;
        long day;
        try {
            day = DayPick.epochDay(p.day, p.month, p.year);
        } catch (RuntimeException e) {
            return DATE_UNREADABLE; // 31/2 and the like
        }
        return day < today ? DATE_PAST : DATE_OK;
    }

    /** "Fri 12 Dec 2026" (or the saved words when they can't be read). */
    static String dateText(String saved) {
        Booker.Plan p = new Booker.Plan();
        if (!Booker.parseDate(saved, p)) return saved;
        try {
            return java.time.LocalDate.of(p.year, p.month, p.day)
                    .format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH));
        } catch (RuntimeException e) {
            return saved;
        }
    }

    /** How far the phone's own clock is from the true time. */
    static String clockText(long aheadMs) {
        long a = Math.abs(aheadMs);
        if (a < 500) return "The phone's clock is right";
        return String.format(Locale.ROOT, "The phone's clock is %.1f s %s", a / 1000.0, aheadMs > 0 ? "ahead" : "behind");
    }

    /** India's time: GMT+5:30. */
    static final int IST_MS = (5 * 60 + 30) * 60_000;

    /** A zone's offset as "GMT+05:30" / "GMT-04:00". */
    static String zoneText(int offsetMs) {
        int m = Math.abs(offsetMs) / 60_000;
        return String.format(Locale.ROOT, "GMT%s%02d:%02d", offsetMs < 0 ? "-" : "+", m / 60, m % 60);
    }

    /** "30 s", "2 min", "1 h". */
    static String timeoutText(int ms) {
        if (ms < 60_000) return Math.max(1, ms / 1000) + " s";
        if (ms < 3_600_000) return (ms / 60_000) + " min";
        return (ms / 3_600_000) + " h";
    }

    /** "3 min ago", "just now". */
    static String agoText(long ms) {
        long m = ms / 60_000;
        if (m < 1) return "just now";
        if (m < 120) return m + " min ago";
        return (m / 60) + " hours ago";
    }

    /** The buttons the admin turned off (",tick,fast,") as "☑ Tick, ⚡ Fast"; "" when none. */
    static String offNames(String offKeys, String[] keys, String[] icons, String[] names) {
        List<String> out = new ArrayList<>();
        for (String k : offKeys.split(",")) {
            if (k.isEmpty()) continue;
            String name = k.equals("fast") ? "⚡ Fast" : k;
            for (int i = 0; i < keys.length; i++) if (keys[i].equals(k)) name = icons[i] + " " + names[i];
            if (!out.contains(name)) out.add(name);
        }
        return String.join(", ", out);
    }

    /** The phones that close apps by themselves (Autostart to allow), by maker; null for others. */
    static String autostartBrand(String manufacturer) {
        String m = manufacturer == null ? "" : manufacturer.toLowerCase(Locale.ROOT);
        if (m.contains("xiaomi") || m.contains("redmi") || m.contains("poco")) return "Xiaomi / Redmi / POCO";
        if (m.contains("oppo")) return "Oppo";
        if (m.contains("realme")) return "Realme";
        if (m.contains("oneplus")) return "OnePlus";
        if (m.contains("vivo") || m.contains("iqoo")) return "Vivo";
        if (m.contains("huawei")) return "Huawei";
        if (m.contains("honor")) return "Honor";
        if (m.contains("asus")) return "Asus";
        return null;
    }

    // ---- the phone's state ------------------------------------------------------------------

    /** Gowtham is switched on in Accessibility (it may still not be running). */
    static boolean serviceEnabled(Context c) {
        String enabled = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return false;
        for (String s : enabled.split(":")) if (s.startsWith(c.getPackageName() + "/")) return true;
        return false;
    }

    /** "Wi-Fi" / "mobile data"; "!Wi-Fi" when connected but nothing comes through; null when offline. */
    private static String network(Context c) {
        try {
            ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
            NetworkCapabilities nc = cm == null ? null : cm.getNetworkCapabilities(cm.getActiveNetwork());
            if (nc == null || !nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return null;
            String type = nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi"
                    : nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "mobile data" : "the network";
            return nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ? type : "!" + type;
        } catch (RuntimeException e) {
            return ""; // can't tell: no line
        }
    }

    private static int batteryLevel(Context c) {
        try {
            BatteryManager bm = c.getSystemService(BatteryManager.class);
            return bm == null ? -1 : bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        } catch (RuntimeException e) {
            return -1;
        }
    }

    private static boolean charging(Context c) {
        try {
            BatteryManager bm = c.getSystemService(BatteryManager.class);
            return bm != null && bm.isCharging();
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ---- the buttons: open the place to fix it ----------------------------------------------

    /** The first of these screens the phone has. */
    static void open(Activity a, Intent... tries) {
        for (Intent i : tries) {
            try {
                a.startActivity(i);
                return;
            } catch (RuntimeException ignored) {
            }
        }
        android.widget.Toast.makeText(a, "This phone has no such settings screen", android.widget.Toast.LENGTH_SHORT).show();
    }

    /** Android's own "Let Gowtham always run in the background?" (else the battery list). */
    private static void askNoRestrictions(Activity a) {
        open(a, new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + a.getPackageName())),
                new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.getPackageName())));
    }

    /** The maker's Autostart screen (its place differs by maker and version); else App info. */
    private static void openAutostart(Activity a) {
        String[][] places = {
                {"com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
                {"com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
                {"com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"},
                {"com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"},
                {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"},
                {"com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"},
                {"com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"},
                {"com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"},
                {"com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"},
                {"com.asus.mobilemanager", "com.asus.mobilemanager.entry.FunctionActivity"},
        };
        for (String[] p : places) {
            try {
                a.startActivity(new Intent().setComponent(new ComponentName(p[0], p[1])));
                return;
            } catch (RuntimeException ignored) {
            }
        }
        open(a, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.getPackageName())));
    }
}
