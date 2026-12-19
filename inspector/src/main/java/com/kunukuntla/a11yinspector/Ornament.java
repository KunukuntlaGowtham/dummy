package com.kunukuntla.a11yinspector;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;

import java.util.Random;

/**
 * The app screen's ornaments, in the spirit of the intro: dawn over the seven hills behind the
 * header ({@link Dawn}), the picture in a ring of living flames ({@link Emblem}), a gold lotus
 * divider ({@link Divider}), a small lotus before each section's title ({@link Lotus}) and a
 * lotus mandala drawn in fine lines ({@link Mandala}) - on the gold card, and faintly on the page;
 * the bottom bar's line icons ({@link TabIcon}), the ready check's ring ({@link Ring}) and the
 * gold links between a flow's steps in Help ({@link FlowLink}). What moves, moves gently, and
 * only while it is on the screen (it stops by itself when it isn't drawn).
 */
final class Ornament {

    private Ornament() {
    }

    /** About thirty frames a second for what is alive. */
    private static final long FRAME = 33;
    /** What is alive rests (stays as it is) this long after the last touch, and in Battery Saver. */
    private static final long REST_AFTER = 45_000;
    private static long touchedAt = SystemClock.uptimeMillis(), saverAt;
    private static boolean saver;

    /** The screen was touched (or opened again): what is alive moves again (its views are drawn anew by the caller). */
    static void touched() {
        touchedAt = SystemClock.uptimeMillis();
    }

    /** Whether what is alive moves now: not 45 s after the last touch, not in Battery Saver (looked at every 5 s). */
    static boolean moving(Context c) {
        long now = SystemClock.uptimeMillis();
        if (now - touchedAt > REST_AFTER) return false;
        if (saverAt == 0 || now - saverAt > 5000) {
            saverAt = now;
            android.os.PowerManager pm = c.getSystemService(android.os.PowerManager.class);
            saver = pm != null && pm.isPowerSaveMode();
        }
        return !saver;
    }

    /**
     * Dawn over the seven hills of Tirumala, behind what it holds (the header): the night sky
     * warming to saffron along the hills, the sun rising behind the holy hill - its light in slow
     * rays - the golden vimana glowing on it, stars twinkling above, embers drifting up; at the
     * bottom it fades into the page. It is as big as what it holds.
     */
    static final class Dawn extends FrameLayout {

        private static final int HILLS = 7;
        private final float d;
        private final float[][] stars, embers;
        private final Path[] hills = new Path[HILLS];
        private final int[] hillColour = new int[HILLS];
        private final Path rays = new Path(), temple = new Path();
        private final Paint sky = new Paint(), fade = new Paint(), paint = new Paint(Paint.ANTI_ALIAS_FLAG),
                glow = new Paint(Paint.ANTI_ALIAS_FLAG), light = new Paint(Paint.ANTI_ALIAS_FLAG),
                sun = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float sunX, sunY, templeX, templeY;
        private final Theme th;

        Dawn(Context c, float density) {
            super(c);
            d = density;
            th = Theme.of(c);
            setWillNotDraw(false);
            setClipChildren(false);
            Random rnd = new Random(5);
            stars = new float[46][];
            for (int i = 0; i < stars.length; i++) {
                stars[i] = new float[] {rnd.nextFloat(), rnd.nextFloat() * 0.5f, (0.6f + rnd.nextFloat() * 1.1f) * d,
                        rnd.nextFloat() * 6.28f, 0.0008f + rnd.nextFloat() * 0.0022f};
            }
            embers = new float[12][];
            for (int i = 0; i < embers.length; i++) {
                embers[i] = new float[] {0.05f + rnd.nextFloat() * 0.9f, rnd.nextFloat(), 6000 + rnd.nextFloat() * 4000,
                        (0.6f + rnd.nextFloat() * 0.7f) * d, (5 + rnd.nextFloat() * 12) * d, rnd.nextFloat() * 6.28f};
            }
            for (int i = 0; i < HILLS; i++) hillColour[i] = Theme.mix(th.hillFar, th.hillNear, i / (float) (HILLS - 1));
            glow.setShader(new RadialGradient(0, 0, 1, new int[] {0xCCFFC04D, 0x55FF9A00, 0x00FF9A00},
                    new float[] {0f, 0.4f, 1f}, Shader.TileMode.CLAMP));
            sun.setShader(new RadialGradient(0, 0, 1, new int[] {0xFFFFF8E0, 0xFFFFD27A, 0xCCFFA726, 0x00FF8F00},
                    new float[] {0f, 0.35f, 0.7f, 1f}, Shader.TileMode.CLAMP));
            // The vimana: a base, three narrowing tiers, the dome and its kalasam (1 tall).
            temple.addRect(-0.5f, -0.18f, 0.5f, 0f, Path.Direction.CW);
            tier(-0.42f, 0.42f, -0.18f, -0.36f);
            tier(-0.32f, 0.32f, -0.36f, -0.52f);
            tier(-0.22f, 0.22f, -0.52f, -0.66f);
            temple.addArc(new RectF(-0.18f, -0.84f, 0.18f, -0.48f), 180, 180);
            temple.addRect(-0.035f, -0.95f, 0.035f, -0.66f, Path.Direction.CW);
            temple.addCircle(0, -0.97f, 0.045f, Path.Direction.CW);
        }

        private void tier(float l, float r, float y0, float y1) {
            temple.moveTo(l, y0);
            temple.lineTo(l + 0.06f, y1);
            temple.lineTo(r - 0.06f, y1);
            temple.lineTo(r, y0);
            temple.close();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            if (w <= 0 || h <= 0) return;
            sky.setShader(new LinearGradient(0, 0, 0, h, th.sky, new float[] {0f, 0.35f, 0.62f, 0.8f, 1f}, Shader.TileMode.CLAMP));
            fade.setShader(new LinearGradient(0, h * 0.78f, 0, h, Theme.a(0, th.bg), th.bg, Shader.TileMode.CLAMP));
            sunX = w * 0.70f;
            sunY = h * 0.80f;
            // The sun's light, in rays.
            rays.reset();
            float far = Math.max(w, h) * 1.2f;
            for (int k = 0; k < 18; k++) {
                double a = Math.PI + Math.PI * (k + 0.5) / 18, half = k % 2 == 0 ? 0.05 : 0.025;
                rays.moveTo(sunX, sunY);
                rays.lineTo(sunX + (float) (Math.cos(a - half) * far), sunY + (float) (Math.sin(a - half) * far));
                rays.lineTo(sunX + (float) (Math.cos(a + half) * far), sunY + (float) (Math.sin(a + half) * far));
                rays.close();
            }
            light.setShader(new RadialGradient(sunX, sunY, far, th.dark
                    ? new int[] {Theme.a(0x33, th.accentLight), Theme.a(0x10, th.accent), Theme.a(0, th.accent)}
                    : new int[] {Theme.a(0x4D, th.glow), Theme.a(0x18, th.glow), Theme.a(0, th.glow)},
                    new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            // Seven ridges, far to near; the third rises to the holy hill, under the sun.
            Random rnd = new Random(77);
            for (int i = 0; i < HILLS; i++) {
                float base = h * (0.70f + i * 0.035f), amp = h * (0.05f - i * 0.004f);
                float p1 = rnd.nextFloat() * 6.28f, p2 = rnd.nextFloat() * 6.28f, p3 = rnd.nextFloat() * 6.28f;
                float f1 = 1 + i * 0.35f, f2 = 2.4f + i * 0.4f, f3 = 5.1f + i * 0.6f;
                Path p = new Path();
                p.moveTo(0, h);
                int steps = 60;
                for (int s = 0; s <= steps; s++) {
                    float x = w * s / (float) steps, u = x / w;
                    double y = base - amp * (0.55 * Math.sin(u * 6.283 * f1 + p1) + 0.3 * Math.sin(u * 6.283 * f2 + p2)
                            + 0.15 * Math.sin(u * 6.283 * f3 + p3));
                    if (i == 2) y -= h * 0.06 * Math.exp(-Math.pow((u - 0.70) / 0.08, 2));
                    p.lineTo(x, (float) y);
                    if (i == 2 && s == 42) {
                        templeX = x;
                        templeY = (float) y;
                    }
                }
                p.lineTo(w, h);
                p.close();
                hills[i] = p;
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0 || hills[0] == null) return;
            long t = SystemClock.uptimeMillis();
            canvas.drawRect(0, 0, w, h, sky);
            if (th.stars) {
                for (float[] s : stars) {
                    float a = 0.25f + 0.55f * (0.5f + 0.5f * (float) Math.sin(t * s[4] + s[3]));
                    paint.setColor(0xFFFFF3D6);
                    paint.setAlpha(Math.round(255 * a));
                    canvas.drawCircle(s[0] * w, s[1] * h, s[2], paint);
                }
            }
            // The rays sway a little and breathe.
            canvas.save();
            canvas.rotate(2.5f * (float) Math.sin(t / 2600.0), sunX, sunY);
            light.setAlpha(Math.round(255 * (0.8f + 0.2f * (float) Math.sin(t / 1900.0))));
            canvas.drawPath(rays, light);
            canvas.restore();
            float pulse = 0.88f + 0.12f * (float) Math.sin(t / 1500.0);
            canvas.save();
            canvas.translate(sunX, sunY);
            canvas.scale(h * 0.55f, h * 0.55f);
            glow.setAlpha(Math.round(255 * pulse));
            canvas.drawCircle(0, 0, 1, glow);
            canvas.restore();
            canvas.save();
            canvas.translate(sunX, sunY + 4 * d);
            canvas.scale(30 * d, 30 * d);
            canvas.drawCircle(0, 0, 1, sun);
            canvas.restore();
            for (int i = 0; i < HILLS; i++) {
                paint.setColor(hillColour[i]);
                canvas.drawPath(hills[i], paint);
                if (i == 2) { // the vimana, gold in the dawn
                    float tall = 21 * d;
                    canvas.save();
                    canvas.translate(templeX, templeY - tall * 0.45f);
                    canvas.scale(tall * 1.15f, tall * 1.15f);
                    glow.setAlpha(Math.round(200 * pulse));
                    canvas.drawCircle(0, 0, 1, glow);
                    canvas.restore();
                    canvas.save();
                    canvas.translate(templeX, templeY + 2 * d);
                    canvas.scale(tall, tall);
                    paint.setColor(th.dark ? 0xFFFFC23D : 0xFFE08A00);
                    canvas.drawPath(temple, paint);
                    canvas.restore();
                }
            }
            // Embers drifting up from the hills.
            for (float[] e : embers) {
                float u = ((t / e[2]) + e[1]) % 1f;
                float x = e[0] * w + (float) Math.sin(u * 7 + e[5]) * e[4];
                float y = h * 0.86f - u * h * 0.7f;
                float a = Math.min(1f, Math.min(u / 0.15f, (1 - u) / 0.3f));
                paint.setColor(th.dark ? th.accentLight : th.accentDeep);
                paint.setAlpha(Math.round(60 * a));
                canvas.drawCircle(x, y, e[3] * 2.4f, paint);
                paint.setAlpha(Math.round(220 * a));
                canvas.drawCircle(x, y, e[3], paint);
            }
            canvas.drawRect(0, h * 0.78f, w, h, fade);
            if (moving(getContext())) postInvalidateDelayed(FRAME);
        }
    }

    /** The round picture in a ring of living flames (a thiruvaachi), a soft gold halo round it, turning slowly. */
    static final class Emblem extends FrameLayout {

        private final float d;
        private final Path flame = Temple.flameTongue();
        private final Paint fire = Temple.flamePaint(), halo = new Paint(Paint.ANTI_ALIAS_FLAG);

        Emblem(Context c, View picture, float density) {
            super(c);
            d = density;
            setWillNotDraw(false);
            setClipChildren(false);
            addView(picture, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            Theme th = Theme.of(c);
            int h = Theme.mix(th.accentLight, th.accent, 0.5f);
            halo.setShader(new RadialGradient(0, 0, 1, new int[] {Theme.a(0, h), Theme.a(0x73, h), Theme.a(0, th.accent)},
                    new float[] {0.5f, 0.7f, 1f}, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f;
            if (r <= 0) return;
            long t = SystemClock.uptimeMillis();
            canvas.save();
            canvas.translate(w / 2, h / 2);
            canvas.scale(r * 1.5f, r * 1.5f);
            canvas.drawCircle(0, 0, 1, halo);
            canvas.restore();
            canvas.save();
            canvas.translate(w / 2, h / 2);
            canvas.rotate((t % 90000) / 90000f * 360f);
            for (int k = 0; k < 24; k++) {
                boolean big = k % 2 == 0;
                float fl = 1 + 0.16f * (float) Math.sin(t * 0.009 + k * 2.1);
                canvas.save();
                canvas.rotate(k * 15);
                canvas.translate(0, -(r + 0.5f * d));
                canvas.scale(r * (big ? 0.145f : 0.097f), r * (big ? 0.29f : 0.17f) * fl);
                canvas.drawPath(flame, fire);
                canvas.restore();
            }
            canvas.restore();
            if (moving(getContext())) postInvalidateDelayed(FRAME);
        }
    }

    /** A gold line, brightening to a lotus in the middle (between the header and the page). */
    static final class Divider extends View {

        private final float d;
        private final Paint left = new Paint(Paint.ANTI_ALIAS_FLAG), right = new Paint(Paint.ANTI_ALIAS_FLAG),
                gold = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path petal = petal();
        private final Theme th;

        Divider(Context c, float density) {
            super(c);
            d = density;
            th = Theme.of(c);
            gold.setColor(th.ornament());
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            float cx = w / 2f;
            int line = th.dark ? th.accent : th.accentDeep;
            left.setShader(new LinearGradient(22 * d, 0, cx - 16 * d, 0, Theme.a(0, line), Theme.a(0xB3, line), Shader.TileMode.CLAMP));
            right.setShader(new LinearGradient(cx + 16 * d, 0, w - 22 * d, 0, Theme.a(0xB3, line), Theme.a(0, line), Shader.TileMode.CLAMP));
            left.setStrokeWidth(Math.max(1, d));
            right.setStrokeWidth(Math.max(1, d));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), cy = getHeight() / 2f, cx = w / 2f;
            canvas.drawLine(22 * d, cy, cx - 16 * d, cy, left);
            canvas.drawLine(cx + 16 * d, cy, w - 22 * d, cy, right);
            // Two small diamonds, and the lotus.
            for (float x : new float[] {cx - 12 * d, cx + 12 * d}) {
                canvas.save();
                canvas.translate(x, cy);
                canvas.rotate(45);
                canvas.drawRect(-1.6f * d, -1.6f * d, 1.6f * d, 1.6f * d, gold);
                canvas.restore();
            }
            lotus(canvas, cx, cy + 4 * d, 8 * d, gold, petal);
        }
    }

    /** A small gold lotus (before a section's title). */
    static final class Lotus extends View {

        private final Paint gold = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path petal = petal();

        Lotus(Context c) {
            super(c);
            Theme th = Theme.of(c);
            gold.setColor(th.dark ? th.accent : th.accentDeep);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float s = Math.min(getWidth(), getHeight());
            lotus(canvas, getWidth() / 2f, getHeight() / 2f + s * 0.38f, s * 0.75f, gold, petal);
        }
    }

    /** A petal standing on (0, 0), its tip at (0, -1). */
    private static Path petal() {
        Path p = new Path();
        p.moveTo(0, 0);
        p.cubicTo(0.32f, -0.32f, 0.22f, -0.74f, 0, -1);
        p.cubicTo(-0.22f, -0.74f, -0.32f, -0.32f, 0, 0);
        p.close();
        return p;
    }

    /** Five petals fanned from (x, y), {@code s} tall. */
    private static void lotus(Canvas canvas, float x, float y, float s, Paint paint, Path petal) {
        int a = paint.getAlpha();
        for (int k : new int[] {-2, 2, -1, 1, 0}) {
            canvas.save();
            canvas.translate(x, y);
            canvas.rotate(k * 30);
            float sc = k == 0 ? 1f : Math.abs(k) == 1 ? 0.86f : 0.62f;
            canvas.scale(s * sc, s * sc);
            paint.setAlpha(Math.round(a * (k == 0 ? 1f : Math.abs(k) == 1 ? 0.85f : 0.65f)));
            canvas.drawPath(petal, paint);
            canvas.restore();
        }
        paint.setAlpha(a);
    }

    /**
     * A lotus mandala in fine lines - three rings, sixteen petals, eight inside them, a ring of
     * dots - centred at a place in its bounds ({@code cx}, {@code cy} as parts of the width and
     * height, {@code r} as a part of the larger side); clipped to rounded corners when
     * {@code corner} > 0; and a band of light that can run across it ({@link #setShine}).
     */
    static final class Mandala extends Drawable {

        private final float cx, cy, r, corner;
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG),
                shinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path lines = new Path(), clip = new Path();
        private final RectF box = new RectF();
        private float shine = -1, centreX, centreY, radius;

        Mandala(int colour, float cx, float cy, float r, float strokePx, float corner) {
            this.cx = cx;
            this.cy = cy;
            this.r = r;
            this.corner = corner;
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(strokePx);
            line.setColor(colour);
            dot.setColor(colour);
        }

        /** Where the band of light is, 0 to 1 across (below 0: none). */
        void setShine(float f) {
            shine = f;
            invalidateSelf();
        }

        @Override
        protected void onBoundsChange(Rect b) {
            super.onBoundsChange(b);
            centreX = b.left + b.width() * cx;
            centreY = b.top + b.height() * cy;
            radius = Math.max(b.width(), b.height()) * r;
            lines.reset();
            float r1 = radius, r2 = radius * 0.68f, r3 = radius * 0.42f;
            lines.addCircle(centreX, centreY, r1, Path.Direction.CW);
            lines.addCircle(centreX, centreY, r2, Path.Direction.CW);
            lines.addCircle(centreX, centreY, r3, Path.Direction.CW);
            for (int k = 0; k < 16; k++) addPetal(k * Math.PI / 8 - Math.PI / 2, Math.PI / 16, r2, r1 * 0.98f);
            for (int k = 0; k < 8; k++) addPetal(k * Math.PI / 4 - Math.PI / 2 + Math.PI / 8, Math.PI / 8, r3, r2 * 0.95f);
            clip.reset();
            box.set(b);
            if (corner > 0) clip.addRoundRect(box, corner, corner, Path.Direction.CW);
            shinePaint.setShader(new LinearGradient(0, 0, b.width() * 0.4f, b.height() * 0.4f,
                    new int[] {0x00FFFFFF, 0x66FFFFFF, 0x00FFFFFF}, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        }

        private void addPetal(double angle, double half, float rin, float rout) {
            float x = centreX, y = centreY;
            lines.moveTo(x + (float) Math.cos(angle - half) * rin, y + (float) Math.sin(angle - half) * rin);
            lines.quadTo(x + (float) Math.cos(angle - half * 0.55) * rout * 0.9f, y + (float) Math.sin(angle - half * 0.55) * rout * 0.9f,
                    x + (float) Math.cos(angle) * rout, y + (float) Math.sin(angle) * rout);
            lines.quadTo(x + (float) Math.cos(angle + half * 0.55) * rout * 0.9f, y + (float) Math.sin(angle + half * 0.55) * rout * 0.9f,
                    x + (float) Math.cos(angle + half) * rin, y + (float) Math.sin(angle + half) * rin);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            canvas.save();
            if (corner > 0) canvas.clipPath(clip);
            canvas.drawPath(lines, line);
            for (int k = 0; k < 16; k++) {
                double a = k * Math.PI / 8 - Math.PI / 2 + Math.PI / 16;
                canvas.drawCircle(centreX + (float) Math.cos(a) * radius * 0.84f, centreY + (float) Math.sin(a) * radius * 0.84f,
                        line.getStrokeWidth() * 1.4f, dot);
            }
            if (shine >= 0 && shine <= 1) {
                float x = b.left - b.width() * 0.45f + shine * b.width() * 1.5f;
                canvas.save();
                canvas.translate(x, b.top - b.height() * 0.2f);
                canvas.drawRect(-b.width(), -b.height(), b.width(), b.height() * 2, shinePaint);
                canvas.restore();
            }
            canvas.restore();
        }

        @Override
        public void setAlpha(int alpha) {
            line.setAlpha(alpha);
            dot.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            line.setColorFilter(cf);
            dot.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * The bottom bar's icons, in fine lines with round ends: a tick in a ring (✅ Ready), a page of
     * lines (📋 Report), a gear (⚙ Settings), a ? in a ring (❓ Help).
     */
    static final class TabIcon extends View {

        static final int READY = 0, REPORT = 1, SETTINGS = 2, HELP = 3;

        private final int kind;
        private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        TabIcon(Context c, int kind) {
            super(c);
            this.kind = kind;
            pen.setStyle(Paint.Style.STROKE);
            pen.setStrokeCap(Paint.Cap.ROUND);
            pen.setStrokeJoin(Paint.Join.ROUND);
            pen.setStrokeWidth(1.9f);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); // its tab says what it is
            if (kind == READY) {
                path.addCircle(12, 12, 9, Path.Direction.CW);
                path.moveTo(7.8f, 12.3f);
                path.lineTo(10.8f, 15.2f);
                path.lineTo(16.3f, 9.2f);
            } else if (kind == REPORT) {
                path.addRoundRect(new RectF(5.5f, 3f, 18.5f, 21f), 2.6f, 2.6f, Path.Direction.CW);
                path.moveTo(8.8f, 8.2f);
                path.lineTo(15.2f, 8.2f);
                path.moveTo(8.8f, 12f);
                path.lineTo(15.2f, 12f);
                path.moveTo(8.8f, 15.8f);
                path.lineTo(12.6f, 15.8f);
            } else if (kind == SETTINGS) {
                int teeth = 8;
                for (int k = 0; k < teeth; k++) { // each tooth: its foot, its top, its top, its foot
                    double a = 2 * Math.PI * k / teeth;
                    double[] at = {a - 0.30, a - 0.17, a + 0.17, a + 0.30};
                    float[] radius = {7.0f, 9.6f, 9.6f, 7.0f};
                    for (int j = 0; j < 4; j++) {
                        float x = 12 + (float) Math.cos(at[j]) * radius[j], y = 12 + (float) Math.sin(at[j]) * radius[j];
                        if (k == 0 && j == 0) path.moveTo(x, y);
                        else path.lineTo(x, y);
                    }
                }
                path.close();
                path.addCircle(12, 12, 3.1f, Path.Direction.CW);
            } else {
                path.addCircle(12, 12, 9, Path.Direction.CW);
                path.moveTo(9.4f, 9.6f);
                path.cubicTo(9.4f, 7.9f, 10.6f, 6.9f, 12.1f, 6.9f);
                path.cubicTo(13.6f, 6.9f, 14.7f, 7.9f, 14.7f, 9.3f);
                path.cubicTo(14.7f, 11.1f, 12.1f, 11.4f, 12.1f, 13.4f);
            }
        }

        void setColour(int colour) {
            pen.setColor(colour);
            dot.setColor(colour);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float s = Math.min(getWidth(), getHeight()) / 24f;
            canvas.save();
            canvas.translate((getWidth() - 24 * s) / 2, (getHeight() - 24 * s) / 2);
            canvas.scale(s, s);
            canvas.drawPath(path, pen);
            if (kind == HELP) canvas.drawCircle(12.1f, 16.7f, 1.15f, dot);
            canvas.restore();
        }
    }

    /** A ring that fills {@code part} of its round, clockwise from the top - sweeping in when shown. */
    static final class Ring extends View {

        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private float shown;

        Ring(Context c, float strokePx, int trackColour, int arcColour) {
            super(c);
            for (Paint p : new Paint[] {track, arc}) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(strokePx);
                p.setStrokeCap(Paint.Cap.ROUND);
            }
            track.setColor(trackColour);
            arc.setColor(arcColour);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        /** Fills {@code part} (0..1) of the ring; {@code sweep}: drawn round to it over a moment. */
        void setPart(float part, boolean sweep) {
            float p = Math.max(0f, Math.min(1f, part));
            if (!sweep || !android.animation.ValueAnimator.areAnimatorsEnabled()) {
                shown = p;
                invalidate();
                return;
            }
            android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, p);
            a.setStartDelay(120);
            a.setDuration(850);
            a.setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f));
            a.addUpdateListener(v -> {
                shown = (float) v.getAnimatedValue();
                invalidate();
            });
            a.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float inset = arc.getStrokeWidth() / 2 + 1;
            box.set(inset, inset, getWidth() - inset, getHeight() - inset);
            canvas.drawOval(box, track);
            if (shown > 0.001f) canvas.drawArc(box, -90, 360 * shown, false, arc);
        }
    }

    /** Between two steps of a flow: a short gold line down, brightening, ending in a chevron. */
    static final class FlowLink extends View {

        private final float d;
        private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path chevron = new Path();

        private final Theme th;

        FlowLink(Context c, float density) {
            super(c);
            d = density;
            th = Theme.of(c);
            pen.setStyle(Paint.Style.STROKE);
            pen.setStrokeCap(Paint.Cap.ROUND);
            pen.setStrokeJoin(Paint.Join.ROUND);
            pen.setStrokeWidth(1.7f * density);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            pen.setShader(new LinearGradient(0, 0, 0, h, Theme.a(0x40, th.ornament()), Theme.a(0xF2, th.ornament()), Shader.TileMode.CLAMP));
            float x = w / 2f, bottom = h - 3 * d;
            chevron.reset();
            chevron.moveTo(x, 3 * d);
            chevron.lineTo(x, bottom);
            chevron.moveTo(x - 4.2f * d, bottom - 4.2f * d);
            chevron.lineTo(x, bottom);
            chevron.lineTo(x + 4.2f * d, bottom - 4.2f * d);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(chevron, pen);
        }
    }

    /**
     * A colour theme in small (⚙ Settings → 🎨 Colour theme): its dawn sky with the sun over its
     * hills, its raised accent card and a card with two lines of text - ringed in its accent when
     * it is the one chosen.
     */
    static final class Swatch extends View {

        private final Theme t;
        private final boolean chosen;
        private final float d;
        private final int edge;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), sky = new Paint(Paint.ANTI_ALIAS_FLAG),
                fill = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG),
                sun = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clip = new Path(), far = new Path(), near = new Path();
        private final RectF box = new RectF(), r = new RectF();

        /** {@code edge}: the outline when not chosen (the screen's own thin-line colour). */
        Swatch(Context c, Theme t, boolean chosen, int edge, float density) {
            super(c);
            this.t = t;
            this.chosen = chosen;
            this.edge = edge;
            d = density;
            ring.setStyle(Paint.Style.STROKE);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); // its tile says what it is
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            float rad = 14 * d, skyH = h * 0.52f;
            box.set(0, 0, w, h);
            clip.reset();
            clip.addRoundRect(box, rad, rad, Path.Direction.CW);
            sky.setShader(new LinearGradient(0, 0, 0, skyH, t.sky, new float[] {0f, 0.35f, 0.62f, 0.8f, 1f}, Shader.TileMode.CLAMP));
            sun.setShader(new RadialGradient(w * 0.68f, skyH * 0.78f, 13 * d, new int[] {0xFFFFF8E0, 0xFFFFD27A, 0x00FFA726},
                    new float[] {0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
            float cardTop = skyH + 7 * d;
            fill.setShader(new LinearGradient(0, cardTop, 0, cardTop + 15 * d, new int[] {t.accentLight, t.accent, t.accentDeep},
                    new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            far.reset();
            near.reset();
            far.moveTo(0, skyH);
            near.moveTo(0, skyH);
            for (int i = 0; i <= 24; i++) {
                float x = w * i / 24f, u = i / 24f;
                far.lineTo(x, skyH * (0.70f - 0.10f * (float) Math.sin(u * 6.28 * 1.3 + 0.6)));
                near.lineTo(x, skyH * (0.84f - 0.07f * (float) Math.sin(u * 6.28 * 2.1 + 2.0)));
            }
            far.lineTo(w, skyH);
            near.lineTo(w, skyH);
            far.close();
            near.close();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), skyH = h * 0.52f, pad = 8 * d;
            if (w <= 0 || h <= 0) return;
            canvas.save();
            canvas.clipPath(clip);
            paint.setShader(null);
            paint.setColor(t.bg);
            canvas.drawRect(box, paint);
            canvas.drawRect(0, 0, w, skyH, sky);
            canvas.drawCircle(w * 0.68f, skyH * 0.78f, 13 * d, sun);
            paint.setColor(t.hillFar);
            canvas.drawPath(far, paint);
            paint.setColor(t.hillNear);
            canvas.drawPath(near, paint);
            // The raised accent card, and a card with two lines of text.
            float top = skyH + 7 * d;
            r.set(pad, top, w - pad, top + 15 * d);
            canvas.drawRoundRect(r, 5 * d, 5 * d, fill);
            paint.setColor(Theme.a(0xCC, t.onAccent));
            r.set(pad + 6 * d, top + 6 * d, pad + 6 * d + (w - 2 * pad) * 0.38f, top + 9 * d);
            canvas.drawRoundRect(r, 2 * d, 2 * d, paint);
            float cardY = top + 20 * d;
            r.set(pad, cardY, w - pad, h - pad);
            paint.setColor(t.cardTop);
            canvas.drawRoundRect(r, 5 * d, 5 * d, paint);
            paint.setColor(t.line);
            ring.setStrokeWidth(Math.max(1, d * 0.8f));
            ring.setColor(t.line);
            canvas.drawRoundRect(r, 5 * d, 5 * d, ring);
            paint.setColor(t.text);
            float lineY = cardY + 6 * d;
            r.set(pad + 6 * d, lineY, pad + 6 * d + (w - 2 * pad) * 0.55f, lineY + 3 * d);
            canvas.drawRoundRect(r, 2 * d, 2 * d, paint);
            paint.setColor(t.text2);
            r.set(pad + 6 * d, lineY + 6 * d, pad + 6 * d + (w - 2 * pad) * 0.35f, lineY + 9 * d);
            canvas.drawRoundRect(r, 2 * d, 2 * d, paint);
            canvas.restore();
            // Its outline: the accent, thick, when chosen.
            float sw = chosen ? 2.6f * d : Math.max(1, d);
            ring.setStrokeWidth(sw);
            ring.setColor(chosen ? (t.dark ? t.accentLight : t.accentDeep) : edge);
            r.set(sw / 2, sw / 2, w - sw / 2, h - sw / 2);
            canvas.drawRoundRect(r, 14 * d - sw / 2, 14 * d - sw / 2, ring);
        }
    }
}
