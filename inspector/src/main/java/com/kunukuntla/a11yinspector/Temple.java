package com.kunukuntla.a11yinspector;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.view.View;

/**
 * The sanctum's golden doors, drawn for the intro: the doorway - carved posts, a lintel with a row
 * of brass studs, a crest of flames with the Tirunamam in it, a toran of marigolds and mango leaves
 * - and its two gold doors, the conch (shankha) on the left one and the discus (chakra) on the
 * right, with lotus panels, studs and ring handles. They take shape out of the sun's light, a line
 * of light glows between them; as the bell strikes they shudder and swing open inward (drawn in
 * perspective) - a shaft of light bursting through the gap, golden dust flying out, a flare of
 * light across the screen - then the doorway passes by, as if walking in. {@link Darshan} draws what is seen then: the conch and the
 * turning discus in their flames beside the picture, and the aarti going round it. The clock is
 * set by the intro ({@link #setTime}).
 */
final class Temple extends View {

    /** When each part happens (ms from the intro's start). */
    static final float APPEAR_FROM = 820, APPEAR_TO = 1250, TORAN_FROM = 980, SEAM_FROM = 1250,
            OPEN_FROM = 1700, OPEN_TO = 2450, THROUGH_FROM = 2300, THROUGH_TO = 2850;
    /** How far the doors open (radians). */
    private static final float OPEN = (float) Math.toRadians(80);

    private static final int DARK = 0xFF6E3F08;
    private static final int[] FLAME = {0xFFFF5A00, 0xFFFFA000, 0xFFFFF0A0};
    private static final int[] MARIGOLDS = {0xFFFF8F00, 0xFFFFC107, 0xFFFF6F00};

    private final float d;
    private float t, cx = -1, cy, stage, fade = 1;
    // The doorway, in pixels.
    private float dw, dh, l, r, top, bottom, f, lt, rc;
    private Bitmap leftDoor, rightDoor;
    private final Matrix m = new Matrix();
    private final float[] src = new float[8], dst = new float[8];
    private final Path frame = new Path(), crest = new Path(), crestInner = new Path();
    private final Path flame = flameTongue(), namamU = namamU(), namamFlame = namamFlame(), leaf = mangoLeaf();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint frameFill = new Paint(Paint.ANTI_ALIAS_FLAG), crestFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG), seam = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), stud = stud(), studShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flameFill = flamePaint(), leafFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint[] marigold = new Paint[MARIGOLDS.length];
    /** The light through the gap (across it: -1..1), the flare's streak and its ghosts (for a circle of 1), the dust. */
    private final Paint shaft = new Paint(Paint.ANTI_ALIAS_FLAG), flare = new Paint(Paint.ANTI_ALIAS_FLAG),
            ghost = new Paint(Paint.ANTI_ALIAS_FLAG), dust = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Golden dust from the gap: {where along it (0..1), across (dp a second), up (dp a second), size (dp), life (ms)}. */
    private final float[][] motes;
    /** The flare's ghosts: {how far along their line, size (dp)}. */
    private static final float[][] GHOSTS = {{0.42f, 10}, {0.72f, 24}, {1.12f, 15}};
    /** The bell's blow (ms): the doors shudder with it; the dust and the flare start with it. */
    private static final float STRIKE = OPEN_FROM - 10;

    Temple(Context c, float density) {
        super(c);
        d = density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        studShadow.setColor(0x66000000);
        leafFill.setShader(new LinearGradient(0, 0, 0, 1, 0xFF2F7D32, 0xFF1B5E20, Shader.TileMode.CLAMP));
        for (int i = 0; i < MARIGOLDS.length; i++) {
            marigold[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
            marigold[i].setShader(new RadialGradient(-0.3f, -0.3f, 1.4f, new int[] {0xFFFFF3B0, MARIGOLDS[i], 0xFFB04000},
                    new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        }
        glow.setShader(new RadialGradient(0, 0, 1, new int[] {0xCCFFE9A8, 0x40FFB300, 0x00FF9800},
                new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        shaft.setShader(new LinearGradient(-1, 0, 1, 0, new int[] {0x00FFE9A8, 0xB3FFF3D6, 0xE6FFFFFF, 0xB3FFF3D6, 0x00FFE9A8},
                new float[] {0f, 0.3f, 0.5f, 0.7f, 1f}, Shader.TileMode.CLAMP));
        flare.setShader(new RadialGradient(0, 0, 1, new int[] {0xFFFFFFFF, 0xB3FFE6A8, 0x33FFB300, 0x00FFB300},
                new float[] {0f, 0.18f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        ghost.setShader(new RadialGradient(0, 0, 1, new int[] {0x14FFF1C8, 0x38FFE0A0, 0x1A9AD8FF, 0x00FFFFFF},
                new float[] {0f, 0.7f, 0.9f, 1f}, Shader.TileMode.CLAMP));
        dust.setColor(0xFFFFE08A);
        java.util.Random rnd = new java.util.Random(31); // the same dust every time
        motes = new float[46][];
        for (int i = 0; i < motes.length; i++) {
            float dir = rnd.nextBoolean() ? 1 : -1;
            motes[i] = new float[] {0.05f + rnd.nextFloat() * 0.9f, dir * (50 + rnd.nextFloat() * 170), 20 + rnd.nextFloat() * 60,
                    0.9f + rnd.nextFloat() * 1.8f, 700 + rnd.nextFloat() * 700};
        }
    }

    /** Where the picture is (its middle) and its size: the doorway is built round it. */
    void centre(float x, float y, float stageSize) {
        if (x == cx && y == cy && stageSize == stage) return;
        cx = x;
        cy = y;
        stage = stageSize;
        dw = stage * 0.90f;
        dh = stage * 1.12f;
        float room = getWidth() > 0 ? getWidth() : dw * 1.2f;
        if (dw * 1.13f > room - 8 * d) { // a narrow screen: the doorway fits it
            float k = (room - 8 * d) / (dw * 1.13f);
            dw *= k;
            dh *= k;
        }
        f = dw * 0.065f;
        l = cx - dw / 2;
        r = cx + dw / 2;
        top = cy - dh / 2;
        bottom = cy + dh / 2;
        lt = top - f * 1.6f;
        rc = Math.max(dw * 0.09f, Math.min(dw * 0.17f, (lt - 6 * d) / 1.36f));

        frame.reset();
        frame.addRect(l - f, lt, r + f, bottom + f * 0.6f, Path.Direction.CW);
        frame.addRect(l, top, r, bottom, Path.Direction.CW);
        frame.setFillType(Path.FillType.EVEN_ODD);
        frameFill.setShader(new LinearGradient(0, lt, 0, bottom + f, new int[] {0xFF94601A, 0xFF5E3A0C, 0xFF3E2408},
                new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        crest.reset();
        crest.addArc(new RectF(cx - rc, lt - rc, cx + rc, lt + rc), 180, 180);
        crest.close();
        crestInner.reset();
        crestInner.addArc(new RectF(cx - rc * 0.8f, lt - rc * 0.8f, cx + rc * 0.8f, lt + rc * 0.8f), 180, 180);
        crestInner.close();
        crestFill.setShader(new RadialGradient(cx, lt - rc * 0.4f, rc * 1.2f, new int[] {0xFFFFE08A, 0xFFE9A732, 0xFFA86A14},
                new float[] {0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        float sw = dw * 0.045f;
        seam.setShader(new LinearGradient(cx - sw, 0, cx + sw, 0, new int[] {0x00FFE9A8, 0xFFFFF6D6, 0x00FFE9A8},
                new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));

        // The two doors are drawn once into pictures, then only turned.
        int w = Math.max(1, Math.round(dw / 2)), h = Math.max(1, Math.round(dh));
        leftDoor = rightDoor = null; // older ones left to the garbage collector (one may still be on its way to the screen)
        try {
            leftDoor = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            door(new Canvas(leftDoor), w, h, false);
            rightDoor = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas rc2 = new Canvas(rightDoor);
            rc2.translate(w, 0);
            rc2.scale(-1, 1); // drawn mirrored: its ring handle by the middle, its hinge on the right
            door(rc2, w, h, true);
        } catch (OutOfMemoryError e) {
            leftDoor = rightDoor = null; // no doors then: the rest still plays
        }
        invalidate();
    }

    void setTime(float ms) {
        t = ms;
        if (cx >= 0) {
            // Walking in through the doorway: it grows past and fades.
            float through = IntroScene.smooth((ms - THROUGH_FROM) / (THROUGH_TO - THROUGH_FROM));
            setPivotX(cx);
            setPivotY(cy);
            setScaleX(1 + 0.5f * through);
            setScaleY(1 + 0.5f * through);
            float appear = IntroScene.smooth((ms - APPEAR_FROM) / (APPEAR_TO - APPEAR_FROM));
            setAlpha(appear * (1 - through) * fade);
        }
        invalidate();
    }

    /** Dims it all (the intro fading away early): 1 as it is, 0 gone. */
    void setFade(float k) {
        fade = k;
        setTime(t);
    }

    /** Done with: the doors' pictures let go (not recycled: the last frame may still be drawing them). */
    void release() {
        leftDoor = rightDoor = null;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (cx < 0 || t < APPEAR_FROM || t > THROUGH_TO) return;

        // The light the doors come out of.
        float lightUp = IntroScene.clamp((t - APPEAR_FROM) / 200f) * (1 - IntroScene.clamp((t - 1150) / 350f));
        if (lightUp > 0) {
            canvas.save();
            canvas.translate(cx, cy);
            canvas.scale(dh * 0.8f, dh * 0.8f);
            glow.setAlpha(Math.round(255 * lightUp));
            canvas.drawCircle(0, 0, 1, glow);
            canvas.restore();
        }

        // As the bell strikes, the doorway shudders a moment.
        int shook = canvas.save();
        float hit = (t - STRIKE) / 190f;
        if (hit > 0 && hit < 1) canvas.translate(2.2f * d * (float) Math.sin(hit * 46) * (1 - hit) * (1 - hit), 0);

        // The doorway: posts and lintel, gold edges, studs.
        canvas.drawPath(frame, frameFill);
        line.setColor(0xFFFFC94D);
        line.setStrokeWidth(f * 0.1f);
        canvas.drawRect(l - f, lt, r + f, bottom + f * 0.6f, line);
        line.setStrokeWidth(f * 0.12f);
        canvas.drawRect(l - f * 0.25f, top - f * 0.25f, r + f * 0.25f, bottom, line);
        float yb = (lt + top - f * 0.25f) / 2;
        for (int i = 0; i < 11; i++) studAt(canvas, l + dw * (i + 0.5f) / 11, yb, f * 0.17f);
        for (float y = top + f * 0.5f; y < bottom; y += f * 1.1f) {
            studAt(canvas, l - f * 0.62f, y, f * 0.15f);
            studAt(canvas, r + f * 0.62f, y, f * 0.15f);
        }

        // The crest: flames round a half sun of gold, the Tirunamam in it.
        for (int k = 0; k < 13; k++) {
            double a = Math.PI + Math.PI * (k + 0.5) / 13;
            float fl = 1 + 0.15f * (float) Math.sin(t * 0.01f + k * 1.9f);
            canvas.save();
            canvas.translate(cx + (float) Math.cos(a) * rc, lt + (float) Math.sin(a) * rc);
            canvas.rotate((float) Math.toDegrees(a) + 90);
            canvas.scale(rc * 0.16f, rc * 0.34f * fl);
            canvas.drawPath(flame, flameFill);
            canvas.restore();
        }
        canvas.drawPath(crest, crestFill);
        line.setColor(DARK);
        line.setStrokeWidth(f * 0.12f);
        canvas.drawPath(crest, line);
        paint.setShader(null);
        paint.setColor(0xFF4A1E06);
        canvas.drawPath(crestInner, paint);
        namam(canvas, cx, lt - rc * 0.38f, rc * 0.36f);

        // The doors, turning inward on their hinges.
        float open = OPEN * IntroScene.smooth((t - OPEN_FROM) / (OPEN_TO - OPEN_FROM));
        if (leftDoor != null && rightDoor != null) {
            float w = dw / 2;
            leaf(canvas, leftDoor, l, l + w, open, w);
            leaf(canvas, rightDoor, r, r - w, open, w);
        }

        // A line of light between them, brightening - until they part.
        float glowSeam = IntroScene.clamp((t - SEAM_FROM) / 420f) * (1 - IntroScene.clamp((t - OPEN_FROM) / 180f));
        if (glowSeam > 0) {
            seam.setAlpha(Math.round(255 * glowSeam));
            canvas.drawRect(cx - dw * 0.045f, top, cx + dw * 0.045f, bottom, seam);
        }

        // The toran: marigolds hung across the lintel, mango leaves under them; it drops into place.
        float drop = IntroScene.overshoot(IntroScene.clamp((t - TORAN_FROM) / 450f));
        if (drop > 0) toran(canvas, (1 - drop) * -f * 3);
        canvas.restoreToCount(shook);

        // A shaft of light bursting through the gap as they part, then softening.
        float beam = IntroScene.smooth((t - OPEN_FROM) / 130f) * (1 - IntroScene.smooth((t - 2020) / 380f));
        if (beam > 0) {
            float half = dw / 2, dist = dh * 2.4f;
            float gap = half * (1 - (float) Math.cos(open)) * dist / (dist + half * (float) Math.sin(open)); // the middle to a door's edge
            canvas.save();
            canvas.translate(cx, 0);
            canvas.scale(gap + dw * 0.07f, 1);
            shaft.setAlpha(Math.round(255 * beam));
            canvas.drawRect(-1, top - dh * 0.04f, 1, bottom + dh * 0.04f, shaft);
            canvas.restore();
            canvas.save();
            canvas.translate(cx, cy);
            canvas.scale(dw * 0.55f, dh * 0.42f);
            glow.setAlpha(Math.round(200 * beam));
            canvas.drawCircle(0, 0, 1, glow);
            canvas.restore();
        }

        // Golden dust flying out of the gap.
        float age = t - STRIKE - 20;
        if (age > 0) {
            float sec = age / 1000f;
            for (float[] mo : motes) {
                if (age >= mo[4]) continue;
                float u = age / mo[4];
                float x = cx + mo[1] * d * sec, y = top + mo[0] * dh - mo[2] * d * sec + 40 * d * sec * sec;
                float a = (1 - u) * (1 - u) * Math.min(1f, age / 60f);
                dust.setAlpha(Math.round(70 * a));
                canvas.drawCircle(x, y, mo[3] * d * 2.6f, dust);
                dust.setAlpha(Math.round(235 * a));
                canvas.drawCircle(x, y, mo[3] * d, dust);
            }
        }

        // A flare across the screen, as a camera catches a sudden light: a long streak, a star, ghosts.
        float fl = IntroScene.smooth((t - STRIKE) / 140f) * (1 - IntroScene.smooth((t - 1900) / 520f));
        if (fl > 0) {
            int sw = getWidth(), sh = getHeight();
            flare.setAlpha(Math.round(235 * fl));
            canvas.save();
            canvas.translate(cx, cy);
            canvas.scale(sw * 0.8f, 5 * d);
            canvas.drawCircle(0, 0, 1, flare);
            canvas.restore();
            canvas.save();
            canvas.translate(cx, cy);
            canvas.scale(dw * 0.22f, dw * 0.22f);
            canvas.drawCircle(0, 0, 1, flare);
            canvas.restore();
            float gx = sw * 0.84f - cx, gy = sh * 0.8f - cy;
            ghost.setAlpha(Math.round(255 * fl));
            for (float[] g : GHOSTS) {
                canvas.save();
                canvas.translate(cx + gx * g[0], cy + gy * g[0]);
                canvas.scale(g[1] * d, g[1] * d);
                canvas.drawCircle(0, 0, 1, ghost);
                canvas.restore();
            }
        }
    }

    /** One door, from its hinge at {@code hingeX} to its edge at {@code edgeX} when shut, opened {@code open}. */
    private void leaf(Canvas canvas, Bitmap door, float hingeX, float edgeX, float open, float w) {
        float dist = dh * 2.4f; // how far away the eye is: the far edge looks smaller as it goes in
        float z = w * (float) Math.sin(open);
        float side = Math.signum(edgeX - hingeX);
        float fx = hingeX + side * w * (float) Math.cos(open);
        float k = dist / (dist + z);
        float ex = cx + (fx - cx) * k, et = cy + (top - cy) * k, eb = cy + (bottom - cy) * k;
        float bw = door.getWidth(), bh = door.getHeight();
        src[0] = 0; src[1] = 0; src[2] = bw; src[3] = 0; src[4] = bw; src[5] = bh; src[6] = 0; src[7] = bh;
        if (side > 0) { // the left door: its hinge is the picture's left side
            dst[0] = hingeX; dst[1] = top; dst[2] = ex; dst[3] = et; dst[4] = ex; dst[5] = eb; dst[6] = hingeX; dst[7] = bottom;
        } else { // the right door: its hinge is the picture's right side
            dst[0] = ex; dst[1] = et; dst[2] = hingeX; dst[3] = top; dst[4] = hingeX; dst[5] = bottom; dst[6] = ex; dst[7] = eb;
        }
        if (!m.setPolyToPoly(src, 0, dst, 0, 4)) return;
        canvas.save();
        canvas.concat(m);
        canvas.drawBitmap(door, 0, 0, bitmapPaint);
        int shade = Math.round(165 * (float) Math.sin(open)); // turned from the light, it darkens
        if (shade > 0) {
            paint.setShader(null);
            paint.setColor((shade << 24) | 0x1E0A00);
            canvas.drawRect(0, 0, bw, bh, paint);
        }
        canvas.restore();
    }

    private void toran(Canvas canvas, float dy) {
        float x0 = l - f * 0.7f, x1 = r + f * 0.7f, y = top - f * 0.3f + dy, sag = f;
        int n = 15;
        for (int i = 1; i < n; i += 2) { // the mango leaves, behind the flowers
            float u = i / (float) n, x = x0 + (x1 - x0) * u, yy = y + sag * 4 * u * (1 - u);
            canvas.save();
            canvas.translate(x, yy);
            canvas.rotate(6 * (float) Math.sin(t * 0.003f + i));
            canvas.scale(f * 0.42f, f * 1.15f);
            canvas.drawPath(leaf, leafFill);
            line.setColor(0xFF9CCC65);
            line.setStrokeWidth(0.05f);
            canvas.drawLine(0, 0.04f, 0, 0.9f, line);
            canvas.restore();
        }
        for (int i = 0; i <= n; i++) {
            float u = i / (float) n, x = x0 + (x1 - x0) * u, yy = y + sag * 4 * u * (1 - u), rr = f * 0.45f;
            canvas.save();
            canvas.translate(x, yy);
            canvas.scale(rr, rr);
            canvas.drawCircle(0, 0, 1, marigold[i % MARIGOLDS.length]);
            paint.setShader(null);
            paint.setColor(i % 2 == 0 ? 0x44FFE082 : 0x55FFFFFF);
            for (int a = 0; a < 6; a++) {
                double an = a * Math.PI / 3 + i;
                canvas.drawCircle((float) Math.cos(an) * 0.6f, (float) Math.sin(an) * 0.6f, 0.32f, paint);
            }
            canvas.restore();
        }
    }

    private void studAt(Canvas canvas, float x, float y, float radius) {
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(radius, radius);
        canvas.drawCircle(0, 0.18f, 1, studShadow);
        canvas.drawCircle(0, 0, 1, stud);
        canvas.restore();
    }

    /** The Tirunamam: a white U, a red flame in it, edged in gold. */
    private void namam(Canvas canvas, float x, float y, float s) {
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(s, s);
        paint.setShader(null);
        paint.setColor(0xFFFFFBF0);
        canvas.drawPath(namamU, paint);
        line.setColor(0xFFB8862B);
        line.setStrokeWidth(0.05f);
        canvas.drawPath(namamU, line);
        paint.setColor(0xFFD71F1F);
        canvas.drawPath(namamFlame, paint);
        line.setColor(0xFFFFC233);
        canvas.drawPath(namamFlame, line);
        canvas.restore();
    }

    // ---- a door, drawn once ----------------------------------------------------------------------

    /** A gold door in a {@code w} x {@code h} box, its edge (and ring handle) on the right: the conch on it, or the discus. */
    private void door(Canvas c, float w, float h, boolean discus) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, h, new int[] {0xFFF9CF63, 0xFFE9AA34, 0xFFC27C1A}, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(new LinearGradient(0, 0, w, h * 0.4f, new int[] {0x00FFFFFF, 0x40FFF6D8, 0x00FFFFFF}, new float[] {0.2f, 0.45f, 0.7f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        float k = w * 0.035f;
        Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
        s.setStyle(Paint.Style.STROKE);
        s.setStrokeJoin(Paint.Join.ROUND);
        s.setStrokeCap(Paint.Cap.ROUND);
        s.setColor(DARK);
        s.setStrokeWidth(k * 0.6f);
        c.drawRect(k * 0.5f, k * 0.5f, w - k * 0.5f, h - k * 0.5f, s);
        s.setColor(0x88FFF2C0);
        s.setStrokeWidth(k * 0.3f);
        c.drawRect(k * 1.1f, k * 1.1f, w - k * 1.1f, h - k * 1.1f, s);
        float[][] panels = {{0.07f, 0.21f}, {0.27f, 0.63f}, {0.69f, 0.93f}};
        for (float[] pn : panels) {
            RectF box = new RectF(w * 0.14f, h * pn[0], w * 0.86f, h * pn[1]);
            p.setShader(null);
            p.setColor(0x2A3A1A00);
            c.drawRoundRect(box, k, k, p);
            s.setColor(0x99FFF2C0);
            s.setStrokeWidth(k * 0.5f);
            c.drawRoundRect(box, k, k, s);
            box.inset(k * 0.35f, k * 0.35f);
            s.setColor(DARK);
            s.setStrokeWidth(k * 0.45f);
            c.drawRoundRect(box, k, k, s);
        }
        for (float y : new float[] {0.035f, 0.24f, 0.66f, 0.965f}) {
            for (float x : new float[] {0.24f, 0.5f, 0.76f}) studAt(c, w * x, h * y, w * 0.032f);
        }
        lotus(c, w / 2, h * 0.185f, w * 0.11f);
        lotus(c, w / 2, h * 0.88f, w * 0.15f);
        if (discus) embossedChakra(c, w / 2, h * 0.45f, w * 0.24f);
        else embossedShankha(c, w / 2, h * 0.45f, h * 0.15f);
        // The ring handle by the edge.
        float hx = w * 0.9f, hy = h * 0.52f;
        studAt(c, hx, hy, w * 0.03f);
        s.setColor(DARK);
        s.setStrokeWidth(w * 0.022f);
        c.drawCircle(hx, hy + w * 0.075f, w * 0.065f, s);
        s.setColor(0xFFFFD766);
        s.setStrokeWidth(w * 0.012f);
        c.drawCircle(hx, hy + w * 0.075f, w * 0.065f, s);
        // In shadow by the hinge (on the left of this box).
        p.setShader(new LinearGradient(0, 0, w * 0.24f, 0, 0x66301400, 0x00301400, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
    }

    /** A lotus carved in a panel: five petals on a line. */
    private static void lotus(Canvas c, float x, float y, float s) {
        Path petal = new Path();
        petal.moveTo(0, 0);
        petal.cubicTo(0.28f, -0.35f, 0.18f, -0.75f, 0, -1);
        petal.cubicTo(-0.18f, -0.75f, -0.28f, -0.35f, 0, 0);
        petal.close();
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(0x55FFF0B0);
        edge.setStyle(Paint.Style.STROKE);
        edge.setColor(DARK);
        edge.setStrokeWidth(0.06f);
        c.save();
        c.translate(x, y);
        c.scale(s, s);
        for (int a : new int[] {-62, -31, 0, 31, 62}) {
            c.save();
            c.rotate(a);
            if (a != 0) c.scale(0.9f, 0.9f);
            c.drawPath(petal, fill);
            c.drawPath(petal, edge);
            c.restore();
        }
        edge.setStrokeWidth(0.07f);
        c.drawLine(-0.9f, 0.06f, 0.9f, 0.06f, edge);
        c.restore();
    }

    private static void embossedShankha(Canvas c, float x, float y, float s) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), e = new Paint(Paint.ANTI_ALIAS_FLAG);
        e.setStyle(Paint.Style.STROKE);
        e.setStrokeCap(Paint.Cap.ROUND);
        e.setStrokeJoin(Paint.Join.ROUND);
        e.setColor(DARK);
        Path body = shankhaBody();
        c.save();
        c.translate(x, y);
        c.scale(s, s);
        c.save();
        c.translate(0.03f, 0.04f);
        p.setColor(0x66000000);
        c.drawPath(body, p);
        c.restore();
        p.setShader(new LinearGradient(-0.4f, -0.6f, 0.4f, 0.7f, new int[] {0xFFFFF0B8, 0xFFFFC94D, 0xFFD69420}, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawPath(body, p);
        p.setShader(null);
        p.setColor(0xFFB97A16);
        c.drawPath(shankhaMouth(), p);
        e.setStrokeWidth(0.03f);
        for (Path ln : shankhaLines()) c.drawPath(ln, e);
        e.setStrokeWidth(0.04f);
        c.drawPath(body, e);
        Path cap = shankhaCap();
        p.setColor(0xFFFFD766);
        c.drawPath(cap, p);
        e.setStrokeWidth(0.03f);
        c.drawPath(cap, e);
        e.setStrokeWidth(0.07f);
        c.drawPath(shankhaBand(), e);
        c.restore();
    }

    private static void embossedChakra(Canvas c, float x, float y, float s) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), e = new Paint(Paint.ANTI_ALIAS_FLAG);
        e.setStyle(Paint.Style.STROKE);
        e.setColor(DARK);
        Paint gold = new Paint(Paint.ANTI_ALIAS_FLAG);
        gold.setShader(new RadialGradient(-0.3f, -0.3f, 1.5f, new int[] {0xFFFFF0B8, 0xFFFFC94D, 0xFFD69420}, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.save();
        c.translate(x, y);
        c.scale(s, s);
        Path flame = flameTongue();
        Paint ff = new Paint(Paint.ANTI_ALIAS_FLAG);
        ff.setColor(0xFFFFC94D);
        e.setStrokeWidth(0.12f);
        for (int k = 0; k < 16; k++) { // little flames round it, embossed too
            c.save();
            c.rotate(k * 22.5f);
            c.translate(0, -1);
            c.scale(0.16f, 0.26f);
            c.drawPath(flame, ff);
            c.drawPath(flame, e);
            c.restore();
        }
        p.setColor(0x55000000);
        c.drawCircle(0.04f, 0.05f, 1, p);
        p.setColor(0xFFB97A16);
        c.drawCircle(0, 0, 0.8f, p);
        Path[] parts = chakraParts();
        for (int i = 0; i < 4; i++) c.drawPath(parts[i], gold);
        p.setColor(DARK);
        c.drawPath(parts[4], p);
        e.setStrokeWidth(0.04f);
        c.drawCircle(0, 0, 1, e);
        e.setStrokeWidth(0.03f);
        c.drawCircle(0, 0, 0.8f, e);
        c.restore();
    }

    // ---- shapes, in a unit box ----------------------------------------------------------------

    /** The conch: spire up (under its cap), mouth on the right, the spout below; about 1 wide, 1.6 tall. */
    static Path shankhaBody() {
        Path p = new Path();
        p.moveTo(-0.04f, -0.62f);
        p.cubicTo(0.08f, -0.52f, 0.18f, -0.46f, 0.24f, -0.36f);
        p.cubicTo(0.42f, -0.26f, 0.53f, -0.04f, 0.48f, 0.16f);
        p.cubicTo(0.44f, 0.36f, 0.31f, 0.50f, 0.18f, 0.58f);
        p.cubicTo(0.13f, 0.66f, 0.10f, 0.74f, 0.04f, 0.82f);
        p.cubicTo(-0.02f, 0.85f, -0.07f, 0.81f, -0.09f, 0.75f);
        p.cubicTo(-0.31f, 0.52f, -0.45f, 0.20f, -0.41f, -0.06f);
        p.cubicTo(-0.38f, -0.24f, -0.32f, -0.34f, -0.25f, -0.40f);
        p.cubicTo(-0.18f, -0.50f, -0.11f, -0.57f, -0.04f, -0.62f);
        p.close();
        return p;
    }

    static Path shankhaMouth() {
        Path p = new Path();
        p.moveTo(0.15f, -0.28f);
        p.cubicTo(0.35f, -0.14f, 0.40f, 0.12f, 0.31f, 0.33f);
        p.cubicTo(0.25f, 0.47f, 0.15f, 0.55f, 0.08f, 0.63f);
        p.cubicTo(0.10f, 0.40f, 0.16f, 0.10f, 0.15f, -0.28f);
        p.close();
        return p;
    }

    /** The growth lines across the conch. */
    static Path[] shankhaLines() {
        float[][] q = {{-0.39f, -0.12f, -0.14f, 0f, 0.13f, -0.18f}, {-0.40f, 0.12f, -0.12f, 0.25f, 0.14f, 0.06f},
                {-0.33f, 0.38f, -0.09f, 0.50f, 0.11f, 0.36f}};
        Path[] out = new Path[q.length];
        for (int i = 0; i < q.length; i++) {
            out[i] = new Path();
            out[i].moveTo(q[i][0], q[i][1]);
            out[i].quadTo(q[i][2], q[i][3], q[i][4], q[i][5]);
        }
        return out;
    }

    /** The gold crown on the conch's spire: three rings, a knob on top. */
    static Path shankhaCap() {
        Path p = new Path();
        p.moveTo(-0.27f, -0.38f);
        p.quadTo(-0.01f, -0.26f, 0.26f, -0.38f);
        p.lineTo(0.20f, -0.47f);
        p.quadTo(0f, -0.40f, -0.21f, -0.47f);
        p.close();
        p.moveTo(-0.20f, -0.49f);
        p.quadTo(0f, -0.42f, 0.19f, -0.49f);
        p.lineTo(0.13f, -0.60f);
        p.quadTo(0f, -0.55f, -0.14f, -0.60f);
        p.close();
        p.moveTo(-0.13f, -0.62f);
        p.quadTo(0f, -0.58f, 0.12f, -0.62f);
        p.lineTo(0.05f, -0.73f);
        p.quadTo(0f, -0.71f, -0.06f, -0.73f);
        p.close();
        p.addCircle(0, -0.78f, 0.055f, Path.Direction.CW);
        return p;
    }

    /** The gold band round the conch, low down. */
    static Path shankhaBand() {
        Path p = new Path();
        p.moveTo(-0.29f, 0.47f);
        p.quadTo(-0.06f, 0.60f, 0.19f, 0.52f);
        return p;
    }

    /** A tongue of flame: its foot on the x axis, its tip at (0, -1), curling a little. */
    static Path flameTongue() {
        Path p = new Path();
        p.moveTo(-0.36f, 0.05f);
        p.cubicTo(-0.46f, -0.32f, -0.12f, -0.52f, 0.08f, -1f);
        p.cubicTo(0.04f, -0.62f, 0.44f, -0.42f, 0.36f, 0.05f);
        p.quadTo(0f, 0.16f, -0.36f, 0.05f);
        p.close();
        return p;
    }

    /** The discus, radius 1: its rim, its inner ring, sixteen spokes, the hub, a ring of beads. */
    static Path[] chakraParts() {
        Path rim = new Path();
        rim.addCircle(0, 0, 1, Path.Direction.CW);
        rim.addCircle(0, 0, 0.8f, Path.Direction.CW);
        rim.setFillType(Path.FillType.EVEN_ODD);
        Path ring = new Path();
        ring.addCircle(0, 0, 0.30f, Path.Direction.CW);
        ring.addCircle(0, 0, 0.22f, Path.Direction.CW);
        ring.setFillType(Path.FillType.EVEN_ODD);
        Path spokes = new Path();
        for (int k = 0; k < 16; k++) {
            double a = 2 * Math.PI * k / 16;
            float w = k % 2 == 0 ? 0.075f : 0.05f, ca = (float) Math.cos(a), sa = (float) Math.sin(a), nx = -sa, ny = ca;
            float r0 = 0.28f, r1 = 0.82f, rm = (r0 + r1) / 2;
            spokes.moveTo(ca * r0 + nx * w * 0.5f, sa * r0 + ny * w * 0.5f);
            spokes.quadTo(ca * rm + nx * w * 1.6f, sa * rm + ny * w * 1.6f, ca * r1, sa * r1);
            spokes.quadTo(ca * rm - nx * w * 1.6f, sa * rm - ny * w * 1.6f, ca * r0 - nx * w * 0.5f, sa * r0 - ny * w * 0.5f);
            spokes.close();
        }
        Path hub = new Path();
        hub.addCircle(0, 0, 0.14f, Path.Direction.CW);
        Path beads = new Path();
        for (int k = 0; k < 24; k++) {
            double a = 2 * Math.PI * (k + 0.5) / 24;
            beads.addCircle((float) Math.cos(a) * 0.9f, (float) Math.sin(a) * 0.9f, 0.035f, Path.Direction.CW);
        }
        return new Path[] {spokes, rim, ring, hub, beads};
    }

    /** The Tirunamam's white U (about 1.1 wide, 1.9 tall). */
    private static Path namamU() {
        Path u = new Path();
        u.moveTo(-0.55f, -0.9f);
        u.lineTo(-0.28f, -0.9f);
        u.lineTo(-0.28f, 0.25f);
        u.quadTo(0, 0.55f, 0.28f, 0.25f);
        u.lineTo(0.28f, -0.9f);
        u.lineTo(0.55f, -0.9f);
        u.lineTo(0.55f, 0.3f);
        u.quadTo(0, 0.95f, -0.55f, 0.3f);
        u.close();
        return u;
    }

    private static Path namamFlame() {
        Path f = new Path();
        f.moveTo(0, -1);
        f.cubicTo(0.16f, -0.4f, 0.17f, 0.05f, 0, 0.32f);
        f.cubicTo(-0.17f, 0.05f, -0.16f, -0.4f, 0, -1);
        f.close();
        return f;
    }

    /** A mango leaf hanging from its stalk at (0, 0), 1 long. */
    private static Path mangoLeaf() {
        Path p = new Path();
        p.moveTo(0, 0);
        p.cubicTo(0.42f, 0.25f, 0.30f, 0.8f, 0, 1);
        p.cubicTo(-0.30f, 0.8f, -0.42f, 0.25f, 0, 0);
        p.close();
        return p;
    }

    /** A brass stud's shine, for a circle of radius 1. */
    private static Paint stud() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new RadialGradient(-0.35f, -0.4f, 1.3f, new int[] {0xFFFFF6D0, 0xFFFFC23A, 0xFF9A6410},
                new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        return p;
    }

    /** Fire, for a flame tongue: deep orange at its foot, pale gold at its tip. */
    static Paint flamePaint() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0.1f, 0, -1, FLAME, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        return p;
    }

    /**
     * What is seen when the doors have opened, in front of the picture: the conch (white, its gold
     * crown and band, in a ring of flames) at its upper left and the discus (gold, turning, in its
     * flames) at its upper right; a garland of marigolds and jasmine with a gold medallion, lowered
     * until it hangs from them round the picture; and the aarti - a camphor flame on a brass plate -
     * going round the picture twice, clockwise, leaving a trail of light.
     */
    static final class Darshan extends View {

        static final float SHANKHA_AT = 2600, CHAKRA_AT = 2750, GARLAND_AT = 3050, AARTI_FROM = 2900, AARTI_TO = 4400;
        /** How long the garland takes to come down; how many points its curve is followed by. */
        private static final float LOWER_MS = 420;
        private static final int STEPS = 64;
        private static final int[] MARIGOLD = {0xFFFF8F00, 0xFFFFC107, 0xFFFF6F00};

        private final float d;
        private float t, cx = -1, cy, stage;
        private final Path body = shankhaBody(), mouth = shankhaMouth(), cap = shankhaCap(), band = shankhaBand(),
                flame = flameTongue(), lamp = new Path();
        private final Path[] lines = shankhaLines(), chakra = chakraParts();
        private final Paint fire = flamePaint(), paint = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pearl = new Paint(Paint.ANTI_ALIAS_FLAG), pink = new Paint(Paint.ANTI_ALIAS_FLAG),
                crown = new Paint(Paint.ANTI_ALIAS_FLAG), gold = new Paint(Paint.ANTI_ALIAS_FLAG),
                glow = new Paint(Paint.ANTI_ALIAS_FLAG), plate = new Paint(Paint.ANTI_ALIAS_FLAG),
                camphor = new Paint(Paint.ANTI_ALIAS_FLAG), trail = new Paint(Paint.ANTI_ALIAS_FLAG),
                trailSoft = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix turn = new Matrix();
        private final RectF oval = new RectF();
        private final Paint[] flower = new Paint[MARIGOLD.length];
        private final Paint jasmine = new Paint(Paint.ANTI_ALIAS_FLAG), shadow = new Paint(Paint.ANTI_ALIAS_FLAG),
                medal = new Paint(Paint.ANTI_ALIAS_FLAG), ruby = new Paint(Paint.ANTI_ALIAS_FLAG);
        /** The garland's curve (pixels), how far along it each point is, and a point found on it. */
        private final float[] gx = new float[STEPS + 1], gy = new float[STEPS + 1], along = new float[STEPS + 1], at = new float[2];

        Darshan(Context c, float density) {
            super(c);
            d = density;
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            pearl.setShader(new LinearGradient(-0.45f, -0.5f, 0.45f, 0.7f, new int[] {0xFFFFFFFF, 0xFFF8F0E2, 0xFFE0CBB0},
                    new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            pink.setShader(new LinearGradient(0.1f, -0.3f, 0.3f, 0.6f, new int[] {0xFFFFD2BC, 0xFFF29A80, 0xFFC9604E},
                    new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            crown.setShader(new LinearGradient(0, -0.8f, 0, -0.3f, new int[] {0xFFFFF2B8, 0xFFFFC233, 0xFFC98A10},
                    new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            gold.setShader(new RadialGradient(-0.3f, -0.3f, 1.5f, new int[] {0xFFFFF0B0, 0xFFFFC233, 0xFFC98A10},
                    new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            glow.setShader(new RadialGradient(0, 0, 1, new int[] {0xCCFFC04D, 0x44FFC04D, 0x00FFC04D},
                    new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            plate.setShader(new LinearGradient(0, -4, 0, 6, new int[] {0xFFFFE9A0, 0xFFE0A030, 0xFF8A5A0C},
                    new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            camphor.setShader(new LinearGradient(0, -1, 0, 0.5f, new int[] {0xFFFFFFFF, 0xFFFFE27A, 0xFFFF7A00},
                    new float[] {0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
            lamp.moveTo(0, -1);
            lamp.cubicTo(0.55f, -0.4f, 0.48f, 0.42f, 0, 0.5f);
            lamp.cubicTo(-0.48f, 0.42f, -0.55f, -0.4f, 0, -1);
            lamp.close();
            trail.setStyle(Paint.Style.STROKE);
            trail.setStrokeCap(Paint.Cap.ROUND);
            trailSoft.setStyle(Paint.Style.STROKE);
            trailSoft.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < MARIGOLD.length; i++) {
                flower[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
                flower[i].setShader(new RadialGradient(-0.3f, -0.35f, 1.4f, new int[] {0xFFFFF3B0, MARIGOLD[i], 0xFFB04000},
                        new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            }
            jasmine.setShader(new RadialGradient(-0.25f, -0.3f, 1.25f, new int[] {0xFFFFFFFF, 0xFFFFF8E8, 0xFFD6C9A8},
                    new float[] {0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
            shadow.setColor(0xFF000000);
            medal.setShader(new RadialGradient(-0.3f, -0.35f, 1.5f, new int[] {0xFFFFF3C0, 0xFFFFC233, 0xFFB57A0E},
                    new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            ruby.setShader(new RadialGradient(-0.25f, -0.3f, 1.1f, new int[] {0xFFFF9E9E, 0xFFD32F2F, 0xFF6A0A0A},
                    new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        }

        void centre(float x, float y, float stageSize) {
            if (x == cx && y == cy && stageSize == stage) return;
            cx = x;
            cy = y;
            stage = stageSize;
            trail.setStrokeWidth(4 * d);
            trailSoft.setStrokeWidth(16 * d);
            trail.setShader(new SweepGradient(cx, cy, new int[] {0x00FFF3C4, 0x00FFF3C4, 0xFFFFFBEA}, new float[] {0f, 0.6f, 1f}));
            trailSoft.setShader(new SweepGradient(cx, cy, new int[] {0x00FF9800, 0x00FF9800, 0xCCFFB74D}, new float[] {0f, 0.5f, 1f}));
            invalidate();
        }

        void setTime(float ms) {
            t = ms;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (cx < 0 || t < SHANKHA_AT) return;
            float side = Math.min(stage * 0.44f, getWidth() / 2f - stage * 0.085f * 1.45f - 2 * d);
            garland(canvas, side); // its ends behind the conch and the discus
            emerge(canvas, cx - side, cy - stage * 0.40f, (t - SHANKHA_AT) / 520f, false);
            emerge(canvas, cx + side, cy - stage * 0.40f, (t - CHAKRA_AT) / 520f, true);
            aarti(canvas);
        }

        /** The conch or the discus coming out of a burst of light, then staying, its flames alive. */
        private void emerge(Canvas canvas, float x, float y, float u, boolean discus) {
            if (u <= 0) return;
            float grow = IntroScene.overshoot(Math.min(1f, u)), fade = Math.min(1f, u * 2.2f);
            float burst = (1 - Math.min(1f, u)) * Math.min(1f, u * 4);
            if (burst > 0) { // the burst it comes out of
                canvas.save();
                canvas.translate(x, y);
                canvas.scale(stage * 0.30f, stage * 0.30f);
                glow.setAlpha(Math.round(255 * burst));
                canvas.drawCircle(0, 0, 1, glow);
                canvas.restore();
            }
            int layer = fade < 1 ? canvas.saveLayerAlpha(x - stage * 0.25f, y - stage * 0.25f, x + stage * 0.25f, y + stage * 0.25f,
                    Math.round(255 * fade)) : -1;
            canvas.save();
            canvas.translate(x, y);
            canvas.scale(grow, grow);
            if (discus) chakra(canvas, stage * 0.085f, (t - CHAKRA_AT) * 0.11f);
            else shankha(canvas, stage * 0.13f);
            canvas.restore();
            if (layer >= 0) canvas.restoreToCount(layer);
        }

        private void shankha(Canvas canvas, float s) {
            canvas.save();
            canvas.scale(s * 1.2f, s * 1.2f);
            glow.setAlpha(255);
            canvas.drawCircle(0, 0.05f, 1, glow);
            canvas.restore();
            canvas.save();
            canvas.scale(s, s);
            int n = 20;
            for (int k = 0; k < n; k++) { // a ring of flames round it (none at its foot)
                double a = -Math.PI / 2 + 2 * Math.PI * k / n;
                if (Math.sin(a) > 0.72) continue;
                float x = 0.46f * (float) Math.cos(a), y = 0.76f * (float) Math.sin(a);
                float ang = (float) Math.toDegrees(Math.atan2(Math.sin(a) / 0.76, Math.cos(a) / 0.46)) + 90;
                float fl = 1 + 0.15f * (float) Math.sin(t * 0.01f + k * 2.1f);
                canvas.save();
                canvas.translate(x, y);
                canvas.rotate(ang);
                canvas.scale(0.121f, 0.22f * fl);
                canvas.drawPath(flame, fire);
                canvas.restore();
            }
            canvas.drawPath(body, pearl);
            canvas.drawPath(mouth, pink);
            line.setColor(0x99B07A2A);
            line.setStrokeWidth(0.022f);
            for (Path ln : lines) canvas.drawPath(ln, line);
            line.setColor(0xFFE0A42E);
            line.setStrokeWidth(0.03f);
            canvas.drawPath(body, line);
            canvas.drawPath(cap, crown);
            line.setColor(0xFF8A5A0C);
            line.setStrokeWidth(0.02f);
            canvas.drawPath(cap, line);
            line.setStrokeWidth(0.085f);
            canvas.drawPath(band, line);
            line.setColor(0xFFFFC233);
            line.setStrokeWidth(0.06f);
            canvas.drawPath(band, line);
            paint.setShader(null);
            paint.setColor(0xFFFFC233);
            canvas.drawCircle(-0.05f, 0.62f, 0.045f, paint);
            canvas.restore();
        }

        private void chakra(Canvas canvas, float s, float angle) {
            canvas.save();
            canvas.scale(s * 1.8f, s * 1.8f);
            glow.setAlpha(255);
            canvas.drawCircle(0, 0, 1, glow);
            canvas.restore();
            canvas.save();
            canvas.scale(s, s);
            canvas.rotate(angle);
            for (int k = 0; k < 32; k++) {
                boolean big = k % 2 == 0;
                float fl = 1 + 0.15f * (float) Math.sin(t * 0.011f + k * 2.3f);
                canvas.save();
                canvas.rotate(k * 11.25f);
                canvas.translate(0, -0.97f);
                canvas.scale(big ? 0.20f : 0.13f, (big ? 0.42f : 0.24f) * fl);
                canvas.drawPath(flame, fire);
                canvas.restore();
            }
            paint.setShader(null);
            paint.setColor(0xFF5A2A08);
            canvas.drawCircle(0, 0, 0.8f, paint);
            for (int i = 0; i < 4; i++) canvas.drawPath(chakra[i], gold);
            paint.setColor(0xFF7A4A0A);
            canvas.drawPath(chakra[4], paint);
            line.setColor(0xFF8A5A0C);
            line.setStrokeWidth(0.03f);
            canvas.drawCircle(0, 0, 1, line);
            line.setStrokeWidth(0.025f);
            canvas.drawCircle(0, 0, 0.8f, line);
            canvas.restore();
        }

        /**
         * The garland, offered: a mala of marigolds and jasmine with a gold medallion, lowered from
         * above until its ends catch behind the conch and the discus; it bounces, swings and settles
         * round the picture - steep beside it, broad beneath it - and sways a little, as flowers do.
         */
        private void garland(Canvas canvas, float side) {
            float since = t - GARLAND_AT;
            if (since <= 0) return;
            float s = stage;
            float lower = -0.7f * s * (1 - IntroScene.easeOut(since / LOWER_MS));
            float caught = Math.max(0f, since - LOWER_MS) / 1000f; // seconds since its ends caught
            float bounce = 0.04f * (float) Math.sin(caught * 2 * Math.PI / 0.55) * (float) Math.exp(-caught / 0.35);
            double swingPhase = caught * 2 * Math.PI / 1.1, settle = Math.exp(-caught / 0.9);
            float swing = 0.045f * s * (float) (Math.sin(swingPhase) * settle) + 0.006f * s * (float) Math.sin(t * 0.0023f);
            float top = cy - 0.36f * s + lower, sag = 0.81f * s * (1 + bounce);
            float total = 0;
            for (int i = 0; i <= STEPS; i++) {
                float x = -1 + 2f * i / STEPS, deep = 1 - (float) Math.pow(Math.abs(x), 4.5);
                gx[i] = cx + x * side + swing * deep;
                gy[i] = top + sag * deep;
                if (i > 0) total += (float) Math.hypot(gx[i] - gx[i - 1], gy[i] - gy[i - 1]);
                along[i] = total;
            }
            int al = Math.round(255 * IntroScene.clamp(since / 160f));
            float rr = 0.024f * s, step = rr * 1.55f;

            // The medallion, hanging from its middle (it lags a little as the garland swings).
            point(total / 2);
            float mr = 0.034f * s;
            canvas.save();
            canvas.translate(at[0], at[1]);
            canvas.rotate(-7 * (float) (Math.sin(swingPhase - 0.6) * settle) * Math.min(1f, caught / 0.15f));
            canvas.translate(0, rr * 0.7f + mr);
            canvas.scale(mr, mr);
            shadow.setAlpha(Math.round(al * 0.35f));
            canvas.drawCircle(0.1f, 0.18f, 1.03f, shadow);
            medal.setAlpha(al);
            canvas.drawCircle(0, 0, 1, medal);
            line.setColor(0xFF8A5A0C);
            line.setAlpha(al);
            line.setStrokeWidth(0.07f);
            canvas.drawCircle(0, 0, 1, line);
            canvas.drawLine(0, 1.0f, 0, 1.14f, line);
            paint.setShader(null);
            paint.setColor(0xFFFFFBF0);
            paint.setAlpha(al);
            for (int b = 0; b < 12; b++) { // pearls round it
                double an = b * Math.PI / 6;
                canvas.drawCircle((float) Math.cos(an) * 0.78f, (float) Math.sin(an) * 0.78f, 0.11f, paint);
            }
            canvas.drawCircle(0, 1.38f, 0.26f, paint); // a pearl drop below
            canvas.save();
            canvas.scale(0.42f, 0.42f);
            ruby.setAlpha(al);
            canvas.drawCircle(0, 0, 1, ruby);
            canvas.restore();
            paint.setColor(0xFFFFFFFF);
            paint.setAlpha(Math.round(al * 0.8f));
            canvas.drawCircle(-0.12f, -0.14f, 0.08f, paint); // the ruby's glint
            canvas.restore();

            // The flowers, from its ends to its middle (the middle ones in front), both sides alike.
            int n = (int) (total / 2 / step);
            for (int k = n; k >= 0; k--) {
                for (int sign = -1; sign <= 1; sign += 2) {
                    if (k == 0 && sign > 0) continue;
                    point(total / 2 + sign * k * step);
                    flower(canvas, at[0], at[1], rr, k, al);
                }
            }
        }

        /** The point {@code a} pixels along the garland, into {@link #at}. */
        private void point(float a) {
            int lo = 0, hi = STEPS;
            while (hi - lo > 1) {
                int mid = (lo + hi) >>> 1;
                if (along[mid] < a) lo = mid;
                else hi = mid;
            }
            float span = along[hi] - along[lo], u = span > 0 ? IntroScene.clamp((a - along[lo]) / span) : 0;
            at[0] = gx[lo] + (gx[hi] - gx[lo]) * u;
            at[1] = gy[lo] + (gy[hi] - gy[lo]) * u;
        }

        /** The garland's {@code k}-th flower from its middle: a marigold - or, every fourth, a cluster of jasmine buds. */
        private void flower(Canvas canvas, float x, float y, float rr, int k, int al) {
            canvas.save();
            canvas.translate(x, y);
            canvas.scale(rr, rr);
            shadow.setAlpha(Math.round(al * 0.3f));
            if (k % 4 == 2) {
                for (int b = 0; b < 3; b++) {
                    double an = Math.PI / 2 + b * 2 * Math.PI / 3 + k;
                    float bx = (float) Math.cos(an) * 0.42f, by = (float) Math.sin(an) * 0.42f;
                    canvas.drawCircle(bx + 0.08f, by + 0.15f, 0.52f, shadow);
                    canvas.save();
                    canvas.translate(bx, by);
                    canvas.scale(0.52f, 0.52f);
                    jasmine.setAlpha(al);
                    canvas.drawCircle(0, 0, 1, jasmine);
                    canvas.restore();
                }
                paint.setShader(null);
                paint.setColor(0xFF7CB342);
                paint.setAlpha(al);
                canvas.drawCircle(0, 0, 0.14f, paint);
            } else {
                canvas.drawCircle(0.12f, 0.22f, 1.02f, shadow);
                Paint p = flower[k % MARIGOLD.length];
                p.setAlpha(al);
                canvas.drawCircle(0, 0, 1, p);
                paint.setShader(null);
                for (int a = 0; a < 7; a++) { // its ruffled petals
                    double an = a * 2 * Math.PI / 7 + k * 0.7;
                    paint.setColor(a % 2 == 0 ? 0xFFFFF0C0 : 0xFFA83A00);
                    paint.setAlpha(Math.round(al * (a % 2 == 0 ? 0.3f : 0.22f)));
                    canvas.drawCircle((float) Math.cos(an) * 0.58f, (float) Math.sin(an) * 0.58f, 0.3f, paint);
                }
                paint.setColor(0xFFA83A00);
                paint.setAlpha(Math.round(al * 0.35f));
                canvas.drawCircle(0, 0, 0.26f, paint);
            }
            canvas.restore();
        }

        /** The aarti: twice round the picture, clockwise from below, the flame leaving a trail of light. */
        private void aarti(Canvas canvas) {
            float u = (t - AARTI_FROM) / (AARTI_TO - AARTI_FROM);
            if (u <= 0 || u >= 1) return;
            float a = 90 + 720 * IntroScene.smooth(u); // degrees, clockwise on the screen
            float fade = Math.min(1f, Math.min(u / 0.1f, (1 - u) / 0.12f));
            float orbit = stage * 0.40f;
            // The trail: light along the way it came.
            turn.setRotate(a + 0.5f, cx, cy);
            trail.getShader().setLocalMatrix(turn);
            trailSoft.getShader().setLocalMatrix(turn);
            float sweep = 150 * Math.min(1f, u * 6);
            oval.set(cx - orbit, cy - orbit, cx + orbit, cy + orbit);
            trailSoft.setAlpha(Math.round(255 * fade));
            trail.setAlpha(Math.round(255 * fade));
            canvas.drawArc(oval, a - sweep, sweep, false, trailSoft);
            canvas.drawArc(oval, a - sweep, sweep, false, trail);
            // The plate and its flame.
            float x = cx + (float) Math.cos(Math.toRadians(a)) * orbit, y = cy + (float) Math.sin(Math.toRadians(a)) * orbit;
            float k = 1.55f * d;
            canvas.save();
            canvas.translate(x, y - 14 * k);
            canvas.scale(46 * k, 46 * k);
            glow.setAlpha(Math.round(255 * fade));
            canvas.drawCircle(0, 0, 1, glow);
            canvas.restore();
            canvas.save();
            canvas.translate(x, y);
            canvas.scale(k, k);
            int al = Math.round(255 * fade);
            plate.setAlpha(al);
            oval.set(-17, -5, 17, 6);
            canvas.drawOval(oval, plate);
            line.setColor(0xFF6E3F08);
            line.setAlpha(al);
            line.setStrokeWidth(1.2f);
            canvas.drawOval(oval, line);
            paint.setShader(null);
            paint.setColor(0xFFC98A10);
            paint.setAlpha(al);
            canvas.drawRect(-2.2f, 5, 2.2f, 13, paint);
            paint.setColor(0xFFE0A030);
            paint.setAlpha(al);
            oval.set(-6, 12, 6, 16);
            canvas.drawOval(oval, paint);
            canvas.translate(0, -6);
            canvas.skew(0.12f * (float) Math.sin(t * 0.02f), 0);
            canvas.scale(8, 20 * (1 + 0.08f * (float) Math.sin(t * 0.031f)));
            camphor.setAlpha(al);
            canvas.drawPath(lamp, camphor);
            canvas.restore();
        }
    }
}
