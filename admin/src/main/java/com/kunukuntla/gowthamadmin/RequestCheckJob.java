package com.kunukuntla.gowthamadmin;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.HttpURLConnection;
import java.time.OffsetDateTime;

/**
 * 🔔 Someone is asking for access: a phone notification, also with the admin app closed. Android
 * runs this about every 15 minutes (the shortest it allows for a background check, and it may wait
 * longer when the phone sleeps) while there is internet. One small call each time; a request is
 * told once - and not at all when it was already on the screen in the open app.
 */
public class RequestCheckJob extends JobService {

    private static final int JOB_ID = 4711;
    private static final String CHANNEL = "requests";

    /**
     * On, once: every 15 minutes, kept across a restart of the phone. Never stops the app: if this
     * phone's Android refuses the check, there is simply no notification (the list still shows
     * who is waiting).
     */
    static void schedule(Context c) {
        try {
            JobScheduler js = c.getSystemService(JobScheduler.class);
            if (js == null || js.getPendingJob(JOB_ID) != null) return;
            js.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(c, RequestCheckJob.class))
                    .setPeriodic(15 * 60 * 1000L)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build());
        } catch (RuntimeException e) {
            // e.g. a phone maker's Android that says no: the app goes on without the 15-minute check
        }
    }

    /** Requests up to {@code newestMs} are on the screen now: not told again. */
    static void seen(Context c, long newestMs) {
        SharedPreferences sp = prefs(c);
        if (newestMs > sp.getLong("told", 0)) sp.edit().putLong("told", newestMs).apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("requests", Context.MODE_PRIVATE);
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        Context c = getApplicationContext();
        new Thread(() -> {
            try {
                check(c);
            } catch (Exception ignored) {
                // no internet, signed out ... : simply the next time
            }
            jobFinished(params, false);
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false; // the next one comes anyway
    }

    /** One look: someone new waiting since the last one told - the notification. */
    private static void check(Context c) throws Exception {
        if (MainActivity.foreground) return; // the open app shows the requests itself
        if (!Session.ensure(c, false, null)) return; // not signed in to the admin app
        HttpURLConnection h = Net.open("/rest/v1/rpc/admin_pending_requests", Session.access(c), new JSONObject());
        int code = h.getResponseCode();
        String s = Net.read(h);
        h.disconnect();
        if (code != 200) return;
        JSONObject j = new JSONObject(s);
        int n = j.optInt("count", 0);
        if (n <= 0 || j.isNull("latest")) return;
        long newest = OffsetDateTime.parse(j.getString("latest")).toInstant().toEpochMilli();
        if (newest <= prefs(c).getLong("told", 0)) return;
        prefs(c).edit().putLong("told", newest).apply();
        JSONArray names = j.optJSONArray("names");
        String first = names != null && names.length() > 0 ? names.optString(0, "") : "";
        notify(c, n, first);
    }

    private static void notify(Context c, int n, String first) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 33
                && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return; // not allowed: the red count in the app still says it
        }
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Access requests", NotificationManager.IMPORTANCE_HIGH));
        String title = n == 1 && !first.isEmpty() ? "🔔 " + first + " is asking for access"
                : "🔔 " + n + (n == 1 ? " person is" : " people are") + " asking for access";
        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent tap = PendingIntent.getActivity(c, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification note = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(title)
                .setContentText("Open Gowtham Admin to approve or deny")
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build();
        nm.notify(1, note);
    }
}
