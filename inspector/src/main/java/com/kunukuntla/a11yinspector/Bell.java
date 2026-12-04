package com.kunukuntla.a11yinspector;

import android.app.NotificationManager;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * 🔔 The intro's sounds, made here (no sound files): a conch (shankha) blown as the day breaks, and
 * birds waking and singing as they fly over; the big temple bell as the sanctum doors open - its low hum, its strike note, the minor third and
 * fifth above and the bright upper partials, each dying away at its own pace, the strike note and
 * the octave slightly doubled so the ring slowly "breathes"; the small aarti bell rung all through
 * the aarti; and a last soft bell. Played softly, and never when the phone is silent, on vibrate,
 * on Do Not Disturb or in a call, or when its media volume is off.
 */
final class Bell {

    private Bell() {
    }

    /** The big bell: {pitch (times the strike note), loudness, how fast it dies away (per second), twin's offset (Hz)}. */
    private static final double[][] PARTIALS = {
            {0.5, 0.30, 0.8, 0},
            {1.0, 1.00, 1.2, 1.1},
            {1.183, 0.50, 1.7, 0},
            {1.506, 0.36, 2.1, 0},
            {2.0, 0.62, 2.5, 1.7},
            {2.514, 0.30, 3.2, 0},
            {2.662, 0.26, 3.6, 0},
            {3.011, 0.20, 4.4, 0},
            {4.166, 0.12, 6.0, 0},
            {5.433, 0.08, 8.5, 0},
    };

    /** The small aarti bell (bright, short): the same, for a hand bell of brass. */
    private static final double[][] HAND = {
            {1.0, 1.00, 5.5, 0.9},
            {2.02, 0.55, 8.0, 0},
            {2.74, 0.42, 9.5, 1.3},
            {3.40, 0.30, 12.0, 0},
            {4.37, 0.18, 16.0, 0},
            {5.60, 0.10, 20.0, 0},
    };

    /** The big bell's sound: {@code seconds} of 16-bit samples at {@code rate} a second, strike note {@code note} Hz. */
    static short[] synth(int rate, double seconds, double note) {
        float[] mix = new float[(int) Math.round(rate * seconds)];
        strike(mix, rate, 0, seconds, note, PARTIALS, 1.0);
        return pcm(mix, rate);
    }

    /**
     * The whole intro's sound, one track (times in ms from the intro's start): the conch from
     * {@code conchAt} and the birds' calls after it, the big bell at {@code bellAt}, the aarti bell from {@code aartiFrom} to
     * {@code aartiTo}, the last soft bell at {@code lastAt}.
     */
    static short[] track(int rate, int conchAt, int bellAt, int aartiFrom, int aartiTo, int lastAt) {
        float[] mix = new float[(int) Math.round(rate * (lastAt + 1500) / 1000.0)];
        conch(mix, rate, conchAt / 1000.0, 1.6, 261.63, 0.55);
        // Birds, waking as the day breaks: a call now and then as the flock flies over.
        java.util.Random birds = new java.util.Random(21);
        for (int after : new int[] {250, 490, 760, 1040, 1320}) {
            birdCall(mix, rate, (conchAt + after) / 1000.0, 0.09 + birds.nextDouble() * 0.05, birds);
        }
        strike(mix, rate, bellAt / 1000.0, 3.2, 523.25, PARTIALS, 0.9);
        // The aarti bell, rung by hand: about seven strokes a second, a little uneven, now harder, now softer.
        java.util.Random rnd = new java.util.Random(9);
        for (double t = aartiFrom / 1000.0; t < aartiTo / 1000.0; t += 0.13 + rnd.nextDouble() * 0.035) {
            strike(mix, rate, t, 0.9, 1318.5, HAND, 0.16 + rnd.nextDouble() * 0.09);
        }
        strike(mix, rate, lastAt / 1000.0, 1.5, 1046.5, HAND, 0.3);
        return pcm(mix, rate);
    }

    /** A bird's call at {@code at} seconds: two or three quick chirps, whistles sweeping up (or down). */
    private static void birdCall(float[] mix, int rate, double at, double gain, java.util.Random rnd) {
        int n = 2 + rnd.nextInt(2);
        boolean up = rnd.nextBoolean();
        double low = 2500 + rnd.nextDouble() * 700, high = low + 1100 + rnd.nextDouble() * 600;
        for (int k = 0; k < n; k++) {
            double len = 0.04 + rnd.nextDouble() * 0.035;
            chirp(mix, rate, at, len, up ? low : high, up ? high : low, gain * (k == 0 ? 1 : 0.75 + rnd.nextDouble() * 0.2));
            at += len + 0.025 + rnd.nextDouble() * 0.045;
        }
    }

    /** One chirp: a whistle from {@code f1} to {@code f2} Hz (quick at first, then levelling, fluttering a little), smooth in and out. */
    private static void chirp(float[] mix, int rate, double at, double seconds, double f1, double f2, double gain) {
        if (Math.max(f1, f2) + 150 >= rate * 0.45) return; // too high for this rate
        int from = (int) Math.round(at * rate);
        int len = Math.min(mix.length - from, (int) Math.round(seconds * rate));
        if (from < 0 || len <= 0) return;
        boolean overtone = 2 * (Math.max(f1, f2) + 150) < rate * 0.45;
        double phase = 0;
        for (int i = 0; i < len; i++) {
            double u = i / (double) len;
            double f = f1 + (f2 - f1) * u * (2 - u) + 130 * Math.sin(2 * Math.PI * 38 * i / rate);
            phase += 2 * Math.PI * f / rate;
            double env = Math.sin(Math.PI * u);
            mix[from + i] += (float) (gain * env * env * (Math.sin(phase) + (overtone ? 0.15 * Math.sin(2 * phase) : 0)));
        }
    }

    /** Adds a bell struck at {@code at} seconds, ringing {@code seconds} at most. */
    private static void strike(float[] mix, int rate, double at, double seconds, double note, double[][] partials, double gain) {
        int from = (int) Math.round(at * rate);
        int len = Math.min(mix.length - from, (int) Math.round(seconds * rate));
        if (from < 0 || len <= 0) return;
        for (double[] p : partials) {
            tone(mix, rate, from, len, note * p[0], gain * p[1], p[2], 0);
            if (p[3] > 0) tone(mix, rate, from, len, note * p[0] + p[3], gain * p[1] * 0.5, p[2], 0.7);
        }
    }

    /** One partial: a sine of {@code freq} Hz from {@code amp}, dying away {@code decay} a second; no click at either end. */
    private static void tone(float[] mix, int rate, int from, int len, double freq, double amp, double decay, double phase) {
        if (freq >= rate * 0.45) return; // too high for this rate
        double w = 2 * Math.PI * freq / rate, cw = Math.cos(w), sw = Math.sin(w);
        double re = Math.cos(phase), im = Math.sin(phase), env = amp, fade = Math.exp(-decay / rate);
        int attack = Math.max(1, rate / 250), tail = Math.max(1, rate / 20); // 4 ms in, 50 ms out
        for (int i = 0; i < len; i++) {
            double a = env;
            if (i < attack) a *= i / (double) attack;
            if (i > len - tail) a *= (len - i) / (double) tail;
            mix[from + i] += (float) (a * im);
            double next = re * cw - im * sw;
            im = re * sw + im * cw;
            re = next;
            env *= fade;
        }
    }

    /**
     * A conch blown: it swells, holds - wavering a little, as a breath does - and falls away; its
     * pitch scoops up at the start and sags at the end; louder is brighter; a breath of air in it.
     */
    private static void conch(float[] mix, int rate, double at, double seconds, double f0, double gain) {
        int from = (int) Math.round(at * rate);
        int len = Math.min(mix.length - from, (int) Math.round(seconds * rate));
        if (from < 0 || len <= 0) return;
        int harmonics = 12;
        double[] amp = new double[harmonics + 1];
        for (int h = 1; h <= harmonics; h++) {
            amp[h] = Math.pow(h, -1.05) * (1 + 1.6 * Math.exp(-Math.pow((h * f0 - 1100) / 500, 2))); // a horn's ring near 1.1 kHz
        }
        double rr = 0.985, c1 = 2 * rr * Math.cos(2 * Math.PI * 1500 / rate), c2 = -rr * rr; // the breath, round 1.5 kHz
        double b1 = 0, b2 = 0, phase = 0;
        java.util.Random rnd = new java.util.Random(3);
        double attack = 0.32, release = 0.45, hold = seconds - attack - release;
        for (int i = 0; i < len; i++) {
            double t = i / (double) rate, env, fall = 0;
            if (t < attack) {
                double x = t / attack;
                env = 1 - (1 - x) * (1 - x);
            } else if (t < attack + hold) {
                env = 1;
            } else {
                fall = Math.min(1, (t - attack - hold) / release);
                env = Math.cos(fall * Math.PI / 2);
                env *= env;
            }
            env *= 1 + 0.05 * Math.sin(2 * Math.PI * 4.3 * t);
            double f = f0 * (1 - 0.05 * Math.exp(-t / 0.1)) * (1 + 0.0035 * Math.sin(2 * Math.PI * 5.1 * t)) * (1 - 0.035 * fall * fall);
            phase += 2 * Math.PI * f / rate;
            if (phase > 2 * Math.PI) phase -= 2 * Math.PI;
            double s1 = Math.sin(phase), co = Math.cos(phase), sh = s1, ch = co, sum = 0, k = 1, bright = 0.35 + 0.65 * env;
            for (int h = 1; h <= harmonics; h++) {
                sum += amp[h] * k * sh;
                double next = sh * co + ch * s1;
                ch = ch * co - sh * s1;
                sh = next;
                k *= bright;
            }
            double y = (rnd.nextDouble() * 2 - 1) + c1 * b1 + c2 * b2;
            b2 = b1;
            b1 = y;
            sum += 0.004 * y;
            double edge = Math.min(1.0, (len - i) / (rate * 0.02)); // no click if the track ends first
            mix[from + i] += (float) (gain * env * sum * edge / 2.2);
        }
    }

    /** To 16 bits: the loudest moment at 85 %, the last 60 ms faded to exactly silence. */
    private static short[] pcm(float[] mix, int rate) {
        double peak = 1e-9;
        for (float v : mix) peak = Math.max(peak, Math.abs(v));
        int n = mix.length;
        short[] out = new short[n];
        double tail = rate * 0.06;
        for (int i = 0; i < n; i++) {
            double end = Math.min(1.0, (n - 1 - i) / tail);
            out[i] = (short) Math.round(mix[i] / peak * 0.85 * 32767 * end);
        }
        return out;
    }

    /** May a sound be made now: ringer on, no Do Not Disturb, no call, media volume up. */
    static boolean mayRing(Context c) {
        try {
            AudioManager am = c.getSystemService(AudioManager.class);
            if (am == null || am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return false;
            if (am.getMode() != AudioManager.MODE_NORMAL) return false;
            if (am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) return false;
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            return nm == null || nm.getCurrentInterruptionFilter() <= NotificationManager.INTERRUPTION_FILTER_ALL;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * The intro's sound, made in the background and played in step with it: started as soon as it
     * is ready, from where the intro has got to (nothing if the phone may not sound now).
     */
    static final class Track {

        private static final int RATE = 44100;
        private static final float VOLUME = 0.5f;
        private static final AudioAttributes ATTRS = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        /** The intro's first frame (running time): the sound is in step with it. 0 until then. Main thread. */
        private long start;
        /** Made, waiting for the intro's first frame. Main thread. */
        private AudioTrack waiting;
        private int waitingFrames;
        private final Handler main = new Handler(Looper.getMainLooper());
        private final AudioManager audio;
        /** While it sounds, other sound (music) is turned down a little - given back after. */
        private final AudioFocusRequest focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(ATTRS).build();
        private volatile boolean stopped;
        private AudioTrack playing; // on the main thread only

        Track(Context c, int conchAt, int bellAt, int aartiFrom, int aartiTo, int lastAt) {
            audio = c.getApplicationContext().getSystemService(AudioManager.class);
            if (!mayRing(c)) {
                stopped = true;
                return;
            }
            new Thread(() -> {
                AudioTrack t = null;
                try {
                    short[] p = track(RATE, conchAt, bellAt, aartiFrom, aartiTo, lastAt);
                    if (stopped) return;
                    t = new AudioTrack.Builder()
                            .setAudioAttributes(ATTRS)
                            .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                    .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                            .setTransferMode(AudioTrack.MODE_STATIC)
                            .setBufferSizeInBytes(p.length * 2)
                            .build();
                    t.write(p, 0, p.length);
                    AudioTrack made = t;
                    main.post(() -> {
                        if (stopped) {
                            release(made);
                        } else if (start == 0) { // the intro hasn't shown its first frame yet
                            waiting = made;
                            waitingFrames = p.length;
                        } else {
                            begin(made, p.length);
                        }
                    });
                } catch (Throwable e) {
                    release(t);
                }
            }, "intro-sound").start();
        }

        /** The intro showed its first frame (its time 0 was {@code t0}, running time): the sound goes with it. */
        void startAt(long t0) {
            if (start != 0) return;
            start = t0;
            if (waiting != null) {
                AudioTrack w = waiting;
                waiting = null;
                begin(w, waitingFrames);
            }
        }

        private void begin(AudioTrack t, int frames) {
            int at = (int) Math.min(Integer.MAX_VALUE, (SystemClock.uptimeMillis() - start) * RATE / 1000);
            if (stopped || at >= frames - RATE / 10) {
                release(t);
                return;
            }
            try {
                if (audio != null && audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_FAILED) {
                    release(t); // a call or an alarm has the sound now
                    return;
                }
                if (at > 0) t.setPlaybackHeadPosition(at); // late: from where the intro is
                t.setVolume(VOLUME);
                t.play();
                playing = t;
                main.postDelayed(() -> {
                    if (playing == t) playing = null;
                    release(t);
                    giveBack();
                }, (frames - at) * 1000L / RATE + 300);
            } catch (Throwable e) {
                release(t);
                giveBack();
            }
        }

        private void giveBack() {
            try {
                if (audio != null) audio.abandonAudioFocusRequest(focus);
            } catch (RuntimeException ignored) {
            }
        }

        /** Quickly and softly to silence (the intro was tapped away). */
        void fadeOut() {
            stopped = true;
            if (waiting != null) {
                release(waiting);
                waiting = null;
            }
            AudioTrack t = playing;
            if (t == null) return;
            playing = null;
            for (int i = 1; i <= 8; i++) {
                float v = VOLUME * (1 - i / 8f);
                boolean last = i == 8;
                main.postDelayed(() -> {
                    try {
                        if (last) t.stop();
                        else t.setVolume(v);
                    } catch (RuntimeException ignored) {
                    }
                    if (last) {
                        release(t);
                        giveBack();
                    }
                }, i * 30L);
            }
        }

        private static void release(AudioTrack t) {
            if (t == null) return;
            try {
                t.release();
            } catch (RuntimeException ignored) {
            }
        }
    }
}
