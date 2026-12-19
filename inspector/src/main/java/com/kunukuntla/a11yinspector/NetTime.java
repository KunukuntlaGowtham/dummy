package com.kunukuntla.a11yinspector;

import android.os.SystemClock;

import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * The true time, the same on every phone: read from internet time servers (Google, Cloudflare,
 * pool.ntp.org - accurate to a few hundredths of a second), whatever the phone's own clock says.
 * Kept against the phone's running time (not its clock), so changing the phone's time doesn't
 * move it; checked again every 10 minutes.
 *
 * <p>An answer is used only when it can be trusted: a real server's answer to this very question
 * (not a "slow down" / "not synchronised" reply, whose times are empty or wrong), agreeing with
 * the other servers' answers. Where the time servers can't be reached (some Wi-Fi blocks them),
 * the time is read from Google's web answer instead (its Date line, to about a tenth of a second).
 */
final class NetTime {

    private static final String[] SERVERS = {"time.google.com", "time.cloudflare.com", "pool.ntp.org"};
    /** How many times each server is asked (pool.ntp.org once: it refuses quick repeats). */
    private static final int[] ASKS = {3, 3, 1};
    /** Web answers with a Date line, when the time servers can't be reached. */
    private static final String[] WEB = {"https://www.google.com/generate_204",
            "https://connectivitycheck.gstatic.com/generate_204"};
    private static final long RECHECK_MS = 10 * 60 * 1000;
    /** After a check that reached nothing: tried again this much later (not ten times a second). */
    private static final long RETRY_MS = 30 * 1000;
    /** No true time is before 2024: an answer saying so is broken. */
    static final long MIN_PLAUSIBLE = 1_704_067_200_000L;

    /** {the true time (ms since 1970), the phone's running time then} - one object, never half-updated. */
    private static volatile long[] fix;
    private static volatile String source = "";
    private static volatile boolean checking;
    /** The phone's running time when the last check reached nothing (0 = it didn't fail). */
    private static volatile long failedAt;

    private NetTime() {
    }

    static boolean synced() {
        return fix != null;
    }

    /** The true time now (ms since 1970); the phone's own clock until the first check works. */
    static long now() {
        long[] f = fix;
        if (f == null) return System.currentTimeMillis();
        return f[0] + (SystemClock.elapsedRealtime() - f[1]);
    }

    /** The phone's own clock minus the true time, now (+ = the phone is ahead; 0 before the first check). */
    static long phoneAheadMs() {
        return synced() ? System.currentTimeMillis() - now() : 0;
    }

    /** Where the time came from, and how exact it is ("time.google.com ±12 ms"). */
    static String source() {
        return source;
    }

    static long checkedAgoMs() {
        long[] f = fix;
        return f == null ? -1 : SystemClock.elapsedRealtime() - f[1];
    }

    /** Checks the time in the background when it was never checked, or 10 minutes ago. */
    static void checkIfDue() {
        if (checking) return;
        long el = SystemClock.elapsedRealtime();
        long[] f = fix;
        if (f != null && el - f[1] < RECHECK_MS) return;
        if (failedAt != 0 && el - failedAt < RETRY_MS) return;
        checking = true;
        new Thread(() -> {
            try {
                boolean ok = fromServers() || fromWeb();
                failedAt = ok ? 0 : Math.max(1, SystemClock.elapsedRealtime());
            } finally {
                checking = false;
            }
        }, "net-time").start();
    }

    private static void keep(long trueAt, long atElapsed, String from) {
        source = from;
        fix = new long[] {trueAt, atElapsed};
    }

    // ---- the time servers (NTP) -------------------------------------------------------------

    /** Every server asked; the answer that agrees with the most others (then the quickest) is kept. */
    private static boolean fromServers() {
        List<long[]> all = new ArrayList<>();
        List<String> from = new ArrayList<>();
        for (int k = 0; k < SERVERS.length; k++) {
            for (int i = 0; i < ASKS[k]; i++) {
                if (i > 0) pause(250);
                long[] s = ask(SERVERS[k]);
                if (s == null) continue;
                all.add(s);
                from.add(SERVERS[k]);
            }
        }
        long[] best = pick(all);
        if (best == null) return false;
        keep(best[0], best[1], from.get(all.indexOf(best)) + " ±" + Math.max(1, best[2] / 2) + " ms");
        return true;
    }

    private static long[] ask(String host) {
        try (DatagramSocket s = new DatagramSocket()) {
            s.setSoTimeout(1500);
            InetAddress addr = InetAddress.getByName(host);
            byte[] q = new byte[48];
            q[0] = 0x1B; // version 3, client
            // Our send time: the server sends it back, which shows the answer is to this question.
            writeTime(q, 40, System.currentTimeMillis());
            long sendEl = SystemClock.elapsedRealtime();
            s.send(new DatagramPacket(q, q.length, addr, 123));
            DatagramPacket in = new DatagramPacket(new byte[48], 48);
            s.receive(in);
            long recvEl = SystemClock.elapsedRealtime();
            return sample(in.getData(), in.getLength(), q, sendEl, recvEl);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * A server's answer {@code r} to the question {@code q} (sent at running time {@code sendEl},
     * answered at {@code recvEl}) as {the true time at the answer, recvEl, the round trip} - or
     * null when it can't be trusted: not a server's answer, the server not synchronised, a
     * "kiss-o'-death" (slow down / refused: its times are empty), not the answer to this question,
     * or a time that can't be right.
     */
    static long[] sample(byte[] r, int len, byte[] q, long sendEl, long recvEl) {
        if (r == null || len < 48) return null;
        int leap = (r[0] >> 6) & 3, mode = r[0] & 7, stratum = r[1] & 0xFF;
        if (leap == 3 || mode != 4 || stratum < 1 || stratum > 15) return null;
        for (int i = 0; i < 8; i++) if (r[24 + i] != q[40 + i]) return null;
        if (zero(r, 32) || zero(r, 40)) return null;
        long serverRecv = readTime(r, 32), serverSend = readTime(r, 40);
        long held = serverSend - serverRecv;
        long rtt = (recvEl - sendEl) - held;
        if (held < 0 || held > 1000 || rtt < 0 || rtt > 3000) return null;
        // The server's send time plus half the way back = the true time at our receive.
        long trueAtRecv = serverSend + rtt / 2;
        if (trueAtRecv < MIN_PLAUSIBLE) return null;
        return new long[] {trueAtRecv, recvEl, rtt};
    }

    /**
     * The answer to keep: the one that agrees (within a second) with the most others - a single
     * wrong server is outvoted - and among those the quickest (the most exact). Null for none.
     */
    static long[] pick(List<long[]> samples) {
        long[] best = null;
        int bestAgree = -1;
        for (long[] a : samples) {
            int agree = 0;
            for (long[] b : samples) if (Math.abs((a[0] - a[1]) - (b[0] - b[1])) <= 1000) agree++;
            if (agree > bestAgree || (agree == bestAgree && a[2] < best[2])) {
                best = a;
                bestAgree = agree;
            }
        }
        return best;
    }

    // ---- Google's web answer (when the time servers can't be reached) -------------------------

    private static boolean fromWeb() {
        for (String url : WEB) {
            List<long[]> asks = new ArrayList<>();
            long start = SystemClock.elapsedRealtime();
            // Asked again and again (a little over 1/8 s apart) for about 2.5 s: where its whole
            // second turns over places the true time to about a tenth of a second.
            while (asks.size() < 24 && SystemClock.elapsedRealtime() - start < 2600) {
                long s = SystemClock.elapsedRealtime();
                long date = dateOf(url);
                long r = SystemClock.elapsedRealtime();
                if (date <= 0) {
                    if (asks.isEmpty()) break; // not reachable: the next address
                    pause(137); // not again at once
                    continue;
                }
                asks.add(new long[] {s, r, date});
                pause(137);
            }
            long[] w = webFix(asks);
            if (w == null) continue;
            long el = SystemClock.elapsedRealtime();
            keep(w[0] + el, el, url.replaceAll("^https://([^/]+)/.*$", "$1") + " (web) ±" + Math.max(1, w[1]) + " ms");
            return true;
        }
        return false;
    }

    /**
     * Web answers {asked at, answered at (running time), their Date line (whole seconds, ms since
     * 1970)} as {the true time minus the running time, ± how exact} - or null when there are too
     * few, they disagree, or the time can't be right. Each answer's Date was written somewhere
     * between the ask and the answer, in the second it names: together they narrow it down.
     */
    static long[] webFix(List<long[]> asks) {
        if (asks.size() < 4) return null;
        long lo = Long.MIN_VALUE, hi = Long.MAX_VALUE;
        for (long[] a : asks) {
            if (a[1] - a[0] > 1500) continue; // a slow answer narrows nothing
            lo = Math.max(lo, a[2] - a[1]);
            hi = Math.min(hi, a[2] + 1000 - a[0]);
        }
        if (lo == Long.MIN_VALUE || lo >= hi || hi - lo > 900) return null; // worse than ±0.45 s: not kept
        long base = lo + (hi - lo) / 2;
        long newest = asks.get(asks.size() - 1)[1];
        if (base + newest < MIN_PLAUSIBLE) return null;
        return new long[] {base, (hi - lo) / 2};
    }

    /** The answer's Date line (ms since 1970, whole seconds), or -1. The connection is kept for the next ask. */
    private static long dateOf(String url) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(3000);
            c.setReadTimeout(3000);
            c.setUseCaches(false);
            c.setInstanceFollowRedirects(false);
            int code = c.getResponseCode();
            long date = c.getHeaderFieldDate("Date", -1);
            try (InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream()) {
                if (in != null) while (in.read() != -1) {
                    // read to the end: the connection is reused
                }
            } catch (Exception ignored) {
            }
            // Only Google's own "no content" answer: a Wi-Fi login page's clock can be anything.
            return code == 204 ? date : -1;
        } catch (Exception e) {
            return -1;
        }
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // NTP time: seconds since 1900 (32 bits) and a fraction of a second (32 bits).
    private static final long OFFSET_1900 = 2208988800L;

    static long readTime(byte[] b, int at) {
        long sec = ((b[at] & 0xFFL) << 24) | ((b[at + 1] & 0xFFL) << 16) | ((b[at + 2] & 0xFFL) << 8) | (b[at + 3] & 0xFFL);
        long frac = ((b[at + 4] & 0xFFL) << 24) | ((b[at + 5] & 0xFFL) << 16) | ((b[at + 6] & 0xFFL) << 8) | (b[at + 7] & 0xFFL);
        return (sec - OFFSET_1900) * 1000 + ((frac * 1000L + (1L << 31)) >>> 32); // to the nearest ms
    }

    static void writeTime(byte[] b, int at, long ms) {
        long sec = ms / 1000 + OFFSET_1900;
        long frac = ((ms % 1000) << 32) / 1000;
        for (int i = 0; i < 4; i++) b[at + i] = (byte) (sec >>> (24 - 8 * i));
        for (int i = 0; i < 4; i++) b[at + 4 + i] = (byte) (frac >>> (24 - 8 * i));
    }

    private static boolean zero(byte[] b, int at) {
        for (int i = 0; i < 8; i++) if (b[at + i] != 0) return false;
        return true;
    }
}
