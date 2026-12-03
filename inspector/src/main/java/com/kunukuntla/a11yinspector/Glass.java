package com.kunukuntla.a11yinspector;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.widget.TextView;

/**
 * The glass look (iOS style) of what floats over the page: round buttons, the page badge, the
 * ❌ box. Overlays can't blur what is behind them, so the glass is drawn: a soft gradient, a
 * bright rim. The fills are nearly solid, so a button reads the same over a white page, a
 * purple header or a checkbox (no page showing through it).
 */
final class Glass {

    private Glass() {
    }

    /** iOS indigo: the accent across the app. */
    static final int ACCENT = 0xFF5856D6;

    /** The round buttons' thin bright rim (their "off" look). */
    static final int RIM = 0xD9FFFFFF;

    static int rimWidth(float density) {
        return Math.round(1.5f * density);
    }

    /** A round floating button tinted {@code colour}: a light top, a deeper bottom, a bright rim. */
    static GradientDrawable button(int colour, float density) {
        int rgb = colour & 0xFFFFFF;
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0xF7000000 | mix(rgb, 0xFFFFFF, 0.16f), 0xF7000000 | mix(rgb, 0x000000, 0.12f)});
        d.setShape(GradientDrawable.OVAL);
        d.setStroke(rimWidth(density), RIM);
        return d;
    }

    /**
     * A button's rim for a mode it switches on and off (🤖 Auto, 👁 Watch, ✖ Auto-clear): a thick
     * green ring when on, the thin bright rim when off.
     */
    static void ring(GradientDrawable bg, boolean on, float density) {
        bg.setStroke(on ? Math.round(3 * density) : rimWidth(density), on ? 0xFF34C759 : RIM);
    }

    /** A dark frosted panel (cards and forms over the page). */
    static GradientDrawable darkPanel(float density) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0xF02A2D3A, 0xEC1B1D27});
        d.setCornerRadius(24 * density);
        d.setStroke(Math.round(1 * density), 0x4DFFFFFF);
        return d;
    }

    /** A light frosted card (on the app's own screen). */
    static GradientDrawable lightCard(float density) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0xF2FFFFFF, 0xE6FFFFFF});
        d.setCornerRadius(22 * density);
        d.setStroke(Math.round(1 * density), 0xCCFFFFFF);
        return d;
    }

    /** A small glass pill tinted {@code colour} (the page badge, the ❌ box): nearly solid, white-rimmed. */
    static GradientDrawable pill(int colour, float density) {
        int rgb = colour & 0xFFFFFF;
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0xF2000000 | mix(rgb, 0xFFFFFF, 0.12f), 0xF2000000 | mix(rgb, 0x000000, 0.08f)});
        d.setCornerRadius(16 * density);
        d.setStroke(Math.round(1 * density), 0x99FFFFFF);
        return d;
    }

    /** The app screen's background: an iOS-like indigo to blue wash. */
    static GradientDrawable wallpaper() {
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0xFF3A2FA8, 0xFF5856D6, 0xFF3D8BD9});
    }

    /** A colour a quarter of the way to white. */
    static int lighten(int rgb) {
        return mix(rgb, 0xFFFFFF, 0.25f);
    }

    /** {@code rgb} moved {@code amount} (0..1) of the way to {@code to}. */
    static int mix(int rgb, int to, float amount) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        int tr = (to >> 16) & 0xFF, tg = (to >> 8) & 0xFF, tb = to & 0xFF;
        r += Math.round((tr - r) * amount);
        g += Math.round((tg - g) * amount);
        b += Math.round((tb - b) * amount);
        return (r << 16) | (g << 8) | b;
    }

    /**
     * A round button's words: the first line (its icon - 🔍, ☑, ■ while it runs) drawn bigger than
     * the name under it, also when the text changes later ("■\nStop", "⚡\n5/12"), with a soft
     * shadow so it reads on any colour.
     */
    static final class RoundText extends TextView {

        RoundText(Context c) {
            super(c);
            float d = c.getResources().getDisplayMetrics().density;
            setShadowLayer(2 * d, 0, d, 0x59000000);
        }

        @Override
        public void setText(CharSequence text, BufferType type) {
            if (text != null && !(text instanceof Spanned)) {
                String s = text.toString();
                int nl = s.indexOf('\n');
                if (nl > 0 && nl < s.length() - 1) {
                    SpannableString big = new SpannableString(s);
                    big.setSpan(new RelativeSizeSpan(1.7f), 0, nl, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    super.setText(big, BufferType.SPANNABLE);
                    return;
                }
            }
            super.setText(text, type);
        }
    }
}
