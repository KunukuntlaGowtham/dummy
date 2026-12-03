package com.kunukuntla.a11yinspector;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * The app screen's look, in one place: a palette that follows the phone's light or dark mode,
 * and the pieces every screen is built from - grouped cards with titled sections, rows with an
 * icon, switches, a segmented control, a pick-one list and buttons. (The round buttons over the
 * TTD page keep their own look: {@link Glass}.)
 */
final class Ui {

    final Context c;
    final boolean dark;
    final float density;

    /** The page behind the cards, the cards, the thin lines between rows. */
    final int bg, card, line;
    /** Main text, secondary text. */
    final int text, text2;
    /** The accent (indigo, as the app always had), its soft tint, and the boxes you type in. */
    final int accent, accentSoft, field;
    final int green, red, orange;
    /** The header's wash: dark indigo to blue. */
    final int[] wash;

    Ui(Context c) {
        this.c = c;
        dark = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        density = c.getResources().getDisplayMetrics().density;
        bg = dark ? 0xFF000000 : 0xFFF2F2F7;
        card = dark ? 0xFF1C1C1E : 0xFFFFFFFF;
        line = dark ? 0xFF38383A : 0xFFE3E3E8;
        text = dark ? 0xFFF5F5F7 : 0xFF1C1C1E;
        text2 = dark ? 0xFF98989F : 0xFF6C6C70;
        accent = dark ? 0xFF8E8CFF : Glass.ACCENT;
        accentSoft = dark ? 0x338E8CFF : 0x165856D6;
        field = dark ? 0xFF2C2C2E : 0xFFF2F2F7;
        green = dark ? 0xFF30D158 : 0xFF248A3D;
        red = dark ? 0xFFFF453A : 0xFFD70015;
        orange = dark ? 0xFFFF9F0A : 0xFFC93400;
        wash = dark ? new int[] {0xFF17134A, 0xFF2B2878, 0xFF1A3F6E}
                : new int[] {0xFF3A2FA8, 0xFF5856D6, 0xFF3D8BD9};
    }

    int dp(float v) {
        return Math.round(v * density);
    }

    // ---- text ----------------------------------------------------------------------------

    TextView text(String s, float sp, int colour, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(colour);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(dp(2), 1f);
        return t;
    }

    /** A paragraph inside a card. */
    TextView body(String s) {
        TextView t = text(s, 14, text2, false);
        t.setPadding(0, dp(2), 0, dp(2));
        return t;
    }

    // ---- shapes --------------------------------------------------------------------------

    GradientDrawable round(int colour, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(colour);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    /** {@code content} that ripples when pressed (clipped to the same rounded shape). */
    Drawable pressable(int colour, float radiusDp) {
        int ripple = dark ? 0x33FFFFFF : 0x1F000000;
        return new RippleDrawable(ColorStateList.valueOf(ripple), round(colour, radiusDp), round(Color.WHITE, radiusDp));
    }

    /** Only a ripple when pressed, nothing drawn at rest (a row inside a rounded card keeps the card's corners). */
    Drawable rippleOnly() {
        int ripple = dark ? 0x33FFFFFF : 0x1F000000;
        return new RippleDrawable(ColorStateList.valueOf(ripple), null, new android.graphics.drawable.ColorDrawable(Color.WHITE));
    }

    // ---- cards and sections --------------------------------------------------------------

    /** A section: a small grey title over a rounded card holding {@code rows} (thin lines between them). */
    LinearLayout group(String title, View... rows) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        if (title != null) {
            TextView t = text(title.toUpperCase(java.util.Locale.ROOT), 12.5f, text2, true);
            t.setLetterSpacing(0.04f);
            t.setPadding(dp(32), dp(18), dp(24), dp(7));
            box.addView(t);
        }
        LinearLayout card = cardBox();
        boolean first = true;
        for (View r : rows) {
            if (r == null) continue;
            if (!first) card.addView(hairline(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.6f))));
            card.addView(r);
            first = false;
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(16), 0, dp(16), 0);
        box.addView(card, lp);
        return box;
    }

    /** A note under a section's card (small, grey). */
    TextView footnote(String s) {
        TextView t = text(s, 12.5f, text2, false);
        t.setPadding(dp(32), dp(6), dp(28), 0);
        return t;
    }

    LinearLayout cardBox() {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = round(this.card, 16);
        if (!dark) g.setStroke(Math.max(1, dp(0.6f)), 0x14000000);
        card.setBackground(g);
        card.setClipToOutline(true);
        return card;
    }

    View hairline() {
        View v = new View(c);
        v.setBackgroundColor(line);
        return v;
    }

    /** Free content inside a card (padded like a row). */
    LinearLayout pad(View... views) {
        LinearLayout p = new LinearLayout(c);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(16), dp(12), dp(16), dp(14));
        for (View v : views) if (v != null) p.addView(v);
        return p;
    }

    // ---- rows ----------------------------------------------------------------------------

    /** The small rounded square with an emoji, coloured like iOS's settings icons. */
    TextView icon(String emoji, int colour) {
        TextView i = new TextView(c);
        i.setText(emoji);
        i.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        i.setGravity(Gravity.CENTER);
        i.setTextColor(Color.WHITE);
        i.setBackground(round(colour | 0xFF000000, 8));
        return i;
    }

    /**
     * A row: icon, title (and a line under it), and something at the end (a switch, a value,
     * a chevron). {@code onTap} makes the whole row pressable.
     */
    LinearLayout row(String emoji, int iconColour, String title, String sub, View end, View.OnClickListener onTap) {
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(52));
        r.setPadding(dp(14), dp(10), dp(14), dp(10));
        if (emoji != null) {
            TextView ic = icon(emoji, iconColour);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(30), dp(30));
            ilp.rightMargin = dp(12);
            r.addView(ic, ilp);
        }
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(title, 16, text, false);
        words.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView s = text(sub, 13, text2, false);
            s.setPadding(0, dp(1), 0, 0);
            words.addView(s);
        }
        r.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (end != null) {
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            elp.leftMargin = dp(10);
            r.addView(end, elp);
        }
        if (onTap != null) {
            r.setBackground(rippleOnly());
            r.setOnClickListener(onTap);
        }
        return r;
    }

    /** "›" at a row's end (it opens something). */
    TextView chevron() {
        return text("›", 22, dark ? 0xFF5A5A5F : 0xFFC4C4C7, false);
    }

    /** A value at a row's end ("Fastest", "On"). */
    TextView value(String s) {
        return text(s, 15, text2, false);
    }

    /**
     * An iOS-like switch: a solid rounded track (the accent when on, grey when off) and a white
     * knob - not Android's see-through track, which looks off even when on.
     */
    Switch toggle(boolean on) {
        Switch s = new Switch(c);
        s.setShowText(false);
        int[][] states = {{android.R.attr.state_checked}, {}};
        GradientDrawable track = new GradientDrawable();
        track.setCornerRadius(dp(14));
        track.setColor(new ColorStateList(states, new int[] {accent, dark ? 0xFF39393D : 0xFFE3E3E8}));
        track.setSize(dp(48), dp(28));
        GradientDrawable knob = new GradientDrawable();
        knob.setShape(GradientDrawable.OVAL);
        knob.setColor(Color.WHITE);
        knob.setStroke(Math.max(1, dp(0.5f)), 0x26000000);
        knob.setSize(dp(24), dp(24));
        s.setTrackDrawable(track);
        s.setThumbDrawable(new android.graphics.drawable.InsetDrawable(knob, dp(2)));
        s.setThumbTintList(null);
        s.setTrackTintList(null);
        s.setChecked(on);
        return s;
    }

    /** A row with a switch for the setting {@code key} (the whole row toggles it). */
    LinearLayout switchRow(SharedPreferences sp, String key, boolean byDefault, String emoji, int iconColour,
                           String title, String sub) {
        Switch s = toggle(sp.getBoolean(key, byDefault));
        s.setContentDescription(title);
        s.setOnCheckedChangeListener((v, on) -> sp.edit().putBoolean(key, on).apply());
        LinearLayout r = row(emoji, iconColour, title, sub, s, v -> s.toggle());
        return r;
    }

    /**
     * Options side by side, one chosen (Fastest | Fast | Medium | Slow). {@code pick} gets the
     * index tapped.
     */
    LinearLayout segmented(String[] names, int chosen, IntConsumer pick) {
        LinearLayout seg = new LinearLayout(c);
        seg.setPadding(dp(2), dp(2), dp(2), dp(2));
        seg.setBackground(round(dark ? 0xFF2C2C2E : 0xFFE9E9EE, 10));
        List<TextView> parts = new ArrayList<>();
        int[] at = {chosen};
        Runnable paint = () -> {
            for (int i = 0; i < parts.size(); i++) {
                TextView p = parts.get(i);
                boolean on = i == at[0];
                p.setTextColor(on ? text : text2);
                p.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                if (on) {
                    GradientDrawable g = round(dark ? 0xFF636366 : Color.WHITE, 8);
                    if (!dark) g.setStroke(Math.max(1, dp(0.5f)), 0x1A000000);
                    p.setBackground(g);
                } else {
                    p.setBackground(null);
                }
                p.setContentDescription(names[i] + (on ? ", chosen" : ""));
            }
        };
        for (int i = 0; i < names.length; i++) {
            int k = i;
            TextView p = text(names[i], 13.5f, text2, false);
            p.setGravity(Gravity.CENTER);
            p.setSingleLine(true);
            p.setPadding(dp(4), dp(7), dp(4), dp(7));
            p.setOnClickListener(v -> {
                at[0] = k;
                paint.run();
                pick.accept(k);
            });
            parts.add(p);
            seg.addView(p, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        paint.run();
        return seg;
    }

    /** One of several rows to pick (a ✓ at the chosen one); {@code pick} gets the index tapped. */
    List<View> pickList(String[] names, int chosen, IntConsumer pick) {
        List<View> rows = new ArrayList<>();
        List<TextView> ticks = new ArrayList<>();
        int[] at = {chosen};
        for (int i = 0; i < names.length; i++) {
            int k = i;
            TextView tick = text("✓", 17, accent, true);
            ticks.add(tick);
            LinearLayout r = row(null, 0, names[i], null, tick, null);
            r.setMinimumHeight(dp(46));
            r.setBackground(rippleOnly());
            r.setOnClickListener(v -> {
                at[0] = k;
                for (int j = 0; j < ticks.size(); j++) ticks.get(j).setVisibility(j == at[0] ? View.VISIBLE : View.INVISIBLE);
                pick.accept(k);
            });
            r.setContentDescription(names[i]);
            rows.add(r);
        }
        for (int j = 0; j < ticks.size(); j++) ticks.get(j).setVisibility(j == at[0] ? View.VISIBLE : View.INVISIBLE);
        return rows;
    }

    // ---- buttons -------------------------------------------------------------------------

    /** The main action: accent fill, white bold text, full width. */
    TextView primary(String label) {
        TextView b = text(label, 16, Color.WHITE, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(16), dp(14), dp(16), dp(14));
        b.setBackground(pressable(accent, 14));
        return b;
    }

    /** A softer action: tinted fill, accent text. */
    TextView tonal(String label) {
        TextView b = text(label, 14.5f, accent, true);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setPadding(dp(14), dp(10), dp(14), dp(10));
        b.setBackground(pressable(dark ? 0xFF2C2C2E : 0xFFEEEDFB, 12));
        return b;
    }

    /** A red action (Sign out, Clear list). */
    TextView destructive(String label) {
        TextView b = tonal(label);
        b.setTextColor(red);
        b.setBackground(pressable(dark ? 0xFF3A1D1D : 0xFFFDECEC, 12));
        return b;
    }

    /** Buttons side by side, sharing the width. */
    LinearLayout buttonRow(View... buttons) {
        LinearLayout r = new LinearLayout(c);
        for (int i = 0; i < buttons.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) lp.leftMargin = dp(10);
            r.addView(buttons[i], lp);
        }
        return r;
    }

    /** A small rounded label (status in the header, "Shown" under a button). */
    TextView chip(String s, int fill, int colour) {
        TextView t = text(s, 13, colour, true);
        t.setSingleLine(true);
        t.setPadding(dp(11), dp(6), dp(11), dp(6));
        t.setBackground(round(fill, 14));
        return t;
    }
}
