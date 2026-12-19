package com.kunukuntla.a11yinspector;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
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
 * The app screen's look, in one place, in the colour theme chosen ({@link Theme}: Temple Gold -
 * black and saffron gold - unless another is picked): dark (or, in Sandal Light, cream) pages,
 * softly lit cards with big round corners, accent pills and switches, and a raised accent card
 * for what matters most. The pieces every screen is built from: titled card sections, rows with
 * a round icon, switches, a segmented control, a pick-one list and pill buttons. (The round
 * buttons over the TTD page keep their own look: {@link Glass}.)
 */
final class Ui {

    final Context c;
    /** The colour theme chosen (⚙ Settings → 🎨 Colour theme). */
    final Theme th;
    /** A dark screen (all but Sandal Light). */
    final boolean dark;
    final float density;

    /** The page behind the cards, the cards, the thin lines between rows. */
    final int bg, card, line;
    /** Main text, secondary text. */
    final int text, text2;
    /** The accent for words and thin lines, its soft tint (a chosen tile's fill), and the boxes you type in. */
    final int accent, accentSoft, field;
    final int green, red, orange;
    /**
     * The accent as a fill ("gold" in Temple Gold): its light top, middle and deep bottom
     * (gradients), the layer under a raised accent card, and letters on it.
     */
    final int goldLight, goldMid, goldDeep, goldUnder, onGold;
    /** The page's wash: the page, a breath lighter in the middle, the page. */
    final int[] wash;

    Ui(Context c) {
        this.c = c;
        density = c.getResources().getDisplayMetrics().density;
        th = Theme.of(c);
        dark = th.dark;
        bg = th.bg;
        card = th.card;
        line = th.line;
        text = th.text;
        text2 = th.text2;
        accent = th.accentText();
        accentSoft = th.accentAt(0x24);
        field = th.field;
        green = th.green;
        red = th.red;
        orange = th.orange;
        goldLight = th.accentLight;
        goldMid = th.accent;
        goldDeep = th.accentDeep;
        goldUnder = th.accentUnder;
        onGold = th.onAccent;
        wash = new int[] {th.bg, th.washMid, th.bg};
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

    /** A big, heavy title ("Gowtham", "Ready to book"). */
    TextView display(String s, float sp, int colour) {
        TextView t = text(s, sp, colour, false);
        t.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        t.setLetterSpacing(-0.01f);
        t.setLineSpacing(0, 1f);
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

    /** A vertical accent ("gold") gradient, rounded. */
    GradientDrawable gold(float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {goldLight, goldMid, goldDeep});
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    /**
     * A raised card: {@code top} sitting on a deeper layer that shows {@code liftDp} below it -
     * the stacked, lifted look of the gold card.
     */
    LayerDrawable slab(Drawable top, int under, float radiusDp, float liftDp) {
        // A soft light across its top-left: the raised, glossy look.
        GradientDrawable shine = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0x47FFFFFF, 0x0DFFFFFF, 0x00FFFFFF});
        shine.setCornerRadius(dp(radiusDp));
        LayerDrawable l = new LayerDrawable(new Drawable[] {round(under, radiusDp), top, shine});
        int lift = dp(liftDp);
        l.setLayerInset(0, dp(10), lift, dp(10), 0);
        l.setLayerInset(1, 0, 0, 0, lift);
        l.setLayerInset(2, 0, 0, 0, lift);
        return l;
    }

    /** Pressing it shrinks it a little (and lets go springs back): buttons that feel pressed. */
    <T extends View> T pressScale(T v) {
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start();
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    view.animate().scaleX(1f).scaleY(1f).setDuration(160)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(2f)).start();
                    break;
                default:
                    break;
            }
            return false; // the tap itself still goes through
        });
        return v;
    }

    /** {@code content} that ripples when pressed (clipped to the same rounded shape). */
    Drawable pressable(int colour, float radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(th.accentAt(0x33)), round(colour, radiusDp), round(Color.WHITE, radiusDp));
    }

    /** {@code d} that ripples when pressed. */
    Drawable pressable(Drawable d, float radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), d, round(Color.WHITE, radiusDp));
    }

    /** Only a ripple when pressed, nothing drawn at rest (a row inside a rounded card keeps the card's corners). */
    Drawable rippleOnly() {
        return new RippleDrawable(ColorStateList.valueOf(th.accentAt(0x26)), null, new android.graphics.drawable.ColorDrawable(Color.WHITE));
    }

    // ---- cards and sections --------------------------------------------------------------

    /**
     * A section: a small gold lotus, its gold title and a gold line fading out after it, over a
     * rounded dark card holding {@code rows} (thin lines between them).
     */
    LinearLayout group(String title, View... rows) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        if (title != null) {
            LinearLayout head = new LinearLayout(c);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setPadding(dp(27), dp(20), dp(24), dp(8));
            head.addView(new Ornament.Lotus(c), new LinearLayout.LayoutParams(dp(13), dp(13)));
            TextView t = text(title.toUpperCase(java.util.Locale.ROOT), 12, accent, true);
            t.setLetterSpacing(0.1f);
            t.setPadding(dp(7), 0, dp(10), 0);
            head.addView(t);
            View rule = new View(c);
            rule.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] {Theme.a(0x73, accent), Theme.a(0, accent)}));
            head.addView(rule, new LinearLayout.LayoutParams(0, Math.max(1, dp(1)), 1));
            box.addView(head);
        }
        LinearLayout card = cardBox();
        boolean first = true;
        for (View r : rows) {
            if (r == null) continue;
            if (!first) {
                LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.6f)));
                hl.setMargins(dp(62), 0, dp(14), 0);
                card.addView(hairline(), hl);
            }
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
        t.setPadding(dp(30), dp(8), dp(28), 0);
        return t;
    }

    /** A dark card: big round corners, a thin gold edge lit from above. */
    LinearLayout cardBox() {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(edged(th.cardTop, th.cardBottom, 22));
        card.setClipToOutline(true);
        return card;
    }

    /**
     * Dark, from {@code top} to {@code bottom}, rounded, in a thin gold edge - bright along the
     * top, fading down the sides (the gold catching the light).
     */
    LayerDrawable edged(int top, int bottom, float radiusDp) {
        return edged(top, bottom, radiusDp, th.rim());
    }

    /** The same, its edge in {@code rim} (bright along the top, fading down the sides). */
    LayerDrawable edged(int top, int bottom, float radiusDp, int rim) {
        int rgb = rim & 0xFFFFFF;
        GradientDrawable edge = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {rim, 0x38000000 | rgb, 0x1A000000 | rgb});
        edge.setCornerRadius(dp(radiusDp));
        int k = Math.max(1, dp(1));
        GradientDrawable fill = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {top, bottom});
        fill.setCornerRadius(Math.max(0, dp(radiusDp) - k));
        LayerDrawable l = new LayerDrawable(new Drawable[] {edge, fill});
        l.setLayerInset(1, k, k, k, k);
        return l;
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

    /** A round icon: the emoji on a dark disc with a gold ring (the reference's gold icons). */
    TextView icon(String emoji, int colour) {
        TextView i = new TextView(c);
        i.setText(emoji);
        i.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        i.setGravity(Gravity.CENTER);
        i.setTextColor(Color.WHITE);
        i.setBackground(iconDisc(accent));
        return i;
    }

    /** An icon's disc tinted {@code colour} (a status: green, orange, red, grey). */
    GradientDrawable iconDisc(int colour) {
        int rgb = colour & 0xFFFFFF;
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(0x24000000 | rgb);
        d.setStroke(Math.max(1, dp(1)), 0x73000000 | rgb);
        return d;
    }

    /**
     * A row: icon, title (and a line under it), and something at the end (a switch, a value,
     * a chevron). {@code onTap} makes the whole row pressable.
     */
    LinearLayout row(String emoji, int iconColour, String title, String sub, View end, View.OnClickListener onTap) {
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(56));
        r.setPadding(dp(14), dp(11), dp(14), dp(11));
        if (emoji != null) {
            TextView ic = icon(emoji, iconColour);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(36), dp(36));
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

    /** A round mark at a row's end: ✓ on gold (good), ! on orange (to check), ✗ on red (to fix). */
    TextView mark(String glyph, Drawable disc, int ink) {
        TextView t = text(glyph, 12.5f, ink, true);
        t.setLineSpacing(0, 1f);
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(dp(24));
        t.setMinimumWidth(dp(24));
        t.setMinHeight(dp(24));
        t.setMinimumHeight(dp(24));
        t.setBackground(disc);
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); // the row says how it stands
        return t;
    }

    /** A round disc of {@code colour}. */
    GradientDrawable oval(int colour) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(colour);
        return g;
    }

    /** A round disc of gold (light above, deep below). */
    GradientDrawable goldOval() {
        GradientDrawable g = gold(12);
        g.setShape(GradientDrawable.OVAL);
        return g;
    }

    /** A light tick under the finger (a switch turned, a choice made, a tab opened). */
    static void tick(View v) {
        v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
    }

    /** "›" at a row's end (it opens something). */
    TextView chevron() {
        return text("›", 22, th.chevron(), false);
    }

    /** A value at a row's end ("Fastest", "On"). */
    TextView value(String s) {
        return text(s, 15, text2, false);
    }

    /** A gold switch: a solid gold track when on, dark grey when off, and a white knob. */
    Switch toggle(boolean on) {
        Switch s = new Switch(c);
        s.setShowText(false);
        int[][] states = {{android.R.attr.state_checked}, {}};
        GradientDrawable track = new GradientDrawable();
        track.setCornerRadius(dp(14));
        track.setColor(new ColorStateList(states, new int[] {goldMid, th.switchOff()}));
        track.setSize(dp(50), dp(28));
        GradientDrawable knob = new GradientDrawable();
        knob.setShape(GradientDrawable.OVAL);
        knob.setColor(new ColorStateList(states, new int[] {onGold, Color.WHITE}));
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
        s.setOnCheckedChangeListener((v, on) -> {
            sp.edit().putBoolean(key, on).apply();
            tick(v);
        });
        return row(emoji, iconColour, title, sub, s, v -> s.toggle());
    }

    /**
     * Options side by side, one chosen (Fastest | Fast | Medium | Slow) - the chosen one a gold
     * pill. {@code pick} gets the index tapped.
     */
    LinearLayout segmented(String[] names, int chosen, IntConsumer pick) {
        LinearLayout seg = new LinearLayout(c);
        seg.setPadding(dp(3), dp(3), dp(3), dp(3));
        seg.setBackground(round(field, 16));
        List<TextView> parts = new ArrayList<>();
        int[] at = {chosen};
        Runnable paint = () -> {
            for (int i = 0; i < parts.size(); i++) {
                TextView p = parts.get(i);
                boolean on = i == at[0];
                p.setTextColor(on ? onGold : text2);
                p.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                p.setBackground(on ? gold(13) : null);
                p.setContentDescription(names[i] + (on ? ", chosen" : ""));
            }
        };
        for (int i = 0; i < names.length; i++) {
            int k = i;
            TextView p = text(names[i], 13.5f, text2, false);
            p.setGravity(Gravity.CENTER);
            p.setSingleLine(true);
            p.setPadding(dp(4), dp(8), dp(4), dp(8));
            p.setOnClickListener(v -> {
                if (at[0] != k) tick(v);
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

    /** One of several rows to pick (a gold ✓ at the chosen one); {@code pick} gets the index tapped. */
    List<View> pickList(String[] names, int chosen, IntConsumer pick) {
        List<View> rows = new ArrayList<>();
        List<TextView> ticks = new ArrayList<>();
        int[] at = {chosen};
        for (int i = 0; i < names.length; i++) {
            int k = i;
            TextView tick = text("✓", 17, accent, true);
            ticks.add(tick);
            LinearLayout r = row(null, 0, names[i], null, tick, null);
            r.setMinimumHeight(dp(48));
            r.setPadding(dp(18), dp(10), dp(16), dp(10));
            r.setBackground(rippleOnly());
            r.setOnClickListener(v -> {
                if (at[0] != k) tick(v);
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

    /** The main action: a gold pill, dark bold text, full width. */
    TextView primary(String label) {
        TextView b = text(label, 16, onGold, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(18), dp(15), dp(18), dp(15));
        b.setBackground(pressable(gold(28), 28));
        return pressScale(b);
    }

    /** A small gold pill (a row's fix button that matters). */
    TextView goldPill(String label) {
        TextView b = text(label, 14, onGold, true);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setPadding(dp(14), dp(8), dp(14), dp(8));
        b.setBackground(pressable(gold(20), 20));
        return pressScale(b);
    }

    /** A softer action: a dark pill with a gold edge and gold text. */
    TextView tonal(String label) {
        TextView b = text(label, 14.5f, accent, true);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setPadding(dp(16), dp(10), dp(16), dp(10));
        GradientDrawable g = round(th.chip, 22);
        g.setStroke(Math.max(1, dp(1)), Theme.a(dark ? 0x66 : 0x99, accent));
        b.setBackground(pressable(g, 22));
        return pressScale(b);
    }

    /** A red action (Sign out, Clear list). */
    TextView destructive(String label) {
        TextView b = tonal(label);
        b.setTextColor(red);
        GradientDrawable g = round(Theme.mix(th.chip, red, dark ? 0.08f : 0.06f), 22);
        g.setStroke(Math.max(1, dp(1)), Theme.a(0x66, red));
        b.setBackground(pressable(g, 22));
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

    /** A small pill label (the header's state, "Shown" under a button). */
    TextView chip(String s, int fill, int colour) {
        TextView t = text(s, 13, colour, true);
        t.setSingleLine(true);
        t.setPadding(dp(12), dp(7), dp(12), dp(7));
        t.setBackground(round(fill, 18));
        return t;
    }
}
