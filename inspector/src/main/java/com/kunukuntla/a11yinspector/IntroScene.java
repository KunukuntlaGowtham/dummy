package com.kunukuntla.a11yinspector;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import java.util.Random;

/**
 * The intro's world, drawn: night over the seven hills of Tirumala - stars twinkling, soft clouds
 * drifting - turning to dawn, the clouds lit pink and gold from below; a flock of birds flying
 * across the waking sky; the hills coming nearer (the near ones more: a slow push in, with
 * depth); the golden vimana on the middle hill catching the first light; the sun rising from
 * behind it into the middle of the screen, ॐ glowing in it; golden embers drifting up from the
 * hills; and seven oil lamps along the bottom lighting one after another, from the middle out,
 * their flames flickering. Its clock is set by the intro ({@link #setTime}).
 */
final class IntroScene extends View {

    /** When each part happens (ms from the intro's start). */
    static final float DAWN_FROM = 150, DAWN_TO = 1300;
    static final float SUN_FROM = 200, SUN_TO = 950, SUN_OUT_FROM = 880, SUN_OUT_TO = 1180;
    static final float LAMPS_FROM = 1250, LAMP_STEP = 95;
    static final float EMBERS_FROM = 500;
    /** The birds cross the sky (across the rising sun, gone before the doors are there); ॐ glows in the sun; the hills come nearer until... (ms). */
    static final float BIRDS_FROM = 150, BIRDS_TO = 1300, OM_FROM = 430, OM_TO = 1200, PUSH_TO = 2400;

    private static final int HILLS = 7;
    /** The lamps' lighting order: from the middle out. */
    private static final int[] LAMP_ORDER = {3, 2, 4, 1, 5, 0, 6};

    private final float d;
    private float t, cx = -1, cy = -1;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint night = new Paint(), dawnSky = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sun = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flameFill = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[][] stars, embers;
    /** Clouds {x (part of the width), y (part of the height), width (dp), drift (dp a second)}; birds {behind (dp), aside (dp), size (dp), wing phase, wing speed}. */
    private final float[][] clouds, birds;
    private final Path[] cloudShapes;
    private final Path bird = new Path();
    private final Paint cloudNight = new Paint(Paint.ANTI_ALIAS_FLAG), cloudDawn = new Paint(Paint.ANTI_ALIAS_FLAG),
            wing = new Paint(Paint.ANTI_ALIAS_FLAG), om = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path[] hills = new Path[HILLS];
    private final int[] hillNight = new int[HILLS], hillDawn = new int[HILLS];
    private final Path temple = new Path(), bowl = new Path(), flame = new Path();
    private float templeX, templeY, peakY;

    IntroScene(Context c, float density) {
        super(c);
        d = density;
        Random rnd = new Random(7);
        stars = new float[80][];
        for (int i = 0; i < stars.length; i++) {
            stars[i] = new float[] {rnd.nextFloat(), rnd.nextFloat() * 0.66f, (0.6f + rnd.nextFloat() * 1.3f) * d,
                    rnd.nextFloat() * 6.28f, 0.002f + rnd.nextFloat() * 0.006f};
        }
        embers = new float[34][];
        for (int i = 0; i < embers.length; i++) {
            embers[i] = new float[] {0.05f + rnd.nextFloat() * 0.9f, rnd.nextFloat() * 2600, 1800 + rnd.nextFloat() * 1400,
                    (0.8f + rnd.nextFloat() * 1.5f) * d, (6 + rnd.nextFloat() * 14) * d, rnd.nextFloat() * 6.28f};
        }
        for (int i = 0; i < HILLS; i++) {
            float k = i / (float) (HILLS - 1);
            hillNight[i] = mix(0xFF2A2350, 0xFF07060C, k);
            hillDawn[i] = mix(0xFF7E4366, 0xFF140B12, k);
        }
        // Soft clouds: puffs on a flat base (1 wide), each cloud a little different.
        clouds = new float[][] {{0.18f, 0.21f, 170, 9}, {0.78f, 0.31f, 210, -7}, {0.35f, 0.45f, 240, 12},
                {0.86f, 0.57f, 190, -10}, {0.06f, 0.62f, 150, 8}};
        cloudShapes = new Path[clouds.length];
        for (int i = 0; i < clouds.length; i++) {
            Path p = new Path();
            int puffs = 5 + rnd.nextInt(3);
            for (int k = 0; k < puffs; k++) {
                float u = -0.4f + 0.8f * k / (puffs - 1);
                float rx = 0.13f + rnd.nextFloat() * 0.09f, ry = rx * (0.55f + rnd.nextFloat() * 0.25f) * (1 - Math.abs(u) * 0.8f);
                float y = -ry * 0.55f + (rnd.nextFloat() - 0.5f) * 0.03f;
                p.addOval(new RectF(u - rx, y - ry, u + rx, y + ry), Path.Direction.CW);
            }
            p.addOval(new RectF(-0.5f, -0.035f, 0.5f, 0.06f), Path.Direction.CW);
            cloudShapes[i] = p;
        }
        cloudNight.setShader(new LinearGradient(0, -0.22f, 0, 0.06f, 0x5A8C8FB8, 0x2E3A3D66, Shader.TileMode.CLAMP));
        cloudDawn.setShader(new LinearGradient(0, -0.22f, 0, 0.06f, new int[] {0x99B07AA8, 0xC7F29A8E, 0xE6FFC98A},
                new float[] {0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        // A flock in a loose V: the leader first, the others behind it to either side.
        birds = new float[7][];
        for (int i = 0; i < birds.length; i++) {
            int row = (i + 1) / 2, side = i == 0 ? 0 : (i % 2 == 0 ? 1 : -1);
            birds[i] = new float[] {row * 21 + rnd.nextFloat() * 6, side * row * 13 + (rnd.nextFloat() - 0.5f) * 5,
                    6.5f + rnd.nextFloat() * 2.5f, rnd.nextFloat() * 6.28f, 0.016f + rnd.nextFloat() * 0.006f};
        }
        wing.setStyle(Paint.Style.STROKE);
        wing.setStrokeCap(Paint.Cap.ROUND);
        wing.setStrokeJoin(Paint.Join.ROUND);
        wing.setColor(0xF0160C1A);
        om.setTextAlign(Paint.Align.CENTER);
        om.setFakeBoldText(true);
        // A clay lamp's bowl (2 wide), and its flame (pointed, round below).
        bowl.moveTo(-1, 0);
        bowl.quadTo(-0.9f, 0.62f, 0, 0.62f);
        bowl.quadTo(0.9f, 0.62f, 1, 0);
        bowl.quadTo(0, 0.2f, -1, 0);
        bowl.close();
        flame.moveTo(0, -1);
        flame.cubicTo(0.55f, -0.4f, 0.48f, 0.42f, 0, 0.5f);
        flame.cubicTo(-0.48f, 0.42f, -0.55f, -0.4f, 0, -1);
        flame.close();
        // The vimana: a base, three narrowing tiers, the dome and its kalasam (1 tall).
        temple.addRect(-0.5f, -0.18f, 0.5f, 0f, Path.Direction.CW);
        tier(-0.42f, 0.42f, -0.18f, -0.36f);
        tier(-0.32f, 0.32f, -0.36f, -0.52f);
        tier(-0.22f, 0.22f, -0.52f, -0.66f);
        temple.addArc(new RectF(-0.18f, -0.84f, 0.18f, -0.48f), 180, 180);
        temple.addRect(-0.035f, -0.95f, 0.035f, -0.66f, Path.Direction.CW);
        temple.addCircle(0, -0.97f, 0.045f, Path.Direction.CW);
        sun.setShader(new RadialGradient(0, 0, 1, new int[] {0xFFFFFBEA, 0xFFFFE08A, 0xCCFFA726, 0x00FF8F00},
                new float[] {0f, 0.25f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        glow.setShader(new RadialGradient(0, 0, 1, new int[] {0xCCFFC04D, 0x55FF9A00, 0x00FF9A00},
                new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        flameFill.setShader(new LinearGradient(0, -1, 0, 0.5f, new int[] {0xFFFFFFFF, 0xFFFFE27A, 0xFFFF8A00},
                new float[] {0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
        rim.setStyle(Paint.Style.STROKE);
        rim.setColor(0xFFFFB81C);
    }

    private void tier(float l, float r, float y0, float y1) {
        temple.moveTo(l, y0);
        temple.lineTo(l + 0.06f, y1);
        temple.lineTo(r - 0.06f, y1);
        temple.lineTo(r, y0);
        temple.close();
    }

    /** The picture's middle (where the sun goes). */
    void centre(float x, float y) {
        cx = x;
        cy = y;
    }

    void setTime(float ms) {
        t = ms;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        night.setShader(new LinearGradient(0, 0, 0, h, new int[] {0xFF03030A, 0xFF0B0A22, 0xFF18143A},
                new float[] {0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        dawnSky.setShader(new LinearGradient(0, 0, 0, h, new int[] {0xFF170D2B, 0xFF5B2547, 0xFFFF9640, 0xFFFFC15E},
                new float[] {0f, 0.52f, 0.74f, 1f}, Shader.TileMode.CLAMP));
        // Seven ridges, far (higher, misty) to near; the middle one rises to Tirumala's peak.
        Random rnd = new Random(77);
        peakY = h;
        for (int i = 0; i < HILLS; i++) {
            float base = h * (0.74f + i * 0.036f), amp = h * (0.042f - i * 0.003f);
            float p1 = rnd.nextFloat() * 6.28f, p2 = rnd.nextFloat() * 6.28f, p3 = rnd.nextFloat() * 6.28f;
            float f1 = 1 + i * 0.35f, f2 = 2.4f + i * 0.4f, f3 = 5.1f + i * 0.6f;
            Path p = new Path();
            p.moveTo(0, h);
            int steps = 60;
            for (int s = 0; s <= steps; s++) {
                float x = w * s / (float) steps, u = x / w;
                double y = base - amp * (0.55 * Math.sin(u * 6.283 * f1 + p1) + 0.3 * Math.sin(u * 6.283 * f2 + p2)
                        + 0.15 * Math.sin(u * 6.283 * f3 + p3));
                if (i == 2) y -= h * 0.05 * Math.exp(-Math.pow((u - 0.5) / 0.11, 2)); // the holy hill
                p.lineTo(x, (float) y);
                if (i == 2 && s == steps / 2) {
                    templeX = x;
                    templeY = (float) y;
                }
                if (s == steps / 2) peakY = Math.min(peakY, (float) y);
            }
            p.lineTo(w, h);
            p.close();
            hills[i] = p;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        float dawn = smooth((t - DAWN_FROM) / (DAWN_TO - DAWN_FROM));

        // The sky: night, warming to dawn.
        canvas.drawRect(0, 0, w, h, night);
        dawnSky.setAlpha(Math.round(255 * dawn));
        canvas.drawRect(0, 0, w, h, dawnSky);

        // The stars, fading as the day comes.
        paint.setShader(null);
        for (float[] s : stars) {
            float a = (0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(t * s[4] + s[3]))) * Math.max(0f, 1 - dawn * 1.15f);
            if (a <= 0.01f) continue;
            paint.setColor(0xFFFFF3D6);
            paint.setAlpha(Math.round(255 * a));
            canvas.drawCircle(s[0] * w, s[1] * h, s[2], paint);
        }

        // Clouds drifting: grey-blue in the night, lit pink and gold from below as the day comes -
        // thinning once the doors have opened (the darshan, the name and the chant in front of them).
        float thin = 1 - 0.65f * smooth((t - 1800) / 700f);
        for (int i = 0; i < clouds.length; i++) {
            float[] cl = clouds[i];
            float cw = cl[2] * d;
            canvas.save();
            canvas.translate(cl[0] * w + cl[3] * d * t / 1000f, cl[1] * h);
            canvas.scale(cw, cw);
            cloudNight.setAlpha(Math.round(255 * (1 - dawn) * thin));
            canvas.drawPath(cloudShapes[i], cloudNight);
            if (dawn > 0) {
                cloudDawn.setAlpha(Math.round(255 * dawn * thin));
                canvas.drawPath(cloudShapes[i], cloudDawn);
            }
            canvas.restore();
        }

        // First light behind the hills, and the sun rising into the middle.
        if (dawn > 0) {
            canvas.save();
            canvas.translate(w / 2f, peakY);
            canvas.scale(w * 0.75f, h * 0.22f);
            glow.setAlpha(Math.round(200 * dawn));
            canvas.drawCircle(0, 0, 1, glow);
            canvas.restore();
        }
        float su = (t - SUN_FROM) / (SUN_TO - SUN_FROM);
        if (su > 0 && t < SUN_OUT_TO && cx >= 0) {
            // Slowly out from behind the hill, faster in the open sky, gently into its place.
            float e = smooth(Math.min(1f, su));
            float sx = w / 2f + (cx - w / 2f) * e, sy = (peakY + 46 * d) + (cy - (peakY + 46 * d)) * e;
            float r = (58 + 50 * e) * d;
            float a = Math.min(1f, su / 0.15f) * (1 - clamp((t - SUN_OUT_FROM) / (SUN_OUT_TO - SUN_OUT_FROM)));
            // Low in the sky it is deep orange, golden-white as it climbs.
            canvas.save();
            canvas.translate(sx, sy);
            canvas.scale(r * 1.9f, r * 1.9f);
            glow.setAlpha(Math.round(230 * a * (1 - e * 0.7f)));
            canvas.drawCircle(0, 0, 1, glow);
            canvas.restore();
            canvas.save();
            canvas.translate(sx, sy);
            canvas.scale(r, r);
            sun.setAlpha(Math.round(255 * a * (0.55f + 0.45f * e)));
            canvas.drawCircle(0, 0, 1, sun);
            canvas.restore();
            // ॐ glows in the sun as it climbs, then gives way to the light the doors come out of.
            float oa = smooth((t - OM_FROM) / 230f) * (1 - smooth((t - (OM_TO - 260)) / 260f)) * a;
            if (oa > 0) {
                float size = r * 1.15f * (0.9f + 0.1f * smooth((t - OM_FROM) / 500f));
                om.setTextSize(size);
                om.setColor(0xFFB3410E);
                om.setAlpha(Math.round(235 * oa));
                om.setShadowLayer(size * 0.12f, 0, 0, (Math.round(200 * oa) << 24) | 0xFFF3C4);
                canvas.drawText("ॐ", sx, sy + size * 0.34f, om);
            }
        }

        // A flock of birds flying up across the waking sky, wings beating - dark against the rising sun.
        float fly = (t - BIRDS_FROM) / (BIRDS_TO - BIRDS_FROM);
        if (fly > 0 && fly < 1) {
            float lx = -0.12f * w + fly * 1.3f * w, ly = h * (0.62f - 0.20f * fly - 0.25f * fly * fly) + (float) Math.sin(fly * 9) * 3 * d;
            float fade = Math.min(1f, Math.min(fly / 0.06f, (1 - fly) / 0.06f));
            wing.setAlpha(Math.round(240 * fade));
            for (float[] b : birds) {
                float bs = b[2] * d, beat = (float) Math.sin(t * b[4] + b[3]);
                bird.reset();
                bird.moveTo(-1, -0.35f * beat);
                bird.quadTo(-0.45f, -0.55f * beat - 0.15f, 0, 0.12f);
                bird.quadTo(0.45f, -0.55f * beat - 0.15f, 1, -0.35f * beat);
                canvas.save();
                canvas.translate(lx - b[0] * d, ly + b[1] * d);
                canvas.scale(bs, bs);
                wing.setStrokeWidth(0.2f);
                canvas.drawPath(bird, wing);
                canvas.restore();
            }
        }

        // The seven hills, far to near; the vimana on the holy hill, golden in the dawn. They come
        // slowly nearer - the near ones more - as if walking towards them.
        float push = smooth(t / PUSH_TO);
        for (int i = 0; i < HILLS; i++) {
            float depth = i / (float) (HILLS - 1);
            canvas.save();
            canvas.translate(0, h * 0.022f * depth * push);
            float grow = 1 + (0.012f + 0.035f * depth) * push;
            canvas.scale(grow, grow, w / 2f, h);
            paint.setColor(mix(hillNight[i], hillDawn[i], dawn));
            canvas.drawPath(hills[i], paint);
            if (i == 2) {
                float th = 30 * d;
                if (dawn > 0) {
                    canvas.save();
                    canvas.translate(templeX, templeY - th * 0.5f);
                    canvas.scale(th * 1.3f, th * 1.3f);
                    glow.setAlpha(Math.round(170 * dawn));
                    canvas.drawCircle(0, 0, 1, glow);
                    canvas.restore();
                }
                canvas.save();
                canvas.translate(templeX, templeY + 2 * d);
                canvas.scale(th, th);
                paint.setColor(mix(mix(hillNight[i], hillDawn[i], dawn), 0xFFFFC23D, dawn * 0.9f));
                canvas.drawPath(temple, paint);
                canvas.restore();
            }
            canvas.restore();
        }

        // Golden embers drifting up from the hills.
        for (float[] e : embers) {
            float u = (t - EMBERS_FROM - e[1]) / e[2];
            if (u <= 0 || u >= 1) continue;
            float x = e[0] * w + (float) Math.sin(u * 9 + e[5]) * e[4];
            float y = h * 0.92f - u * h * 0.55f;
            float a = Math.min(1f, Math.min(u / 0.15f, (1 - u) / 0.3f));
            paint.setColor(0xFFFFC96B);
            paint.setAlpha(Math.round(70 * a));
            canvas.drawCircle(x, y, e[3] * 2.6f, paint);
            paint.setAlpha(Math.round(230 * a));
            canvas.drawCircle(x, y, e[3], paint);
        }

        // Seven oil lamps, lit one after another from the middle out, their flames alive.
        float lampY = h - 30 * d, bw = 13 * d;
        rim.setStrokeWidth(1.2f * d / bw); // drawn on a canvas scaled by bw
        for (int k = 0; k < 7; k++) {
            int i = LAMP_ORDER[k];
            float x = w * (i + 0.5f) / 7f;
            // The bowl.
            canvas.save();
            canvas.translate(x, lampY);
            canvas.scale(bw, bw);
            paint.setColor(0xFF7A3410);
            canvas.drawPath(bowl, paint);
            canvas.restore();
            canvas.save();
            canvas.translate(x, lampY);
            canvas.scale(bw, bw);
            canvas.drawPath(bowl, rim);
            canvas.restore();
            float lit = (t - LAMPS_FROM - k * LAMP_STEP) / 260f;
            if (lit <= 0) continue;
            float grow = overshoot(Math.min(1f, lit));
            float flick = 1 + 0.08f * (float) Math.sin(t * 0.031 + i * 1.7) + 0.05f * (float) Math.sin(t * 0.077 + i);
            float sway = 0.06f * (float) Math.sin(t * 0.05 + i * 2.1);
            float fy = lampY - 2 * d;
            canvas.save();
            canvas.translate(x, fy - 6 * d);
            canvas.scale(26 * d * grow, 26 * d * grow);
            glow.setAlpha(Math.round(190 * Math.min(1f, lit)));
            canvas.drawCircle(0, 0, 1, glow);
            canvas.restore();
            canvas.save();
            canvas.translate(x, fy - 6 * d);
            canvas.skew(sway, 0);
            canvas.scale(5.5f * d * grow, 12 * d * grow * flick);
            canvas.drawPath(flame, flameFill);
            canvas.restore();
        }
    }

    // ---- the little helpers -----------------------------------------------------------------

    static float clamp(float v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    static float smooth(float v) {
        v = clamp(v);
        return v * v * (3 - 2 * v);
    }

    static float easeOut(float v) {
        v = clamp(v);
        return 1 - (1 - v) * (1 - v) * (1 - v);
    }

    static float overshoot(float v) {
        float s = 1.7f;
        v = clamp(v) - 1;
        return v * v * ((s + 1) * v + s) + 1;
    }

    /** {@code a} moved {@code k} (0..1) of the way to {@code b} (colours, with their alpha). */
    static int mix(int a, int b, float k) {
        k = clamp(k);
        int aa = a >>> 24, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int ba = b >>> 24, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return (Math.round(aa + (ba - aa) * k) << 24) | (Math.round(ar + (br - ar) * k) << 16)
                | (Math.round(ag + (bg - ag) * k) << 8) | Math.round(ab + (bb - ab) * k);
    }

    /**
     * A lotus mandala drawn in gold light, line by line: three rings, sixteen outer petals, eight
     * inner ones, then a ring of dots - and round it a ring of flames (a thiruvaachi), alive.
     * {@link #setProgress} 0 to 1 draws it; {@link #setTime} keeps the flames moving.
     */
    static final class Mandala extends View {

        private final float d;
        private float progress, t, ringR;
        private final Path flame = Temple.flameTongue();
        private final Paint fire = Temple.flamePaint();
        private Path[] paths = new Path[0];
        private PathMeasure[] measures = new PathMeasure[0];
        private float[] lengths = new float[0], starts = new float[0], spans = new float[0];
        private final Path seg = new Path();
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), halo = new Paint(Paint.ANTI_ALIAS_FLAG),
                dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float dotsR;

        Mandala(Context c, float density) {
            super(c);
            d = density;
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(1.4f * d);
            line.setColor(0xD9FFC94D);
            line.setStrokeCap(Paint.Cap.ROUND);
            halo.setStyle(Paint.Style.STROKE);
            halo.setStrokeWidth(4.5f * d);
            halo.setColor(0x2EFFB81C);
            halo.setStrokeCap(Paint.Cap.ROUND);
            dot.setColor(0xFFFFD27A);
        }

        void setProgress(float p) {
            progress = p;
            invalidate();
        }

        void setTime(float ms) {
            t = ms;
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            float c = Math.min(w, h) / 2f, R = c - 4 * d;
            float r1 = R * 0.97f, r2 = R * 0.66f, r3 = R * 0.40f;
            java.util.List<Path> ps = new java.util.ArrayList<>();
            java.util.List<float[]> timing = new java.util.ArrayList<>();
            float[][] rings = {{r1, 0f, 0.45f}, {r2, 0.08f, 0.45f}, {r3, 0.16f, 0.4f}};
            for (float[] r : rings) {
                Path p = new Path();
                p.addCircle(w / 2f, h / 2f, r[0], Path.Direction.CW);
                ps.add(p);
                timing.add(new float[] {r[1], r[2]});
            }
            for (int k = 0; k < 16; k++) {
                ps.add(petal(w / 2f, h / 2f, (float) (k * Math.PI / 8 - Math.PI / 2), (float) (Math.PI / 16), r2, r1 * 0.98f));
                timing.add(new float[] {0.25f + k * 0.025f, 0.3f});
            }
            for (int k = 0; k < 8; k++) {
                ps.add(petal(w / 2f, h / 2f, (float) (k * Math.PI / 4 - Math.PI / 2 + Math.PI / 8), (float) (Math.PI / 8), r3, r2 * 0.95f));
                timing.add(new float[] {0.45f + k * 0.03f, 0.3f});
            }
            paths = ps.toArray(new Path[0]);
            measures = new PathMeasure[paths.length];
            lengths = new float[paths.length];
            starts = new float[paths.length];
            spans = new float[paths.length];
            for (int i = 0; i < paths.length; i++) {
                measures[i] = new PathMeasure(paths[i], false);
                lengths[i] = measures[i].getLength();
                starts[i] = timing.get(i)[0];
                spans[i] = timing.get(i)[1];
            }
            dotsR = R * 0.82f;
            ringR = r1;
        }

        /** A petal pointing at {@code angle}: from the inner ring out to its tip and back. */
        private static Path petal(float cx, float cy, float angle, float half, float rin, float rout) {
            Path p = new Path();
            p.moveTo(cx + (float) Math.cos(angle - half) * rin, cy + (float) Math.sin(angle - half) * rin);
            p.quadTo(cx + (float) Math.cos(angle - half * 0.55f) * (rout * 0.9f), cy + (float) Math.sin(angle - half * 0.55f) * (rout * 0.9f),
                    cx + (float) Math.cos(angle) * rout, cy + (float) Math.sin(angle) * rout);
            p.quadTo(cx + (float) Math.cos(angle + half * 0.55f) * (rout * 0.9f), cy + (float) Math.sin(angle + half * 0.55f) * (rout * 0.9f),
                    cx + (float) Math.cos(angle + half) * rin, cy + (float) Math.sin(angle + half) * rin);
            return p;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (progress <= 0) return;
            float fa = clamp((progress - 0.25f) / 0.35f);
            if (fa > 0) { // the ring of flames, big and small by turns, each flickering
                float size = Math.min(getWidth(), getHeight());
                fire.setAlpha(Math.round(255 * fa));
                for (int k = 0; k < 36; k++) {
                    boolean big = k % 2 == 0;
                    float fl = 1 + 0.18f * (float) Math.sin(t * 0.01f + k * 2.1f);
                    canvas.save();
                    canvas.translate(getWidth() / 2f, getHeight() / 2f);
                    canvas.rotate(k * 10f);
                    canvas.translate(0, -(ringR + 0.5f * d));
                    canvas.scale(size * (big ? 0.029f : 0.019f), size * (big ? 0.058f : 0.036f) * fl * (0.6f + 0.4f * fa));
                    canvas.drawPath(flame, fire);
                    canvas.restore();
                }
            }
            for (int i = 0; i < paths.length; i++) {
                float f = clamp((progress - starts[i]) / spans[i]);
                if (f <= 0) continue;
                seg.reset();
                measures[i].getSegment(0, lengths[i] * f, seg, true);
                canvas.drawPath(seg, halo);
                canvas.drawPath(seg, line);
            }
            float da = clamp((progress - 0.82f) / 0.18f);
            if (da > 0) {
                dot.setAlpha(Math.round(230 * da));
                float w = getWidth() / 2f, h = getHeight() / 2f;
                for (int k = 0; k < 16; k++) {
                    double a = k * Math.PI / 8 - Math.PI / 2 + Math.PI / 16;
                    canvas.drawCircle(w + (float) Math.cos(a) * dotsR, h + (float) Math.sin(a) * dotsR, 1.9f * d, dot);
                }
            }
        }
    }
}
