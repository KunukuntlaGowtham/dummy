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
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.CharacterStyle;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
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
 * ✨ The app's opening, about five seconds - a darshan at dawn on the seven hills:
 * <ol>
 *   <li>Night over the seven hills of Tirumala, stars twinkling, clouds drifting; a conch sounds as
 *       the day breaks - the sky warms to saffron, the clouds light pink and gold, a flock of birds
 *       flies across singing, the hills come nearer, the vimana on the holy hill catches the first
 *       gold, the sun rises from behind it into the middle of the screen with ॐ glowing in it.</li>
 *   <li>Out of the sun's light the golden doors of the sanctum take shape - the conch on one door,
 *       the discus on the other, a crest of flames with the Tirunamam over them, a toran of
 *       marigolds and mango leaves dropping onto the lintel - and a line of light glows between them;
 *       seven oil lamps light below.</li>
 *   <li>The temple bell rings, the doors shudder and swing open: light bursts through the gap,
 *       golden dust flies out, a flare crosses the screen, light pours out - a white flash, a wave
 *       of light, temple rays - and there are Sri Venkateswara and Padmavati. We pass in through the
 *       doorway; a lotus mandala draws itself round them in gold, ringed with living flames.</li>
 *   <li>The conch and the turning discus come out of the light beside them, in their flames; a
 *       garland of marigolds and jasmine with a gold medallion is lowered, hangs from them round the
 *       picture, swings and settles; the aarti - a camphor flame on a brass plate - goes round them
 *       twice, the aarti bell ringing;
 *       petals and tulasi leaves fall (a pushpa vrishti); sparkles twinkle; rings of light pulse.</li>
 *   <li>"Gowtham" closes in letter by letter, a gold shine running across it; ఏడుకొండలవాడా వెంకటరమణా ·
 *       గోవిందా గోవిందా comes word by word.</li>
 *   <li>Then the picture flies into the round picture in the header, leaving a trail of gold - which
 *       pops to take it, with a light buzz and a last soft bell, petals and sparkles bursting from
 *       it and a ring of light spreading - as the dawn fades into the app. The app can be used as
 *       soon as the picture has landed.</li>
 * </ol>
 * A tap skips it (and quiets its sound). Played when the app is opened fresh (not when the screen
 * is only redrawn, not when the phone's animations are off), unless ⚙ Settings → Intro animation is
 * off; its sound only when ⚙ Settings → Intro sounds is on and the phone isn't silent, on vibrate
 * or Do Not Disturb.
 */
final class Intro {

    /** When the picture flies to its place (ms), and how long that takes. */
    private static final long LEAVE_AT = 4700, LAND_MS = 580;
    /** The conch, the doors opening (the bell), the picture shown behind the shut doors (ms). */
    private static final long CONCH_AT = 250, OPEN = (long) Temple.OPEN_FROM, ART_SHOWN = 1300;
    /** The whole clock (ms). */
    private static final long CLOCK = 5900;
    /** Marks the intro's layer (so a second one isn't put over a playing one). */
    private static final String TAG = "gowtham-intro";

    private Intro() {
    }

    /**
     * Puts the opening over {@code a}'s screen and plays it; it takes itself away when done.
     * {@code land}: the round picture the big one settles into at the end (null: it just fades).
     */
    static void play(Activity a, Ui ui, View land) {
        if (!ValueAnimator.areAnimatorsEnabled()) return; // animations off on this phone: no opening
        View content = a.findViewById(android.R.id.content);
        if (content != null && content.findViewWithTag(TAG) != null) return; // already playing
        Context c = a;
        boolean soundOn = a.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("intro_bell", true);
        Bell.Track sound = soundOn ? new Bell.Track(c, (int) CONCH_AT, (int) OPEN, (int) Temple.Darshan.AARTI_FROM,
                (int) Temple.Darshan.AARTI_TO, (int) (LEAVE_AT + LAND_MS)) : null;

        // Leaving the app mid-way (Back, Home, the screen off): the sound quiets and the intro ends.
        Runnable[] left = new Runnable[1];
        FrameLayout overlay = new FrameLayout(c) {
            @Override
            protected void onWindowVisibilityChanged(int visibility) {
                super.onWindowVisibilityChanged(visibility);
                if (visibility != View.VISIBLE && left[0] != null) left[0].run();
            }

            @Override
            protected void onDetachedFromWindow() {
                super.onDetachedFromWindow();
                if (left[0] != null) left[0].run();
            }
        };
        overlay.setTag(TAG);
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
        reveal.setReveal(1f);
        reveal.setAlpha(0f); // shown once the doors are shut in front of it
        ImageView art = new ImageView(c);
        art.setImageResource(R.drawable.gowtham_art);
        art.setAdjustViewBounds(true);
        art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        art.setContentDescription("Sri Venkateswara and Padmavati");
        reveal.addView(art, full());
        stage.addView(reveal, new FrameLayout.LayoutParams(Math.round(stageSize * 0.81f), Math.round(stageSize * 0.94f), Gravity.CENTER));
        column.addView(stage, new LinearLayout.LayoutParams(stageSize, stageSize));

        TextView title = ui.display("Gowtham", 42, Theme.GOLD.accent); // the darshan stays gold, whatever the theme
        title.setGravity(Gravity.CENTER);
        title.setShadowLayer(ui.dp(14), 0, 0, 0x99FFB81C);
        title.setAlpha(0f);
        column.addView(title, new LinearLayout.LayoutParams(Math.max(stageSize, ui.dp(300)), ViewGroup.LayoutParams.WRAP_CONTENT));
        // ఏడుకొండలవాడా వెంకటరమణా · గోవిందా గోవిందా - the pilgrims' cry - word by word.
        String words = "ఏడుకొండలవాడా వెంకటరమణా\nగోవిందా గోవిందా";
        int nl = words.indexOf('\n');
        SpannableString chantText = new SpannableString(words);
        chantText.setSpan(new RelativeSizeSpan(1.22f), nl + 1, words.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        chantText.setSpan(new StyleSpan(Typeface.BOLD), nl + 1, words.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        List<Fade> fades = new ArrayList<>();
        int from = 0;
        for (String word : words.split("[ \n]")) {
            int at = words.indexOf(word, from);
            Fade f = new Fade(0xFFFFD25E);
            chantText.setSpan(f, at, at + word.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            fades.add(f);
            from = at + word.length();
        }
        TextView chant = ui.text("", 16, 0xFFFFD25E, false);
        chant.setText(chantText);
        chant.setGravity(Gravity.CENTER);
        chant.setLetterSpacing(0.03f);
        chant.setLineSpacing(ui.dp(3), 1f);
        chant.setShadowLayer(ui.dp(8), 0, 0, 0x80FF9A00);
        chant.setPadding(0, ui.dp(4), 0, 0);
        column.addView(chant);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        clp.topMargin = Math.max(0, Math.round(screenH * 0.38f - stageSize / 2f));
        overlay.addView(column, clp);

        Temple temple = new Temple(c, ui.density);
        temple.setAlpha(0f);
        overlay.addView(temple, full()); // the doors, in front of the picture until they open
        Temple.Darshan darshan = new Temple.Darshan(c, ui.density);
        overlay.addView(darshan, full());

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
            temple.centre(cx, cy, stage.getWidth());
            darshan.centre(cx, cy, stage.getWidth());
        });

        List<Animator> running = new ArrayList<>();
        // What happens at a moment (the picture shown, the wave, the rings, the shine, the flight
        // home) is run by the clock itself: in step with what is drawn even when the phone is
        // slow to show the first frame (a timer from now would come early then).
        List<Long> whenMs = new ArrayList<>();
        List<Runnable> what = new ArrayList<>();
        java.util.function.BiConsumer<Long, Runnable> at = (ms, r) -> {
            whenMs.add(ms);
            what.add(r);
        };
        boolean[] firstFrame = {true};

        // One clock drives everything drawn by hand: the sky, the hills, the lamps, the embers, the
        // doors, the mandala and its flames, the conch, the discus, the aarti, the petals and
        // sparkles, and the chant's words.
        long[] chantAt = {3250, 3480, 3800, 4020};
        ValueAnimator clock = ValueAnimator.ofFloat(0f, CLOCK);
        clock.setDuration(CLOCK);
        clock.setInterpolator(new LinearInterpolator());
        clock.addUpdateListener(v -> {
            float ms = (float) v.getAnimatedValue();
            scene.setTime(ms);
            temple.setTime(ms);
            darshan.setTime(ms);
            particles.setTime(ms - 2400);
            mandala.setTime(ms);
            mandala.setProgress(IntroScene.clamp((ms - 2150) / 1250f));
            mandala.setRotation(ms / CLOCK * 18f);
            for (int i = 0; i < fades.size(); i++) {
                fades.get(i).alpha = IntroScene.clamp((ms - chantAt[Math.min(i, chantAt.length - 1)]) / 380f);
            }
            chant.invalidate();
            if (firstFrame[0]) { // the sound starts with the first frame, in step with it
                firstFrame[0] = false;
                if (sound != null) sound.startAt(android.os.SystemClock.uptimeMillis() - (long) ms);
            }
            for (int i = 0; i < what.size(); i++) {
                Runnable r = what.get(i);
                if (r != null && ms >= whenMs.get(i)) {
                    what.set(i, null);
                    r.run();
                }
            }
        });
        clock.start();
        running.add(clock);

        // Behind the shut doors, the picture is there.
        at.accept(ART_SHOWN, () -> reveal.setAlpha(1f));

        // The doors open: light pours out - the aura grows, a white-hot flash, a wave of light (the bell is in the sound).
        aura.setScaleX(0.35f);
        aura.setScaleY(0.35f);
        aura.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(OPEN - 60).setDuration(950)
                .setInterpolator(new OvershootInterpolator(0.9f)).start();
        core.setScaleX(0.3f);
        core.setScaleY(0.3f);
        core.animate().alpha(1f).scaleX(1.6f).scaleY(1.6f).setStartDelay(OPEN + 40).setDuration(380)
                .setInterpolator(new DecelerateInterpolator(2f))
                .withEndAction(() -> core.animate().alpha(0f).scaleX(2.4f).scaleY(2.4f).setStartDelay(0).setDuration(600).start())
                .start();
        at.accept(OPEN + 120, () -> spread(wave, 0.25f, 2.8f, 0.95f, 900));

        // The rays come out of the light and turn slowly.
        rays.setScaleX(0.55f);
        rays.setScaleY(0.55f);
        rays.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(OPEN + 100).setDuration(1000)
                .setInterpolator(new DecelerateInterpolator(1.6f)).start();
        ValueAnimator turn = ValueAnimator.ofFloat(0f, 50f);
        turn.setDuration(CLOCK);
        turn.setInterpolator(new LinearInterpolator());
        turn.addUpdateListener(v -> rays.setRotation((float) v.getAnimatedValue()));
        turn.start();
        running.add(turn);

        // The picture comes forward a little into the light.
        reveal.setScaleX(0.92f);
        reveal.setScaleY(0.92f);
        reveal.animate().scaleX(1f).scaleY(1f).setStartDelay(OPEN + 200).setDuration(1300)
                .setInterpolator(new OvershootInterpolator(1.05f)).start();

        // Then it floats, gently.
        ValueAnimator floating = ValueAnimator.ofFloat(0f, 1f);
        floating.setStartDelay(3000);
        floating.setDuration(2400);
        floating.setRepeatCount(ValueAnimator.INFINITE);
        floating.setInterpolator(new LinearInterpolator());
        floating.addUpdateListener(v -> reveal.setTranslationY(ui.dp(4) * (float) Math.sin(v.getAnimatedFraction() * 2 * Math.PI)));
        floating.start();

        // "Gowtham" closes in letter by letter, then a gold shine runs across it.
        title.setTranslationY(ui.dp(16));
        ValueAnimator letters = ValueAnimator.ofFloat(0.55f, -0.01f);
        letters.setStartDelay(3000);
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
        at.accept(3850L, () -> running.add(shine(title, ui)));

        // Two rings of light pulse out from the picture.
        at.accept(3500L, () -> spread(pulse1, 0.9f, 1.75f, 0.75f, 1100));
        at.accept(4000L, () -> spread(pulse2, 0.9f, 1.75f, 0.6f, 1100));

        // The end: the picture flies into the header's round picture as the dawn fades - or a tap skips.
        boolean[] gone = {false}, taken = {false};
        java.util.function.Consumer<Boolean> end = quick -> {
            if (gone[0]) return;
            gone[0] = true;
            for (int i = 0; i < what.size(); i++) what.set(i, null); // nothing more at its moment
            if (sound != null && quick) sound.fadeOut(); // left to ring out when the picture flies home
            floating.cancel();
            long fadeMs = quick ? 260 : 540;
            View[] fading = {scene, rays, title, chant, aura, mandala, pulse1, pulse2, wave, darshan};
            float[] was = new float[fading.length];
            for (int i = 0; i < fading.length; i++) was[i] = fading[i].getAlpha();
            int bg = 0xFF03030A;
            ValueAnimator fade = ValueAnimator.ofFloat(1f, 0f);
            fade.setDuration(fadeMs);
            fade.addUpdateListener(v -> {
                float k = (float) v.getAnimatedValue();
                overlay.setBackgroundColor(((Math.round(255 * k)) << 24) | (bg & 0xFFFFFF));
                for (int i = 0; i < fading.length; i++) fading[i].setAlpha(was[i] * k);
                temple.setFade(k); // its own clock sets its see-through-ness; this dims that
                particles.showerFade(k); // the petals and sparkles go; the trail and the burst stay bright
            });
            Runnable remove = () -> {
                taken[0] = true; // it takes itself away: the last bell rings on
                for (Animator an : running) an.cancel();
                letGo(overlay);
                Runnable off = () -> {
                    ViewGroup parent = (ViewGroup) overlay.getParent();
                    if (parent != null) parent.removeView(overlay);
                    temple.release();
                };
                long busy = particles.busyFor();
                if (busy > 0) overlay.postDelayed(off, busy); // the burst plays out over the app
                else off.run();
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
                int[] o = new int[2];
                overlay.getLocationOnScreen(o);
                float r0 = reveal.getWidth() * sx / 2f, r1 = land.getWidth() * 0.41f;
                reveal.animate().translationXBy(toCx - fromCx).translationYBy(toCy - fromCy).scaleX(k).scaleY(k)
                        .rotation(-8f).setStartDelay(0).setDuration(LAND_MS)
                        .setInterpolator(new AccelerateDecelerateInterpolator())
                        .setUpdateListener(v -> { // a trail of gold behind it
                            float f = v.getAnimatedFraction();
                            particles.trail(fromCx + (toCx - fromCx) * f - o[0], fromCy + (toCy - fromCy) * f - o[1],
                                    toCx - fromCx, toCy - fromCy, r0 + (r1 - r0) * f);
                        })
                        .withEndAction(() -> {
                            land.performHapticFeedback(Build.VERSION.SDK_INT >= 30
                                    ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.VIRTUAL_KEY);
                            particles.burst(toCx - o[0], toCy - o[1], land.getWidth() / 2f);
                            letGo(overlay); // landed: the app can be used at once
                            reveal.animate().setUpdateListener(null).alpha(0f).setDuration(160).withEndAction(remove).start();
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
        left[0] = () -> {
            if (taken[0]) return;
            if (sound != null) sound.fadeOut();
            end.accept(true);
        };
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

    /** The intro's layer lets taps through to the app (what's left of it only plays out), and a new intro may start. */
    private static void letGo(View overlay) {
        overlay.setOnClickListener(null);
        overlay.setClickable(false);
        overlay.setTag(null);
        overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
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
                new int[] {Theme.GOLD.accent, 0xFFFFF4D2, Theme.GOLD.accent}, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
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

    /**
     * The flower shower (lotus pink, marigold, jasmine, tulasi leaves) and the twinkling sparkles
     * round the picture; at the end, the gold the picture leaves behind as it flies home, and the
     * burst where it lands - petals and sparkles flying out, a flash and a ring of light.
     */
    static final class Particles extends View {

        private static final int[] PETAL_COLOURS = {0xFFFF7EB6, 0xFFFFB0D0, 0xFFFF5C9E, 0xFFFFA51F, 0xFFFF8C00, 0xFFFFC94D, 0xFFFFF4DC};
        private static final int[] TULASI = {0xFF3E8E41, 0xFF2E7D32, 0xFF558B2F};
        private static final int[] GOLDS = {0xFFFFE6A0, 0xFFFFC94D, 0xFFFFF4DC};
        private final float d;
        private final float[][] petals; // x (0..1), delay, fall time, size, colour, sway, sway speed, phase, spin, start angle, leaf (1)
        private final float[][] stars;  // angle, distance, size, delay
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), vein = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path petal = new Path(), star = new Path();
        private float t, cx = -1, cy = -1;
        /** The shower's see-through-ness (1 as it is, 0 gone), as the intro fades. */
        private float shower = 1;
        /** The trail and the burst: {x, y, speed x, speed y (px a second), born (ms after {@link #epoch}), life (ms), size, petal (1) or sparkle (0), colour, spin}. */
        private final float[][] flecks = new float[160][];
        /** Their times are kept from here (a float can't hold the phone's running time to the ms). */
        private final long epoch = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        private int nextFleck;
        private final Random spray = new Random(7);
        /** The landing's ring of light: when (ms after {@link #epoch}, 0 none), where, how big the picture it lands in. */
        private long ringAt;
        private float ringX, ringY, ringR;
        private static final float RING_MS = 650;
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG), flash = new Paint(Paint.ANTI_ALIAS_FLAG),
                halo = new Paint(Paint.ANTI_ALIAS_FLAG);

        Particles(Context c, float density) {
            super(c);
            d = density;
            Random rnd = new Random(108); // the same shower every time
            petals = new float[52][];
            for (int i = 0; i < petals.length; i++) {
                boolean leaf = i % 5 == 0; // every fifth a tulasi leaf
                petals[i] = new float[] {rnd.nextFloat() * 1.1f - 0.05f, rnd.nextFloat() * 1600, 2300 + rnd.nextFloat() * 1500,
                        (6 + rnd.nextFloat() * 7) * d * (leaf ? 0.85f : 1f),
                        leaf ? TULASI[rnd.nextInt(TULASI.length)] : PETAL_COLOURS[rnd.nextInt(PETAL_COLOURS.length)],
                        (10 + rnd.nextFloat() * 26) * d, 1.2f + rnd.nextFloat() * 1.6f, rnd.nextFloat() * 6.28f,
                        (rnd.nextFloat() - 0.5f) * 540, rnd.nextFloat() * 360, leaf ? 1 : 0};
            }
            vein.setStyle(Paint.Style.STROKE);
            vein.setStrokeWidth(0.11f);
            vein.setColor(0xCCB9E39A);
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
            ring.setStyle(Paint.Style.STROKE);
            ring.setColor(0xFFFFD25E);
            flash.setShader(new RadialGradient(0, 0, 1, new int[] {0xCCFFF1C2, 0x55FFD25E, 0x00FFB81C},
                    new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            halo.setShader(new RadialGradient(0, 0, 2.2f, new int[] {0x99FFE6A0, 0x33FFC94D, 0x00FFB81C},
                    new float[] {0f, 0.4f, 1f}, Shader.TileMode.CLAMP));
        }

        /** The shower (petals, sparkles round the picture) dims as the intro fades: 1 as it is, 0 gone. */
        void showerFade(float k) {
            shower = k;
            invalidate();
        }

        /** Gold left behind at (x, y) by the picture (radius {@code r}) flying towards ({@code dx}, {@code dy}). */
        void trail(float x, float y, float dx, float dy, float r) {
            long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis() - epoch;
            float len = (float) Math.hypot(dx, dy), ux = len > 0 ? dx / len : 0, uy = len > 0 ? dy / len : 0;
            for (int i = 0; i < 4; i++) {
                float aside = (spray.nextFloat() - 0.5f) * r * 1.1f, back = r * (0.15f + spray.nextFloat() * 0.55f);
                add(x - ux * back - uy * aside, y - uy * back + ux * aside, (spray.nextFloat() - 0.5f) * 50 * d,
                        (spray.nextFloat() * 40 + 15) * d, now, 480 + spray.nextFloat() * 380,
                        (2.5f + spray.nextFloat() * 3.5f) * d, 0, GOLDS[spray.nextInt(GOLDS.length)]);
            }
            invalidate();
        }

        /** The picture has landed at (x, y), in a round picture of radius {@code r}: petals and sparkles burst out, a ring of light spreads. */
        void burst(float x, float y, float r) {
            long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis() - epoch;
            for (int i = 0; i < 20; i++) {
                double a = 2 * Math.PI * (i + spray.nextFloat() * 0.6f) / 20;
                float v = (170 + spray.nextFloat() * 190) * d, px = x + (float) Math.cos(a) * r * 0.6f, py = y + (float) Math.sin(a) * r * 0.6f;
                add(px, py, (float) Math.cos(a) * v, (float) Math.sin(a) * v, now, 700 + spray.nextFloat() * 300,
                        (6 + spray.nextFloat() * 4.5f) * d, 1, PETAL_COLOURS[spray.nextInt(PETAL_COLOURS.length)]);
            }
            for (int i = 0; i < 14; i++) {
                double a = 2 * Math.PI * spray.nextFloat();
                float v = (90 + spray.nextFloat() * 220) * d;
                add(x + (float) Math.cos(a) * r * 0.5f, y + (float) Math.sin(a) * r * 0.5f, (float) Math.cos(a) * v,
                        (float) Math.sin(a) * v, now, 500 + spray.nextFloat() * 350, (3.5f + spray.nextFloat() * 4) * d, 0,
                        GOLDS[spray.nextInt(GOLDS.length)]);
            }
            ringAt = Math.max(1, now);
            ringX = x;
            ringY = y;
            ringR = Math.max(r, 8 * d);
            invalidate();
        }

        /** How long the trail and the burst still have to play (ms); 0 when they're done. */
        long busyFor() {
            long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis() - epoch, left = 0;
            for (float[] f : flecks) {
                if (f != null) left = Math.max(left, (long) (f[4] + f[5]) - now);
            }
            if (ringAt != 0) left = Math.max(left, ringAt + (long) RING_MS - now);
            return Math.max(0, left);
        }

        private void add(float x, float y, float vx, float vy, long born, float life, float size, int petalKind, int colour) {
            flecks[nextFleck] = new float[] {x, y, vx, vy, born, life, size, petalKind, colour, spray.nextFloat() * 6.28f};
            nextFleck = (nextFleck + 1) % flecks.length;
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
            if (t > 0 && shower > 0) drawShower(canvas);
            drawFlecks(canvas);
        }

        private void drawShower(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            for (float[] p : petals) {
                float u = (t - p[1]) / p[2];
                if (u <= 0 || u >= 1) continue;
                float size = p[3];
                float x = p[0] * w + (float) Math.sin(u * p[6] * 6.283f + p[7]) * p[5];
                float y = -size * 2 + u * (h + size * 4);
                float a = Math.min(1f, Math.min(u / 0.08f, (1 - u) / 0.15f)) * shower;
                fill.setColor((int) p[4]);
                fill.setAlpha(Math.round(225 * a));
                canvas.save();
                canvas.translate(x, y);
                canvas.rotate(p[9] + p[8] * u);
                // Turning in the air: one side narrows and widens.
                canvas.scale(size * (0.45f + 0.55f * Math.abs((float) Math.cos(u * 7 + p[7]))), size);
                canvas.drawPath(petal, fill);
                if (p[10] > 0) { // a tulasi leaf: its pale middle vein
                    vein.setAlpha(Math.round(200 * a));
                    canvas.drawLine(0, -0.8f, 0, 0.85f, vein);
                }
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
                fill.setAlpha(Math.round(240 * a * shower));
                canvas.save();
                canvas.translate(x, y);
                canvas.scale(s[2] * (0.6f + 0.4f * a), s[2] * (0.6f + 0.4f * a));
                canvas.drawPath(star, fill);
                canvas.restore();
            }
        }

        /** The trail and the burst: they fly out and slow, petals turning and sinking, sparkles twinkling; all fading. */
        private void drawFlecks(Canvas canvas) {
            long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis() - epoch;
            boolean alive = false;
            for (float[] f : flecks) {
                if (f == null) continue;
                float age = now - f[4];
                if (age < 0 || age >= f[5]) continue;
                alive = true;
                float u = age / f[5], sec = age / 1000f, went = 0.3f * (1 - (float) Math.exp(-sec / 0.3f));
                boolean petalKind = f[7] > 0;
                float x = f[0] + f[2] * went, y = f[1] + f[3] * went + (petalKind ? 45 * d * sec * sec : 0);
                float a = Math.min(1f, age / 40f) * (1 - u) * (float) Math.sqrt(1 - u);
                canvas.save();
                canvas.translate(x, y);
                if (petalKind) {
                    fill.setColor((int) f[8]);
                    fill.setAlpha(Math.round(235 * a));
                    canvas.rotate((float) Math.toDegrees(f[9]) + 420 * sec);
                    canvas.scale(f[6] * (0.45f + 0.55f * Math.abs((float) Math.cos(sec * 9 + f[9]))), f[6]);
                    canvas.drawPath(petal, fill);
                } else {
                    float tw = 0.7f + 0.3f * (float) Math.sin(age * 0.03f + f[9]);
                    canvas.scale(f[6] * tw, f[6] * tw);
                    halo.setAlpha(Math.round(255 * a));
                    canvas.drawCircle(0, 0, 2.2f, halo);
                    fill.setColor((int) f[8]);
                    fill.setAlpha(Math.round(250 * a));
                    canvas.drawPath(star, fill);
                }
                canvas.restore();
            }
            float ru = ringAt == 0 ? 1 : (now - ringAt) / RING_MS;
            if (ru >= 0 && ru < 1) {
                alive = true;
                float e = IntroScene.easeOut(ru), fade = 1 - ru;
                canvas.save();
                canvas.translate(ringX, ringY);
                float fr = ringR * (1.1f + 0.9f * e);
                canvas.scale(fr, fr);
                flash.setAlpha(Math.round(255 * fade * fade));
                canvas.drawCircle(0, 0, 1, flash);
                canvas.restore();
                float rr = ringR * (1 + 1.7f * e);
                ring.setStrokeWidth(d * (5 + 7 * fade)); // its glow
                ring.setAlpha(Math.round(70 * fade));
                canvas.drawCircle(ringX, ringY, rr, ring);
                ring.setStrokeWidth(d * (1 + 2.5f * fade));
                ring.setAlpha(Math.round(240 * fade));
                canvas.drawCircle(ringX, ringY, rr, ring);
            }
            if (alive) postInvalidateOnAnimation();
        }
    }
}
