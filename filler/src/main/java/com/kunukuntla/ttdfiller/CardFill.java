package com.kunukuntla.ttdfiller;

import android.accessibilityservice.AccessibilityService;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The TTD "Pay via new card" page filled from the card kept on this phone: Card number, Expiry
 * (MM/YY), CVV and Name on Card, all at once, then read back. A box that didn't take it is typed
 * another way (with spaces, digits only, a digit at a time - the way a person types). Proceed is
 * left for you. Nothing of the card goes into the report but its last 4 digits.
 */
final class CardFill {

    interface Listener {
        void finished(boolean ok, String report, String details);
    }

    private static final String ONE_BY_ONE = "\u0000one-by-one";
    private static final int ROUNDS = 4;

    private final AccessibilityService s;
    private final Card card;
    private final Listener out;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Map<String, Integer> way = new HashMap<>();
    private final Map<String, String> how = new LinkedHashMap<>();
    private boolean running, blurred;
    private long t0;

    CardFill(AccessibilityService s, Card card, Listener out) {
        this.s = s;
        this.card = card;
        this.out = out;
    }

    boolean running() {
        return running;
    }

    void cancel() {
        if (!running) return;
        running = false;
        h.removeCallbacksAndMessages(null);
        out.finished(false, "⏹ Card fill stopped", "");
    }

    void start(Form recent) {
        running = true;
        t0 = SystemClock.uptimeMillis();
        Form f = recent != null && recent.isCardPage() ? recent : Form.read(s);
        if (!f.isCardPage()) {
            end(false, "✗ No card boxes on this page (Card number, CVV …)", "");
            return;
        }
        for (Map.Entry<String, AccessibilityNodeInfo> e : f.card.entrySet()) {
            way.put(e.getKey(), 0);
            if (right(e.getKey(), e.getValue())) how.put(e.getKey(), "already right");
            else type(e.getKey(), e.getValue(), 0);
        }
        h.postDelayed(() -> check(1), 150);
    }

    // ---- what each box gets, and the ways to type it ----

    private String want(String key) {
        switch (key) {
            case "number":
                return card.number;
            case "expiry":
                return card.month + "/" + card.year;
            case "month":
                return card.month;
            case "year":
                return card.year;
            case "cvv":
                return card.cvv;
            default:
                return card.name;
        }
    }

    private String[] ways(String key) {
        switch (key) {
            case "number":
                return new String[]{card.number, spaced(card.number), ONE_BY_ONE};
            case "expiry":
                return new String[]{card.month + "/" + card.year, card.month + card.year, ONE_BY_ONE,
                        card.month + "/20" + card.year};
            case "year":
                return new String[]{card.year, "20" + card.year};
            case "month":
            case "cvv":
                return new String[]{want(key), ONE_BY_ONE};
            default:
                return new String[]{card.name, card.name.toUpperCase(Locale.ROOT), ONE_BY_ONE};
        }
    }

    private static String spaced(String n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n.length(); i++) {
            if (i > 0 && i % 4 == 0) b.append(' ');
            b.append(n.charAt(i));
        }
        return b.toString();
    }

    private void type(String key, AccessibilityNodeInfo n, int w) {
        String[] ws = ways(key);
        String v = ws[Math.min(w, ws.length - 1)];
        boolean took;
        if (ONE_BY_ONE.equals(v)) {
            // A digit (or letter) at a time, the way a person types: a box that formats itself
            // (spaces, the "/" in MM/YY) sees every key.
            String all = key.equals("expiry") ? card.month + card.year : want(key);
            took = true;
            for (int i = 1; i <= all.length() && took; i++) took = setText(n, all.substring(0, i));
            how.put(key, "typed one by one");
        } else {
            took = setText(n, v);
            how.put(key, w == 0 ? "typed" : "typed again (way " + (w + 1) + ")");
        }
        if (!took) how.put(key, "the page refused the text");
    }

    private static boolean setText(AccessibilityNodeInfo n, String v) {
        Bundle a = new Bundle();
        a.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, v);
        return n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, a);
    }

    /** The box shows what it should (a hidden CVV box: as many dots - or nothing to read, then taken as typed). */
    private boolean right(String key, AccessibilityNodeInfo n) {
        String v = Form.value(n);
        String d = Card.digits(v);
        switch (key) {
            case "number":
                return d.equals(card.number);
            case "expiry":
                return d.equals(card.month + card.year) || d.equals(card.month + "20" + card.year);
            case "month":
                return !d.isEmpty() && Integer.parseInt(d.length() > 4 ? d.substring(0, 4) : d) == Integer.parseInt(card.month);
            case "year":
                return d.endsWith(card.year) && (d.length() == 2 || d.equals("20" + card.year));
            case "cvv":
                if (d.equals(card.cvv)) return true;
                if (v.isEmpty()) return how.containsKey(key) && !how.get(key).startsWith("the page refused");
                return n.isPassword() && d.isEmpty() && v.length() == card.cvv.length();
            default:
                return Match.norm(v).equals(Match.norm(card.name));
        }
    }

    // ---- read back, typed again where the page didn't take it ----

    private void check(int round) {
        if (!running) return;
        Form f = Form.read(s);
        if (!f.isCardPage()) {
            end(false, "✗ The card page went away while filling", details());
            return;
        }
        List<String> bad = new ArrayList<>();
        for (Map.Entry<String, AccessibilityNodeInfo> e : f.card.entrySet()) {
            String k = e.getKey();
            if (right(k, e.getValue())) continue;
            bad.add(k);
            int w = (way.containsKey(k) ? way.get(k) : -1) + 1;
            if (round < ROUNDS && w < ways(k).length) {
                way.put(k, w);
                type(k, e.getValue(), w);
            }
        }
        if (!bad.isEmpty() && round < ROUNDS) {
            h.postDelayed(() -> check(round + 1), 200);
            return;
        }
        finish(f, bad);
    }

    private void finish(Form f, List<String> bad) {
        if (!running) return;
        boolean ready = enabled(f.proceedButton);
        if (bad.isEmpty() && !ready && f.proceedButton != null && !blurred) {
            // Every box right but Proceed still grey: some pages check a box only when you leave
            // it - so each one is stepped into and out of, and Proceed looked at again.
            blurred = true;
            AccessibilityNodeInfo last = null;
            for (AccessibilityNodeInfo n : f.card.values()) {
                n.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                last = n;
            }
            if (last != null) last.performAction(AccessibilityNodeInfo.ACTION_CLEAR_FOCUS);
            h.postDelayed(() -> {
                if (!running) return;
                Form again = Form.read(s);
                List<String> still = new ArrayList<>();
                for (Map.Entry<String, AccessibilityNodeInfo> e : again.card.entrySet()) {
                    if (!right(e.getKey(), e.getValue())) still.add(e.getKey());
                }
                finish(again, still);
            }, 250);
            return;
        }
        String secs = String.format(Locale.ROOT, "%.2f s", (SystemClock.uptimeMillis() - t0) / 1000.0);
        String tail = card.number.substring(card.number.length() - 4);
        int boxes = f.card.size();
        if (bad.isEmpty()) {
            end(true, "✅ 💳 Card •••• " + tail + " filled in " + secs
                    + (ready ? "\n➡ Press Proceed" : f.proceedButton == null ? "\n➡ Press Proceed" : "\n⚠ Proceed is still grey - look at the boxes"), details());
            return;
        }
        StringBuilder r = new StringBuilder("⚠ 💳 Card: " + (boxes - bad.size()) + " of " + boxes + " boxes right in " + secs);
        for (String k : bad) r.append("\n✗ ").append(name(k)).append(": ").append(what(k, f.card.get(k)));
        end(false, r.toString(), details());
    }

    private static boolean enabled(AccessibilityNodeInfo b) {
        if (b == null) return false;
        try {
            b.refresh();
        } catch (RuntimeException ignored) {
        }
        return b.isEnabled();
    }

    /** What a wrong box shows - for the number and CVV only how many digits, never the digits. */
    private String what(String key, AccessibilityNodeInfo n) {
        String v = n == null ? "" : Form.value(n);
        if (v.isEmpty()) return "still empty" + (how.containsKey(key) ? " (" + how.get(key) + ")" : "");
        int d = Card.digits(v).length();
        switch (key) {
            case "number":
                return "shows " + d + " of " + card.number.length() + " digits";
            case "cvv":
                return "shows " + v.length() + " of " + card.cvv.length() + " characters";
            case "name":
                return "shows \"" + v + "\"";
            default:
                return "shows \"" + v + "\" (wants " + want(key) + ")";
        }
    }

    private static String name(String key) {
        switch (key) {
            case "number":
                return "Card number";
            case "expiry":
                return "Expiry";
            case "month":
                return "Expiry month";
            case "year":
                return "Expiry year";
            case "cvv":
                return "CVV";
            default:
                return "Name on card";
        }
    }

    private String details() {
        StringBuilder b = new StringBuilder("Card fill:");
        for (Map.Entry<String, String> e : how.entrySet()) b.append("\n  ").append(name(e.getKey())).append(": ").append(e.getValue());
        if (blurred) b.append("\n  stepped through the boxes (Proceed was grey)");
        return b.toString();
    }

    private void end(boolean ok, String report, String details) {
        running = false;
        h.removeCallbacksAndMessages(null);
        out.finished(ok, report, details);
    }
}
