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
import android.os.Build;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.CharacterStyle;
import android.text.style.UpdateAppearance;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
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
 * ✨ The app's opening, about four seconds - Suprabhatam over the seven hills:
 * <ol>
 *   <li>Night over the seven hills of Tirumala, stars twinkling, the vimana dark on the holy hill.</li>
 *   <li>Dawn: the sky warms from deep violet to saffron, the vimana catches the first gold, and the sun
 *       rises from behind the holy hill into the middle - where it blooms into a gold aura with a
 *       wave of light and a soft temple bell.</li>
 *   <li>Sri Venkateswara and Padmavati appear out of the light, from the middle out; a lotus mandala
 *       draws itself round them in gold, line by line, and slowly turns; temple rays come out.</li>
 *   <li>Seven oil lamps light one after another, from the middle out; golden embers rise from the
 *       hills; lotus, marigold and jasmine petals fall (a pushpa vrishti); sparkles twinkle.</li>
 *   <li>"Gowtham" closes in letter by letter and a gold shine runs across it; ఓం నమో వేంకటేశాయ
 *       comes word by word; two rings of light pulse out; the picture floats gently.</li>
 *   <li>Then the picture flies into the round picture in the header - which pops to take it, with
 *       a light buzz - as the dawn fades into the app.</li>
 * </ol>
 * A tap skips it. Played when the app is opened fresh (not when the screen is only redrawn, not
 * when the phone's animations are off), unless ⚙ Settings → Intro animation is off; the bell
 * only when ⚙ Settings → Intro bell is on and the phone isn't silent, on vibrate or Do Not Disturb.
 */
final class Intro {

    /** When the picture flies to its place (ms), and how long that takes. */
    private static final long LEAVE_AT = 3350, LAND_MS = 580;
    /** When the sun has risen and blooms (ms). */
    private static final long BLOOM = 920;

    private Intro() {
    }

    /**
     * Puts the opening over {@code a}'s screen and plays it; it takes itself away when done.
     * {@code land}: the round picture the big one settles into at the end (null: it just fades).
     */
    static void play(Activity a, Ui ui, View land) {
        if (!ValueAnimator.areAnimatorsEnabled()) return; // animations off on this phone: no opening
        Context c = a;
        boolean bellOn = a.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("intro_bell", true);
        Bell.Ready bell = bellOn ? new Bell.Ready(c) : null;

        FrameLayout overlay = new FrameLayout(c);
        overlay.setBackgroundColor(0xFF03030A);
        overlay.setClickable(true); // nothing under it is pressed meanwhile
        overlay.setContentDescription("Gowtham");
        overlay.setClipChildren(false);

        IntroScene scene = new IntroScene(c, ui.density);
        overlay.addView(scene, full());
        Rays rays = new Rays(c);
        rays.setAlpha(0f);
        overlay.addView(rays, full());

        // The picture's place: a little above the middle, as big as the screen allows.
        int screenH = c.getResources().getDisplayMetrics().heightPixels;
        int stageSize = Math.round(Math.min(ui.dp(340), screenH * 0.42f));
        LinearLayout column = new LinearLayout(c);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        column.setClipChildren(false);
        column.setClipToPadding(false);
        FrameLayout stage = new FrameLayout(c);
        stage.setClipChildren(false);
        int ringSize = Math.round(stageSize * 0.74f);
        View pulse1 = ring(c, ui, 2, 0xB3FFD25E), pulse2 = ring(c, ui, 2, 0x99FFB81C), wave = ring(c, ui, 3, 0xFFFFE08A);
        for (View r : new View[] {pulse1, pulse2, wave}) {
            r.setAlpha(0f);
            stage.addView(r, new FrameLayout.LayoutParams(ringSize, ringSize, Gravity.CENTER));
        }
        View aura = new View(c);
        GradientDrawable glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setColors(new int[] {0xE6FFD25E, 0x80FFA000, 0x00FF9800});
        glow.setGradientRadius(stageSize / 2f);
        aura.setBackground(glow);
        aura.setAlpha(0f);
        stage.addView(aura, new FrameLayout.LayoutParams(stageSize, stageSize, Gravity.CENTER));
        IntroScene.Mandala mandala = new IntroScene.Mandala(c, ui.density);
        stage.addView(mandala, new FrameLayout.LayoutParams(stageSize, stageSize, Gravity.CENTER));
        View core = new View(c);
        GradientDrawable hot = new GradientDrawable();
        hot.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        hot.setColors(new int[] {0xFFFFFFFF, 0xCCFFF1C2, 0x00FFD25E});
        hot.setGradientRadius(stageSize * 0.18f);
        core.setBackground(hot);
        core.setAlpha(0f);
        stage.addView(core, new FrameLayout.LayoutParams(Math.round(stageSize * 0.36f), Math.round(stageSize * 0.36f), Gravity.CENTER));
        Reveal reveal = new Reveal(c);
        ImageView art = new ImageView(c);
        art.setImageResource(R.drawable.gowtham_art);
        art.setAdjustViewBounds(true);
        art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        art.setContentDescription("Sri Venkateswara and Padmavati");
        reveal.addView(art, full());
        stage.addView(reveal, new FrameLayout.LayoutParams(Math.round(stageSize * 0.81f), Math.round(stageSize * 0.94f), Gravity.CENTER));
        column.addView(stage, new LinearLayout.LayoutParams(stageSize, stageSize));

        TextView title = ui.display("Gowtham", 42, ui.accent);
        title.setGravity(Gravity.CENTER);
        title.setShadowLayer(ui.dp(14), 0, 0, 0x99FFB81C);
        title.setAlpha(0f);
        column.addView(title, new LinearLayout.LayoutParams(Math.max(stageSize, ui.dp(300)), ViewGroup.LayoutParams.WRAP_CONTENT));
        // ఓం నమో వేంకటేశాయ, word by word.
        String words = "ఓం నమో వేంకటేశాయ";
        SpannableString chantText = new SpannableString(words);
        List<Fade> fades = new ArrayList<>();
        int from = 0;
        for (String word : words.split(" ")) {
            int at = words.indexOf(word, from);
            Fade f = new Fade(0xFFFFD25E);
            chantText.setSpan(f, at, at + word.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            fades.add(f);
            from = at + word.length();
        }
        TextView chant = ui.text("", 17, 0xFFFFD25E, false);
        chant.setText(chantText);
        chant.setGravity(Gravity.CENTER);
        chant.setLetterSpacing(0.04f);
        chant.setShadowLayer(ui.dp(8), 0, 0, 0x80FF9A00);
        chant.setPadding(0, ui.dp(6), 0, 0);
        column.addView(chant);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        clp.topMargin = Math.max(0, Math.round(screenH * 0.38f - stageSize / 2f));
        overlay.addView(column, clp);

        Particles particles = new Particles(c, ui.density);
        overlay.addView(particles, full()); // the petals fall in front of everything

        a.addContentView(overlay, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // Once laid out: the sun, the rays and the sparkles all centre on the picture.
        overlay.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int[] o = new int[2], s = new int[2];
            overlay.getLocationInWindow(o);
            stage.getLocationInWindow(s);
            float cx = s[0] - o[0] + stage.getWidth() / 2f, cy = s[1] - o[1] + stage.getHeight() / 2f;
            scene.centre(cx, cy);
            rays.centre(cx, cy);
            particles.centre(cx, cy);
        });

        List<Animator> running = new ArrayList<>();
        List<Runnable> later = new ArrayList<>();
        java.util.function.BiConsumer<Long, Runnable> at = (ms, r) -> {
            later.add(r);
            overlay.postDelayed(r, ms);
        };

        // One clock drives everything drawn by hand: the sky, the hills, the lamps, the embers,
        // the mandala, the petals and sparkles, and the chant's words.
        ValueAnimator clock = ValueAnimator.ofFloat(0f, 4400f);
        clock.setDuration(4400);
        clock.setInterpolator(new LinearInterpolator());
        clock.addUpdateListener(v -> {
            float ms = (float) v.getAnimatedValue();
            scene.setTime(ms);
            particles.setTime(ms - 1100);
            mandala.setProgress(IntroScene.clamp((ms - 1050) / 1250f));
            mandala.setRotation(ms / 4400f * 16f);
            for (int i = 0; i < fades.size(); i++) fades.get(i).alpha = IntroScene.clamp((ms - 1950 - i * 230) / 380f);
            chant.invalidate();
        });
        clock.start();
        running.add(clock);

        // The bloom: the risen sun becomes the aura, its white-hot core flashes, a wave of light runs out, the bell.
        aura.setScaleX(0.35f);
        aura.setScaleY(0.35f);
        aura.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(BLOOM - 120).setDuration(900)
                .setInterpolator(new OvershootInterpolator(0.9f)).start();
        core.setScaleX(0.3f);
        core.setScaleY(0.3f);
        core.animate().alpha(1f).scaleX(1.5f).scaleY(1.5f).setStartDelay(BLOOM - 60).setDuration(360)
                .setInterpolator(new DecelerateInterpolator(2f))
                .withEndAction(() -> core.animate().alpha(0f).scaleX(2.3f).scaleY(2.3f).setStartDelay(0).setDuration(560).start())
                .start();
        at.accept(BLOOM, () -> {
            spread(wave, 0.25f, 2.8f, 0.95f, 820);
            if (bell != null) bell.ring(0.45f);
        });

        // The rays come out of the light and turn slowly.
        rays.setScaleX(0.55f);
        rays.setScaleY(0.55f);
        rays.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(BLOOM + 40).setDuration(900)
                .setInterpolator(new DecelerateInterpolator(1.6f)).start();
        ValueAnimator turn = ValueAnimator.ofFloat(0f, 40f);
        turn.setDuration(4400);
        turn.setInterpolator(new LinearInterpolator());
        turn.addUpdateListener(v -> rays.setRotation((float) v.getAnimatedValue()));
        turn.start();
        running.add(turn);

        // The light uncovers the picture from its middle out.
        reveal.setScaleX(0.9f);
        reveal.setScaleY(0.9f);
        reveal.animate().scaleX(1f).scaleY(1f).setStartDelay(BLOOM + 60).setDuration(1100)
                .setInterpolator(new OvershootInterpolator(1.05f)).start();
        ValueAnimator uncover = ValueAnimator.ofFloat(0f, 1f);
        uncover.setStartDelay(BLOOM + 60);
        uncover.setDuration(950);
        uncover.setInterpolator(new AccelerateDecelerateInterpolator());
        uncover.addUpdateListener(v -> reveal.setReveal((float) v.getAnimatedValue()));
        uncover.start();
        running.add(uncover);

        // Then it floats, gently.
        ValueAnimator floating = ValueAnimator.ofFloat(0f, 1f);
        floating.setStartDelay(2100);
        floating.setDuration(2400);
        floating.setRepeatCount(ValueAnimator.INFINITE);
        floating.setInterpolator(new LinearInterpolator());
        floating.addUpdateListener(v -> reveal.setTranslationY(ui.dp(4) * (float) Math.sin(v.getAnimatedFraction() * 2 * Math.PI)));
        floating.start();

        // "Gowtham" closes in letter by letter, then a gold shine runs across it.
        title.setTranslationY(ui.dp(16));
        ValueAnimator letters = ValueAnimator.ofFloat(0.55f, -0.01f);
        letters.setStartDelay(1600);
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
        at.accept(2450L, () -> running.add(shine(title, ui)));

        // Two rings of light pulse out from the picture.
        at.accept(2050L, () -> spread(pulse1, 0.9f, 1.75f, 0.75f, 1100));
        at.accept(2500L, () -> spread(pulse2, 0.9f, 1.75f, 0.6f, 1100));

        // The end: the picture flies into the header's round picture as the dawn fades - or a tap skips.
        boolean[] gone = {false};
        java.util.function.Consumer<Boolean> end = quick -> {
            if (gone[0]) return;
            gone[0] = true;
            for (Runnable r : later) overlay.removeCallbacks(r);
            if (bell != null) bell.cancel();
            floating.cancel();
            long fadeMs = quick ? 260 : 540;
            View[] fading = {scene, rays, particles, title, chant, aura, mandala, pulse1, pulse2, wave};
            float[] was = new float[fading.length];
            for (int i = 0; i < fading.length; i++) was[i] = fading[i].getAlpha();
            int bg = 0xFF03030A;
            ValueAnimator fade = ValueAnimator.ofFloat(1f, 0f);
            fade.setDuration(fadeMs);
            fade.addUpdateListener(v -> {
                float k = (float) v.getAnimatedValue();
                overlay.setBackgroundColor(((Math.round(255 * k)) << 24) | (bg & 0xFFFFFF));
                for (int i = 0; i < fading.length; i++) fading[i].setAlpha(was[i] * k);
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
                        .rotation(-8f).setStartDelay(0).setDuration(LAND_MS)
                        .setInterpolator(new AccelerateDecelerateInterpolator())
                        .withEndAction(() -> {
                            land.performHapticFeedback(Build.VERSION.SDK_INT >= 30
                                    ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.VIRTUAL_KEY);
                            reveal.animate().alpha(0f).setDuration(160).withEndAction(remove).start();
                        })
                        .start();
                land.animate().scaleX(1.2f).scaleY(1.2f).setStartDelay(LAND_MS - 60).setDuration(170)
                        .withEndAction(() -> land.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(280)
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
        at.accept(LEAVE_AT, () -> end.accept(false));
        overlay.setOnClickListener(v -> end.accept(true));
    }

    /** A word's colour whose see-through-ness can change as it comes (the chant, word by word). */
    static final class Fade extends CharacterStyle implements UpdateAppearance {

        final int colour;
        float alpha;

        Fade(int colour) {
            this.colour = colour;
        }

        @Override
        public void updateDrawState(TextPaint tp) {
            tp.setColor(colour);
            tp.setAlpha(Math.round(255 * alpha * (Color.alpha(colour) / 255f)));
            if (alpha < 1f) tp.clearShadowLayer();
        }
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
            petals = new float[44][];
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
