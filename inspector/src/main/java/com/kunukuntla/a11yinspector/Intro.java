package com.kunukuntla.a11yinspector;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * ✨ The app's opening, about three seconds. A spark of light blooms into a gold aura with a wave
 * of light; Sri Venkateswara and Padmavati appear out of it, as if the light uncovers them; temple
 * rays turn slowly behind, a shower of lotus and marigold petals falls (a pushpa vrishti) and
 * sparkles twinkle round them; "Gowtham" closes in letter by letter and a gold shine runs across
 * it; ఓం నమో వేంకటేశాయ rises under it - and the picture flies up into the round picture in
 * the header as the app shows. A tap skips it. Played when the app is opened fresh (not when the
 * screen is only redrawn, not when the phone's animations are turned off), unless ⚙ Settings →
 * Intro animation is off.
 */
final class Intro {

    /** When the picture flies to its place (ms), and how long that takes. */
    private static final long LEAVE_AT = 2750, LAND_MS = 560;

    private Intro() {
    }

    /**
     * Puts the opening over {@code a}'s screen and plays it; it takes itself away when done.
     * {@code land}: the round picture the big one settles into at the end (null: it just fades).
     */
    static void play(Activity a, Ui ui, View land) {
        if (!ValueAnimator.areAnimatorsEnabled()) return; // animations off on this phone: no opening
        Context c = a;
        FrameLayout overlay = new FrameLayout(c);
        GradientDrawable sky = new GradientDrawable();
        sky.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        sky.setColors(new int[] {0xFF2E1A07, 0xFF130E09, 0xFF07060A});
        sky.setGradientCenter(0.5f, 0.42f);
        sky.setGradientRadius(c.getResources().getDisplayMetrics().heightPixels * 0.62f);
        overlay.setBackground(sky);
        overlay.setClickable(true); // nothing under it is pressed meanwhile
        overlay.setContentDescription("Gowtham");

        Rays rays = new Rays(c);
        rays.setAlpha(0f);
        overlay.addView(rays, full());
        Particles particles = new Particles(c, ui.density);
        overlay.addView(particles, full());

        LinearLayout column = new LinearLayout(c);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout stage = new FrameLayout(c);
        stage.setClipChildren(false);
        // Behind the picture: two rings that pulse out, the wave of light, the aura and its white-hot core.
        View pulse1 = ring(c, ui, 2, 0xB3FFD25E), pulse2 = ring(c, ui, 2, 0x99FFB81C), wave = ring(c, ui, 3, 0xFFFFE08A);
        for (View r : new View[] {pulse1, pulse2, wave}) {
            r.setAlpha(0f);
            stage.addView(r, new FrameLayout.LayoutParams(ui.dp(250), ui.dp(250), Gravity.CENTER));
        }
        View aura = new View(c);
        GradientDrawable glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setColors(new int[] {0xE6FFD25E, 0x80FFA000, 0x00FF9800});
        glow.setGradientRadius(ui.dp(170));
        aura.setBackground(glow);
        aura.setAlpha(0f);
        stage.addView(aura, new FrameLayout.LayoutParams(ui.dp(340), ui.dp(340), Gravity.CENTER));
        View core = new View(c);
        GradientDrawable hot = new GradientDrawable();
        hot.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        hot.setColors(new int[] {0xFFFFFFFF, 0xCCFFF1C2, 0x00FFD25E});
        hot.setGradientRadius(ui.dp(60));
        core.setBackground(hot);
        core.setAlpha(0f);
        stage.addView(core, new FrameLayout.LayoutParams(ui.dp(120), ui.dp(120), Gravity.CENTER));
        Reveal reveal = new Reveal(c);
        ImageView art = new ImageView(c);
        art.setImageResource(R.drawable.gowtham_art);
        art.setAdjustViewBounds(true);
        art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        art.setContentDescription("Sri Venkateswara and Padmavati");
        reveal.addView(art, full());
        stage.addView(reveal, new FrameLayout.LayoutParams(ui.dp(276), ui.dp(320), Gravity.CENTER));
        column.addView(stage, new LinearLayout.LayoutParams(ui.dp(340), ui.dp(340)));

        TextView title = ui.display("Gowtham", 42, ui.accent);
        title.setGravity(Gravity.CENTER);
        title.setShadowLayer(ui.dp(14), 0, 0, 0x99FFB81C);
        title.setAlpha(0f);
        column.addView(title, new LinearLayout.LayoutParams(ui.dp(340), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView chant = ui.text("ఓం నమో వేంకటేశాయ", 17, 0xE6FFD25E, false);
        chant.setGravity(Gravity.CENTER);
        chant.setLetterSpacing(0.04f);
        chant.setPadding(0, ui.dp(6), 0, 0);
        chant.setAlpha(0f);
        column.addView(chant);
        overlay.addView(column, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        // The picture flies out of its column to the header: nothing on the way may cut it off.
        column.setClipChildren(false);
        column.setClipToPadding(false);
        overlay.setClipChildren(false);

        a.addContentView(overlay, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // Once laid out: the rays and the sparkles turn round the picture's middle.
        overlay.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                int[] o = new int[2], s = new int[2];
                overlay.getLocationInWindow(o);
                stage.getLocationInWindow(s);
                float cx = s[0] - o[0] + stage.getWidth() / 2f, cy = s[1] - o[1] + stage.getHeight() / 2f;
                rays.centre(cx, cy);
                particles.centre(cx, cy);
            }
        });

        List<Animator> running = new ArrayList<>();
        List<Runnable> later = new ArrayList<>();
        java.util.function.BiConsumer<Long, Runnable> at = (ms, r) -> {
            later.add(r);
            overlay.postDelayed(r, ms);
        };

        // 0 ms: a spark - the aura starts as a point of light and blooms, its white-hot core flashes,
        // and a wave of light runs out.
        aura.setScaleX(0.06f);
        aura.setScaleY(0.06f);
        aura.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(900)
                .setInterpolator(new OvershootInterpolator(0.9f)).start();
        core.setScaleX(0.3f);
        core.setScaleY(0.3f);
        core.animate().alpha(1f).scaleX(1.5f).scaleY(1.5f).setDuration(380)
                .setInterpolator(new DecelerateInterpolator(2f))
                .withEndAction(() -> core.animate().alpha(0f).scaleX(2.2f).scaleY(2.2f).setDuration(520).start()).start();
        at.accept(120L, () -> spread(wave, 0.25f, 2.7f, 0.95f, 780));

        // 200 ms: the rays come out of the light and turn slowly.
        rays.setScaleX(0.55f);
        rays.setScaleY(0.55f);
        rays.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(200).setDuration(900)
                .setInterpolator(new DecelerateInterpolator(1.6f)).start();
        ValueAnimator turn = ValueAnimator.ofFloat(0f, 42f);
        turn.setDuration(3600);
        turn.setInterpolator(new LinearInterpolator());
        turn.addUpdateListener(v -> rays.setRotation((float) v.getAnimatedValue()));
        turn.start();
        running.add(turn);

        // 280 ms: the light uncovers the picture from its middle out.
        reveal.setScaleX(0.9f);
        reveal.setScaleY(0.9f);
        reveal.animate().scaleX(1f).scaleY(1f).setStartDelay(280).setDuration(1100)
                .setInterpolator(new OvershootInterpolator(1.05f)).start();
        ValueAnimator uncover = ValueAnimator.ofFloat(0f, 1f);
        uncover.setStartDelay(280);
        uncover.setDuration(950);
        uncover.setInterpolator(new AccelerateDecelerateInterpolator());
        uncover.addUpdateListener(v -> reveal.setReveal((float) v.getAnimatedValue()));
        uncover.start();
        running.add(uncover);

        // From 300 ms: petals fall and sparkles twinkle (the clock of the particles).
        ValueAnimator clock = ValueAnimator.ofFloat(0f, 4200f);
        clock.setStartDelay(300);
        clock.setDuration(4200);
        clock.setInterpolator(new LinearInterpolator());
        clock.addUpdateListener(v -> particles.setTime((float) v.getAnimatedValue()));
        clock.start();
        running.add(clock);

        // 950 ms: "Gowtham" closes in letter by letter, then a gold shine runs across it.
        title.setTranslationY(ui.dp(16));
        ValueAnimator letters = ValueAnimator.ofFloat(0.55f, -0.01f);
        letters.setStartDelay(950);
        letters.setDuration(750);
        letters.setInterpolator(new DecelerateInterpolator(1.8f));
        letters.addUpdateListener(v -> {
            title.setLetterSpacing((float) v.getAnimatedValue());
            float f = v.getAnimatedFraction();
            title.setAlpha(Math.min(1f, f * 1.6f));
            title.setTranslationY(ui.dp(16) * (1 - f));
        });
        letters.start();
        running.add(letters);
        at.accept(1750L, () -> running.add(shine(title, ui)));

        // 1450 ms: ఓం నమో వేంకటేశాయ rises under it.
        chant.setTranslationY(ui.dp(10));
        chant.animate().alpha(1f).translationY(0f).setStartDelay(1450).setDuration(600)
                .setInterpolator(new DecelerateInterpolator(1.5f)).start();

        // 1250 / 1700 ms: two rings of light pulse out from the picture.
        at.accept(1250L, () -> spread(pulse1, 0.9f, 1.75f, 0.75f, 1100));
        at.accept(1700L, () -> spread(pulse2, 0.9f, 1.75f, 0.6f, 1100));

        // The end: the picture flies into the header's round picture as all else fades - or a tap skips.
        boolean[] gone = {false};
        Runnable[] leave = new Runnable[1];
        java.util.function.Consumer<Boolean> end = quick -> {
            if (gone[0]) return;
            gone[0] = true;
            for (Runnable r : later) overlay.removeCallbacks(r);
            long fadeMs = quick ? 260 : 520;
            View[] fading = {rays, particles, title, chant, aura, pulse1, pulse2, wave};
            float[] from = new float[fading.length];
            for (int i = 0; i < fading.length; i++) from[i] = fading[i].getAlpha();
            ValueAnimator fade = ValueAnimator.ofFloat(1f, 0f);
            fade.setDuration(fadeMs);
            fade.addUpdateListener(v -> {
                float k = (float) v.getAnimatedValue();
                sky.setAlpha(Math.round(255 * k));
                for (int i = 0; i < fading.length; i++) fading[i].setAlpha(from[i] * k);
            });
            Runnable remove = () -> {
                for (Animator an : running) an.cancel();
                ViewGroup parent = (ViewGroup) overlay.getParent();
                if (parent != null) parent.removeView(overlay);
            };
            boolean flies = !quick && land != null && land.isShown() && land.getWidth() > 0 && reveal.getWidth() > 0;
            if (flies) {
                int[] s = new int[2], t = new int[2];
                reveal.getLocationOnScreen(s);
                land.getLocationOnScreen(t);
                float sx = reveal.getScaleX();
                float fromCx = s[0] + reveal.getWidth() * sx / 2f, fromCy = s[1] + reveal.getHeight() * sx / 2f;
                float toCx = t[0] + land.getWidth() / 2f, toCy = t[1] + land.getHeight() / 2f;
                float k = land.getWidth() * 0.82f / reveal.getWidth();
                reveal.animate().translationXBy(toCx - fromCx).translationYBy(toCy - fromCy).scaleX(k).scaleY(k)
                        .setStartDelay(0).setDuration(LAND_MS).setInterpolator(new AccelerateDecelerateInterpolator())
                        .withEndAction(() -> reveal.animate().alpha(0f).setDuration(160).withEndAction(remove).start())
                        .start();
                land.animate().scaleX(1.18f).scaleY(1.18f).setStartDelay(LAND_MS - 60).setDuration(170)
                        .withEndAction(() -> land.animate().scaleX(1f).scaleY(1f).setDuration(260)
                                .setInterpolator(new OvershootInterpolator(2.5f)).start()).start();
            } else {
                reveal.animate().alpha(0f).setStartDelay(0).setDuration(fadeMs).start();
                fade.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        remove.run();
                    }
                });
            }
            fade.start();
        };
        leave[0] = () -> end.accept(false);
        at.accept(LEAVE_AT, leave[0]);
        overlay.setOnClickListener(v -> end.accept(true));
    }

    private static FrameLayout.LayoutParams full() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    /** A thin gold ring (a wave of light). */
    private static View ring(Context c, Ui ui, float widthDp, int colour) {
        View v = new View(c);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Color.TRANSPARENT);
        g.setStroke(ui.dp(widthDp), colour);
        v.setBackground(g);
        return v;
    }

    /** A ring grows from {@code from} to {@code to} times its size, fading out from {@code alpha}. */
    private static void spread(View v, float from, float to, float alpha, long ms) {
        v.setScaleX(from);
        v.setScaleY(from);
        v.setAlpha(alpha);
        v.animate().scaleX(to).scaleY(to).alpha(0f).setStartDelay(0).setDuration(ms)
                .setInterpolator(new DecelerateInterpolator(1.4f)).start();
    }

    /** A bright gold shine that runs once across the title's letters. */
    private static Animator shine(TextView title, Ui ui) {
        float w = Math.max(1, title.getWidth());
        LinearGradient g = new LinearGradient(0, 0, w * 0.35f, 0,
                new int[] {ui.accent, 0xFFFFF4D2, ui.accent}, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        title.getPaint().setShader(g);
        ValueAnimator run = ValueAnimator.ofFloat(-w * 0.4f, w * 1.05f);
        run.setDuration(780);
        run.setInterpolator(new AccelerateDecelerateInterpolator());
        run.addUpdateListener(v -> {
            m.setTranslate((float) v.getAnimatedValue(), 0);
            g.setLocalMatrix(m);
            title.invalidate();
        });
        run.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                title.getPaint().setShader(null);
                title.invalidate();
            }
        });
        run.start();
        return run;
    }

    /** Its child, shown in a circle that grows from the middle (the light uncovering it). */
    static final class Reveal extends FrameLayout {

        private float reveal;
        private final Path clip = new Path();

        Reveal(Context c) {
            super(c);
            setWillNotDraw(false);
        }

        void setReveal(float r) {
            reveal = r;
            invalidate();
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            if (reveal >= 1f) {
                super.dispatchDraw(canvas);
                return;
            }
            if (reveal <= 0f) return;
            float cx = getWidth() / 2f, cy = getHeight() * 0.48f;
            float r = (float) Math.hypot(getWidth(), getHeight()) * 0.55f * reveal;
            clip.reset();
            clip.addCircle(cx, cy, r, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clip);
            super.dispatchDraw(canvas);
            canvas.restore();
        }
    }

    /** Soft gold rays all round, brightest near the middle, fading out. */
    static final class Rays extends View {

        private float cx = -1, cy = -1;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path ray = new Path();

        Rays(Context c) {
            super(c);
        }

        void centre(float x, float y) {
            if (x == cx && y == cy) return;
            cx = x;
            cy = y;
            setPivotX(x);
            setPivotY(y);
            float r = (float) Math.hypot(getWidth(), getHeight()) * 0.6f;
            paint.setShader(new RadialGradient(x, y, Math.max(1, r),
                    new int[] {0x4DFFD25E, 0x1AFFB81C, 0x00FFB81C}, new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (cx < 0) return;
            float r = (float) Math.hypot(getWidth(), getHeight());
            int n = 24;
            for (int i = 0; i < n; i++) {
                double mid = 2 * Math.PI * i / n;
                double half = (i % 2 == 0 ? 0.055 : 0.028);
                ray.reset();
                ray.moveTo(cx, cy);
                ray.lineTo(cx + (float) (Math.cos(mid - half) * r), cy + (float) (Math.sin(mid - half) * r));
                ray.lineTo(cx + (float) (Math.cos(mid + half) * r), cy + (float) (Math.sin(mid + half) * r));
                ray.close();
                canvas.drawPath(ray, paint);
            }
        }
    }

    /** The petal shower (lotus pink, marigold, jasmine) and the twinkling sparkles round the picture. */
    static final class Particles extends View {

        private static final int[] PETAL_COLOURS = {0xFFFF7EB6, 0xFFFFB0D0, 0xFFFF5C9E, 0xFFFFA51F, 0xFFFF8C00, 0xFFFFC94D, 0xFFFFF4DC};
        private final float d;
        private final float[][] petals; // x (0..1), delay, fall time, size, colour, sway, sway speed, phase, spin, start angle
        private final float[][] stars;  // angle, distance, size, delay
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path petal = new Path(), star = new Path();
        private float t, cx = -1, cy = -1;

        Particles(Context c, float density) {
            super(c);
            d = density;
            Random rnd = new Random(108); // the same shower every time
            petals = new float[36][];
            for (int i = 0; i < petals.length; i++) {
                petals[i] = new float[] {rnd.nextFloat() * 1.1f - 0.05f, rnd.nextFloat() * 1600, 2300 + rnd.nextFloat() * 1500,
                        (6 + rnd.nextFloat() * 7) * d, PETAL_COLOURS[rnd.nextInt(PETAL_COLOURS.length)],
                        (10 + rnd.nextFloat() * 26) * d, 1.2f + rnd.nextFloat() * 1.6f, rnd.nextFloat() * 6.28f,
                        (rnd.nextFloat() - 0.5f) * 540, rnd.nextFloat() * 360};
            }
            stars = new float[16][];
            for (int i = 0; i < stars.length; i++) {
                stars[i] = new float[] {rnd.nextFloat() * 6.283f, (95 + rnd.nextFloat() * 95) * d, (4 + rnd.nextFloat() * 6) * d,
                        250 + rnd.nextFloat() * 2000};
            }
            // A petal: pointed at the top, round below; a sparkle: four thin points.
            petal.moveTo(0, -1);
            petal.cubicTo(0.75f, -0.5f, 0.62f, 0.7f, 0, 1);
            petal.cubicTo(-0.62f, 0.7f, -0.75f, -0.5f, 0, -1);
            petal.close();
            star.moveTo(0, -1);
            star.lineTo(0.16f, -0.16f);
            star.lineTo(1, 0);
            star.lineTo(0.16f, 0.16f);
            star.lineTo(0, 1);
            star.lineTo(-0.16f, 0.16f);
            star.lineTo(-1, 0);
            star.lineTo(-0.16f, -0.16f);
            star.close();
        }

        void centre(float x, float y) {
            cx = x;
            cy = y;
        }

        void setTime(float ms) {
            t = ms;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (t <= 0) return;
            int w = getWidth(), h = getHeight();
            for (float[] p : petals) {
                float u = (t - p[1]) / p[2];
                if (u <= 0 || u >= 1) continue;
                float size = p[3];
                float x = p[0] * w + (float) Math.sin(u * p[6] * 6.283f + p[7]) * p[5];
                float y = -size * 2 + u * (h + size * 4);
                float a = Math.min(1f, Math.min(u / 0.08f, (1 - u) / 0.15f));
                fill.setColor((int) p[4]);
                fill.setAlpha(Math.round(225 * a));
                canvas.save();
                canvas.translate(x, y);
                canvas.rotate(p[9] + p[8] * u);
                // Turning in the air: one side narrows and widens.
                canvas.scale(size * (0.45f + 0.55f * Math.abs((float) Math.cos(u * 7 + p[7]))), size);
                canvas.drawPath(petal, fill);
                canvas.restore();
            }
            if (cx < 0) return;
            for (float[] s : stars) {
                float since = t - s[3];
                if (since <= 0) continue;
                // Two twinkles each, 700 ms apart.
                float phase = since / 700f;
                if (phase >= 2) continue;
                float a = (float) Math.sin((phase % 1) * Math.PI);
                float x = cx + (float) Math.cos(s[0]) * s[1], y = cy + (float) Math.sin(s[0]) * s[1];
                fill.setColor(0xFFFFE6A0);
                fill.setAlpha(Math.round(240 * a));
                canvas.save();
                canvas.translate(x, y);
                canvas.scale(s[2] * (0.6f + 0.4f * a), s[2] * (0.6f + 0.4f * a));
                canvas.drawPath(star, fill);
                canvas.restore();
            }
        }
    }
}
