package com.kunukuntla.a11yinspector;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * ✨ The app's opening, about two seconds: Sri Venkateswara and Padmavati rise in their gold
 * glow, temple-gold rays turn slowly behind them, then "Gowtham" and ఓం నమో వేంకటేశాయ come up -
 * and it all fades into the app. A tap skips it. Played when the app is opened fresh (not when the
 * screen is only redrawn), unless ⚙ Settings → Intro animation is off.
 */
final class Intro {

    private Intro() {
    }

    /** Puts the opening over {@code a}'s screen and plays it; it takes itself away when done. */
    static void play(Activity a, Ui ui) {
        Context c = a;
        FrameLayout overlay = new FrameLayout(c);
        GradientDrawable sky = new GradientDrawable();
        sky.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        sky.setColors(new int[] {0xFF2E1A07, 0xFF140F0A, 0xFF0B0B0E});
        sky.setGradientCenter(0.5f, 0.42f);
        sky.setGradientRadius(c.getResources().getDisplayMetrics().heightPixels * 0.62f);
        overlay.setBackground(sky);
        overlay.setClickable(true); // nothing under it is pressed meanwhile
        overlay.setContentDescription("Gowtham");

        // The rays: the whole screen, turning slowly round the picture's middle.
        Rays rays = new Rays(c);
        rays.setAlpha(0f);
        overlay.addView(rays, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout column = new LinearLayout(c);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout stage = new FrameLayout(c);
        View aura = new View(c);
        GradientDrawable glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setColors(new int[] {0xD9FFC845, 0x66FFA000, 0x00FF9800});
        glow.setGradientRadius(ui.dp(160));
        aura.setBackground(glow);
        aura.setAlpha(0f);
        stage.addView(aura, new FrameLayout.LayoutParams(ui.dp(320), ui.dp(320), Gravity.CENTER));
        ImageView art = new ImageView(c);
        art.setImageResource(R.drawable.gowtham_art);
        art.setAdjustViewBounds(true);
        art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        art.setAlpha(0f);
        art.setContentDescription("Sri Venkateswara and Padmavati");
        stage.addView(art, new FrameLayout.LayoutParams(ui.dp(250), ui.dp(290), Gravity.CENTER));
        column.addView(stage, new LinearLayout.LayoutParams(ui.dp(320), ui.dp(320)));

        TextView title = ui.display("Gowtham", 42, ui.accent);
        title.setGravity(Gravity.CENTER);
        title.setShadowLayer(ui.dp(14), 0, 0, 0x99FFB81C);
        title.setAlpha(0f);
        column.addView(title);
        TextView chant = ui.text("ఓం నమో వేంకటేశాయ", 17, 0xE6FFD25E, false);
        chant.setGravity(Gravity.CENTER);
        chant.setLetterSpacing(0.04f);
        chant.setPadding(0, ui.dp(6), 0, 0);
        chant.setAlpha(0f);
        column.addView(chant);
        overlay.addView(column, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        // The rays' middle is the picture's: the column sits centred, the picture at its top.
        rays.centreShift = -ui.dp(48);

        a.addContentView(overlay, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        float lift = ui.dp(22);
        rays.animate().alpha(1f).setDuration(700).start();
        ObjectAnimator turn = ObjectAnimator.ofFloat(rays, View.ROTATION, 0f, 50f);
        turn.setDuration(3000);
        turn.setInterpolator(new LinearInterpolator());
        turn.start();
        aura.setScaleX(0.55f);
        aura.setScaleY(0.55f);
        aura.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(100).setDuration(800)
                .setInterpolator(new DecelerateInterpolator(1.6f)).start();
        art.setScaleX(0.8f);
        art.setScaleY(0.8f);
        art.setTranslationY(lift);
        art.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f).setStartDelay(150).setDuration(850)
                .setInterpolator(new OvershootInterpolator(1.1f)).start();
        title.setTranslationY(lift);
        title.animate().alpha(1f).translationY(0f).setStartDelay(650).setDuration(550)
                .setInterpolator(new DecelerateInterpolator(1.4f)).start();
        chant.setTranslationY(lift / 2);
        chant.animate().alpha(1f).translationY(0f).setStartDelay(950).setDuration(550)
                .setInterpolator(new DecelerateInterpolator(1.4f)).start();
        // A breath of the glow, then away.
        ValueAnimator breath = ValueAnimator.ofFloat(0f, 1f, 0f);
        breath.setStartDelay(1150);
        breath.setDuration(900);
        breath.addUpdateListener(v -> {
            float k = 1f + 0.08f * (float) v.getAnimatedValue();
            aura.setScaleX(k);
            aura.setScaleY(k);
        });
        breath.start();
        Runnable[] leave = new Runnable[1];
        boolean[] gone = {false};
        leave[0] = () -> {
            if (gone[0]) return;
            gone[0] = true;
            overlay.animate().alpha(0f).setStartDelay(0).setDuration(380).setListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    turn.cancel();
                    breath.cancel();
                    ViewGroup parent = (ViewGroup) overlay.getParent();
                    if (parent != null) parent.removeView(overlay);
                }
            }).start();
        };
        overlay.postDelayed(leave[0], 2300);
        overlay.setOnClickListener(v -> leave[0].run());
    }

    /** Soft gold rays all round, brightest near the middle, fading out. */
    static final class Rays extends View {

        float centreShift;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path ray = new Path();

        Rays(Context c) {
            super(c);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            setPivotX(w / 2f);
            setPivotY(h / 2f + centreShift);
            float r = (float) Math.hypot(w, h) * 0.6f;
            paint.setShader(new RadialGradient(w / 2f, h / 2f + centreShift, r,
                    new int[] {0x66FFD25E, 0x26FFB81C, 0x00FFB81C}, new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f + centreShift;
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
}
