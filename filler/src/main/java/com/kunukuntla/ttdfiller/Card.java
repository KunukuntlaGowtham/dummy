package com.kunukuntla.ttdfiller;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Calendar;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Your payment card, kept only on this phone - never sent anywhere - for the TTD "Pay via new
 * card" page. It is locked with a key in the phone's own keystore: the file holds only scrambled
 * bytes, and the key never leaves this phone (a backup or another phone can't open it). 🗑
 * deletes the card and its key.
 */
final class Card {

    private static final String KEY = "ttdfiller.card";
    private static final String FILE = "card";

    final String number, month, year, cvv, name;

    private Card(String number, String month, String year, String cvv, String name) {
        this.number = number;
        this.month = month;
        this.year = year;
        this.cvv = cvv;
        this.name = name;
    }

    /** "MM/YY". */
    String expiry() {
        return month + "/" + year;
    }

    /** "VISA •••• 1234 · 12/28" - all that is ever shown of it. */
    String masked() {
        return brand(number) + " •••• " + number.substring(number.length() - 4) + " · " + expiry();
    }

    static String brand(String n) {
        if (n.startsWith("4")) return "VISA";
        if (n.matches("^(5[1-5]|2[2-7]).*")) return "Mastercard";
        if (n.matches("^3[47].*")) return "Amex";
        if (n.matches("^(60|65|81|82|508|353|356).*")) return "RuPay";
        return "Card";
    }

    // ---- checking what was typed ----

    static String digits(String s) {
        return s == null ? "" : s.replaceAll("\\D", "");
    }

    /** A card from what was typed, or the reason it can't be one ({@code why[0]}). */
    static Card from(String number, String expiry, String cvv, String name, String[] why) {
        String n = digits(number), c = digits(cvv), e = digits(expiry);
        String nm = name == null ? "" : name.replaceAll("\\s+", " ").trim();
        if (n.length() < 12 || n.length() > 19) return fail(why, "Card number: 12 to 19 digits");
        if (!luhn(n)) return fail(why, "Card number looks wrong (a digit is off) - check it");
        if (e.length() == 6) e = e.substring(0, 2) + e.substring(4); // MM/YYYY
        if (e.length() == 3) e = "0" + e;                                 // M/YY
        if (e.length() != 4) return fail(why, "Expiry: month and year, like 08/29");
        int m = Integer.parseInt(e.substring(0, 2)), y = Integer.parseInt(e.substring(2));
        if (m < 1 || m > 12) return fail(why, "Expiry: the month is 01 to 12");
        Calendar now = Calendar.getInstance();
        int yy = now.get(Calendar.YEAR) % 100, mm = now.get(Calendar.MONTH) + 1;
        if (y < yy || y == yy && m < mm) return fail(why, "Expiry: that card has ended (" + e.substring(0, 2) + "/" + e.substring(2) + ")");
        if (c.length() < 3 || c.length() > 4) return fail(why, "CVV: 3 or 4 digits (the back of the card)");
        if (nm.length() < 2) return fail(why, "Name on card: as printed on the card");
        return new Card(n, e.substring(0, 2), e.substring(2), c, nm);
    }

    private static Card fail(String[] why, String w) {
        if (why != null && why.length > 0) why[0] = w;
        return null;
    }

    static boolean luhn(String n) {
        int sum = 0;
        boolean dbl = false;
        for (int i = n.length() - 1; i >= 0; i--) {
            int d = n.charAt(i) - '0';
            if (dbl) {
                d *= 2;
                if (d > 9) d -= 9;
            }
            sum += d;
            dbl = !dbl;
        }
        return sum % 10 == 0;
    }

    // ---- kept on the phone, locked ----

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static boolean has(Context c) {
        return !prefs(c).getString("blob", "").isEmpty();
    }

    /** "VISA •••• 1234 · 12/28" without opening the card (kept beside it, nothing secret). */
    static String label(Context c) {
        return prefs(c).getString("label", "");
    }

    static long savedAt(Context c) {
        return prefs(c).getLong("at", 0);
    }

    /** "" when saved, else what went wrong. */
    static String save(Context c, Card card) {
        try {
            JSONObject j = new JSONObject().put("n", card.number).put("m", card.month).put("y", card.year)
                    .put("c", card.cvv).put("h", card.name);
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.ENCRYPT_MODE, key(true));
            byte[] out = ci.doFinal(j.toString().getBytes(StandardCharsets.UTF_8));
            String blob = Base64.encodeToString(ci.getIV(), Base64.NO_WRAP) + ":" + Base64.encodeToString(out, Base64.NO_WRAP);
            prefs(c).edit().putString("blob", blob).putString("label", card.masked())
                    .putLong("at", System.currentTimeMillis()).commit();
            return "";
        } catch (Exception e) {
            return "Couldn't lock the card on this phone: " + Supa.message(e);
        }
    }

    /** The card, opened; null when none is kept (or it can't be opened here - then it is deleted). */
    static Card load(Context c) {
        String blob = prefs(c).getString("blob", "");
        if (blob.isEmpty()) return null;
        try {
            String[] parts = blob.split(":", 2);
            SecretKey k = key(false);
            if (k == null || parts.length != 2) throw new IllegalStateException("no key");
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
            JSONObject j = new JSONObject(new String(ci.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), StandardCharsets.UTF_8));
            return new Card(j.optString("n"), j.optString("m"), j.optString("y"), j.optString("c"), j.optString("h"));
        } catch (Exception e) {
            clear(c); // its key is gone (a restored backup, a new phone): nothing to open any more
            return null;
        }
    }

    /** The card and its key deleted from this phone. */
    static void clear(Context c) {
        prefs(c).edit().clear().commit();
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (ks.containsAlias(KEY)) ks.deleteEntry(KEY);
        } catch (Exception ignored) {
        }
    }

    private static SecretKey key(boolean make) throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(KEY)) {
            KeyStore.Entry e = ks.getEntry(KEY, null);
            if (e instanceof KeyStore.SecretKeyEntry) return ((KeyStore.SecretKeyEntry) e).getSecretKey();
        }
        if (!make) return null;
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return g.generateKey();
    }
}
